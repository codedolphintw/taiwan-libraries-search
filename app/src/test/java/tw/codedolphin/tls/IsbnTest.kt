package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class IsbnTest {
    @Test
    fun normalizeKnownShapes() {
        val want = "9789861755267"
        listOf(
            "9789861755267", "9789861755267 (平裝) :", "978-986-175-526-7", "9789861755267 (平裝) ; 9789861753824",
            "ISBN: 9789861755267", "9861755268" // 10 碼：轉成 13 碼
        ).forEach { assertEquals(it, want, Isbn.normalize(it)) }
        // 多個 ISBN 取第一個；檢查碼錯的略過；全都不是 ISBN 就原樣保留
        assertEquals("9789863190745", Isbn.normalize("9789863190745 ; 9789863190103"))
        assertEquals("9789863190745", Isbn.normalize("9789863190000 ; 9789863190745"))
        // 沒有分隔、首尾相連的多個 ISBN（嘉義市）
        assertEquals("9786267757857", Isbn.normalize("9786267757857626775785497862677577586267757757"))
        assertEquals("不是ISBN", Isbn.normalize("不是ISBN"))
        assertEquals("", Isbn.normalize("  "))
    }

    @Test
    fun allKeepsEveryValidIsbnOnce() {
        // 10 碼和 13 碼是同一本：只算一個；檢查碼錯的不算；順序照出現的先後
        assertEquals(listOf("9789861755267"), Isbn.all("9789861755267 、 9861755268"))
        assertEquals(listOf("9789861757254", "9789861757278"), Isbn.all("9789861757254(EPUB) ; 9789861757278"))
        assertEquals(listOf("9789863190745"), Isbn.all("9789863190000 ; 9789863190745"))
        assertEquals(listOf("9786267757857"), Isbn.all("9786267757857626775785497862677577586267757757")) // 首尾相連
        assertEquals(emptyList<String>(), Isbn.all("不是ISBN 1234-5678"))
    }
}
