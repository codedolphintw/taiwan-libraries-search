package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class SanminTitlesTest {
    private val isbn = "9789573317241"
    private val redirect = "<script>location.href='/product/index/000445398';</script>"
    private fun product(title: String, code: String = isbn) =
        """<meta name="description" content="ISBN&#65306;$code"><h1 class="t">$title</h1>"""

    @Test
    fun lookup() {
        // 第一頁（字串＝內容、Int＝HTTP 錯誤碼）、商品頁、預期書名
        val cases = listOf<Triple<Any, String, String?>>(
            Triple(redirect, product("哈利波特（一）"), "哈利波特（一）"),
            Triple(redirect, product("乙(電子書)"), "乙"),
            Triple(redirect, product("A &amp; B&#65306;C"), "A & B：C"),
            Triple(404, "", ""), // 三民沒有
            Triple("<html>驗證頁</html>", "", null),
            Triple(redirect, "<h1>別的頁</h1>", null), // 頁面上沒有這個 ISBN
            Triple(redirect, product(""), null)
        )
        for ((first, page, expected) in cases) {
            val got = SanminTitles.lookup(isbn) { url ->
                when {
                    url != SanminTitles.productUrl(isbn) -> page
                    first is Int -> throw HttpException(first, "HTTP $first")
                    else -> first as String
                }
            }
            assertEquals("$first $page", expected, got)
        }
    }
}
