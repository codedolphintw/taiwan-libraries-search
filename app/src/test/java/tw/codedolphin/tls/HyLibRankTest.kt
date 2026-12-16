package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class HyLibRankTest {
    private fun row(title: String, type: String?, hold: Int = 0) =
        buildMap {
            put("title", title)
            put("holdNum", hold.toString())
            if (type != null) put("feaName", "dataType.$type")
        }

    @Test
    fun printBooksBeforeBrailleAndMediaAtSameMatchLevel() {
        val rows = listOf(
            row("哈利波特", "brj", 9),
            row("哈利波特", "media", 5),
            row("哈利波特", "eresource", 7),
            row("哈利波特", "book", 1),
            row("哈利波特", null, 1),
            row("哈利波特外傳", "book", 99), // 開頭相同，比完全相同的點字書還後面
        )
        val got = HyLibSource.rank(rows, Query("哈利波特", SearchMode.TITLE)).map { it["feaName"] to it["title"] }
        assertEquals(
            listOf(
                "dataType.book" to "哈利波特", null to "哈利波特", "dataType.eresource" to "哈利波特",
                "dataType.media" to "哈利波特", "dataType.brj" to "哈利波特", "dataType.book" to "哈利波特外傳",
            ).map { it.second to it.first },
            got.map { it.second to it.first },
        )
    }
}
