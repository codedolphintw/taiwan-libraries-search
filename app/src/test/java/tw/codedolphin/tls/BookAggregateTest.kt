package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookAggregateTest {
    private fun lib(id: String) = Libraries.ALL.first { it.id == id }
    private fun rec(title: String, isbn: String, e: Boolean = false, avail: Int? = 1) =
        Record(title = title, isbn = isbn, detailUrl = "u", isEResource = e, listCounts = ListCounts(total = 3, available = avail))
    private fun res(id: String, vararg r: Record) = LibraryResult(lib(id), records = r.toList())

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
