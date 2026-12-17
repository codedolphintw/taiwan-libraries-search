package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaKindTest {
    @Test fun fromText() {
        listOf(
            Triple("哈利波特火盃的考驗[DVD]", "", true),
            Triple("哈利波特 [錄影資料] : 一段魔法史", "", true),
            Triple("哈利波特 : 消失的密室", "克里斯哥倫布斯(Chris Columbus)導演", true),
            Triple("哈利波特 : 消失的密室", "J.K.羅琳(J. K. Rowling)著 ; 彭倩文譯", false),
            Triple("導演的第一堂課", "某某 著", false),          // 書名裡的「導演」不算，只看作者欄
            Triple("DVD 製作入門", "某某 著", true),              // 標題有獨立的 DVD 字樣：寧可標成影音
            Triple("哈利波特 終極全套合集 16碟紀念版 (16DVD)", "J.K. Rowling(作者)", true),
            Triple("原子習慣", "", false)
        ).forEach { (t, a, want) -> assertEquals("$t / $a", want, MediaKind.fromText(t, a)) }
    }

    @Test fun fromSourceTypes() {
        assertEquals(true, MediaKind.fromCfmType("書目-投影資料、錄影資料、電影片:單行本"))
        assertEquals(false, MediaKind.fromCfmType("書目-語言資料,印刷品:單行本"))
        assertEquals(true, MediaKind.fromPrimoType(listOf("video")))
        assertEquals(false, MediaKind.fromPrimoType(listOf("book", "dissertation")))
        assertEquals(true, MediaKind.fromHyLibFea("fea.media"))
        assertEquals(false, MediaKind.fromHyLibFea("fea.book"))
    }

    @Test fun fromHyLibRow() {
        listOf(
            Triple("g", "1張DVD(約161分) :有聲, 彩色 ;4 3/4吋", true),
            Triple("a", "2張DVD(約153分鐘) : 彩圖 ; 19公分2張DVD", true),   // DVD 編成圖書類型
            Triple("a", "片長130分", true),
            Triple("j", "", true),
            Triple("a", "213面 : 圖 ; 21公分", false),
            Triple("a", "213面 ; 21公分 + 1片DVD", false),                 // 書附光碟
            Triple("a", "2冊 : 圖 ; 21公分", false),
            Triple("", "", false)
        ).forEach { (c, d, want) -> assertEquals("$c / $d", want, MediaKind.fromHyLibRow(c, d)) }
    }
}
