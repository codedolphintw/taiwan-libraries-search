package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test
import tw.codedolphin.tls.BooksTitles.Outcome

class BooksTitlesTest {
    private fun items(vararg p: Pair<String, String>) =
        """{"state":"items","items":[${p.joinToString(",") { """{"id":"${it.first}","title":"${it.second}"}""" }}]}"""

    @Test
    fun parse() {
        val cases = listOf(
            items("0010540000" to "特殊傳說 新版 1") to Outcome.Found("特殊傳說 新版 1", "https://im1.book.com.tw/image/getImage?i=https://www.books.com.tw/img/001/054/00/0010540000.jpg&w=400"),
            items("E050000001" to "甲 (電子書)", "0010000001" to "甲") to Outcome.Found("甲", BooksTitles.cover("0010000001")),
            items("E050000001" to "乙 (電子書)") to Outcome.Found("乙", null),
            items("1" to "a", "2" to "b", "3" to "c", "4" to "d") to Outcome.Unknown, // 沒照 ISBN 篩
            items("1" to "") to Outcome.Unknown,
            // 單集的 ISBN 搜到套書排第一、該集電子版排第二（9789863190882 實例）：套書不用
            items("0010657262" to "特殊傳說II 亙古潛夜篇 (1-4)完", "E050032089" to "特殊傳說Ⅱ 亙古潛夜篇 01 (電子書)") to Outcome.Found("特殊傳說Ⅱ 亙古潛夜篇 01", null),
            items("0010000002" to "丙 新版(6-10)(完)", "0010000003" to "丙 06") to Outcome.Found("丙 06", BooksTitles.cover("0010000003")),
            items("0011044492" to "特殊傳說III【2026珍藏特裝組】") to Outcome.SetOnly,
            """{"state":"none"}""" to Outcome.NotFound,
            BooksTitles.onHttpError(403) to Outcome.Blocked,
            BooksTitles.onHttpError(500) to Outcome.Unknown,
            null to Outcome.Unknown
        )
        for ((raw, expected) in cases) assertEquals("$raw", expected, BooksTitles.parse(raw))
        val whys = listOf(
            BooksTitles.onHttpError(403) to "403",
            BooksTitles.onHttpError(500) to "500",
            BooksTitles.BLOCKED to "驗證",
            """{"state":"none"}""" to "無",
            null to "失敗"
        )
        for ((raw, expected) in whys) assertEquals("$raw", expected, BooksTitles.why(BooksTitles.parse(raw), raw))
    }
}
