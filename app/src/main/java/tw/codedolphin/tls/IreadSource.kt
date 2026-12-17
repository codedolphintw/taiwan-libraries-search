package tw.codedolphin.tls

/**
 * iRead eBooks（華藝）。各館有自己的子網域（https://<館代碼>.airitibooks.com），代碼見 Libraries.IREAD_CODES；
 * 一次查一館，各館的結果在 SearchEngine 的平台卡片裡合併。
 * 搜尋是一般網頁：GET /Search/SearchResult，條件用 sl[i].k／fn／fl／t 帶（和網站自己的表單一樣）。
 *  - sl[0]：書籍範圍(fn=27)=本館全部館藏(1)
 *  - sl[1]：書籍狀態(fn=28)=單位館(1)
 *  - sl[2]：關鍵字，fn 1 所有欄位（不含全文）／5 書名／2 作者／4 ISBN，t=1 模糊搜尋
 * 列表沒有借閱方式，所以再讀每本的書頁（/Publication/Details），看「文化部計次」「計次借閱」等借閱區塊。
 * 2026-12-15 實測臺中館的書幾乎都是文化部計次（各縣市共用、不用排隊）。
 */
object IreadSource {
    /** 預設館（卡片的入口連結、連線實測用）：臺中市立圖書館。 */
    const val HOME_CODE = "libtc"
    const val HOME_LIBRARY = "臺中市立圖書館"
    const val BASE = "https://$HOME_CODE.airitibooks.com"

    fun base(code: String) = "https://$code.airitibooks.com"

    fun field(m: SearchMode) = when (m) {
        SearchMode.TITLE -> 5
        SearchMode.AUTHOR -> 2
        SearchMode.ISBN -> 4
        SearchMode.KEYWORD -> 1
    }

    fun searchUrl(q: Query, code: String = HOME_CODE): String {
        val p = mutableListOf("p=1", "ps=30", "o=6", "s=1", "BreadCrumbPath=" + Library.enc("檢索結果頁"))
        val sl = listOf(listOf("1", "27", "0"), listOf("1", "28", "0"), listOf(q.text, field(q.mode).toString(), "1"))
        sl.forEachIndexed { i, (k, fn, t) ->
            p += "sl%5B$i%5D.k=${Library.enc(k)}"
            p += "sl%5B$i%5D.fn=$fn"
            p += "sl%5B$i%5D.fl=0"
            p += "sl%5B$i%5D.t=$t"
            p += "sl%5B$i%5D.fq=false"
        }
        return "${base(code)}/Search/SearchResult?" + p.joinToString("&")
    }

    /** 查一館。列表沒有借閱方式，所以逐本再讀書頁；同一館內依序讀（各館由呼叫端平行）。 */
    fun search(q: Query, code: String = HOME_CODE, libName: String = HOME_LIBRARY, max: Int = 6): List<EbookItem> {
        val http = HttpSession()
        val (_, hits) = parseList(http.get(searchUrl(q, code), timeoutMs = 25000))
        return hits.take(max).map { h ->
            val url = detailUrl(h["id"]!!, code)
            val page = try { HttpSession().get(url) } catch (e: Exception) { null }
            val types = page?.let { parseLendTypes(it) }
            val (text, ok) = availability(types, libName)
            EbookItem(
                platform = "iRead",
                title = h["title"].orEmpty(),
                author = h["author"].orEmpty(),
                url = url,
                availability = text,
                available = ok,
                isbns = page?.let { EbookSources.isbnsAfterLabel(it) }.orEmpty()
            )
        }
    }

    fun detailUrl(id: String, code: String = HOME_CODE) = "${base(code)}/Publication/Details?publicationID=$id"

    fun availability(types: List<String>?, libName: String = HOME_LIBRARY): Pair<String, Boolean?> = when {
        types == null -> "請開書頁看借閱方式" to null
        types.any { it.contains("文化部計次") } -> "文化部計次借閱，不用排隊；參加計次的縣市館借書證都能借" to true
        types.any { it.contains("計次") } -> "計次借閱，不用排隊（$libName）" to true
        types.isEmpty() -> "請開書頁看借閱方式" to null
        else -> "${types.joinToString("、")}（$libName 的館藏，請開書頁看能不能借）" to null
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
