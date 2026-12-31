package tw.codedolphin.tls

/**
 * 三民網路書店的書名：用 ISBN 開商品頁（不碰網路、不碰 Android，可以單元測試）。
 * GET /product/ean/{isbn} 回一段轉到 /product/index/{編號} 的 script，沒有這本回 404；書名是商品頁的 h1。
 * 搜尋頁（/search?isbn=）2026-12 改成由 JavaScript 事後載入結果，直接讀不到，不使用。
 * 書卡顯示以它為準，查不到才用各館書名比對（[Titles.pickMajority]）；合併書仍然只看 ISBN。
 */
object SanminTitles {
    private const val ORIGIN = "https://www.sanmin.com.tw"
    private val REDIRECT = Regex("""location\.href\s*=\s*['"](/product/index/\d+)['"]""")
    private val TITLE = Regex("""<h1\b[^>]*>(.*?)</h1>""", RegexOption.DOT_MATCHES_ALL)
    private val EBOOK = Regex("""\s*[(（]電子書[)）]\s*$""")
    private val ENTITY = Regex("""&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos|nbsp);""")
    private val TAG = Regex("""<[^>]+>""")

    fun productUrl(isbn: String) = "$ORIGIN/product/ean/$isbn"

    /**
     * 回傳書名；三民沒有這本（404）回空字串；看不出來（不是預期的頁面、改版）回 null，不能當成沒有。
     * 連線失敗和其他 HTTP 錯誤照樣丟出去。[get] 讀一個網址的內容。
     */
    fun lookup(isbn: String, get: (String) -> String): String? {
        val first = try {
            get(productUrl(isbn))
        } catch (e: HttpException) {
            if (e.code == 404) return ""
            throw e
        }
        val path = REDIRECT.find(first)?.groupValues?.get(1) ?: return null
        return parse(get(ORIGIN + path), isbn)
    }

    /** 商品頁的書名；頁面上沒有這個 ISBN 或沒有書名回 null。電子書去掉「(電子書)」（書卡自己會標［電子版］）。 */
    fun parse(html: String, isbn: String): String? {
        if (isbn !in html) return null
        val raw = TITLE.find(html)?.groupValues?.get(1) ?: return null
        return unescape(raw.replace(TAG, "")).trim().replace(EBOOK, "").ifEmpty { null }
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
