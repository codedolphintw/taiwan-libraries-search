package tw.codedolphin.tls

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** 國臺圖 cis2.ntl.edu.tw 的格式，取自 2026-12-15 實際回應（節錄）。 */
class NtlParseTest {
    private val searchHtml = """
        <div>查詢結果： 共 <b>37</b> 筆</div>
        <ul class="searchResult list-group list-group-flush">
        <li class="list-group-item px-0 py-2 d-flex row"> <div><input value="2990161"></div>
          <h2><span class="fw-bold tw-flex-1"> <a href="/detail/2990161/?&seq=2"> 原子習慣 : 細微改變帶來巨大成就的實證法則 / 詹姆斯.克利爾(James Clear)著 ; 蔡世偉譯 </a> </span></h2>
          <p class="my-0 my-md-1">作者 ：克利爾 (Clear, James)</p>
          <p class="my-0 my-md-1">出版 ： 臺北市 :方智出版 :叩應經銷,2019[民108] </p>
          <p class="my-0 my-md-1">索書號 ：176.74 4021 108</p>
          <p class="tw-text-xl row" id="detial_005000817"> </p>
        </li>
        </ul>
    """.trimIndent()

    @Test fun search() {
        val (total, hits) = NtlSource.parseSearch(searchHtml)
        assertEquals(37, total)
        assertEquals(1, hits.size)
        val h = hits[0]
        assertEquals("2990161", h["sid"])
        assertEquals("原子習慣 : 細微改變帶來巨大成就的實證法則", h["title"])
        assertEquals("克利爾 (Clear, James)", h["author"])
        assertEquals("2019", h["year"])
        assertEquals("005000817", h["docid"])
    }

    @Test fun electronicRecordKeepsTitleButIsFlagged() {
        // 電子書的標記在責任敘述後面：以前取 " / " 前半，標記就掉了，電子記錄被當成紙本併進書卡
        val html = """<ul class="searchResult list-group">
            <li class="list-group-item px-0"> <input value="2986838">
              <h2><span><a href="/detail/2986838/?&seq=5"> 原子習慣 細微改變帶來巨大成就的實證法則 / 詹姆斯.克利爾(James Clear)作 ; 蔡世偉譯 [電子資源] : </a></span></h2>
              <p class="my-0">作者 ：克利爾 (Clear, James)</p>
              <p class="my-0">出版 ： 臺北市 :方智,2019[民108] </p>
              <p id="detial_001002759"> </p></li></ul>"""
        val h = NtlSource.parseSearch(html).second.single()
        assertEquals("原子習慣 細微改變帶來巨大成就的實證法則", h["title"])
        assertEquals("1", h["eres"])
        assertEquals("", NtlSource.parseSearch(searchHtml).second.single()["eres"])
    }

    @Test fun items() {
        val arr = JSONArray(
            """[
            {"sublibrary":"圖書館","collection":"三樓中文圖書區","description":"","itemstatus":"限館內閱覽","callno":"176.74 4021 108","onhold":"","loan_duedate":"","bookable":"N","requestcount":"0","itemprocessstatus":"","postitemstatus":"在書架上"},
            {"sublibrary":"圖書館","collection":"三樓中文圖書區","description":"","itemstatus":"可館外借閱","callno":"176.74 4021 108","onhold":"","loan_duedate":"","bookable":"Y","requestcount":"1","itemprocessstatus":"","postitemstatus":"20270114 23:59"},
            {"sublibrary":"圖書館","collection":"三樓中文圖書區","description":"","itemstatus":"可館外借閱","callno":"176.74 4021 108","onhold":"","loan_duedate":"","bookable":"Y","requestcount":"1","itemprocessstatus":"","postitemstatus":"預約待取中"},
            {"sublibrary":"圖書館","collection":"三樓中文圖書區","description":"","itemstatus":"可館外借閱","callno":"176.74 4021 108","onhold":"","loan_duedate":"","bookable":"Y","requestcount":"0","itemprocessstatus":"","postitemstatus":""},
            {"sublibrary":"圖書館","collection":"三樓中文圖書區","description":"","itemstatus":"可館外借閱","callno":"176.74 4021 108","onhold":"Y","loan_duedate":"","bookable":"Y","requestcount":"0","itemprocessstatus":"","postitemstatus":""}
            ]"""
        )
        val c = NtlSource.parseItems(arr)
        assertEquals(Category.IN_LIBRARY_ONLY, c[0].category)
        assertEquals(true, c[0].notReservable)
        assertEquals(Category.CHECKED_OUT, c[1].category)
        assertEquals(LocalDate.of(2027, 1, 14), c[1].dueDate)
        assertEquals(1, c[1].holds)
        assertEquals(Category.UNAVAILABLE, c[2].category)
        assertEquals(Category.ON_SHELF, c[3].category)
        assertEquals(Category.UNAVAILABLE, c[4].category)
        assertEquals("圖書館 三樓中文圖書區", c[0].branch)
    }

    @Test
    fun detailIsbn() {
        val page = """<script>var x = {"qrIsbn": "ISBN: 9 "}</script><li>版本：初版</li><li>ISBN： 9789861757278 (平裝): 新臺幣350元</li>"""
        assertEquals("9789861757278", NtlSource.detailIsbn(page))
        assertEquals("", NtlSource.detailIsbn("<li>ISBN： </li><li>ISSN： 1234-5678</li>"))
    }
}
