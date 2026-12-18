package tw.codedolphin.tls

import java.text.Normalizer

/** 書名整理：各館寫法不同（責任敘述、電子書標記、全半形、標點），顯示和比對共用同一份規則。 */
object Titles {
    private val MARK = Regex("""[\[【]\s*電子(?:書|資源)\s*[\]】]""")
    /** 「 / 作者著 ; 某某譯」：斜線前後都有空白才算責任敘述，`AC/DC` 這種不動。尾巴只剩一個「 /」也算。 */
    private val RESPONSIBILITY = Regex("""\s+/(?:\s.*)?$""", RegexOption.DOT_MATCHES_ALL)
    private val SPACES = Regex("""\s+""")
    private val NOT_LETTER_OR_DIGIT = Regex("""[^\p{L}\p{N}]""")

    /** 顯示用：去掉電子書標記和責任敘述，其他字（含副書名、英文並列書名）一個都不動。 */
    fun display(raw: String): String =
        raw.replace(MARK, " ").replace(RESPONSIBILITY, "").replace(SPACES, " ").trim().trimEnd(':', '/', ',', ' ')

    /** 主書名的比對用寫法：「 = 」後面的並列書名（英文）不算，有的館有寫、有的館沒寫。 */
    fun mainKey(raw: String): String = key(display(raw).substringBefore(" = "))

    /** 各館對同一本書的寫法不同：取最多館用的那種（比對用的寫法相同算同一種），一樣多取先出現的；回顯示用的寫法。 */
    fun pickMajority(titles: List<String>): String {
        val byKey = LinkedHashMap<String, MutableList<String>>()
        for (t in titles) byKey.getOrPut(key(t)) { mutableListOf() } += t
        val best = byKey.values.maxByOrNull { it.size } ?: return ""
        return display(best.first()).ifBlank { best.first() }
    }

    /**
     * 多數館的書名沒寫冊次、只有少數館寫了（第1冊）時，卡片標題補上多數寫了的那個冊次，同一套書的各集卡片才分得出來。
     * 標題本身已經有冊次、或已經有那個數字（「噩盡島 3」）就不動。
     */
    fun withVolume(picked: String, holderTitles: List<String>): String {
        if (VolumeIsbns.volumeOf(picked) != null) return picked
        val vol = holderTitles.mapNotNull { VolumeIsbns.volumeOf(display(it)) }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return picked
        if (vol.all { it.isDigit() } && Regex("""(?<!\d)$vol(?!\d)""").containsMatchIn(picked)) return picked
        return if (vol.all { it.isDigit() }) "$picked 第${vol}冊" else "$picked $vol"
    }

    /**
     * 比對用：全半形統一、英文轉小寫、臺／台統一，標點和空白全去掉，文字和數字一個都不少。
     * 所以「原子習慣」和「原子習慣 Workbook」不同，「哈利波特1」和「哈利波特2」不同，
     * 但「原子習慣 : 細微改變」和「原子習慣細微改變」（臺南那筆沒有冒號）相同。
     */
    fun key(raw: String): String =
        Normalizer.normalize(display(raw), Normalizer.Form.NFKC).lowercase().replace('臺', '台').replace(NOT_LETTER_OR_DIGIT, "")
}
