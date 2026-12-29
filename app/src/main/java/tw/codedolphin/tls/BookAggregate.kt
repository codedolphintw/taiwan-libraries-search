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
    val holders: List<BookHolder>,
    /** 這本書各館紀錄列出的所有 ISBN-13；電子書平台的項目靠它對上來。 */
    val isbns: Set<String> = emptySet(),
    /** 電子書平台（雲端書庫、udn、iRead、Pubu、國資圖）上 ISBN 對得上的同一本電子書。只會掛在電子版書卡上。 */
    val ebooks: List<EbookItem> = emptyList(),
    /** 封面網址候選，固定順序，載入失敗換下一個；沒有就空（不顯示圖）。見 [Covers.candidates]。 */
    val covers: List<String> = emptyList(),
    /** 資料上就沒有圖的原因（[Covers.notes]）；畫面在 [NO IMAGE] 下面顯示，再加上載入失敗的原因。 */
    val coverNotes: List<String> = emptyList()
) {
    val key get() = "$isbn|${if (electronic) "e" else "p"}"

    /** 現在有書可借的館數（在架可借，或搜尋列顯示可借）。 */
    val availableLibraries get() = holders.count { it.record.isAvailable() }
}

fun Record.isAvailable(): Boolean = summary.onShelf > 0 || (copies.isEmpty() && (listCounts?.available ?: 0) > 0)

object BookAggregate {
    private val ISBN13 = Regex("""\d{13}""")

    data class Grouped(val books: List<Book>, val rest: List<LibraryResult>)

    /** 這筆紀錄的 ISBN-13：主要的（[Record.isbn]）排第一，其他照原順序。 */
    private fun orderedIsbns(rec: Record): List<String> {
        if (rec.isMedia) return emptyList() // 影音資料不併，留在各館卡片
        val primary = rec.isbn.takeIf { ISBN13.matches(it) }
        return (listOfNotNull(primary) + rec.isbns.filter { ISBN13.matches(it) }).distinct()
    }

    /**
     * 有 ISBN 的紀錄併成書；沒有 ISBN、或列了三個以上 ISBN 的套書紀錄，維持原本「一館一張卡」的樣子留在 rest。
     * 電子書平台卡片、查詢失敗、查不到、只有連結的館也留在 rest。
     */
    fun group(results: List<LibraryResult>): Grouped {
        data class Acc(var first: Record, val holders: MutableList<BookHolder> = mutableListOf(), val isbns: MutableSet<String> = linkedSetOf())
        val flat = results.flatMap { it.records }
        val links = IsbnLinks(flat, ::orderedIsbns, { if (it.isEResource) "e" else "p" }, { it.title })
        var n = 0
        val groups = LinkedHashMap<String, Acc>()
        val rest = mutableListOf<LibraryResult>()
        for (r in results) {
            val keep = mutableListOf<Record>()
            for ((i, rec) in r.records.withIndex()) {
                val idx = n++
                val root = links.root(idx)
                if (root == null) { keep += rec; continue }
                val g = groups.getOrPut(root) { Acc(rec) }
                g.isbns += links.isbns(idx)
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
            val isbn = orderedIsbns(g.first).first()
            Book(
                isbn = isbn, electronic = g.first.isEResource,
                title = Titles.withVolume(Titles.pickMajority(g.holders.map { it.record.title }), g.holders.map { it.record.title }), author = Credits.author(g.holders.map { it.record.author }), year = Credits.year(g.holders.map { it.record.year }),
                holders = holders, isbns = g.isbns,
                // 只用「只列這一個 ISBN」的紀錄的圖：列了好幾個 ISBN 的紀錄只有一張圖，不知道是哪一本
                covers = Covers.candidates(isbn, g.holders) { orderedIsbns(it) == listOf(isbn) },
                coverNotes = Covers.notes(isbn, g.holders) { orderedIsbns(it) == listOf(isbn) }
            )
        }.sortedWith(
            // 相關度（各館自己的排序裡最前面的名次）優先，再看幾館可借、幾館有
            compareBy<Book> { b -> b.holders.minOf { it.rankInLibrary } }
                .thenByDescending { it.availableLibraries }
                .thenByDescending { it.holders.size }
        )
        return attachEbooks(books, rest)
    }

    /**
     * 電子書平台卡片裡 ISBN 對得上「一本」電子版書卡的項目，改掛到那張書卡底下，平台卡片不再重複列。
     * 對上兩本以上（分不出是哪一版）、或沒有電子版書卡可掛的，維持留在平台卡片。
     */
    private fun attachEbooks(books: List<Book>, rest: List<LibraryResult>): Grouped {
        val electronic = books.withIndex().filter { it.value.electronic }
        if (electronic.isEmpty()) return Grouped(books, rest)
        val attached = HashMap<Int, MutableList<EbookItem>>()
        val newRest = rest.mapNotNull { r ->
            if (r.ebooks.isEmpty()) return@mapNotNull r
            val remain = r.ebooks.filter { e ->
                val hits = if (e.isbns.isEmpty()) emptyList() else electronic.filter { (_, b) -> b.isbns.any { it in e.isbns } }
                if (hits.size == 1) { attached.getOrPut(hits[0].index) { mutableListOf() } += e; false } else true
            }
            when {
                remain.size == r.ebooks.size -> r
                remain.isEmpty() && r.records.isEmpty() && r.error == null && r.ebookErrors.isEmpty() -> null
                else -> r.copy(ebooks = remain)
            }
        }
        return Grouped(books.mapIndexed { i, b -> attached[i]?.let { b.copy(ebooks = it) } ?: b }, newRest)
    }
}
