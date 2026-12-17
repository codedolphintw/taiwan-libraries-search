package tw.codedolphin.tls

/**
 * 影音資料（DVD、錄影帶、錄音）的判斷。有資料類型欄位的來源（HyLib、CFM、Primo）直接帶 [Record.isMedia]；
 * 其他來源沒有這個欄位，只能看書名的標記和作者欄的「導演」。影音資料不併進書卡（沒有可靠的 ISBN，
 * 片名寫法每館不同，也分不清版本），維持各館一張卡，並標上 [media]。
 */
object MediaKind {
    private val TITLE_MARK = Regex("""[\[【(（]\s*(?:DVD|VCD|CD|藍光|錄影資料|視聽資料|錄音資料|多媒體)[^\]】)）]*[\]】)）]|(?<![A-Za-z])(?:DVD|VCD)(?![A-Za-z])|Blu-?ray""", RegexOption.IGNORE_CASE)
    private val AUTHOR_ROLE = Regex("導演|主演")

    fun fromText(title: String, author: String): Boolean = TITLE_MARK.containsMatchIn(title) || AUTHOR_ROLE.containsMatchIn(author)

    /** CFM 的類型圖示文字，例如「書目-投影資料、錄影資料、電影片:單行本」。 */
    fun fromCfmType(type: String): Boolean = Regex("投影資料|錄影|視聽|錄音|影片").containsMatchIn(type)

    /** Primo 的 display.type：video、audio 是影音。 */
    fun fromPrimoType(types: List<String>): Boolean = types.any { it.equals("video", true) || it.equals("audio", true) }

    /** HyLib 的 feaName 結尾（book／media／brj／eresource／other）。 */
    fun fromHyLibFea(feaName: String): Boolean = feaName.substringAfterLast('.').equals("media", true)
}
