package tw.codedolphin.tls

/**
 * 舊版 CFM 查詢系統（基隆、南投、臺南、連江用的 webpac/search.cfm）。
 * 搜尋頁和書目頁都是伺服器直接產生的 HTML，不需要執行網頁程式，所以直接用 HTTP 讀：
 *  - search.cfm?m=ss&k0=字&t0=k|t|a|i&c0=and&list_num=50  每筆的 mid、題名、作者、出版、館藏量
 *  - content.cfm?mid=…&contentlistcurrent_page=N&contentlist_num=…  逐冊表格（條碼、館藏地、索書號、
 *    館藏狀態「仍在館內」／「借出 2027/01/03」、使用類型、預約人數），預設每頁 10 冊，要翻頁。
 * 標記依基隆的頁面寫成；其他三館用同一套系統但沒實測，讀不到時由呼叫端改用背景網頁。
 */
class CfmSource(private val lib: Library, private val keywordFallback: Boolean = false) {
    private val http = HttpSession()
    private val base = lib.base.trimEnd('/')

    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        var html = http.get(searchUrl(q, 50), timeoutMs = 30000)
        var (total, hits) = parseSearch(html)
        // 指定欄位（書名、作者、ISBN）的查詢要走進階查詢 m=as；少數館（連江）不接受，沒結果時退回關鍵字查詢
        val loose = keywordFallback && hits.isEmpty() && total == null && q.mode != SearchMode.KEYWORD
        if (loose) {
            html = http.get(searchUrl(q, 50, advanced = false), timeoutMs = 30000)
            parseSearch(html).let { total = it.first; hits = it.second }
        }
        if (hits.isEmpty() && total == null) {
            if (html.contains("無符合館藏資料")) return null to emptyList()
            throw IllegalStateException("搜尋頁格式不符")
        }
        // 連江：正題名查無而退回的關鍵字結果是拆字比對，只留書名真的含查詢字的；伺服器的總筆數也不算數
        if (loose && lib.mainTitlePrefix && q.mode == SearchMode.TITLE) {
            hits = hits.filter { titleContains(it["title"].orEmpty(), q.text) }
            total = null
        }
        val top = HyLibSource.rank(hits, q).take(maxRecords)
        val records = top.map { h ->
            val mid = h["mid"].orEmpty()
            val holdNum = h["holdNum"]?.toIntOrNull()
            val eres = h["type"].orEmpty().contains("電子")
            val copies = if (holdNum == 0) emptyList() else try {
                items(mid)
            } catch (e: Exception) {
                null
            }
            val base = Record(
                title = h["title"].orEmpty().ifBlank { "（無題名）" },
                author = h["author"].orEmpty(),
                year = h["year"].orEmpty(),
                isbn = h["isbn"].orEmpty(),
                detailUrl = detailUrl(mid),
                copies = copies ?: emptyList(),
                listCounts = if (copies == null && holdNum != null) ListCounts(total = holdNum) else null,
                isEResource = eres && holdNum == 0,
                isMedia = MediaKind.fromCfmType(h["type"].orEmpty()),
                note = when {
                    copies == null -> "逐冊狀態讀取失敗，請開館藏頁查看"
                    copies.isEmpty() && eres -> "電子資源，請開館藏頁使用"
                    copies.isEmpty() -> "這筆目前沒有實體館藏"
                    else -> ""
                }
            )
            // 整套多集收在一筆（基隆的《除魔派對》7 個 ISBN）：書目頁有 MARC，010 欄標了每集的冊次，拆成一集一筆
            (if (copies != null && copies.isNotEmpty() && Isbn.all(base.isbn).size >= 2) splitByVolume(mid, base, copies) else null)
                ?: listOf(base)
        }
        return total to records.flatten()
    }

    private fun splitByVolume(mid: String, base: Record, copies: List<Copy>): List<Record>? {
        val vols = try {
            VolumeIsbns.fromMarc(http.get(detailUrl(mid), timeoutMs = 25000).replace(Regex("<br\\s*/?>"), "\n"))
        } catch (e: Exception) {
            null
        } ?: return null
        return VolumeIsbns.split(base, vols, copies)
    }

    /** advanced：指定欄位的查詢用 m=as（m=ss 的單一查詢只認關鍵字，t/a/i 會回「無符合館藏資料」）。 */
    fun searchUrl(q: Query, listNum: Int = 10, advanced: Boolean = true): String {
        val m = if (advanced && q.mode != SearchMode.KEYWORD) "as" else "ss"
        // 「起始以」(s0=1) 只有配「正題名」(t0=mt) 才有作用（2026-12-29 連江實測）
        val prefix = lib.mainTitlePrefix && q.mode == SearchMode.TITLE && m == "as"
        val t0 = if (prefix) "mt" else if (m == "as") field(q.mode) else "k"
        val s0 = if (prefix) 1 else 0
        return "$base/search.cfm?m=$m&k0=${Library.enc(q.text)}&t0=$t0&c0=and&s0=$s0&w=0&list_num=$listNum&current_page=1"
    }

    fun detailUrl(mid: String) = "$base/content.cfm?mid=$mid"

    /** 先要一頁 100 冊；伺服器若只給 10 冊，就照頁碼連結逐頁讀（最多 15 頁）。 */
    fun items(mid: String): List<Copy> {
        fun page(n: Int) = http.get(
            "$base/content.cfm?mid=$mid&contentlistcurrent_page=$n&contentlist_num=$PAGE&lc=0&ye=&vo=&item_status_v=",
            mapOf("Referer" to "$base/search.cfm"), timeoutMs = 25000
        )
        val first = page(1)
        if (tableStart(first) < 0) return ajaxItems(mid) // 連江：館藏表格是頁面載入後才用 ajax 補進來
        val rows = parseItems(first).toMutableList()
        val last = lastPage(first).coerceAtMost(15)
        for (n in 2..last) rows += parseItems(page(n))
        return rows
    }

    /** 連江式：content.cfm 本身沒有館藏，頁面的 JS 再呼叫 ajax_page/get_content_area.cfm 取 table.list。 */
    private fun ajaxItems(mid: String): List<Copy> {
        fun page(n: Int) = http.get(
            "$base/ajax_page/get_content_area.cfm?mid=$mid&i_is=&i_lc=&i_list_number=$PAGE&i_page=$n&i_vn=&i_cn=&i_ye=&i_sory_by=1",
            mapOf("Referer" to "$base/content.cfm?mid=$mid", "X-Requested-With" to "XMLHttpRequest"), timeoutMs = 25000
        )
        val first = page(1)
        if (tableStart(first) < 0) throw IllegalStateException("書目頁格式不符")
        val rows = parseItems(first).toMutableList()
        val last = Regex("""\d+\s*-\s*(\d+)\s*頁""").find(first)?.groupValues?.get(1)?.toIntOrNull()?.coerceAtMost(15) ?: 1
        for (n in 2..last) rows += parseItems(page(n))
        return rows
    }

    companion object {
        private const val PAGE = 100

        /** 書名是否含查詢字：忽略標點、空白、大小寫；用空白隔開的多個詞要全部都有。 */
        fun titleContains(title: String, query: String): Boolean {
            fun norm(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()
            val t = norm(title)
            return query.split(Regex("""[\s　]+""")).all { t.contains(norm(it)) }
        }

        fun field(m: SearchMode) = when (m) {
            SearchMode.TITLE -> "t"
            SearchMode.AUTHOR -> "a"
            SearchMode.ISBN -> "i"
            SearchMode.KEYWORD -> "k"
        }

        /** 搜尋結果頁：每個 list_box 是一筆。 */
        fun parseSearch(html: String): Pair<Int?, List<Map<String, String>>> {
            val total = Regex("""共\s*([\d,]+)\s*筆""").find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            // 舊版面是 list_box；彰化、臺南、連江的新版面是 book-box（欄位標籤相同）
            val blocks = html.split(Regex("""<div class="(?:list_box|book-box)"""")).drop(1)
            val hits = blocks.mapNotNull { b ->
                val mid = Regex("""content\.cfm\?mid=(\d+)""").find(b)?.groupValues?.get(1) ?: return@mapNotNull null
                val title = Regex("""<a\s+title="([^"]*)"\s+href="content\.cfm\?mid=""").find(b)?.groupValues?.get(1)
                    ?.let { clean(it) }
                    ?: Regex("""<a[^>]*href="content\.cfm\?mid=\d+[^"]*"[^>]*>([^<]+)</a>""").find(b)?.groupValues?.get(1)?.let { clean(it) }
                    ?: ""
                fun p(label: String) = Regex("""$label\s*[\:：]\s*(.*?)</(?:p|div)>""", RegexOption.DOT_MATCHES_ALL)
                    .findAll(b).map { clean(it.groupValues[1]) }.filter { it.isNotBlank() }.toList()
                val pub = p("出版資料")
                val year = pub.flatMap { Regex("""(\d{4})""").findAll(it).map { m -> m.value }.toList() }.lastOrNull() ?: ""
                val hold = Regex("""館藏量(?:&nbsp;|\s)*\(\s*(\d+)\s*\)""").find(b)?.groupValues?.get(1) ?: ""
                val type = Regex("""<img[^>]*macheteicons[^>]*alt="([^"]*)"""").find(b)?.groupValues?.get(1)?.let { clean(it) }
                    ?: ICON.findAll(b).firstNotNullOfOrNull { ICON_TYPES[it.groupValues[1]] }
                    ?: ""
                mapOf(
                    "mid" to mid,
                    "title" to title,
                    "author" to (p("作者").firstOrNull() ?: ""),
                    "year" to year,
                    "isbn" to p("ISBN(?:/ISSN)?").joinToString(" ; "),
                    "holdNum" to hold,
                    "type" to type
                )
            }
            return total to hits
        }

        /**
         * 新版面（彰化、臺南）的資料類型圖示沒有說明文字，只有檔名：換成舊版面圖示說明的用語，後面判斷影音、電子資源才認得。
         * 檔名和書目頁的「紀錄類型」對照過（2026-12-25 實測兩館）；沒列的（book、score…）不是影音也不是電子資源。
         */
        private val ICON = Regex("""<img[^>]*src="template/img/(\w+)\.gif"""")
        private val ICON_TYPES = mapOf(
            "projected" to "書目-投影資料、錄影資料、電影片",
            "musicalsound" to "書目-錄音,音樂表演資料",
            "nomusicalsound" to "書目-錄音,非音樂表演資料",
            "e_resource" to "書目-電子資源"
        )

        private val CELL = Regex("""<t[dh][^>]*>(.*?)</t[dh]>""", RegexOption.DOT_MATCHES_ALL)

        /** 書目頁的館藏表格（table.list.list_border），依表頭欄名取值。 */
        fun parseItems(html: String): List<Copy> {
            val start = tableStart(html)
            if (start < 0) return emptyList()
            val end = html.indexOf("</table>", start).let { if (it < 0) html.length else it }
            val table = html.substring(start, end)
            val headEnd = table.indexOf("</thead>")
            val head = if (headEnd > 0) table.substring(0, headEnd) else ""
            val headers = CELL.findAll(head).map { clean(it.groupValues[1]) }.toList()
            fun col(vararg names: String) = names.asSequence().map { n -> headers.indexOfFirst { it.contains(n) } }.firstOrNull { it >= 0 } ?: -1
            val iBranch = col("館藏地", "典藏館", "典藏地名稱", "目前所在館")
            val iCall = col("索書號")
            val iStatus = col("館藏狀態", "狀態")
            val iUsage = col("使用類型", "流通類別", "資料類型")
            val iHold = col("預約人數", "預約")
            val iVol = col("卷期", "年代")
            if (iStatus < 0) return emptyList()
            val body = if (headEnd > 0) table.substring(headEnd) else table
            return body.split("<tbody>").drop(1).flatMap { tb -> tb.split("<tr").drop(1) }.mapNotNull { tr ->
                val cells = CELL.findAll(tr).map { it.groupValues[1] }.toList()
                if (cells.size <= iStatus) return@mapNotNull null
                fun c(i: Int) = if (i in cells.indices) clean(cells[i]) else ""
                val status = c(iStatus)
                if (status.isBlank()) return@mapNotNull null
                val holds = c(iHold).toIntOrNull() ?: 0
                val extra = buildString {
                    if (holds > 0) append("預約($holds) ")
                    if (!tr.contains("do_reservation")) append("不可預約")
                }
                Classifier.copy(
                    branch = c(iBranch),
                    callNo = listOf(c(iCall), c(iVol)).filter { it.isNotBlank() }.joinToString(" "),
                    usage = c(iUsage),
                    status = status,
                    extra = extra.trim()
                )
            }
        }

        /** 館藏表格：舊版 class 含 list_border，新版（彰化、臺南）只有 table.list。 */
        private fun tableStart(html: String): Int {
            val i = html.indexOf("list_border")
            return if (i >= 0) i else html.indexOf("<table class=\"list\"")
        }

        fun lastPage(html: String): Int =
            Regex("""contentlistcurrent_page=(\d+)""").findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1

        private fun clean(s: String) = EbookSources.unescape(
            s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ").replace(Regex("<[^>]+>"), "")
        ).replace(Regex("\\s+"), " ").trim()
    }
}
