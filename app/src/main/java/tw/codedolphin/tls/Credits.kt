package tw.codedolphin.tls

/**
 * 書卡那行的作者和年份：各館寫法不同，看過所有館的紀錄整理成一個。結果只看內容，和哪一館先回應無關。
 * 作者整理成「護玄 著・紅麟 繪」；沒有單獨的繪者欄位，只有館方寫在作者欄裡才看得到。
 */
object Credits {
    private const val WRITER = 0
    private const val ARTIST = 1
    private const val TRANSLATOR = 2
    private const val EDITOR = 3

    private class Part(val name: String, val role: String?, val rank: Int)

    /** 寫在名字後面的職稱 → 顯示用寫法和排列順序。「文」不列：很多人名以它結尾。 */
    private val ROLES = mapOf(
        "著" to ("著" to WRITER), "作" to ("著" to WRITER), "撰" to ("著" to WRITER),
        "文字作者" to ("著" to WRITER), "author" to ("著" to WRITER), "編著" to ("編著" to WRITER),
        "原著" to ("原著" to WRITER), "原作" to ("原著" to WRITER), "原著.腳本" to ("原著" to WRITER), "原著腳本" to ("原著" to WRITER),
        "繪" to ("繪" to ARTIST), "畫" to ("繪" to ARTIST), "插畫" to ("繪" to ARTIST), "插圖" to ("繪" to ARTIST),
        "繪圖" to ("繪" to ARTIST), "封面繪圖.內頁插圖" to ("繪" to ARTIST), "illustrator" to ("繪" to ARTIST),
        "漫畫" to ("漫畫" to ARTIST), "編繪" to ("編繪" to ARTIST),
        "譯" to ("譯" to TRANSLATOR), "翻譯" to ("譯" to TRANSLATOR), "translator" to ("譯" to TRANSLATOR),
        "編" to ("編" to EDITOR)
    )
    /** 長的排前面：「原著」要先於「著」比對。 */
    private val ROLE_WORDS = ROLES.keys.sortedByDescending { it.length }
    /** 結尾的標點；英文縮寫的句點（J.K.）留著。 */
    private val TRAILING = Regex("""(?:[\s,，;；:：/]|(?<![A-Za-z])[.。])+$""")
    private val YEAR = Regex("""(?<!\d)(?:19|20)\d{2}(?!\d)""")
    /** 「2021- [民110- ]」這種還沒出完的套書。 */
    private val OPEN_RANGE = Regex("""(?:19|20)\d{2}\s*-(?!\s*\d)""")

    /** 有寫作者也寫繪者的館優先，其次有寫作者的，最後才是只寫繪者的；同一級取最多館的寫法。 */
    fun author(raws: List<String>): String {
        val parsed = raws.map(::parts).filter { it.isNotEmpty() }
        fun tier(p: List<Part>) = when {
            p.all { it.rank == ARTIST } -> 0
            p.any { it.rank == ARTIST } -> 2
            else -> 1
        }
        val best = parsed.maxOfOrNull(::tier) ?: return ""
        return mostCommon(parsed.filter { tier(it) == best }.map(::format), compareByDescending<String> { it.length }.thenBy { it })
    }

    /**
     * 西元年，取最多館的；一樣多取早的。只寫一個年份的館優先：整套的區間（2007-2008）拆成單冊後不代表這一冊。
     * 沒有任何一館寫得出西元年時，保留原文。
     */
    fun year(raws: List<String>): String {
        val found = raws.mapNotNull { raw ->
            val years = YEAR.findAll(raw).map { it.value }.toList()
            years.minOrNull()?.let { it to (years.toSet().size == 1 && !OPEN_RANGE.containsMatchIn(raw)) }
        }
        val pool = found.filter { it.second }.ifEmpty { found }.map { it.first }
        return mostCommon(pool.ifEmpty { raws.filter { it.isNotBlank() } }, naturalOrder())
    }

    private fun parts(raw: String): List<Part> = raw.split(';', '；').mapNotNull { segment ->
        val s = segment.trim().replace(TRAILING, "")
        if (s.isEmpty()) return@mapNotNull null
        val word = ROLE_WORDS.firstOrNull { s.endsWith(it, ignoreCase = true) }
        val name = word?.let { s.dropLast(it.length).trimEnd(' ', ',', '，') }.orEmpty()
        // 去掉職稱後只剩一個字的，多半那個字是名字的一部分
        if (word == null || name.length < 2) return@mapNotNull Part(s, null, WRITER)
        val (role, rank) = ROLES.getValue(word)
        Part(name, role, rank)
    }

    private fun format(parts: List<Part>): String =
        parts.sortedBy { it.rank }.joinToString("・") { if (it.role == null) it.name else "${it.name} ${it.role}" }

    private fun mostCommon(values: List<String>, tie: Comparator<String>): String {
        val counts = values.groupingBy { it }.eachCount()
        return counts.keys.minWithOrNull(compareByDescending<String> { counts.getValue(it) }.then(tie)).orEmpty()
    }
}
