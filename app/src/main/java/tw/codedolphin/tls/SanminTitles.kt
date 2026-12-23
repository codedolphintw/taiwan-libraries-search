package tw.codedolphin.tls

/**
 * 三民網路書店的書名：用 ISBN 查搜尋結果頁，取商品的書名（不碰網路、不碰 Android，可以單元測試）。
 * 書卡顯示以它為準，查不到才用各館書名比對（[Titles.pickMajority]）；合併書仍然只看 ISBN。
 */
object SanminTitles {
    /** 同一個 ISBN 最多就紙本、電子幾筆；回得比這多代表網站沒照 ISBN 篩，不能信。 */
    private const val MAX_HITS = 3
    private val PRODUCT = Regex("""id="Prod\d+"""")
    private val TITLE = Regex("""<h3[^>]*>(.*?)</h3>""", RegexOption.DOT_MATCHES_ALL)
    private val EBOOK = Regex("""\s*[(（]電子書[)）]\s*$""")
    private val ENTITY = Regex("""&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos|nbsp);""")
    private val TAG = Regex("""<[^>]+>""")

    fun searchUrl(isbn: String) = "https://www.sanmin.com.tw/search?isbn=$isbn"

    /**
     * 回傳書名；三民沒有這本回空字串；看不出來（不是預期的頁面、改版、結果太多）回 null，不能當成沒有。
     * 紙本優先；只有電子書那筆時，去掉「(電子書)」後使用（書卡自己會標［電子版］）。
     */
    fun parse(html: String): String? {
        val start = html.indexOf("searchLayout")
        if (start < 0) return null
        val body = html.substring(start)
        val blocks = body.split(PRODUCT).drop(1)
        if (blocks.isEmpty()) return if ("檢查是否有錯別字" in body) "" else null
        if (blocks.size > MAX_HITS) return null
        val titles = blocks.mapNotNull { b -> TITLE.find(b)?.let { unescape(it.groupValues[1].replace(TAG, "")).trim() } }
            .filter { it.isNotEmpty() }
        val best = titles.firstOrNull { !EBOOK.containsMatchIn(it) } ?: titles.firstOrNull() ?: return null
        return best.replace(EBOOK, "")
    }

    private fun unescape(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> codePoint(e.substring(2).toIntOrNull(16)) ?: m.value
            e.startsWith("#") -> codePoint(e.substring(1).toIntOrNull()) ?: m.value
            else -> mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ").getValue(e)
        }
    }

    private fun codePoint(n: Int?): String? =
        if (n != null && Character.isValidCodePoint(n)) String(Character.toChars(n)) else null
}
