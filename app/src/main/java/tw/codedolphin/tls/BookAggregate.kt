package tw.codedolphin.tls

/** 同一本書在某一館的紀錄。 */
data class BookHolder(val library: Library, val record: Record, val rankInLibrary: Int)

/**
 * 以書為主的一筆：同一個 ISBN-13、同為紙本（或同為電子）的各館紀錄合併。
 * 電子版和紙本版分開成兩筆，不管 ISBN 是否相同。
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

    data class Grouped(val books: List<Book>, val rest: List<LibraryResult>)

    /**
     * 有 ISBN 的紀錄併成書；沒有 ISBN 的紀錄維持原本「一館一張卡」的樣子留在 rest。
     * 電子書平台卡片、查詢失敗、查不到、只有連結的館也留在 rest。
     */
    fun group(results: List<LibraryResult>): Grouped {
        data class Acc(var first: Record, val holders: MutableList<BookHolder> = mutableListOf())
        val groups = LinkedHashMap<String, Acc>()
        val rest = mutableListOf<LibraryResult>()
        for (r in results) {
            val keep = mutableListOf<Record>()
            for ((i, rec) in r.records.withIndex()) {
                if (!ISBN13.matches(rec.isbn)) { keep += rec; continue }
                val k = "${rec.isbn}|${if (rec.isEResource) "e" else "p"}"
                val g = groups.getOrPut(k) { Acc(rec) }
                if (g.first.author.isBlank() && rec.author.isNotBlank()) g.first = rec
                if (g.holders.none { it.library.id == r.library.id }) g.holders += BookHolder(r.library, rec, i)
            }
            val grouped = r.records.size - keep.size
            // 這館的紀錄全部併進書裡，而且沒有電子書、錯誤要顯示：不再留一張空卡
            if (grouped > 0 && keep.isEmpty() && r.ebooks.isEmpty() && r.ebookErrors.isEmpty() && r.error == null) continue
            rest += if (grouped > 0) r.copy(records = keep) else r
        }
        val books = groups.map { (k, g) ->
            Book(
                isbn = k.substringBefore("|"), electronic = k.endsWith("|e"),
                title = g.first.title, author = g.first.author, year = g.first.year,
                holders = g.holders.sortedWith(
                    compareByDescending<BookHolder> { it.record.isAvailable() }
                        .thenBy { h -> Libraries.ALL.indexOfFirst { it.id == h.library.id } }
                )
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
