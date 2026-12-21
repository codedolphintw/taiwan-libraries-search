package tw.codedolphin.tls

/**
 * 臺灣師範大學圖書館館藏查詢（www.lib.ntnu.edu.tw/holding/doQuickSearch.jsp，後端是 Innovative 的 WebPAC）。
 * 搜尋結果是伺服器直接產生的 HTML，而且每筆下面就附逐冊館藏（館藏地、索書號、條碼、處理狀態），
 * 所以一個請求就夠，不必再讀書目頁。
 *  - searchtype=X 是關鍵字；t（書名）、a（作者）只會回「索引瀏覽」頁（一串標題，不是書目），所以一律用 X，再由 rank 排序。
 *  - 狀態寫法：「可外借」、「到期 12-24-26」（月-日-年兩碼）、「到期 12-24-26 +1 預約」（+N 是預約人數）。
 * 列表沒有 ISBN；書目頁有（「ISBN/ISSN 9789…」），但書目頁要帶搜尋時的 session cookie（否則回「請輸入查詢詞」），
 * 所以搜尋和讀書目頁共用同一個 HttpSession，只對留下來的幾筆讀。
 */
class NtnuSource(private val lib: Library) {
    private val base = lib.base.trimEnd('/')

    fun searchUrl(q: Query) = "$base/holding/doQuickSearch.jsp?newQuery=true&searchtype=X&search=${Library.enc(q.text)}"

    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        val http = HttpSession()
        val html = http.get(searchUrl(q), timeoutMs = 30000)
        val (total, records) = parse(html, base)
        if (records.isEmpty() && total == null && !html.contains("holding")) throw IllegalStateException("搜尋頁格式不符")
        val rows = records.mapIndexed { i, r ->
            mapOf("i" to i.toString(), "title" to r.title, "author" to r.author, "feaName" to if (r.isEResource) "eresource" else "")
        }
        val top = HyLibSource.rank(rows, q).take(maxRecords).map { records[it.getValue("i").toInt()] }
        return total to top.parallelMap { r ->
            val seg = try {
                isbnSegment(http.get(r.detailUrl, timeoutMs = 20000))
            } catch (e: Exception) {
                "" // 讀不到只是少一個 ISBN，這筆留在「沒有 ISBN」的卡片
            }
            val withIsbn = r.copy(isbn = Isbn.all(seg).joinToString(" ; "))
            // 整套多冊收在一筆（哈利波特 7 冊）：書目頁每個 ISBN 後面標了冊次，館藏的索書號也有，拆成一冊一筆
            val perVolume = if (Isbn.all(seg).size >= 2) VolumeIsbns.fromIsbnText(seg)?.let { VolumeIsbns.split(withIsbn, it, r.copies) } else null
            perVolume ?: listOf(withIsbn)
        }.flatten()
    }

    companion object {
        private val TOTAL = Regex("""\(\s*\d+\s*-\s*\d+\s*之\s*([\d,]+)\s*\)""")
        private val DUE = Regex("""到期\s*(\d{1,2})-(\d{1,2})-(\d{2})(?:\s*\+\s*(\d+)\s*預約)?""")
        private val ROW = Regex(
            """<tr>\s*<td>([^<]*)</td><td>(.*?)</td><td>(.*?)</td><td>(.*?)</td><td>.*?</td></tr>""", RegexOption.DOT_MATCHES_ALL
        )

        /** 書目頁的「ISBN/ISSN 9786267757758 (電子資源) : NT580 …」整段（到「上一筆」「館藏地」之前），沒有回空字串。 */
        fun isbnSegment(html: String): String {
            val text = html.replace(Regex("<script.*?</script>", RegexOption.DOT_MATCHES_ALL), " ")
                .replace(Regex("<[^>]+>"), " ")
            return Regex("""ISBN/ISSN\s*(.{0,900}?)(?:上一筆|下一筆|館藏地|相關連結|$)""", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1).orEmpty()
        }

        fun detailIsbn(html: String): String = Isbn.all(isbnSegment(html)).joinToString(" ; ")

        fun parse(html: String, base: String): Pair<Int?, List<Record>> {
            // 查無結果時 Innovative 會改列索引上相近的「Other relevant titles」，內容和查詢無關（查「除魔派對」列出魔法黑森林、哈利波特 DVD），不是命中
            if (html.contains("Other relevant titles")) return 0 to emptyList()
            val total = TOTAL.find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            val records = html.split(Regex("""<a name='anchor_\d+'>""")).drop(1).mapNotNull { parseBlock(it, base) }
            return total to records
        }

        private fun parseBlock(b: String, base: String): Record? {
            val link = Regex("""<a href="(doQuickSearch\.jsp\?action=view[^"]*)"><span>(.*?)</span></a>""", RegexOption.DOT_MATCHES_ALL).find(b)
                ?: return null
            val title = clean(link.groupValues[2]).ifEmpty { return null }
            // 標題連結後面的文字：作者、出版項
            val after = b.substring(link.range.last + 1).substringBefore("</td>")
            val lines = after.replace(Regex("""<span class="eresource">.*?</span>""", RegexOption.DOT_MATCHES_ALL), "")
                .split("\n").map { clean(it) }.filter { it.isNotEmpty() }
            val author = lines.firstOrNull().orEmpty().replace(Regex(""",\s*(?:文字)?作者$"""), "")
            val year = Regex("""<td>\s*(\d{4})\s*</td>""").find(b.substring(link.range.last))?.groupValues?.get(1).orEmpty()
            val isE = title.contains("[電子資源]") || b.contains("class=\"eresource\"")
            val copies = ROW.findAll(b.substringAfter("<th class=\"twenty\">館藏地", "")).map { m ->
                val (status, extra) = normalizeStatus(clean(m.groupValues[4]))
                Classifier.copy(
                    branch = clean(m.groupValues[1]), callNo = clean(m.groupValues[2]), usage = "", status = status, extra = extra
                )
            }.toList()
            return Record(
                title = Titles.display(title),
                author = author,
                year = year,
                detailUrl = "$base/holding/" + EbookSources.unescape(link.groupValues[1]),
                copies = copies,
                isEResource = isE && copies.isEmpty(),
                note = when {
                    isE && copies.isEmpty() -> "電子資源，請開書目頁的「相關連結」使用"
                    copies.isEmpty() -> "這筆目前沒有實體館藏"
                    else -> ""
                }
            )
        }

        /** 「到期 12-24-26 +1 預約」→ 狀態「借出 2026/12/24」、extra「預約(1)」。 */
        fun normalizeStatus(s: String): Pair<String, String> {
            val m = DUE.find(s) ?: return s to ""
            val (mm, dd, yy, holds) = m.destructured
            val status = "借出 20$yy/${mm.padStart(2, '0')}/${dd.padStart(2, '0')}"
            return status to if (holds.isNotEmpty()) "預約($holds)" else ""
        }

        private fun clean(s: String) = EbookSources.unescape(s.replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
    }
}
