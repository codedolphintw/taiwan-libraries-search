package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

/** 輸入取自 2026-12-29 實查「特殊傳說」各館回傳的寫法。 */
class CreditsTest {
    @Test
    fun author() {
        val cases = listOf(
            listOf("護玄著", "護玄著", "護玄作 ; 紅麟繪", "護玄著;紅麟插畫", "") to "護玄 著・紅麟 繪", // 寫繪者的優先
            listOf("紅麟繪", "護玄") to "護玄", // 只寫繪者的不能把作者蓋掉
            listOf("紅麟漫畫 ; 護玄原著.腳本") to "護玄 原著・紅麟 漫畫",
            listOf("護玄, author", "護玄 著.", "成如涵.") to "護玄 著",
            listOf("Rowling, J.K.") to "Rowling, J.K.",
            listOf("", "") to ""
        )
        for ((raws, expected) in cases) {
            assertEquals("$raws", expected, Credits.author(raws))
            assertEquals("reversed $raws", expected, Credits.author(raws.reversed()))
        }
    }

    @Test
    fun year() {
        val cases = listOf(
            listOf("2007-2008[民96-97]", "2012[民101]", "") to "2012", // 單一年份勝過整套區間
            listOf("2009[民98] :", "2007", "2007", "2014.07-2014.08") to "2007",
            listOf("2021- [民110- ]") to "2021",
            listOf("民96", "") to "民96",
            listOf("") to ""
        )
        for ((raws, expected) in cases) {
            assertEquals("$raws", expected, Credits.year(raws))
            assertEquals("reversed $raws", expected, Credits.year(raws.reversed()))
        }
    }
}
