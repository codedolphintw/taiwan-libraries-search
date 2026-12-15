package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class EbookAggregateTest {
    private fun item(t: String, ok: Boolean, url: String) =
        EbookItem("udn 讀書館", t, url = url, availability = if (ok) "可借 1/1" else "已全部借出", available = ok)

    @Test fun mergesSameTitleAcrossLibraries() {
        val r = EbookSources.aggregate(
            "udn 讀書館", listOf(
                "甲館" to listOf(item("原子習慣：細微改變", false, "a1"), item("別本", true, "a2")),
                "乙館" to listOf(item("原子習慣 細微改變", true, "b1")),
                "丙館" to emptyList()
            )
        )
        assertEquals(2, r.size)
        val top = r[0]
        assertEquals(listOf("乙館", "甲館"), top.holders.map { it.library })
        assertEquals("b1", top.url)
        assertEquals(true, top.available)
        assertEquals("2 館有，1 館現在可借", top.availability)
    }

    @Test fun titleKeyIgnoresPunctuationAndTai() {
        assertEquals(EbookSources.titleKey("臺灣史 (上)"), EbookSources.titleKey("台灣史（上）"))
    }
}
