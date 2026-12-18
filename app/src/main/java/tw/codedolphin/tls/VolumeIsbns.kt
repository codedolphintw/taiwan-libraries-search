package tw.codedolphin.tls

/**
 * 一筆書目收了整套多集、每集各有 ISBN 的情形（北市圖、嘉義市、屏東、花蓮…的 HyLib 都有）：
 * MARC 的 020 欄每個 ISBN 後面標了冊次，寫法每館不同——「(第2冊 : 平裝)」「(v.2;平裝)」「a9789…v.2」。
 * 讀得出每一集的冊次，就能把這一筆拆成一集一筆，各自併進別館同一集的卡片。
 */
object VolumeIsbns {
    // 冊次的寫法：第2冊／第2册（異體字）／第2集／卷2／v.2／v,2（逗號是打錯，屏東實測）／vol.2／番外（外傳，沒有數字）
    private val VOL = Regex("""第\s*(\d+)\s*[冊册集卷部]|卷\s*(\d+)|(?<![A-Za-z])[vV](?:ol)?[.,，]?\s*(\d+)|(番外)""", RegexOption.IGNORE_CASE)
    private val ISBN = Regex("""97[89]\d{10}|\d{9}[\dXx]""")

    /** 文字（020 欄後半或館藏索書號）裡最後出現的冊次（數字，或「番外」），沒有就 null。 */
    fun volumeOf(text: String): String? = VOL.findAll(text).lastOrNull()?.let { m ->
        m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.let { it.toIntOrNull()?.toString() ?: it }
    }

    /**
     * MARC 的 ISBN 欄 → (ISBN-13, 冊次)，依欄位順序。MARC21 是 020（`|a` 子欄），UNIMARC（舊版 CFM）是 010（`$a` 子欄）。
     * 只要有一欄讀不出 ISBN 或冊次、或冊次／ISBN 重複，或不到兩欄就回 null（寧可不拆，也不要把冊次猜錯）。
     */
    fun fromMarc(marc: String): List<Pair<String, String>>? {
        val lines = marc.lines().filter { (it.startsWith("020") && it.contains("|a")) || (it.startsWith("010") && it.contains("\$a")) }
        val out = lines.map { line ->
            val body = line.drop(3)
            val a = if (body.contains("|a")) body.substringAfter("|a") else body.substringAfter("\$a")
            val lead = a.takeWhile { it.isDigit() || it == '-' || it == 'X' || it == 'x' }
            val isbn = ISBN.find(lead.replace("-", ""))?.value?.let { Isbn.all(it).firstOrNull() } ?: return null
            val vol = volumeOf(a.substring(lead.length)) ?: return null
            isbn to vol
        }.distinct() // 舊版 CFM 的書目頁把 MARC 印了兩次
        if (out.size < 2 || out.map { it.first }.toSet().size != out.size || out.map { it.second }.toSet().size != out.size) return null
        return out
    }

    /**
     * 一筆整套的紀錄拆成一集一筆：用館藏索書號上的冊次把實體冊分到各集。
     * 任何一冊讀不出冊次、或對不到 MARC 列的集數，就回 null，維持整套一筆。
     */
    fun split(base: Record, vols: List<Pair<String, String>>, copies: List<Copy>): List<Record>? {
        if (copies.isEmpty()) return null
        val byVol = copies.groupBy { volumeOf(it.callNo) }
        if (byVol.keys.any { n -> n == null || vols.none { it.second == n } }) return null
        return vols.filter { byVol[it.second] != null }.map { (isbn, n) ->
            base.copy(title = if (n.all { it.isDigit() }) "${base.title} 第${n}冊" else "${base.title} $n", isbn = isbn, isbns = listOf(isbn), copies = byVol.getValue(n), listCounts = null, note = "")
        }
    }
}
