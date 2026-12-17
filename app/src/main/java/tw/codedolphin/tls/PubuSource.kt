package tw.codedolphin.tls

/**
 * Pubu 電子書圖書館（計次借閱），逐館查，免登入（流程出自 tw-ebook-mcp 的 platforms/pubu.py，2026-12-15）。
 *  1. GET /library/<代碼>/login：公開登入頁，只讀裡面的館內部 id（/app/<id>/login），不送出登入。
 *  2. GET /library/<id>：伺服器把這一館綁到這個 session（只開 /library/<代碼>/ 不會綁，搜尋會一律回「找不到」）。
 *  3. GET /library/search?query=<關鍵字>&rows=12：回 HTML，結果在 ul#search-list-content。
 * 每一館用自己的 HttpSession（cookie 就是「目前綁哪一館」，不能共用）。
 * 搜尋頁沒綁到該館時，頁面長得跟「查無」一樣，只有 #logoutRedirectUrl 會是空的，所以一定要檢查它，
 * 不能把「沒綁到」當成「這館沒有」。
 * 宜蘭縣、澎湖縣的館首頁會轉到登入頁，要登入才能搜尋，不查（不在 Libraries.PUBU_CODES）。
 */
object PubuSource {
    const val BASE = "https://www.pubu.com.tw"

    /** 搜尋頁沒綁到這一館的 session。 */
    class NotBound(msg: String) : IllegalStateException(msg)

    fun search(q: Query, code: String, libName: String, max: Int = 3): List<EbookItem> {
        val http = HttpSession()
        val id = bind(http, code)
        val html = http.get("$BASE/library/search?query=${Library.enc(q.text)}&rows=12", timeoutMs = 25000)
        // 搜尋結果沒有 ISBN，逐本讀書頁；讀不到只是少一個 ISBN
        return parse(html, code, libName, id, max).parallelMap { e ->
            e.copy(isbns = try { EbookSources.isbnsAfterLabel(http.get(e.url, timeoutMs = 20000)) } catch (ex: Exception) { emptyList() })
        }
    }

    private fun bind(http: HttpSession, code: String): String {
        val id = parseLibId(http.get("$BASE/library/$code/login", timeoutMs = 25000))
        http.get("$BASE/library/$id", timeoutMs = 25000)
        return id
    }

    fun parseLibId(loginHtml: String): String =
        Regex("""/app/([0-9a-f]+)/login""").find(loginHtml)?.groupValues?.get(1)
            ?: throw IllegalStateException("找不到館內部 id（Pubu 登入頁結構改變）")

    fun parse(html: String, code: String, libName: String, libId: String, max: Int): List<EbookItem> {
        val marker = Regex("""id="logoutRedirectUrl"[^>]*>([^<]*)<""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
        if (!marker.endsWith("/library/$code/login", ignoreCase = true)) {
            throw NotBound("Pubu 搜尋頁沒有綁到該館（可能要登入才能搜尋）")
        }
        val start = html.indexOf("id=\"search-list-content\"")
        if (start < 0) {
            if (html.contains("找不到相關項目")) return emptyList()
            throw IllegalStateException("Pubu 回應結構不符：找不到結果清單")
        }
        val out = mutableListOf<EbookItem>()
        // 每本書一個 <li>；用小寫 <li> 切（資料裡沒有巢狀清單）
        for (raw in html.substring(start).split("<li>").drop(1)) {
            val block = raw.substringBefore("</li>")
            // 館代碼已由上面的 marker 確認，這裡不必再帶進樣式
            val bookId = Regex("""alt="/library/[^/"]+/(?:ebook|magazine)/(\d+)"""").find(block)?.groupValues?.get(1) ?: continue
            val title = Regex("""(?s)class="searchResultContent">\s*<a[^>]*>([^<]*)</a>""").find(block)?.groupValues?.get(1)
                ?.let { EbookSources.unescape(it) }?.takeIf { it.isNotEmpty() } ?: continue
            val author = Regex("""作者：<font[^>]*>([^<]*)</font>""").find(block)?.groupValues?.get(1)
                ?.let { EbookSources.unescape(it) }.orEmpty()
            val count = Regex("""(?s)js-freeCountNum">\s*([^<]*?)\s*</span>""").find(block)?.groupValues?.get(1).orEmpty()
            val (text, ok) = availability(count)
            out += EbookItem(
                platform = "Pubu",
                title = title,
                author = author,
                url = "$BASE/library/bookInfo/$libId/$bookId",
                availability = "$text（$libName）",
                available = ok
            )
            if (out.size >= max) break
        }
        return out
    }

    /** 「可閱讀數」：無限＝計次借閱不用排隊；數字就看是不是還有。 */
    fun availability(count: String): Pair<String, Boolean?> = when {
        count.isEmpty() -> "請開書頁看借閱方式" to null
        count.contains("無限") -> "計次借閱，不用排隊" to true
        count.toIntOrNull() != null ->
            if (count.toInt() > 0) "可閱讀 $count 本" to true else "目前都被借走了" to false
        else -> "可閱讀數：$count" to null
    }
}
