package tw.codedolphin.tls

/**
 * 書卡封面的網址整理與挑選（不碰網路、不碰 Android，可以單元測試）。
 *
 * 第一候選統一用三民的圖：網址由 ISBN 算出來（[sanmin]），不靠哪一館有沒有給圖，整套書拆成各冊、沒有圖欄位的來源（Primo、NTL、CFM）也都有。
 * 抽樣 657 個台灣 ISBN 約 86% 有圖；其餘（三民用內部編號的書）退回館方搜尋結果自己帶的封面網址
 * （HyLib 的 bookImg、新北的 externalCoverUrl，來源是各家網路書店，各館混用）。
 * 一筆紀錄的封面只在「這筆只列一個 ISBN、而且就是書卡的 ISBN」時才能代表這本書：
 * 列了好幾個 ISBN 的整套紀錄只有一張圖，放到某一集的卡片上就是錯的。
 */
object Covers {
    /** 一張書卡最多備幾個候選網址；前一個載入失敗才試下一個。 */
    const val MAX_CANDIDATES = 4

    /** 台灣（含香港）的 ISBN 開頭；三民只有這些書的圖片編號是 ISBN 算得出來的。 */
    private val SANMIN_PREFIXES = listOf("978986", "978957", "978626", "978988")

    /**
     * 三民網路書店的封面網址：圖片編號 = ISBN-13 去掉開頭 978 和最後的檢查碼（9 碼），放在以前 3 碼命名的資料夾。
     * 不是每本都有（部分書用內部編號）：編號不存在時伺服器回 HTML，載入端解不開就換下一個候選。非台灣 ISBN 回 null。
     */
    fun sanmin(isbn: String): String? {
        if (isbn.length != 13 || !isbn.all { it.isDigit() } || SANMIN_PREFIXES.none { isbn.startsWith(it) }) return null
        val id = isbn.substring(3, 12)
        return "https://cdnec.sanmin.com.tw/product_images/${id.substring(0, 3)}/$id.jpg"
    }

    /** 封面網址的來源名稱（畫面上標在圖下面）：認得的書店用中文名，館自己的主機標「圖書館」，其他顯示網域。 */
    fun sourceName(url: String): String {
        val host = url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
        fun has(vararg k: String) = k.any { host == it || host.endsWith(".$it") }
        return when {
            has("sanmin.com.tw") -> "三民"
            has("kingstone.com.tw") -> "金石堂"
            has("books.com.tw", "book.com.tw") -> "博客來"
            has("eslite.com", "eslite.dev") -> "誠品"
            has("media-amazon.com", "images-amazon.com") -> "Amazon"
            has("readmoo.com") -> "Readmoo"
            has("findbook.tw") -> "找書網"
            has("ecimg.tw") -> "PChome"
            has("gov.tw", "edu.tw") -> "圖書館"
            else -> host.removePrefix("www.")
        }
    }

    /**
     * 把館方給的封面欄位整理成可載入的 https 網址，用不了就回空字串。
     * 只收 https（App 不允許明文 HTTP；http 的先改試 https，館的圖床不支援就載入失敗、換下一個候選）；
     * 沒有網域的相對路徑接在 [base]（館的網址）後面；`noimage` 之類的占位字串、空白不算。
     */
    fun clean(raw: String?, base: String): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || s.equals("noimage", ignoreCase = true) || s.any { it.isWhitespace() }) return ""
        val abs = when {
            s.startsWith("https://", ignoreCase = true) -> s
            s.startsWith("http://", ignoreCase = true) -> "https://" + s.substring(7)
            s.startsWith("//") -> "https:$s"
            s.startsWith("/") -> base.trimEnd('/') + s
            else -> return "" // 沒有網域也不是路徑，猜不出來
        }
        return if (abs.length > "https://".length) abs else ""
    }

    /**
     * 這本書「從資料上就沒有」的封面來源，給畫面顯示沒圖的原因（載入失敗的原因由載入端另外回報）。
     * 三民算不出網址（非台灣 ISBN）、各館都沒附圖、附了圖但那幾筆是多 ISBN 的套書紀錄，各一句。
     */
    fun notes(isbn: String, holders: List<BookHolder>, eligible: (Record) -> Boolean): List<String> {
        val out = mutableListOf<String>()
        if (sanmin(isbn) == null) out += "三民：非台灣 ISBN，算不出圖片編號"
        val withCover = holders.filter { it.record.cover.isNotEmpty() }
        when {
            withCover.isEmpty() -> out += "各館：搜尋結果都沒附封面"
            withCover.none { eligible(it.record) } -> out += "各館：附圖的 ${withCover.size} 筆紀錄列了多個 ISBN（套書），不能代表這一本"
        }
        return out
    }

    /**
     * 這本書的封面候選，順序固定（同一本書每次查都是同一張，畫面不會換圖）：先三民（由 [isbn] 算），再是各館紀錄帶的圖。
     * 館方的圖資格：[eligible] 為真，也就是只列一個 ISBN 且等於書卡 ISBN 的紀錄。
     * 館方的圖排序：有越多館給同一個網址越前面（多館各自獨立給的，比較不會是亂掛的圖），同數量照網址字串排。
     */
    fun candidates(isbn: String, holders: List<BookHolder>, eligible: (Record) -> Boolean): List<String> {
        val fromLibraries = holders.filter { it.record.cover.isNotEmpty() && eligible(it.record) }
            .groupBy({ it.record.cover }, { it.library.id })
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, List<String>>> { it.value.distinct().size }.thenBy { it.key })
            .map { it.key }
        return (listOfNotNull(sanmin(isbn)) + fromLibraries).distinct().take(MAX_CANDIDATES)
    }
}
