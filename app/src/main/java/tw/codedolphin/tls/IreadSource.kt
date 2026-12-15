package tw.codedolphin.tls

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * iRead eBooks（華藝）。各館有自己的子網域，這裡用臺中市立圖書館的 libtc.airitibooks.com。
 * 搜尋是一般網頁：GET /Search/SearchResult，條件用 sl[i].k／fn／fl／t 帶（和網站自己的表單一樣）。
 *  - sl[0]：書籍範圍(fn=27)=本館全部館藏(1)
 *  - sl[1]：書籍狀態(fn=28)=單位館(1)
 *  - sl[2]：關鍵字，fn 1 所有欄位（不含全文）／5 書名／2 作者／4 ISBN，t=1 模糊搜尋
 * 列表沒有借閱方式，所以再讀每本的書頁（/Publication/Details），看「文化部計次」「計次借閱」等借閱區塊。
 * 2026-12-15 實測臺中館的書幾乎都是文化部計次（各縣市共用、不用排隊）。
 */
object IreadSource {
    const val BASE = "https://libtc.airitibooks.com"
    const val HOME_LIBRARY = "臺中市立圖書館"

    fun field(m: SearchMode) = when (m) {
        SearchMode.TITLE -> 5
        SearchMode.AUTHOR -> 2
        SearchMode.ISBN -> 4
        SearchMode.KEYWORD -> 1
    }

    fun searchUrl(q: Query): String {
        val p = mutableListOf("p=1", "ps=30", "o=6", "s=1", "BreadCrumbPath=" + Library.enc("檢索結果頁"))
        val sl = listOf(listOf("1", "27", "0"), listOf("1", "28", "0"), listOf(q.text, field(q.mode).toString(), "1"))
        sl.forEachIndexed { i, (k, fn, t) ->
            p += "sl%5B$i%5D.k=${Library.enc(k)}"
            p += "sl%5B$i%5D.fn=$fn"
            p += "sl%5B$i%5D.fl=0"
            p += "sl%5B$i%5D.t=$t"
            p += "sl%5B$i%5D.fq=false"
        }
        return "$BASE/Search/SearchResult?" + p.joinToString("&")
    }

    fun search(q: Query, max: Int = 6): List<EbookItem> {
        val http = HttpSession()
        val (_, hits) = parseList(http.get(searchUrl(q), timeoutMs = 25000))
        val top = hits.take(max)
        // 每本書頁約 1.5 秒，一起讀
        val pool = Executors.newFixedThreadPool(minOf(6, maxOf(1, top.size)))
        try {
            val lend = top.map { h -> pool.submit<List<String>> { parseLendTypes(HttpSession().get(detailUrl(h["id"]!!))) } }
            return top.mapIndexed { i, h ->
                val types = try { lend[i].get(20, TimeUnit.SECONDS) } catch (e: Throwable) { null }
                val (text, ok) = availability(types)
                EbookItem(
                    platform = "iRead",
                    title = h["title"].orEmpty(),
                    author = h["author"].orEmpty(),
                    url = detailUrl(h["id"]!!),
                    availability = text,
                    available = ok
                )
            }
        } finally {
            pool.shutdownNow()
        }
    }

    fun detailUrl(id: String) = "$BASE/Publication/Details?publicationID=$id"

    fun availability(types: List<String>?): Pair<String, Boolean?> = when {
        types == null -> "請開書頁看借閱方式" to null
        types.any { it.contains("文化部計次") } -> "文化部計次借閱，不用排隊；參加計次的縣市館借書證都能借" to true
        types.any { it.contains("計次") } -> "計次借閱，不用排隊（$HOME_LIBRARY）" to true
        types.isEmpty() -> "請開書頁看借閱方式" to null
        else -> "${types.joinToString("、")}（$HOME_LIBRARY 的館藏，請開書頁看能不能借）" to null
    }

    /** 列表頁（條列式 s=1）：總筆數，和每本的 id／書名／作者／年份。 */
    fun parseList(html: String): Pair<Int?, List<Map<String, String>>> {
        val total = Regex("""id="selectTotalCount"[^>]*>\s*([\d,]+)""").find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
        val out = mutableListOf<Map<String, String>>()
        for (raw in html.split("<div class=\"pubListName\">").drop(1)) {
            // 網站把引號和中文都寫成字元參照（&#x27; 等），先還原再比對
            val block = EbookSources.unescape(raw.substringBefore("class=\"tabContext\""))
            val id = Regex("""goBooksDetails\(event, '(\w+)'""").find(block)?.groupValues?.get(1) ?: continue
            val title = Regex("""<h2>\s*<a[^>]*title="([^"]*)"""").find(block)?.groupValues?.get(1)
                ?: continue
            val authors = Regex("""(?s)<div class="authorName">(.*?)</div>""").find(block)?.groupValues?.get(1)
                ?.let { a -> Regex("<span>([^<]*)</span>").findAll(a).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() && it != ";" }.toList() }
                .orEmpty()
            val year = Regex("""(?s)class="publishDate">\s*<span>(\d{4})""").find(block)?.groupValues?.get(1).orEmpty()
            out += mapOf(
                "id" to id,
                "title" to title.trim(),
                "author" to authors.joinToString("、"),
                "year" to year
            )
        }
        return total to out.distinctBy { it["id"] }
    }

    /** 書頁的借閱區塊名稱，例如「文化部計次」。 */
    fun parseLendTypes(html: String): List<String> {
        val i = html.indexOf("class=\"lendContent\"")
        if (i < 0) return emptyList()
        val seg = html.substring(i, minOf(html.length, i + 20000))
        return Regex("""dropTriggerName">([^<]+)<""").findAll(seg)
            .map { EbookSources.unescape(it.groupValues[1]).trim() }
            .takeWhile { it != "借閱規則" } // 借閱區塊後面是說明選單（借閱規則、使用教學…）
            .filter { it.isNotEmpty() }
            .distinct().toList()
    }
}
