package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 師大搜尋頁的手寫最小片段（結構對照 2026-12-16 的實際頁面）。 */
class NtnuParseTest {
    private val page = """
        (1-12 之 116)
        <tr><td><a name='anchor_1'></a>1<input type="checkbox" name="save" value="b1"></td><td></td><td>
        <a href="doQuickSearch.jsp?action=view&param=%2Fsearch%2Fframeset"><span>AI思維 原子習慣 / 洪錦魁著</span></a>
        洪錦魁, 文字作者
        臺北市 : 深智, 2026[民115]
        <span class="eresource"><a href="/x">相關連結</a></span><br /></td><td>2026</td></tr>
        <tr><td><a name='anchor_2'></a>2</td><td></td><td>
        <a href="doQuickSearch.jsp?action=view&param=%2Fsearch%2Fframeset2"><span>原子習慣WORKBOOK / 詹姆斯.克利爾著</span></a>
        克利爾 (Clear, James), 文字作者
        臺北市 : 方智, 2026.03
        </td><td>
        2026
        </td></tr>
        <tr><td colspan="2"><table class="width100"><tr><th class="twenty">館藏地</th><th>索書號</th><th>條碼</th><th>處理狀態</th><th>&nbsp;</th></tr>
        <tr><td>總館6F新類號專區</td><td><a href="x">176.74 8573-2</a></td><td><a href="y">BM0802891</a></td><td>到期 12-24-26 +1 預約</td><td></td></tr>
        <tr><td>公館分館1F</td><td><a href="x">176.74 8573-2</a></td><td><a href="y">BM0802892</a></td><td>可外借</td><td></td></tr></table></td></tr>
    """

    @Test
    fun parsePage() {
        val (total, recs) = NtnuSource.parse(page, "https://www.lib.ntnu.edu.tw")
        assertEquals(116, total)
        assertEquals(2, recs.size)
        // 第 1 筆：電子資源，沒有實體館藏
        assertTrue(recs[0].isEResource)
        assertEquals("洪錦魁", recs[0].author)
        // 第 2 筆：兩冊，一冊借出（到期 2026-12-24，預約 1 人）、一冊可借
        val r = recs[1]
        assertEquals("2026", r.year)
        assertEquals("克利爾 (Clear, James)", r.author)
        assertEquals(2, r.copies.size)
        assertEquals(Category.CHECKED_OUT, r.copies[0].category)
        assertEquals(java.time.LocalDate.of(2026, 12, 24), r.copies[0].dueDate)
        assertEquals(1, r.copies[0].holds)
        assertEquals("176.74 8573-2", r.copies[0].callNo)
        assertEquals(Category.ON_SHELF, r.copies[1].category)
        assertTrue(r.detailUrl.startsWith("https://www.lib.ntnu.edu.tw/holding/doQuickSearch.jsp?action=view"))
    }

    @Test
    fun noHitFallbackListIsEmpty() {
        // 查無結果時的「Other relevant titles」是無關的相近條目，不能當結果
        val (total, recs) = NtnuSource.parse("Other relevant titles條目 1-3" + page, "https://www.lib.ntnu.edu.tw")
        assertEquals(0, total)
        assertEquals(0, recs.size)
    }

    @Test
    fun detailIsbn() {
        val page = """<script>params['ISBN'] = id;</script><tr><td>ISBN/ISSN</td><td>9786267757758 (電子資源) : NT580 9786267757857 (PDF)</td></tr>"""
        assertEquals("9786267757758 ; 9786267757857", NtnuSource.detailIsbn(page)) // 電子版和紙本版的 ISBN 都留下
        assertEquals("", NtnuSource.detailIsbn("<td>ISBN/ISSN</td><td>1234-5678</td>"))
    }
}
