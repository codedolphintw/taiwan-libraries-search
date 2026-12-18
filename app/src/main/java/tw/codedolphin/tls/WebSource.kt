package tw.codedolphin.tls

import org.json.JSONObject

/** 用 WebView 讀網頁的查詢方式（新北 Miracle、舊版 cfm，以及 HyLib API 失敗時的備援）。 */
class WebSource(private val lib: Library, private val scraper: WebScraper) {

    private val linkRegex = when (lib.platform) {
        Platform.HYLIB -> "/bookDetail/\\d+"
        Platform.MIRACLE_RWD -> "/content\\?mId=\\d+"
        // 舊版 cfm；有些館已改版，結果頁可能換成 HyLib 或 TOREAD 的書目連結
        Platform.CFM -> "content\\.cfm\\?mid=\\d+|/bookDetail/\\d+|/bibliographic_view/\\d+"
        Platform.LINK_ONLY, Platform.NTL_CIS, Platform.PRIMO, Platform.NTNU_HOLDING -> "$^"
    }

    /** 舊版 cfm 主機很慢，多給一點時間。 */
    private val pageTimeout = if (lib.slow) 60000L else if (lib.platform == Platform.CFM) 40000L else 25000L

    private val clickText = if (lib.platform == Platform.MIRACLE_RWD) "詳細" else null

    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        val raw = scraper.extract(lib.searchPageUrl(q), WebScraper.searchJs(linkRegex), timeoutMs = pageTimeout)
            ?: throw IllegalStateException("網頁載入逾時或讀不到結果")
        val json = JSONObject(raw)
        val total = if (json.isNull("total")) null else json.optInt("total")
        val items = json.optJSONArray("items") ?: return total to emptyList()
        val records = mutableListOf<Record>()
        for (i in 0 until minOf(items.length(), maxRecords)) {
            val it = items.getJSONObject(i)
            val url = it.optString("url")
            val ctx = it.optString("ctx")
            val title = it.optString("title").ifBlank { ctx.take(60) }
            var isbn = ""
            val copies = try {
                detailWithIsbn(url)?.also { isbn = it.second }?.first
            } catch (e: Exception) {
                null
            }
            records += Record(
                title = title,
                isbn = isbn,
                detailUrl = url,
                copies = copies ?: emptyList(),
                listCounts = Classifier.listCounts(ctx),
                isEResource = ctx.contains("電子資源") || ctx.contains("電子書連結") || ctx.contains("線上取用"),
                note = when {
                    copies == null -> "逐冊狀態讀取失敗，請開館藏頁查看"
                    else -> ""
                },
                author = Regex("作者\\s*[\\:：]\\s*([^\\:：]{1,40}?)(?:\\s+(?:出版|ISBN|版本|索書號|規格)|$)")
                    .find(ctx)?.groupValues?.get(1)?.trim().orEmpty()
            )
        }
        return total to records
    }

    fun detail(url: String): List<Copy>? = detailWithIsbn(url)?.first

    /** 逐冊館藏，加上書目頁上的 ISBN（列表頁沒有 ISBN，網頁備援靠這個才能和別館合併）。 */
    fun detailWithIsbn(url: String): Pair<List<Copy>, String>? {
        val raw = scraper.extract(url, WebScraper.detailJs(clickText), timeoutMs = pageTimeout) ?: return null
        val json = JSONObject(raw)
        val isbn = json.optString("isbn")
        val tables = json.optJSONArray("tables") ?: return null
        val copies = mutableListOf<Copy>()
        for (t in 0 until tables.length()) {
            val tb = tables.getJSONObject(t)
            val hs = tb.getJSONArray("headers").let { a -> (0 until a.length()).map { a.getString(it) } }
            fun col(vararg pats: String): Int {
                for (p in pats) {
                    val i = hs.indexOfFirst { Regex(p).containsMatchIn(it) }
                    if (i >= 0) return i
                }
                return -1
            }
            val cStatus = col("館藏狀態|借閱狀態|處理狀態|狀態")
            val cBranch = col("館藏地|典藏地|館別|分館")
            val cUsage = col("流通類別|用途|使用類型|資料類型|特藏")
            val cCall = col("索書號")
            val cHolds = col("預約")
            if (cStatus < 0) continue
            val rows = tb.getJSONArray("rows")
            for (r in 0 until rows.length()) {
                val row = rows.getJSONArray(r).let { a -> (0 until a.length()).map { a.getString(it) } }
                if (row == hs) continue
                // 有些表格第一欄是勾選框，欄數比表頭少一或多一，就從右邊對齊
                val shift = row.size - hs.size
                fun cell(i: Int) = if (i < 0) "" else row.getOrNull(i + shift.coerceAtLeast(0)) ?: row.getOrNull(i) ?: ""
                val status = cell(cStatus)
                if (status.isBlank()) continue
                copies += Classifier.copy(
                    branch = cell(cBranch), callNo = cell(cCall), usage = cell(cUsage),
                    status = status, extra = cell(cHolds)
                )
            }
        }
        return copies to isbn
    }
}
