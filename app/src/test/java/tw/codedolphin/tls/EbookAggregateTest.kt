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

    private fun cloud(t: String, url: String, vararg isbns: String) =
        EbookItem("台灣雲端書庫", t, url = url, availability = "計次借閱", available = true, isbns = isbns.toList())

    @Test fun isbnFirstThenUniqueTitle() {
        val a = "9789861755267"; val b = "9789861757278"; val c = "9789861757254"
        val r = EbookSources.aggregate(
            "台灣雲端書庫", listOf(
                // 書名寫法不同但 ISBN 對得上；一筆列了兩個 ISBN，把另一本（共用 b）也連起來
                "甲館" to listOf(cloud("原子習慣", "a1", a, b)),
                "乙館" to listOf(cloud("原子習慣：細微改變帶來巨大成就的實證法則", "b1", a), cloud("怡慧老師的原子習慣實踐之旅", "b2", c, b)),
                // 沒有 ISBN：書名剛好只對上一本有 ISBN 的書，併進去
                "丙館" to listOf(cloud("原子習慣", "c1"))
            )
        )
        assertEquals(1, r.size)
        assertEquals(setOf("甲館", "乙館", "丙館"), r.single().holders.map { it.library }.toSet())
        assertEquals(setOf(a, b, c), r.single().isbns.toSet())
    }

    @Test fun sameTitleDifferentIsbnStaysApart() {
        val r = EbookSources.aggregate(
            "台灣雲端書庫", listOf("甲館" to listOf(cloud("原子習慣", "a1", "9789861755267")), "乙館" to listOf(cloud("原子習慣", "b1", "9786263901766")))
        )
        assertEquals(2, r.size)
    }

    @Test fun ambiguousTitleWithoutIsbnStaysApart() {
        val r = EbookSources.aggregate(
            "台灣雲端書庫", listOf(
                "甲館" to listOf(cloud("原子習慣", "a1", "9789861755267"), cloud("原子習慣", "a2", "9786263901766")),
                "乙館" to listOf(cloud("原子習慣", "b1"))
            )
        )
        assertEquals(3, r.size) // 乙館那筆分不出是哪一本，自己一張
    }

    @Test fun holdersKeepTheTitleEachLibraryReturned() {
        val r = EbookSources.aggregate("udn 讀書館", listOf(
            "甲館" to listOf(item("原子習慣：細微改變", true, "a1")), "乙館" to listOf(item("原子習慣 細微改變", true, "b1"))
        ))
        assertEquals(listOf("原子習慣：細微改變", "原子習慣 細微改變"), r.single().holders.map { it.title })
    }

    @Test fun isbnHelpers() {
        // 只留書的 ISBN：雜誌條碼（977）和內部編號不算
        assertEquals(listOf("9786263051829", "9786263051997"), EbookSources.bookIsbns("9786263051829 ; 9786263051997 ; 9771813239000 ; 16847326"))
        // 書頁上「ISBN」字樣後面的才算，前面推薦書的不算
        val page = """<p>推薦 9789861755267</p><div class="col-4"><span>ISBN/ISSN</span></div><div class="col-8"><span>9786267902363</span></div>"""
        assertEquals(listOf("9786267902363"), EbookSources.isbnsAfterLabel(page))
        assertEquals(emptyList<String>(), EbookSources.isbnsAfterLabel("<span>ISBN</span><span>無</span> 9789861755267"))
    }

    @Test fun titleKeyIgnoresPunctuationAndTai() {
        assertEquals(EbookSources.titleKey("臺灣史 (上)"), EbookSources.titleKey("台灣史（上）"))
    }
}
