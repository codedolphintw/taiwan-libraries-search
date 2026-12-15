package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 用研究時在各館網頁上實際看到的狀態文字測分類。 */
class ClassifierTest {
    private fun cat(status: String, usage: String = "") = Classifier.copy("總館", "", usage, status).category

    @Test fun hylibStatuses() {
        assertEquals(Category.CHECKED_OUT, cat("已被外借/2027-01-03"))
        assertEquals(LocalDate.of(2027, 1, 3), Classifier.copy("", "", "", "已被外借/2027-01-03").dueDate)
        assertEquals(Category.ON_SHELF, cat("書在館"))
        assertEquals(Category.ON_SHELF, cat("可借閱"))
        assertEquals(Category.ON_SHELF, cat("仍在館內"))
        assertEquals(Category.UNAVAILABLE, cat("預約待取"))
        assertEquals(Category.UNAVAILABLE, cat("待移送他館"))
        assertEquals(Category.UNAVAILABLE, cat("找尋中"))
        assertEquals(Category.IN_LIBRARY_ONLY, cat("不可外借"))
        assertEquals(Category.IN_LIBRARY_ONLY, cat("書在館，但僅提供班級借閱"))
        assertEquals(Category.IN_LIBRARY_ONLY, cat("書在館", usage = "館內閱覽"))
    }

    @Test fun realStatusesFromLiveRun() {
        assertEquals(Category.ON_SHELF, cat("可外借"))                       // 澎湖
        assertEquals(Category.ON_SHELF, cat("館內"))                         // 新竹縣
        assertEquals(Category.ON_SHELF, cat("機捷借書站，僅供現場借閱。"))      // 桃園
        assertEquals(Category.ON_SHELF, cat("僅供現場借閱，不提供通閱"))        // 屏東
        assertEquals(Category.ON_SHELF, cat("書在館，但館藏不提供網路借書服務。")) // 高雄
        assertEquals(Category.UNAVAILABLE, cat("調閱中"))                     // 臺中
        assertEquals(Category.UNAVAILABLE, cat("長期逾期"))                   // 屏東
        assertEquals(Category.UNAVAILABLE, cat("去向不明"))                   // 北市圖
        assertEquals(Category.UNAVAILABLE, cat("館際調撥中"))
        assertEquals(Category.UNAVAILABLE, cat("通閱申請"))
        assertEquals(Category.CHECKED_OUT, cat("借閱中"))
        assertEquals(Category.CHECKED_OUT, cat("外借中"))
    }

    @Test fun miracleStatuses() {
        assertEquals(Category.ON_SHELF, cat("在架"))
        assertEquals(Category.UNAVAILABLE, cat("預約保留"))
        for (s in listOf("盤點未到", "等待轉送其他館藏地", "送回原館藏地", "跨館轉送中", "配送中", "廠商加工中", "上架處理中", "遺失處理", "M圖書掛失(開架遺失)"))
            assertEquals(s, Category.UNAVAILABLE, cat(s))
        assertEquals(Category.IN_LIBRARY_ONLY, cat("在架", "不外借"))
        assertEquals(Category.ON_SHELF, cat("在架", "圖書可借30天"))
        val c2 = Classifier.copy("三峽北大分館", "", "圖書可借30天", "借出", dueHint = "2027/01/10")
        assertEquals(Category.CHECKED_OUT, c2.category)
        assertEquals(java.time.LocalDate.of(2027, 1, 10), c2.dueDate)
        val c = Classifier.copy("板橋四維分館", "", "", "借出 2027/01/06")
        assertEquals(Category.CHECKED_OUT, c.category)
        assertEquals(LocalDate.of(2027, 1, 6), c.dueDate)
    }

    @Test fun holdsAndReservable() {
        val c = Classifier.copy("", "", "", "已被外借/2027-01-03", extra = "預約(2) 不可預約")
        assertEquals(2, c.holds)
        assertTrue(c.notReservable)
        assertFalse(Classifier.copy("", "", "", "書在館", extra = "預約(0)").notReservable)
    }

    @Test fun summary() {
        val far = LocalDate.now().plusDays(20)
        val near = LocalDate.now().plusDays(3)
        val copies = listOf(
            Classifier.copy("A", "", "", "書在館"),
            Classifier.copy("B", "", "館內閱覽", "書在館"),
            Classifier.copy("C", "", "", "已被外借/$far", extra = "預約(1)"),
            Classifier.copy("D", "", "", "已被外借/$near", extra = "預約(2)")
        )
        val s = Record(title = "t", detailUrl = "u", copies = copies).summary
        assertEquals(1, s.onShelf)
        assertEquals(1, s.inLibraryOnly)
        assertEquals(2, s.checkedOut)
        assertEquals(near, s.earliestDue)
        assertEquals(3, s.holds)
        assertTrue(s.reservable)
    }

    @Test fun listCounts() {
        val t = Classifier.listCounts("館藏數量 : 13 ； 書在館 : 0 ； 外借數量 : 11 ； 可預約數量 : 13 ； 預約等待人數 : 12")!!
        assertEquals(13, t.total); assertEquals(0, t.available); assertEquals(11, t.checkedOut); assertEquals(12, t.holds)
        val n = Classifier.listCounts("原子習慣 館藏量 (8) 館藏可借數量 (1)")!!
        assertEquals(8, n.total); assertEquals(1, n.available)
        assertNull(Classifier.listCounts("沒有數字"))
    }
}
