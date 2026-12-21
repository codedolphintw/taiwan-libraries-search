package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class PrimoQueryTest {
    @Test
    fun everyWordIsQuotedSoItsCharactersStayAdjacent() {
        val t = SearchMode.TITLE
        val cases = listOf(
            "特殊傳說" to "\"特殊傳說\"",
            "  哈利波特   魔法石 " to "\"哈利波特\" \"魔法石\"",   // 整串加引號會變 0 筆；逐詞加，詞之間仍是「且」
            "他說\"你好\"" to "\"他說你好\"",                        // 使用者打的引號拿掉，不然引號會配錯
            "   " to "   ",                                          // 空白：原樣送出，由伺服器處理
        )
        for ((raw, want) in cases) assertEquals(raw, want, PrimoSource.queryText(raw, t))
        assertEquals("\"人類簡史\"", PrimoSource.queryText("人類簡史", SearchMode.KEYWORD))
        assertEquals("9789861755267", PrimoSource.queryText("9789861755267", SearchMode.ISBN)) // ISBN 不加引號
    }
}
