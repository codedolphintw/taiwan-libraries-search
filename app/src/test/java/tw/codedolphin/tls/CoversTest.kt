package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class CoversTest {
    @Test
    fun cleanKeepsOnlyUsableHttpsUrls() {
        val base = "https://webpac.example.gov.tw/"
        val cases = listOf(
            "https://cdn.kingstone.com.tw/a.jpg" to "https://cdn.kingstone.com.tw/a.jpg",
            "http://cdnec.sanmin.com.tw/a.jpg" to "https://cdnec.sanmin.com.tw/a.jpg",   // App 不允許明文 HTTP：改試 https
            "  https://x.tw/a.jpg " to "https://x.tw/a.jpg",
            "//s2.eslite.com/a.jpg" to "https://s2.eslite.com/a.jpg",
            "/upload/a.jpg" to "https://webpac.example.gov.tw/upload/a.jpg",               // 相對路徑接館的網址
            "noimage" to "",                                                                // 新北沒圖時的占位字串
            "" to "",
            "a.jpg" to "",                                                                  // 沒網域也不是路徑，不猜
            "https://x.tw/a b.jpg" to "",
            "https://" to ""
        )
        for ((raw, want) in cases) assertEquals(raw, want, Covers.clean(raw, base))
        assertEquals("", Covers.clean(null, base))
    }

    @Test
    fun sanminUrlIsDerivedFromTaiwanIsbnOnly() {
        assertEquals("https://cdnec.sanmin.com.tw/product_images/986/986319008.jpg", Covers.sanmin("9789863190080")) // 實測有圖的
        assertEquals("https://cdnec.sanmin.com.tw/product_images/626/626748801.jpg", Covers.sanmin("9786267488010"))
        assertEquals(null, Covers.sanmin("9780141439518"))   // 非台灣 ISBN：圖片編號算不出來
        assertEquals(null, Covers.sanmin("986319008"))       // 不是 13 碼
        assertEquals(null, Covers.sanmin("97898631900X0"))
    }

    @Test
    fun notesExplainWhyTheDataHasNoCover() {
        fun holders(vararg r: Record) = r.mapIndexed { i, x -> BookHolder(lib("tpml"), x, i) }
        val single = { r: Record -> r.isbns == listOf(r.isbn) }
        val foreign = "9780141439518"
        // 外國 ISBN、各館都沒附圖：兩句
        assertEquals(listOf("三民：非台灣 ISBN，算不出圖片編號", "各館：搜尋結果都沒附封面"), Covers.notes(foreign, holders(rec(foreign, "")), single))
        // 台灣 ISBN、附圖的紀錄都是套書：只說套書
        assertEquals(listOf("各館：附圖的 1 筆紀錄列了多個 ISBN（套書），不能代表這一本"),
            Covers.notes(one, holders(rec(one, "https://x.tw/set.jpg", listOf(one, other))), single))
        // 有可用的館方圖：沒有「資料上沒有圖」的原因（若載入失敗，原因由載入端回報）
        assertEquals(emptyList<String>(), Covers.notes(one, holders(rec(one, "https://x.tw/a.jpg")), single))
    }

    @Test
    fun sourceNameFollowsTheImageHost() {
        val cases = listOf(
            "https://cdnec.sanmin.com.tw/product_images/986/986319008.jpg" to "三民",
            "https://cdn1.kingstone.com.tw/book/images/a.jpg" to "金石堂",
            "https://im2.book.com.tw/image/getImage?i=https://www.books.com.tw/img/1.jpg" to "博客來",  // 網址後面帶的 books.com.tw 不能干擾
            "https://www.books.com.tw/img/001/037/18/001037184.jpg" to "博客來",
            "https://s2.eslite.com/unsafe/fit-in/x900/s.eslite.com/a.jpg" to "誠品",
            "https://m.media-amazon.com/images/I/a.jpg" to "Amazon",
            "https://webpac.ntpclib.gov.tw/MiracleApi/covers?rId=1" to "圖書館",
            "https://notsanmin.com.tw/a.jpg" to "notsanmin.com.tw",   // 只是結尾像，不是三民
            "https://www.example.org:8443/a.jpg" to "example.org"
        )
        for ((url, want) in cases) assertEquals(url, want, Covers.sourceName(url))
    }

    private fun lib(id: String) = Libraries.ALL.first { it.id == id }
    private val one = "9789861755267"; private val other = "9789861757278"
    private val sanminOne = "https://cdnec.sanmin.com.tw/product_images/986/986175526.jpg"
    private fun rec(isbn: String, cover: String, isbns: List<String> = listOf(isbn)) =
        Record(title = "原子習慣", isbn = isbn, isbns = isbns, detailUrl = "u", cover = cover, listCounts = ListCounts(total = 1, available = 1))
    private fun res(id: String, r: Record) = LibraryResult(lib(id), records = listOf(r))

    @Test
    fun bookCoversComeOnlyFromSingleIsbnRecordsAndAreOrderedByHowManyLibrariesAgree() {
        val g = BookAggregate.group(listOf(
            res("tpml", rec(one, "https://b.tw/2.jpg")),
            res("typl", rec(one, "https://a.tw/1.jpg")),
            res("ntl", rec(one, "https://b.tw/2.jpg")),
            res("hchcc", rec(one, "")),                                                       // 沒圖的館不影響
            res("ilccb", rec(one, "https://set.tw/set.jpg", listOf(one, other)))             // 列了兩個 ISBN：這張圖不知道是哪一本，不用
        ))
        // 三民（由 ISBN 算）排第一；館方的圖兩館給同一張的排前面，各一館的照網址字串排
        assertEquals(listOf(sanminOne, "https://b.tw/2.jpg", "https://a.tw/1.jpg"), g.books.single().covers)
        // 圖片來自 ISBN 不同的紀錄（併進同一張卡的另一版）：不能拿來當這本的封面
        val mixed = BookAggregate.group(listOf(
            res("tpml", rec(one, "", listOf(one, other))),
            res("typl", rec(other, "https://only-other.tw/x.jpg"))
        ))
        assertEquals(listOf(sanminOne), mixed.books.single().covers)
    }
}
