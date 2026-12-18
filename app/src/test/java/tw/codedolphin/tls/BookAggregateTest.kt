package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookAggregateTest {
    private fun lib(id: String) = Libraries.ALL.first { it.id == id }
    private fun rec(title: String, isbn: String, e: Boolean = false, avail: Int? = 1) =
        Record(title = title, isbn = isbn, detailUrl = "u", isEResource = e, listCounts = ListCounts(total = 3, available = avail))
    private fun res(id: String, vararg r: Record) = LibraryResult(lib(id), records = r.toList())

    private val a = "9789861755267"; private val b = "9789861757278"; private val c = "9789861757254"
    private val d = "9786263901766"; private val f = "9786263051829"

    private fun multi(title: String, vararg isbns: String, e: Boolean = false) =
        Record(title = title, isbn = isbns.first(), isbns = isbns.toList(), detailUrl = "u", isEResource = e, listCounts = ListCounts(total = 1, available = 1))

    @Test
    fun anyListedIsbnLinksRecordsButBigSetsDoNot() {
        // 一館的紀錄同時列兩個 ISBN（兩個版本），另一館只有其中一個：同一本
        val g = BookAggregate.group(listOf(res("tpml", multi("甲", a, b)), res("typl", multi("甲", b)), res("ntl", multi("甲", a))))
        assertEquals(1, g.books.size)
        assertEquals(3, g.books.single().holders.size)
        // 電子書紀錄列了紙本和電子 ISBN：只和同為電子的連，不連到紙本
        val e = BookAggregate.group(listOf(res("tpml", multi("乙", c, a, e = true)), res("typl", multi("乙", c, e = true)), res("ntl", multi("乙", a))))
        assertEquals(listOf(2, 1), e.books.sortedByDescending { it.holders.size }.map { it.holders.size })
        // 套書（列了 3 個以上 ISBN，有的館只寫「哈利波特」就把多集塞進一筆）：不連任何一本，也不放進任何一集的書卡，留在該館原本的卡片
        val set = BookAggregate.group(listOf(res("tpml", multi("套書", a, b, c, d)), res("typl", multi("第二冊", b)), res("ntl", multi("第一冊", a))))
        assertEquals(2, set.books.size)
        assertEquals(listOf(listOf("typl"), listOf("ntl")), set.books.map { bk -> bk.holders.map { it.library.id } })
        assertEquals(listOf("套書"), set.rest.single { it.library.id == "tpml" }.records.map { it.title })
    }

    @Test
    fun secondIsbnLinksOnlyWhenMainTitleIsTheSame() {
        // 「哈利波特」那筆列了第 1、2 集兩個 ISBN：第二個 ISBN 對上另一筆時，書名不同就不能連（不然兩集變成一本）
        val vol1 = a; val vol2 = b
        val g = BookAggregate.group(listOf(
            res("tpml", multi("哈利波特 : 神秘的魔法石", vol1), multi("哈利波特 : 消失的密室", vol2)),
            res("typl", multi("哈利波特", vol1, vol2))
        ))
        assertEquals(2, g.books.size)
        assertEquals(listOf(2, 1), g.books.map { it.holders.size })   // 「哈利波特」那筆只算進第 1 集（主要 ISBN）
        // 書名一樣（只差標點、英文並列書名）才連：平裝和精裝、紙本和電子
        val same = BookAggregate.group(listOf(
            res("tpml", multi("原子習慣 : 細微改變 = Atomic habits", a, b)),
            res("typl", multi("原子習慣：細微改變", b))
        ))
        assertEquals(1, same.books.size)
    }

    @Test
    fun twoIsbnRecordWithDifferentVolumeLabelsIsASet() {
        // 清華那筆「噩盡島」同時列第 1、2 冊的 ISBN：別的館把這兩個 ISBN 標成第1冊、第2冊，所以是套書，不能把兩冊連成一本
        val g = BookAggregate.group(listOf(
            res("tpml", multi("噩盡島 第1冊", a), multi("噩盡島 第2冊", b)),
            res("typl", multi("噩盡島 第2冊", b)),
            res("ntl", multi("噩盡島", a, b))
        ))
        assertEquals(2, g.books.size)
        assertEquals(listOf(1, 2), g.books.map { it.holders.size }.sorted())
        assertEquals(listOf("ntl"), g.rest.map { it.library.id })
    }

    private fun ebook(title: String, vararg isbns: String) =
        EbookItem("台灣雲端書庫", title, url = "e-$title", availability = "計次借閱", available = true, isbns = isbns.toList())

    @Test
    fun ebookItemsJoinTheSingleMatchingElectronicBook() {
        val g = BookAggregate.group(listOf(
            res("tpml", multi("原子習慣", a, e = true), multi("怡慧老師的原子習慣實踐之旅", b, e = true), multi("儀式效應", d, e = true)),
            // 平台卡片：a 對上一本電子書；沒有 ISBN 的、對不上任何電子書的留在平台卡片；同時對上 b 和 d（兩本）的不掛
            LibraryResult(lib("ncl"), ebooks = listOf(ebook("甲", a), ebook("乙"), ebook("丙", c), ebook("丁", b, d)))
        ))
        val withEbook = g.books.single { it.ebooks.isNotEmpty() }
        assertEquals(a, withEbook.isbn)
        assertEquals(listOf("甲"), withEbook.ebooks.map { it.title })
        assertEquals(listOf("乙", "丙", "丁"), g.rest.single { it.library.id == "ncl" }.ebooks.map { it.title })
        // 平台卡片的項目全掛走了、沒有其他內容：卡片不留空殼
        val all = BookAggregate.group(listOf(res("tpml", multi("原子習慣", a, e = true)), LibraryResult(lib("ncl"), ebooks = listOf(ebook("甲", a)))))
        assertEquals(emptyList<String>(), all.rest.map { it.library.id })
        // 只有紙本書卡：電子書項目不掛到紙本上
        val paperOnly = BookAggregate.group(listOf(res("tpml", multi("原子習慣", a)), LibraryResult(lib("ncl"), ebooks = listOf(ebook("甲", a)))))
        assertEquals(listOf("ncl"), paperOnly.rest.map { it.library.id })
    }

    @Test
    fun mediaRecordsNeverMergeEvenWithTheSameIsbn() {
        val dvd = a
        val g = BookAggregate.group(listOf(
            res("tpml", multi("哈利波特", dvd).copy(isMedia = true)),
            res("typl", multi("哈利波特", dvd).copy(isMedia = true), multi("哈利波特", dvd))
        ))
        // 書只有一本（桃園那筆圖書），兩筆影音各留在原本的館卡片
        assertEquals(1, g.books.size)
        assertEquals(1, g.books.single().holders.size)
        assertEquals(listOf("tpml", "typl"), g.rest.map { it.library.id })
        assertEquals(true, g.rest.all { r -> r.records.all { it.isMedia } })
    }

    @Test
    fun titleIsWhatMostLibrariesUse() {
        // 排最前面的館用了少數人的寫法（冊次、尾巴的 " /"）：書卡標題取多數館的寫法
        val g = BookAggregate.group(listOf(
            res("ncl", multi("哈利波特. 1. 神秘的魔法石 /", a)),
            res("tpml", multi("哈利波特 : 神秘的魔法石", a)),
            res("typl", multi("哈利波特 : 神秘的魔法石", a))
        ))
        assertEquals("哈利波特 : 神秘的魔法石", g.books.single().title)
        // 標點、全半形不同算同一種；一樣多取先出現的
        val h = BookAggregate.group(listOf(res("tpml", multi("甲：乙", a)), res("typl", multi("甲 : 乙", a)), res("ntl", multi("丙", a))))
        assertEquals("甲：乙", h.books.single().title)
    }

    @Test
    fun groupsByIsbnAndKind() {
        val atomic = "9789861755267"
        val g = BookAggregate.group(
            listOf(
                res("tpml", rec("原子習慣", atomic), rec("原子習慣", atomic, e = true), rec("致富原子習慣", "")),
                res("typl", rec("原子習慣", atomic, avail = 0)),
                res("ntl", rec("原子習慣", "")),            // 沒有 ISBN：留原樣
                LibraryResult(lib("ncl"), error = "逾時")   // 失敗的館：留原樣
            )
        )
        // 紙本一本（兩館）、電子一本（一館）
        assertEquals(2, g.books.size)
        val paper = g.books.first { !it.electronic }
        assertEquals(listOf("tpml", "typl"), paper.holders.map { it.library.id })   // 可借的館排前面
        assertEquals(1, paper.availableLibraries)
        assertTrue(g.books.first { it.electronic }.holders.size == 1)
        // rest：臺北留下沒 ISBN 的那筆，桃園全併入書裡所以不留空卡，臺灣圖書館（無 ISBN）和失敗的館照舊
        assertEquals(listOf("tpml", "ntl", "ncl"), g.rest.map { it.library.id })
        assertEquals(listOf("致富原子習慣"), g.rest.first().records.map { it.title })
    }
}
