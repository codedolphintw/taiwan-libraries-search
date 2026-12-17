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

    private val DESC_MARK = Regex("""DVD|VCD|CD|藍光|影碟|錄影帶|片長|\d\s*(?:分鐘|分|min)""", RegexOption.IGNORE_CASE)

    /**
     * HyLib 搜尋列的 ExecCode1（MARC 紀錄類型：g 投影媒體、i／j 錄音）和 description（載體形態，例如「2張DVD(約161分)」）。
     * 有些館（桃園）沒有 feaName，而且有些 DVD 編成圖書類型（ExecCode1 是 a），所以兩個都看；書附的光碟（description 的「+」之後）不算。
     */
    fun fromHyLibRow(execCode1: String, description: String): Boolean =
        execCode1.lowercase() in setOf("g", "i", "j") ||
            // 只看主要載體：「213面 ; 21公分 + 1片DVD」是附光碟的書，不是影音
            DESC_MARK.containsMatchIn(description.substringBefore('+').substringBefore('附'))
}
