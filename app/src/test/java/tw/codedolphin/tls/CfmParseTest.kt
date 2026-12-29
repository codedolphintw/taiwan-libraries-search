package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

/** CFM 兩種版面：舊版 list_box（基隆）和新版 book-box（彰化、臺南、連江）。手寫最小片段，欄位對照 2026-12-16 實測。 */
class CfmParseTest {
    private val oldList = """
        <div class="list_box"><a title="特殊傳說.1" href="content.cfm?mid=188285&m=ss">x</a>
        <p>作者：護玄</p><p>ISBN/ISSN：9789862060100</p><p>出版資料：威向, 2007</p>館藏量&nbsp;(3)</div>
    """
    private val newList = """
        <div class="book-box"><div class="book"><div class="cover">
        <a title="特殊傳說 (1)" href="content.cfm?mid=496219&m=ss"><img alt="x"></a></div>
        <div class="book-text"><div class="resultinfo"><p>作者：紅麟,護玄</p>
        <p class="font-slim">ISBN：9789862061725</p><p>出版資料:臺北縣樹林市 : 威向, 2008[民97]</p>
        <p>館藏量&nbsp;(2)</p></div></div></div></div><!-- class="book-box" End -->
    """

    /** 彰化的 DVD（mid=225504）：有 ISBN，類型只有一個沒說明文字的圖示。 */
    private val newListDvd = newList.replace("<p>館藏量", """<img src="template/img/icon_more.png" /><img src="template/img/projected.gif"><p>館藏量""")

    @Test
    fun searchLayouts() {
        for ((html, mid, isbn, media) in listOf(
            listOf(oldList, "188285", "9789862060100", false), listOf(newList, "496219", "9789862061725", false),
            listOf(newList.replace("<p>館藏量", """<img src="template/img/book.gif"><p>館藏量"""), "496219", "9789862061725", false),
            listOf(newListDvd, "496219", "9789862061725", true)
        )) {
            val (_, hits) = CfmSource.parseSearch(html as String)
            assertEquals(1, hits.size)
            assertEquals(mid, hits[0]["mid"])
            assertEquals(isbn, hits[0]["isbn"])
            assertEquals(true, hits[0]["holdNum"]?.isNotEmpty())
            assertEquals(media, MediaKind.fromCfmType(hits[0]["type"].orEmpty()))
        }
    }

    /** 只有連江的書名查詢用正題名 + 起始以；其他館、其他模式、退回的關鍵字查詢不變。 */
    @Test
    fun mainTitlePrefixOnlyWhereSupported() {
        for ((id, mode, advanced, want) in listOf(
            listOf("matsu", SearchMode.TITLE, true, "&t0=mt&c0=and&s0=1&"),
            listOf("matsu", SearchMode.TITLE, false, "&t0=k&c0=and&s0=0&"),
            listOf("matsu", SearchMode.AUTHOR, true, "&t0=a&c0=and&s0=0&"),
            listOf("chc", SearchMode.TITLE, true, "&t0=t&c0=and&s0=0&")
        )) {
            val lib = Libraries.ALL.first { it.id == id }
            val url = CfmSource(lib).searchUrl(Query("x", mode as SearchMode), advanced = advanced as Boolean)
            assertEquals(url, true, url.contains(want as String))
        }
    }

    @Test
    fun looseResultsKeepOnlyMatchingTitles() {
        for ((title, query, want) in listOf(
            Triple("精靈王國 /", "我，精靈王，缺錢", false),
            Triple("我, 精靈王, 缺錢! / ", "我，精靈王，缺錢", true),
            Triple("特殊傳說II : 亙古潛夜篇. 02", "亙古潛夜篇", true),
            Triple("特殊傳說II : 亙古潛夜篇. 02", "特殊傳說 潛夜", true),
            Triple("特殊傳說 /", "特殊傳說 潛夜", false)
        )) assertEquals("$title / $query", want, CfmSource.titleContains(title, query))
    }

    @Test
    fun itemTableLayouts() {
        fun table(cls: String, branchHead: String) = """
            <table class="$cls"><thead><tr><th>條碼號</th><th>$branchHead</th><th>索書號</th>
            <th class="t-c">館藏狀態</th><th>資料類型</th><th>使用類型</th><th>預約人數</th></tr></thead>
            <tbody><tr><td>1</td><td>總館一般書區</td><td>857.7 0400 v.1</td>
            <td><span>借出</span>&nbsp; 2026/12/27</td><td>中文圖書</td><td>一般</td><td>0</td></tr></tbody></table>
        """
        for (html in listOf(table("list list_border", "館藏地"), table("list", "典藏館"), table("list", "典藏地名稱"))) {
            val c = CfmSource.parseItems(html)
            assertEquals(1, c.size)
            assertEquals("總館一般書區", c[0].branch)
            assertEquals("857.7 0400 v.1", c[0].callNo)
        }
    }
}
