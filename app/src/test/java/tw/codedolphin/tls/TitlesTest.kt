package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TitlesTest {
    @Test
    fun displayDropsOnlyMarkersAndResponsibility() {
        listOf(
            "原子習慣 : 細微改變 / 詹姆斯.克利爾(James Clear)著 ; 蔡世偉譯" to "原子習慣 : 細微改變",
            "原子習慣 細微改變 / 詹姆斯.克利爾作 ; 蔡世偉譯 [電子資源] : " to "原子習慣 細微改變",
            "終結數位焦慮 /" to "終結數位焦慮",
            "[電子書]怡慧老師的原子習慣實踐之旅" to "怡慧老師的原子習慣實踐之旅",
            "原子習慣 : 細微改變【電子資源】" to "原子習慣 : 細微改變",
            "AC/DC 傳奇" to "AC/DC 傳奇",                       // 斜線前後沒空白不是責任敘述
            "原子習慣 = Atomic habits" to "原子習慣 = Atomic habits"  // 並列書名不動
        ).forEach { (raw, want) -> assertEquals(raw, want, Titles.display(raw)) }
    }

    @Test
    fun keyIgnoresPunctuationButNotWords() {
        val same = listOf(
            "原子習慣 : 細微改變帶來巨大成就", "原子習慣:細微改變帶來巨大成就", "原子習慣：細微改變帶來巨大成就",
            "原子習慣細微改變帶來巨大成就", "原子習慣 : 細微改變帶來巨大成就 /", "臺南".replace("臺南", "原子習慣 : 細微改變帶來巨大成就")
        )
        same.forEach { assertEquals(it, Titles.key(same[0]), Titles.key(it)) }
        assertEquals(Titles.key("臺灣史"), Titles.key("台灣史"))
        assertEquals(Titles.key("Atomic Habits"), Titles.key("ＡＴＯＭＩＣ habits"))
        // 一個字都不能少或多
        assertNotEquals(Titles.key("原子習慣"), Titles.key("原子習慣 Workbook"))
        assertNotEquals(Titles.key("原子習慣"), Titles.key("原子習慣 : 細微改變"))
        assertNotEquals(Titles.key("哈利波特1"), Titles.key("哈利波特2"))
        assertNotEquals(Titles.key("原子習慣"), Titles.key("原子習慣 = Atomic habits"))
    }
    @Test
    fun cardTitleGetsTheVolumeMostLibrariesWrote() {
        val plain = listOf("噩盡島", "噩盡島", "噩盡島 第1冊", "噩盡島 = Island 第1冊")
        assertEquals("噩盡島 第1冊", Titles.withVolume("噩盡島", plain))
        assertEquals("噩盡島 番外", Titles.withVolume("噩盡島", listOf("噩盡島", "噩盡島(番外)")))
        assertEquals("噩盡島 第3冊", Titles.withVolume("噩盡島 第3冊", plain))   // 已經有冊次
        assertEquals("噩盡島 3", Titles.withVolume("噩盡島 3", listOf("噩盡島 第3冊")))   // 已經有這個數字
        assertEquals("原子習慣", Titles.withVolume("原子習慣", listOf("原子習慣", "原子習慣")))   // 沒人寫冊次
    }
}
