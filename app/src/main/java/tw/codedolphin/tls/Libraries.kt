package tw.codedolphin.tls

import java.net.URLEncoder

enum class Platform {
    /** 凌網 HyLib 新版（Next.js）：有 GraphQL API，可直接拿到每冊狀態。 */
    HYLIB,
    /** 新北 Miracle RWD：用背景網頁載入後讀取館藏表。 */
    MIRACLE_RWD,
    /** 舊版 ColdFusion WebPAC（search.cfm / content.cfm）：直接讀 HTML（CfmSource），讀不到再用背景網頁。 */
    CFM,
    /** 國立臺灣圖書館館藏查詢系統（cis2.ntl.edu.tw）：HTML 搜尋結果加網站自己的 JSON 介面。 */
    NTL_CIS,
    /** Ex Libris Primo VE 公開查詢介面（國家圖書館）：各館藏地狀態。 */
    PRIMO,
    /** 臺灣師範大學圖書館（Innovative WebPAC）：HTML 搜尋結果內附逐冊館藏（NtnuSource）。 */
    NTNU_HOLDING,
    /** 只能開該館網頁查詢（國圖、大學 Primo、彰化 TOREAD 等）。 */
    LINK_ONLY
}

data class Library(
    val id: String,
    val name: String,
    val region: String,
    val platform: Platform,
    /** HyLib／Miracle／CFM 的網站根目錄。 */
    val base: String,
    val appPackages: List<String> = emptyList(),
    val udnCode: String? = null,
    /** 台灣雲端書庫：API 代碼 to 網址路徑碼 */
    val ebookService: Pair<String, String>? = null,
    val isUniversity: Boolean = false,
    /** LINK_ONLY 用：查詢網址樣板，{q} 會換成關鍵字。 */
    val linkTemplate: String? = null,
    val note: String = "",
    /** 伺服器很慢的館（花蓮）：讀取逾時放寬到 60 秒。 */
    val slow: Boolean = false,
    /** CFM 連江：書名查詢改查「正題名」+「起始以」。用一般書名欄位會拆字比對，大多是雜訊；彰化、臺南不認得這個欄位。 */
    val mainTitlePrefix: Boolean = false
) {
    fun searchPageUrl(q: Query): String {
        val kw = enc(q.text)
        return when (platform) {
            Platform.HYLIB -> "$base/search?searchField=${hylibField(q.mode)}&searchInput=$kw"
            Platform.MIRACLE_RWD ->
                "$base/searchResult?m=ss&keyword=$kw&start=1&rows=10&facet=true&lang=zh_TW&type=1"
            Platform.CFM -> "$base/search.cfm?m=ss&k0=$kw&t0=k&c0=and&s0=0&w=0"
            Platform.NTL_CIS -> NtlSource(this).searchUrl(q)
            Platform.NTNU_HOLDING -> NtnuSource(this).searchUrl(q)
            Platform.PRIMO, Platform.LINK_ONLY -> (linkTemplate ?: base).replace("{q}", kw)
        }
    }

    companion object {
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        fun hylibField(m: SearchMode) = when (m) {
            SearchMode.TITLE -> "TI"
            SearchMode.AUTHOR -> "PN"
            SearchMode.ISBN -> "ISBN"
            SearchMode.KEYWORD -> "FullText"
        }
    }
}

/** 國資圖電子書服務平台（全國讀者可借）在設定裡的開關 id。 */
const val NLPI_EBOOK_ID = "ebook_nlpi"
/** udn 讀書館、台灣雲端書庫：跨館彙整的平台卡片。 */
const val UDN_EBOOK_ID = "ebook_udn"
const val EBS_EBOOK_ID = "ebook_ebs"
const val IREAD_EBOOK_ID = "ebook_iread"
const val PUBU_EBOOK_ID = "ebook_pubu"
val EBOOK_CARD_IDS = setOf(NLPI_EBOOK_ID, UDN_EBOOK_ID, EBS_EBOOK_ID, IREAD_EBOOK_ID, PUBU_EBOOK_ID)

