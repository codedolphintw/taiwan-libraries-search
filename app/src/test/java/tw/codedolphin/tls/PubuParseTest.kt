package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 用手寫的最小片段測 Pubu 搜尋頁解析（結構對照 2026-12-15 的實際頁面）。 */
class PubuParseTest {
    private fun page(marker: String, body: String) = """
        <div id="logoutRedirectUrl" style="display:none">$marker</div>
        $body
        <ul class="menu"><li>footer</li></ul>
    """.trimIndent()

    private fun book(id: String, title: String, count: String) = """
        <li>
          <p class="tip_title"><a alt="/library/TYRL/ebook/$id" class="js-moreInfo">$title</a></p>
          <p class="tip_list js-limit" alt='$id,-1,0'>可閱讀數:<span class="js-freeCountNum">
              $count</span></p>
          <div class="searchResultContent">
            <a alt="/library/TYRL/ebook/$id" class="js-moreInfo" href="#">$title</a><br>
            <div class="info">作者：<font color="#F57E1F">田勝典</font>&nbsp;出版：<font color="#F57E1F">甲出版</font></div>
          </div>
        </li>
    """.trimIndent()

    @Test fun parsesBooksAndAvailability() {
        val html = page("/library/TYRL/login", """<ul id="search-list-content">${book("1", "原子工作術&#xff1a;微小習慣", "無限")}${book("2", "別本", "0")}${book("3", "第三本", "5")}</ul>""")
        val r = PubuSource.parse(html, "TYRL", "桃園市立圖書館", "abc123", 5)
        assertEquals(3, r.size)
        assertEquals("原子工作術：微小習慣", r[0].title)
        assertEquals("田勝典", r[0].author)
        assertEquals("https://www.pubu.com.tw/library/bookInfo/abc123/1", r[0].url)
        assertEquals(listOf<Boolean?>(true, false, true), r.map { it.available })
        assertEquals(1, PubuSource.parse(html, "tyrl", "桃園市立圖書館", "abc123", 1).size) // 代碼大小寫不分、max 生效
    }

    @Test fun emptyResultVersusNotBound() {
        assertTrue(PubuSource.parse(page("/library/TYRL/login", "找不到相關項目"), "TYRL", "x", "i", 3).isEmpty())
        try {
            // 沒綁到該館：頁面看起來也是「找不到」，但 marker 是空的，不能當成查無
            PubuSource.parse(page("", "找不到相關項目"), "TYRL", "x", "i", 3)
            fail("應該丟 NotBound")
        } catch (e: PubuSource.NotBound) {
        }
        try {
            PubuSource.parse(page("/library/TYRL/login", "<p>結構變了</p>"), "TYRL", "x", "i", 3)
            fail("結構不符應該丟例外，不能回空")
        } catch (e: IllegalStateException) {
        }
    }

    @Test fun libIdFromLoginPage() {
        assertEquals("8a80a85b8c80", PubuSource.parseLibId("""<form action="https://www.pubu.com.tw/app/8a80a85b8c80/login" method="post">"""))
    }
}
