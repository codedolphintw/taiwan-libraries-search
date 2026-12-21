package tw.codedolphin.tls

/**
 * 書卡封面的網址整理與挑選（不碰網路、不碰 Android，可以單元測試）。
 *
 * 館方的搜尋結果自己帶封面網址（HyLib 的 bookImg、新北的 externalCoverUrl），來源是各家網路書店，各館混用。
 * 一筆紀錄的封面只在「這筆只列一個 ISBN、而且就是書卡的 ISBN」時才能代表這本書：
 * 列了好幾個 ISBN 的整套紀錄只有一張圖，放到某一集的卡片上就是錯的。
 */
object Covers {
    /** 一張書卡最多備幾個候選網址；前一個載入失敗才試下一個。 */
    const val MAX_CANDIDATES = 4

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
     * 從這本書各館的紀錄挑封面候選，順序固定（同一本書每次查都是同一張，畫面不會換圖）。
     * 資格：[eligible] 為真，也就是只列一個 ISBN 且等於書卡 ISBN 的紀錄。
     * 排序：有越多館給同一個網址越前面（多館各自獨立給的，比較不會是亂掛的圖），同數量照網址字串排。
     */
    fun pick(holders: List<BookHolder>, eligible: (Record) -> Boolean): List<String> =
        holders.filter { it.record.cover.isNotEmpty() && eligible(it.record) }
            .groupBy({ it.record.cover }, { it.library.id })
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, List<String>>> { it.value.distinct().size }.thenBy { it.key })
            .map { it.key }
            .take(MAX_CANDIDATES)
}