/** 大學圖書館的共同提醒。 */
const val UNI_NOTE = "校外讀者多半只能入館閱覽，借書要看該校規定"

object Libraries {
    private fun hylib(
        id: String, name: String, region: String, base: String,
        apps: List<String> = emptyList(), udn: String? = null, eb: Pair<String, String>? = null,
        note: String = "", slow: Boolean = false
    ) = Library(id, name, region, Platform.HYLIB, base, apps, udn, eb, note = note, slow = slow)

    val ALL: List<Library> = listOf(
        hylib("tpml", "臺北市立圖書館", "北部", "https://book.tpml.edu.tw",
            listOf("hyweb.mobilegip.tpml"), "tpml", "tpe" to "tp"),
        Library("ntpc", "新北市立圖書館", "北部", Platform.MIRACLE_RWD,
            "https://webpac.ntpclib.gov.tw/Miracle_rwd", listOf("gov.tphcc.library"),
            "tpc", "nt" to "nt"),
        hylib("typl", "桃園市立圖書館", "北部", "https://webpac.typl.gov.tw",
            listOf("taoyuan.hylib.library2"), "tyccc", "ty" to "ty"),
        Library("klccab", "基隆市公共圖書館", "北部", Platform.CFM,
            "https://webpac.klccab.gov.tw/webpac", emptyList(), "klccab", "kl" to "kl"),
        hylib("hccg", "新竹市圖書館", "北部", "https://webpac.hccg.gov.tw",
            udn = "hccg", eb = "hc" to "hc"),
        hylib("hchcc", "新竹縣公共圖書館", "北部", "https://webpac.hchcc.gov.tw",
            listOf("hyweb.mobilegip.hylib_hchcc2"), eb = "hcc" to "hcc"),
        hylib("ilccb", "宜蘭縣公共圖書館", "北部", "https://webpac.ilccb.gov.tw",
            udn = "ilccb", eb = "il" to "il", note = "HyLib 系統，開發環境連不到，尚未實測"),
        // 國資圖的 udn 走它自己的電子資源入口，udn 讀書館代碼查不到東西，所以不列
        hylib("nlpi", "國立公共資訊圖書館", "中部", "https://ipac.nlpi.edu.tw"),
        hylib("taichung", "臺中市立圖書館", "中部", "https://webpac.taichung.gov.tw",
            listOf("com.claridy.TCLibApp"), "taich", "tc" to "tc"),
        hylib("miaoli", "苗栗縣立圖書館", "中部", "https://webpacx.miaoli.gov.tw",
            listOf("miaoli.hylib.library2"), eb = "ml" to "ml"),
        Library("chc", "彰化縣公共圖書館", "中部", Platform.CFM,
            "https://library.toread.bocach.gov.tw/webpac_rwd", listOf("tw.changhua.CHLApp"),
            null, "chc" to "chc",
            note = "webpac_rwd 查詢系統，直接讀取依基隆格式寫成、尚未實測"),
        hylib("nthcc", "南投縣公共圖書館", "中部", "https://webpac.nthcc.gov.tw",
            eb = "ntc" to "ntc", note = "原舊版 CFM 網址已失效，改為 HyLib（2026-12-16 實測）"),
        hylib("ylccb", "雲林縣公共圖書館", "中部", "https://webpacx.ylccb.gov.tw",
            listOf("yunlin.hylib.library2"), "yunlin", "ylc" to "ylc"),
        hylib("chiayi", "嘉義市立圖書館", "南部", "https://webpacx.chiayi.gov.tw",
            udn = "cabcy", eb = "cy" to "cy"),
        hylib("cycab", "嘉義縣公共圖書館", "南部", "https://lib.cycab.gov.tw",
            eb = "cyc" to "cyc"),
        Library("tnml", "臺南市立圖書館", "南部", Platform.CFM,
            "https://lib.tnml.tn.edu.tw/webpac", listOf("tw.tainan.tnpl.LoveReading"),
            "tnml", "tn" to "tn", note = "舊版查詢系統，直接讀取依基隆格式寫成、尚未實測"),
        hylib("ksml", "高雄市立圖書館", "南部", "https://webpacx.ksml.edu.tw",
            listOf("kaohsiung.hylib.library2"), "ksm", "ks" to "ks"),
        hylib("pthg", "屏東縣公共圖書館", "南部", "https://library.pthg.gov.tw",
            listOf("hyweb.mobilegip.hylib_pthg"), "ptclib", "pt" to "pt"),
        hylib("phlib", "澎湖縣公共圖書館", "離島", "https://webpac.phlib.nat.gov.tw",
            udn = "phhcc", eb = "ph" to "ph"),
        hylib("km", "金門縣公共圖書館", "離島", "https://webpacx.km.edu.tw",
            listOf("hyweb.mobilegip.hylib_kmccc", "kinmen.hylib.library2"), eb = "km" to "km"),
        Library("matsu", "連江縣公共圖書館", "離島", Platform.CFM,
            "https://matsucc.e2center.com.tw/webpac",
            note = "舊版查詢系統，直接讀取依基隆格式寫成、尚未實測", mainTitlePrefix = true),
        hylib("hccc","花蓮縣公共圖書館", "東部", "https://center.hccc.gov.tw",
            listOf("hccc.hylib.library"), "hlshcc", "hl" to "hl", note = "伺服器不穩定", slow = true),
        hylib("ttct", "臺東縣公共圖書館", "東部", "https://libraryx.ccl.ttct.edu.tw",
            listOf("library.ccl.ttct"), "ttct", "tt" to "tt"),
        Library("ntl", "國立臺灣圖書館", "國家級", Platform.NTL_CIS, "https://cis2.ntl.edu.tw"),
        Library("ncl", "國家圖書館", "國家級", Platform.PRIMO,
            "https://ncltw.primo.exlibrisgroup.com", udnCode = "ncl",
            linkTemplate = "https://ncltw.primo.exlibrisgroup.com/nde/search?query={q}&vid=886NCL_INST:LIB&lang=zh-tw",
            note = "閉架參考館，資料只能館內閱覽"),
        Library("ntu", "臺灣大學圖書館", "大學", Platform.PRIMO,
            "https://ntu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://ntu.primo.exlibrisgroup.com/nde/search?vid=886NTU_INST:886NTU_INST_NDE&tab=LibraryCatalog&search_scope=MyInstitution&lang=zh-tw&query={q}",
            note = UNI_NOTE),
        Library("nccu", "政治大學圖書館", "大學", Platform.PRIMO,
            "https://nccu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nccu.primo.exlibrisgroup.com/discovery/search?vid=886NCCU_INST:886NCCU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("ntnu", "臺灣師範大學圖書館", "大學", Platform.NTNU_HOLDING,
            "https://www.lib.ntnu.edu.tw", isUniversity = true,
            linkTemplate = "https://www.lib.ntnu.edu.tw/holding/doQuickSearch.jsp?newQuery=true&searchtype=X&search={q}"),
        Library("nthu", "清華大學圖書館", "大學", Platform.PRIMO,
            "https://nthu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nthu.primo.exlibrisgroup.com/discovery/search?vid=886UST_NTHU:886UST_NTHU&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("ncku", "成功大學圖書館", "大學", Platform.PRIMO,
            "https://ncku.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://ncku.primo.exlibrisgroup.com/discovery/search?vid=886NCKU_INST:886NCKU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("ncu", "中央大學圖書館", "大學", Platform.PRIMO,
            "https://ncu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://ncu.primo.exlibrisgroup.com/discovery/search?vid=886UST_NCU:886UST_NCU&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("nycu", "陽明交通大學圖書館", "大學", Platform.PRIMO,
            "https://nycu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nycu.primo.exlibrisgroup.com/discovery/search?vid=886UST_NYCU:886UST_NYCU&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("scu", "東吳大學圖書館", "大學", Platform.PRIMO,
            "https://uco-scu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://uco-scu.primo.exlibrisgroup.com/discovery/search?vid=886UCO_SCU:886SCU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("mcu", "銘傳大學圖書館", "大學", Platform.PRIMO,
            "https://uco-mcu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://uco-mcu.primo.exlibrisgroup.com/discovery/search?vid=886UCO_MCU:886MCU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("tku", "淡江大學圖書館", "大學", Platform.PRIMO,
            "https://uco-network.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://uco-network.primo.exlibrisgroup.com/discovery/search?vid=886UCO_TKU:886TKU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("cycu", "中原大學圖書館", "大學", Platform.PRIMO,
            "https://cycu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://cycu.primo.exlibrisgroup.com/discovery/search?vid=886CYCU_INST:886CYCU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("nchu", "中興大學圖書館", "大學", Platform.PRIMO,
            "https://nchu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nchu.primo.exlibrisgroup.com/discovery/search?vid=886NCHU_INST:886NCHU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("fcu", "逢甲大學圖書館", "大學", Platform.PRIMO,
            "https://fcu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://fcu.primo.exlibrisgroup.com/discovery/search?vid=886FCU_INST:886FCU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("nkust", "高雄科技大學圖書館", "大學", Platform.PRIMO,
            "https://nkust.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nkust.primo.exlibrisgroup.com/discovery/search?vid=886NKUST_INST:86NKUST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("nkuht", "高雄餐旅大學圖書館", "大學", Platform.PRIMO,
            "https://nkuht.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nkuht.primo.exlibrisgroup.com/discovery/search?vid=886NKUHT_INST:886NKUHT_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("nsysu", "中山大學圖書館", "大學", Platform.PRIMO,
            "https://nsysu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://nsysu.primo.exlibrisgroup.com/discovery/search?vid=886NSYSU_INST:886NSYSU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("ccu", "中正大學圖書館", "大學", Platform.PRIMO,
            "https://ccu.primo.exlibrisgroup.com", isUniversity = true,
            linkTemplate = "https://ccu.primo.exlibrisgroup.com/discovery/search?vid=886CCU_INST:886CCU_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE),
        Library("nhri", "國家衛生研究院圖書館", "研究機構", Platform.PRIMO,
            "https://nhri.primo.exlibrisgroup.com", isUniversity = false,
            linkTemplate = "https://nhri.primo.exlibrisgroup.com/discovery/search?vid=886NHRI_INST:886NHRI_INST&lang=zh-tw&query=any,contains,{q}",
            note = UNI_NOTE)
    )

    /** 華藝 iRead：館 id → 該館的子網域代碼（https://<代碼>.airitibooks.com）。來源：tw-ebook-mcp 的 libraries.json（2026-12-15）。 */
    val IREAD_CODES: Map<String, String> = mapOf(
        "tpml" to "tpml", "ntpc" to "tphcc", "typl" to "typl", "klccab" to "klccab", "hccg" to "hcccb",
        "hchcc" to "hchcc", "ilccb" to "ilccb", "taichung" to "libtc", "miaoli" to "libml", "nthcc" to "nthcc",
        "ylccb" to "ylccb", "chiayi" to "cabcy", "tnml" to "tnml", "ksml" to "ksml", "pthg" to "culturalpthg",
        "ttct" to "cclttct", "ntl" to "ntl", "ncl" to "ncl"
    )

    /** Pubu：館 id → /library/<代碼>。宜蘭縣、澎湖縣要登入才能搜尋，所以不列。 */
    val PUBU_CODES: Map<String, String> = mapOf("hchcc" to "HCHCC", "typl" to "TYRL", "miaoli" to "miaoli")

    val defaultSelection: Set<String> =
        ALL.map { it.id }.toSet() + EBOOK_CARD_IDS

    /** 會用到的 App 套件名稱（AndroidManifest 的 <queries> 也要列）。 */
    const val UDN_APP = "com.udn.dp.books.lib.android"
    const val EBOOKSERVICE_APP = "tw.ebookservice.voler"
    const val NLPI_READER_APP = "tw.edu.nlpi.reader"
}
