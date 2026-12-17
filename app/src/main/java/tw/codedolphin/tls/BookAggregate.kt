package tw.codedolphin.tls

/** 同一本書在某一館的紀錄。 */
data class BookHolder(val library: Library, val record: Record, val rankInLibrary: Int)

/**
 * 以書為主的一筆：ISBN-13 相同、同為紙本（或同為電子）的各館紀錄合併。
 * 電子版和紙本版分開成兩筆，不管 ISBN 是否相同。
 * 一筆紀錄列了好幾個 ISBN（平裝和精裝、紙本和電子）時，任何一個對得上就算同一本。
 */
data class Book(
    val isbn: String,
    val electronic: Boolean,
    val title: String,
    val author: String,
    val year: String,
    val holders: List<BookHolder>
) {
    val key get() = "$isbn|${if (electronic) "e" else "p"}"

    /** 現在有書可借的館數（在架可借，或搜尋列顯示可借）。 */
    val availableLibraries get() = holders.count { it.record.isAvailable() }
}

fun Record.isAvailable(): Boolean = summary.onShelf > 0 || (copies.isEmpty() && (listCounts?.available ?: 0) > 0)

object BookAggregate {
    private val ISBN13 = Regex("""\d{13}""")

    /** 列出超過這個數量 ISBN 的紀錄是套書或合集，只用第一個，免得把一整套的各冊都連成同一本。 */
    private const val MAX_LINKING_ISBNS = 3

    data class Grouped(val books: List<Book>, val rest: List<LibraryResult>)

    private class UnionFind {
        private val parent = HashMap<String, String>()
        fun find(x: String): String {
            var r = parent.getOrPut(x) { x }
            while (r != parent.getValue(r)) r = parent.getValue(r)
            var c = x
            while (c != r) { val n = parent.getValue(c); parent[c] = r; c = n }
            return r
        }
        fun union(a: String, b: String) { val ra = find(a); val rb = find(b); if (ra != rb) parent[rb] = ra }
    }

    /** 這筆紀錄用來連結的書鍵（ISBN|p 或 ISBN|e）；沒有可用 ISBN 回空。第一個是主要 ISBN。 */
    private fun keysOf(rec: Record): List<String> {
        val kind = if (rec.isEResource) "e" else "p"
        val ids = rec.isbns.filter { ISBN13.matches(it) }.ifEmpty { listOfNotNull(rec.isbn.takeIf { ISBN13.matches(it) }) }
        val primary = rec.isbn.takeIf { ISBN13.matches(it) } ?: ids.firstOrNull() ?: return emptyList()
        val linking = if (ids.size <= MAX_LINKING_ISBNS) ids else listOf(primary)
        return (listOf(primary) + linking).distinct().map { "$it|$kind" }
    }

    /** 各館對同一本書的寫法不同：取最多館用的那種（比對用的寫法相同算同一種），一樣多就取先出現的。 */
    private fun pickTitle(holders: List<BookHolder>): String {
        val byKey = LinkedHashMap<String, MutableList<String>>()
        for (h in holders) byKey.getOrPut(Titles.key(h.record.title)) { mutableListOf() } += h.record.title
        val best = byKey.values.maxByOrNull { it.size } ?: return ""
        return Titles.display(best.first()).ifBlank { best.first() }
    }

    /**
     * 有 ISBN 的紀錄併成書；沒有 ISBN 的紀錄維持原本「一館一張卡」的樣子留在 rest。
     * 電子書平台卡片、查詢失敗、查不到、只有連結的館也留在 rest。
     */
    fun group(results: List<LibraryResult>): Grouped {
        data class Acc(var first: Record, val holders: MutableList<BookHolder> = mutableListOf())
        val uf = UnionFind()
        for (r in results) for (rec in r.records) {
            val keys = keysOf(rec)
            keys.forEach { uf.find(it) }
            for (k in keys.drop(1)) uf.union(keys[0], k)
        }
        val groups = LinkedHashMap<String, Acc>()
        val rest = mutableListOf<LibraryResult>()
        for (r in results) {
            val keep = mutableListOf<Record>()
            for ((i, rec) in r.records.withIndex()) {
                val keys = keysOf(rec)
                if (keys.isEmpty()) { keep += rec; continue }
                val g = groups.getOrPut(uf.find(keys[0])) { Acc(rec) }
                if (g.first.author.isBlank() && rec.author.isNotBlank()) g.first = rec
                if (g.holders.none { it.library.id == r.library.id }) g.holders += BookHolder(r.library, rec, i)
            }
            val grouped = r.records.size - keep.size
            // 這館的紀錄全部併進書裡，而且沒有電子書、錯誤要顯示：不再留一張空卡
            if (grouped > 0 && keep.isEmpty() && r.ebooks.isEmpty() && r.ebookErrors.isEmpty() && r.error == null) continue
            rest += if (grouped > 0) r.copy(records = keep) else r
        }
        val books = groups.values.map { g ->
            val holders = g.holders.sortedWith(
                compareByDescending<BookHolder> { it.record.isAvailable() }
                    .thenBy { h -> Libraries.ALL.indexOfFirst { it.id == h.library.id } }
            )
            Book(
                isbn = keysOf(g.first).first().substringBefore("|"), electronic = g.first.isEResource,
                title = pickTitle(g.holders), author = g.first.author, year = g.first.year,
                holders = holders
            )
        }.sortedWith(
            // 相關度（各館自己的排序裡最前面的名次）優先，再看幾館可借、幾館有
            compareBy<Book> { b -> b.holders.minOf { it.rankInLibrary } }
                .thenByDescending { it.availableLibraries }
                .thenByDescending { it.holders.size }
        )
        return Grouped(books, rest)
    }
}
