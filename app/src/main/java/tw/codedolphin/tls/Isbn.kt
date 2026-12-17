package tw.codedolphin.tls

/** 各館的 ISBN 欄位寫法不一：`9789861755267 (平裝) :`、`978-986-175-526-7`、一串多個用 `;` 隔開。統一成單一個 13 碼。 */
object Isbn {
    private val CANDIDATE = Regex("""(?<![\d-])(?:\d[- ]?){12}\d(?!\d)|(?<![\d-])(?:\d[- ]?){9}[\dXx](?!\d)""")

    /** 同 [normalize]，但找不到有效 ISBN 時回空字串（用在「這段文字裡有沒有 ISBN」的判斷，ISSN 等不算）。 */
    fun valid(raw: String): String = normalize(raw).takeIf { it.length == 13 && it.all { c -> c.isDigit() } } ?: ""

    /** 文字裡所有通過檢查碼的 ISBN，10 碼一律換成 13 碼，去掉重複（同一本的 10 碼和 13 碼只算一個），照出現順序。 */
    fun all(raw: String): List<String> {
        val out = LinkedHashSet<String>()
        for (m in CANDIDATE.findAll(raw)) toValid13(m.value)?.let { out += it }
        if (out.isEmpty()) valid(raw).takeIf { it.isNotEmpty() }?.let { out += it } // 首尾相連的寫法
        return out.toList()
    }

    private fun toValid13(candidate: String): String? {
        val d = candidate.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()
        return when (d.length) {
            13 -> d.takeIf { d.all { c -> c.isDigit() } && check13(d) }
            10 -> to13(d)
            else -> null
        }
    }

    /** 取第一個通過檢查碼的 ISBN（10 碼轉 13 碼）。一個都找不到就原樣回傳，不丟掉來源給的字。 */
    fun normalize(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        for (m in CANDIDATE.findAll(s)) toValid13(m.value)?.let { return it }
        // 嘉義市把多個 ISBN 首尾相連、沒有分隔（97862677578576267757854978…）：從 978／979 開頭找第一個過檢查碼的 13 碼
        val digits = s.filter { it.isDigit() }
        for (i in 0..(digits.length - 13)) {
            if (!digits.startsWith("978", i) && !digits.startsWith("979", i)) continue
            val c = digits.substring(i, i + 13)
            if (check13(c)) return c
        }
        return s
    }

    private fun check13(d: String): Boolean =
        (d.dropLast(1).mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum() + (d.last() - '0')) % 10 == 0

    private fun to13(d10: String): String? {
        val body = d10.take(9)
        if (!body.all { it.isDigit() }) return null
        val sum10 = body.mapIndexed { i, c -> (c - '0') * (10 - i) }.sum() + if (d10[9] == 'X') 10 else (d10[9] - '0').takeIf { it in 0..9 } ?: return null
        if (sum10 % 11 != 0) return null
        val core = "978$body"
        val c = (10 - core.mapIndexed { i, ch -> (ch - '0') * if (i % 2 == 0) 1 else 3 }.sum() % 10) % 10
        return core + c
    }
}
