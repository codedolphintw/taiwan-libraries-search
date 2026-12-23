package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class SanminTitlesTest {
    private fun page(vararg titles: String) = """<input id="PageUrl" value="/search?isbn=x" /><div class="row searchLayout">""" +
        titles.mapIndexed { i, t ->
            """<div id="Prod00$i" class="sProduct"><a href="/product/index/00$i"><img alt="x"></a>
               <a href="/product/index/00$i" target="_parent">${i + 1}.<h3>$t</h3></a></div>"""
        }.joinToString("") + "</div>"

    @Test
    fun parse() {
        val cases = listOf(
            page("噩盡島II 01") to "噩盡島II 01",
            page("甲(電子書)", "甲【新版】") to "甲【新版】", // 電子書排前面，仍取紙本
            page("乙(電子書)") to "乙",
            page("A &amp; B&#65306;C") to "A & B：C",
            """<div class="searchLayout">建議您 檢查是否有錯別字</div>""" to "", // 三民沒有
            """<div class="searchLayout">改版後的頁面</div>""" to null,
            "<html>驗證頁</html>" to null,
            page("一", "二", "三", "四") to null // 沒照 ISBN 篩
        )
        for ((html, expected) in cases) assertEquals(html, expected, SanminTitles.parse(html))
    }
}
