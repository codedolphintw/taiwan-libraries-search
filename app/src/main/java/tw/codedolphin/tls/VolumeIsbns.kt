package tw.codedolphin.tls

/**
 * 一筆書目收了整套多集、每集各有 ISBN 的情形（北市圖、嘉義市、屏東、花蓮…的 HyLib 都有）：
 * MARC 的 020 欄每個 ISBN 後面標了冊次，寫法每館不同——「(第2冊 : 平裝)」「(v.2;平裝)」「a9789…v.2」。
 * 讀得出每一集的冊次，就能把這一筆拆成一集一筆，各自併進別館同一集的卡片。
 */
object VolumeIsbns {
    // 冊次的寫法：第2冊／第2册（異體字）／第2集／卷2／v.2／v,2（逗號是打錯，屏東實測）／vol.2／番外（外傳，沒有數字）
    // 「v.2:5」是第 2 部的第 5 冊（新北實測），冊次取冒號後面的數字；「v:3:2」是把點打成冒號（新北實測），同樣認
    private val VOL = Regex("""第\s*(\d+)\s*[冊册集卷部]|卷\s*(\d+)|(?<![A-Za-z])[vV](?:ol)?[.,，\:：]?\s*\d+\s*[\:：]\s*(\d+)|(?<![A-Za-z])[vV](?:ol)?[.,，]?\s*(\d+)|(番外)|第\s*([一二三四五六七八九十]+)\s*[冊册集卷部]""", RegexOption.IGNORE_CASE)
    /** 一冊合訂多集：「v.2-8」。 */
    private val RANGE = Regex("""(?<![A-Za-z])[vV](?:ol)?[.,，]?\s*(\d+)\s*[-~－–]\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val CHINESE = Regex("([一二三四五六七八九]?)(十?)([一二三四五六七八九]?)")
    private val ISBN = Regex("""97[89]\d{10}|\d{9}[\dXx]""")

    /** 文字（020 欄後半或館藏索書號）裡最後出現的冊次（數字，或「番外」），沒有就 null。 */
    fun volumeOf(text: String): String? = VOL.findAll(text).lastOrNull()?.let { m ->
        m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.let { it.toIntOrNull()?.toString() ?: chinese(it)?.toString() ?: it }
    }

    /** 中文數字冊次（北市圖實測「第一冊」…「第二十冊」），一到九十九；不是這個範圍的寫法回 null。 */
    private fun chinese(s: String): Int? {
        val m = CHINESE.matchEntire(s) ?: return null
        val (tens, ten, ones) = m.destructured
        fun d(c: String) = if (c.isEmpty()) 0 else "一二三四五六七八九".indexOf(c) + 1
        return if (ten.isEmpty()) d(tens).takeIf { ones.isEmpty() && it > 0 } else maxOf(d(tens), 1) * 10 + d(ones)
    }

    /** 一冊館藏涵蓋的所有冊次：合訂本「v.2-8」是 2 到 8，其餘就是 [volumeOf] 那一個。 */
    fun volumesOf(text: String): Set<String> {
        RANGE.findAll(text).lastOrNull()?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            if (b in a + 1..a + 60) return (a..b).map { it.toString() }.toSet()
        }
        return setOfNotNull(volumeOf(text))
    }

    /**
     * 書目上一行一個 ISBN 的寫法（新北：「9789866157042 (第1冊 : 平裝) : NT$220」）→ (ISBN-13, 冊次)。規則同 [fromMarc]。
     */
    fun fromIsbnLines(lines: List<String>): List<Pair<String, String>>? {
        val out = lines.map { line ->
            val t = line.trim()
            val lead = t.takeWhile { it.isDigit() || it == '-' || it == 'X' || it == 'x' }
            val isbn = ISBN.find(lead.replace("-", ""))?.value?.let { Isbn.all(it).firstOrNull() } ?: return null
            val vol = volumeOf(t.substring(lead.length)) ?: return null
            isbn to vol
        }.distinct()
        return out.takeIf { unique(it) }
    }

    /**
     * 一段文字裡「ISBN (冊次 ; 裝訂) : 價格」連著寫的樣子（師大書目頁：「9789573335566 (v.1 ; 平裝) : NT$420 9789573335900 (v.2 ; …」）。
     * 每個 ISBN 後面到下一個 ISBN 之前（最多 40 字）是它的冊次。規則同 [fromMarc]。
     */
    fun fromIsbnText(text: String): List<Pair<String, String>>? {
        val t = text.replace("&#59;", ";")
        val hits = Regex("""97[89]\d{10}""").findAll(t).toList()
        val out = hits.mapIndexed { i, m ->
            val isbn = Isbn.all(m.value).firstOrNull() ?: return null
            val seg = t.substring(m.range.last + 1, minOf(hits.getOrNull(i + 1)?.range?.first ?: t.length, m.range.last + 41))
            isbn to (volumeOf(seg) ?: return null)
        }.distinct()
        return out.takeIf { unique(it) }
    }

    private fun unique(out: List<Pair<String, String>>) =
        out.size >= 2 && out.map { it.first }.toSet().size == out.size && out.map { it.second }.toSet().size == out.size

    /**
     * MARC 的 ISBN 欄 → (ISBN-13, 冊次)，依欄位順序。MARC21 是 020（`|a` 子欄），UNIMARC（舊版 CFM）是 010（`$a` 子欄）。
     * 只要有一欄讀不出 ISBN 或冊次、或冊次／ISBN 重複，或不到兩欄就回 null（寧可不拆，也不要把冊次猜錯）。
     */
    fun fromMarc(marc: String): List<Pair<String, String>>? {
        val out = marc.lines().mapNotNull { line ->
            val tag = line.take(3)
            if (tag != "020" && tag != "010") return@mapNotNull null
            val body = line.drop(3)
            val a = when {
                body.contains("|a") -> body.substringAfter("|a")
                body.contains("\$a") -> body.substringAfter("\$a")
                else -> return@mapNotNull null
            }
            val lead = a.takeWhile { it.isDigit() || it == '-' || it == 'X' || it == 'x' }
            val digits = lead.replace("-", "")
            // 010 在 MARC21 是 LCCN（不是 ISBN），在 UNIMARC（基隆、雲林）才是 ISBN：010 只收 978/979 開頭的 13 碼，其他跳過
            if (tag == "010" && !Regex("97[89]\\d{10}").matches(digits)) return@mapNotNull null
            val isbn = ISBN.find(digits)?.value?.let { Isbn.all(it).firstOrNull() } ?: return null
            val vol = volumeOf(a.substring(lead.length)) ?: return null
            isbn to vol
        }.distinct() // 舊版 CFM 的書目頁把 MARC 印了兩次
        return out.takeIf { unique(it) }
    }

    /**
     * 一筆整套的紀錄拆成一集一筆：用館藏索書號上的冊次把實體冊分到各集（合訂本分到它涵蓋的每一集）。
     * 只要有一冊對得到 ISBN 就拆（不看比例），一冊都對不到才回 null、維持整套一筆。
     * 書目 ISBN 欄沒列的冊（北市圖缺第 15 冊、新北 545136 缺六冊約三成館藏；或冊次打錯，例如十一集的套書出現 v.13；索書號讀不出冊次的併成「冊次不明」一筆）
     * 依冊次各成一筆、不帶 ISBN，留在該館自己的卡片上，館藏才不會消失。
     */
    fun split(base: Record, vols: List<Pair<String, String>>, copies: List<Copy>): List<Record>? {
        if (copies.isEmpty()) return null
        val known = vols.map { it.second }.toSet()
        val mapped = copies.map { c -> c to volumesOf(c.callNo) }
        fun part(isbn: String, n: String?, mine: List<Copy>) = base.copy(
            title = when {
                n == null -> "${base.title}（冊次不明）"
                n.all { it.isDigit() } -> "${base.title} 第${n}冊"
                else -> "${base.title} $n"
            },
            isbn = isbn, isbns = listOfNotNull(isbn.ifEmpty { null }), copies = mine, listCounts = null, note = "", cover = ""
        )
        val matched = vols.mapNotNull { (isbn, n) ->
            val mine = mapped.filter { n in it.second }.map { it.first }
            if (mine.isEmpty()) null else part(isbn, n, mine)
        }
        if (matched.isEmpty()) return null
        val leftover = mapped.flatMap { (c, ns) -> if (ns.isEmpty()) listOf(null to c) else (ns - known).map { it to c } }
            .groupBy({ it.first }, { it.second }).entries.sortedBy { it.key?.toIntOrNull() ?: Int.MAX_VALUE }
            .map { (n, mine) -> part("", n, mine) }
        return matched + leftover
    }
}
