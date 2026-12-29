package tw.codedolphin.tls

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** 同時查多個館，每查完一館就回報一次。 */
class SearchEngine(private val scraper: WebScraper) {
    // 執行緒大多在等網路，不吃 CPU。48 個工作（43 館＋5 張電子書卡）要能同時開跑，
    // 否則排在後面的館要等前面的做完（以前只有 8 條，最慢的幾館會把後面的拖很久）。
    private val pool = Executors.newFixedThreadPool(64)
    /** 平台卡片要同時問很多館（iRead 18、udn 十幾、Pubu 3），另開一組執行緒，避免和各館查詢互相卡住。 */
    private val fan = Executors.newFixedThreadPool(40)
    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger(0)

    /** 每館最多顯示幾筆書目（畫面上可選 [RECORD_CHOICES]）。 */
    var maxRecords = DEFAULT_RECORDS

    /** 最近一次查詢的各來源耗時，給「紀錄」畫面看。 */
    @Volatile var timeline: SearchTimeline? = null
        private set

    fun cancel() {
        generation.incrementAndGet()
        timeline?.finish(wasStopped = true)
    }

    fun search(
        q: Query,
        libraries: List<Library>,
        ebookCards: Set<String>,
        onResult: (LibraryResult) -> Unit,
        onDone: () -> Unit
    ) {
        val gen = generation.incrementAndGet()
        timeline?.finish(wasStopped = true)
        val tl = SearchTimeline(q.text).also { timeline = it }
        val cards = EBOOK_CARDS.filter { it.id in ebookCards }
        val jobs = libraries.size + cards.size
        if (jobs == 0) {
            tl.finish(); onDone(); return
        }
        val left = AtomicInteger(jobs)
        fun deliver(r: LibraryResult) {
            main.post {
                if (gen != generation.get()) return@post
                onResult(r)
                if (left.decrementAndGet() == 0) { tl.finish(); onDone() }
            }
        }
        for (card in cards) pool.execute {
            if (gen != generation.get()) return@execute
            val entry = tl.begin(card.name)
            val result = (
                when (card.id) {
                    UDN_EBOOK_ID -> platformCard(tl, card, q, "udn 讀書館", Libraries.ALL.filter { it.udnCode != null }) {
                        EbookSources.udn(it.udnCode!!, q, 4)
                    }
                    EBS_EBOOK_ID -> cloudBooks(card, q, libraries)
                    IREAD_EBOOK_ID -> perLibraryCard(
                        tl, card, q, "iRead", libraries, Libraries.IREAD_CODES, IreadSource.searchUrl(q)
                    ) { lib, code -> IreadSource.search(q, code, lib.name, 3) }
                    PUBU_EBOOK_ID -> perLibraryCard(
                        tl, card, q, "Pubu", libraries, Libraries.PUBU_CODES, card.searchPageUrl(q)
                    ) { lib, code -> PubuSource.search(q, code, lib.name, 3) }
                    else -> nationalEbooks(q)
                }
            )
            tl.end(entry, result.error == null, result.error.orEmpty())
            deliver(result)
        }
        for (lib in libraries) pool.execute {
            if (gen != generation.get()) return@execute
            val entry = tl.begin(lib.name)
            val r = try {
                searchLibrary(lib, q)
            } catch (e: Throwable) {
                LibraryResult(lib, error = friendlyError(e), searchUrl = lib.searchPageUrl(q))
            }
            tl.end(entry, r.error == null, r.error ?: if (r.viaWebView) "API 不通（${r.apiError}），改用背景網頁讀取" else "")
            deliver(r)
        }
    }

    private fun nationalEbooks(q: Query): LibraryResult {
        val lib = NATIONAL_EBOOK
        return try {
            LibraryResult(lib, ebooks = EbookSources.nlpi(q), searchUrl = lib.searchPageUrl(q))
        } catch (e: Throwable) {
            LibraryResult(lib, error = friendlyError(e), searchUrl = lib.searchPageUrl(q))
        }
    }

    /** 同一個平台各館分別查，再合併成一本一筆，列出哪些館有。 */
    private fun platformCard(
        tl: SearchTimeline, card: Library, q: Query, platform: String, libs: List<Library>, one: (Library) -> List<EbookItem>
    ): LibraryResult {
        val futures = libs.map { lib -> lib to fan.submit<List<EbookItem>> { tl.track("${card.name.substringBefore("（")}｜${lib.name}", sub = true) { one(lib) } } }
        val ok = mutableListOf<Pair<String, List<EbookItem>>>()
        val failed = mutableListOf<String>()
        for ((lib, f) in futures) {
            try {
                ok += lib.name to f.get(40, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: Throwable) {
                f.cancel(true)
                failed += lib.name
            }
        }
        val items = EbookSources.aggregate(platform, ok)
        val errors = if (failed.isEmpty()) emptyList() else listOf("${failed.size} 館查詢失敗：${failed.joinToString("、")}")
        return if (ok.isEmpty() && failed.isNotEmpty())
            LibraryResult(card, error = "各館都查詢失敗", searchUrl = card.searchPageUrl(q))
        else LibraryResult(card, ebooks = items, ebookErrors = errors, searchUrl = card.searchPageUrl(q))
    }

    /**
     * 有合作名單的平台（iRead、Pubu）：只查勾選的館裡有這個平台代碼的；勾選的館都沒有時，查全部有代碼的館。
     * 各館分別查，合併成一本一筆。
     */
    private fun perLibraryCard(
        tl: SearchTimeline, card: Library, q: Query, platform: String, selected: List<Library>, codes: Map<String, String>,
        searchUrl: String, one: (Library, String) -> List<EbookItem>
    ): LibraryResult {
        val libs = selected.filter { it.id in codes }.ifEmpty { Libraries.ALL.filter { it.id in codes } }
        return platformCard(tl, card, q, platform, libs) { one(it, codes.getValue(it.id)) }.copy(searchUrl = searchUrl)
    }

    /**
     * 台灣雲端書庫是各縣市共用的計次書庫：用哪一館的代碼查，結果都一樣（實測 22 館同一批書）。
     * 所以只查一次，書頁連到使用者勾選的第一個有雲端書庫的館。
     */
    private fun cloudBooks(card: Library, q: Query, selected: List<Library>): LibraryResult {
        val all = Libraries.ALL.filter { it.ebookService != null }
        val home = selected.firstOrNull { it.ebookService != null } ?: all.first()
        return try {
            val items = EbookSources.ebookService(home.ebookService!!, q, 8).map {
                it.copy(availability = "計次借閱不用排隊。連到${home.name}的入口，${all.size} 個縣市館的借書證都能借")
            }
            LibraryResult(card, ebooks = items, searchUrl = card.searchPageUrl(q))
        } catch (e: Throwable) {
            LibraryResult(card, error = friendlyError(e), searchUrl = card.searchPageUrl(q))
        }
    }

    private fun searchLibrary(lib: Library, q: Query): LibraryResult {
        val searchUrl = lib.searchPageUrl(q)
        var records: List<Record> = emptyList()
        var total: Int? = null
        var error: String? = null
        var viaWeb = false
        var apiError: String? = null

        /** 直接讀取失敗時退回背景網頁讀取；記下 API 為什麼失敗、白花了多久，畫面和「紀錄」會顯示。 */
        fun fallbackToWeb(apiErr: Throwable, startedAt: Long) {
            apiError = friendlyError(apiErr).take(100) +
                String.format(java.util.Locale.US, "，白花 %.1f 秒", (System.currentTimeMillis() - startedAt) / 1000.0)
            try {
                val (t, r) = WebSource(lib, scraper).search(q, maxRecords)
                total = t; records = r; viaWeb = true
            } catch (e2: Throwable) {
                error = friendlyError(apiErr)
            }
        }

        when (lib.platform) {
            Platform.HYLIB -> {
                val t0 = System.currentTimeMillis()
                try {
                    val (t, r) = HyLibSource(lib).search(q, maxRecords)
                    total = t; records = r
                } catch (e: Throwable) {
                    fallbackToWeb(e, t0) // API 不通時改用背景網頁讀取
                }
            }
            Platform.MIRACLE_RWD, Platform.CFM -> if (lib.id == "ntpc") {
                val t0 = System.currentTimeMillis()
                try {
                    // 新北：直接呼叫官網的搜尋 API，逐冊狀態再讀書目頁
                    val (t, r) = retryOnce { NtpcSource(lib, WebSource(lib, scraper)).search(q, maxRecords) }
                    total = t; records = r
                } catch (e: Throwable) {
                    fallbackToWeb(e, t0)
                }
            } else if (lib.platform == Platform.CFM) {
                val t0 = System.currentTimeMillis()
                try {
                    // 舊版 CFM 系統：頁面是伺服器產生的 HTML，直接讀，不開背景網頁
                    val (t, r) = retryOnce { CfmSource(lib).search(q, maxRecords) }
                    total = t; records = r
                } catch (e: Throwable) {
                    fallbackToWeb(e, t0)
                }
            } else {
                try {
                    val (t, r) = WebSource(lib, scraper).search(q, maxRecords)
                    total = t; records = r; viaWeb = true
                } catch (e: Throwable) {
                    error = friendlyError(e)
                }
            }
            Platform.NTL_CIS -> {
                try {
                    val (t, r) = retryOnce { NtlSource(lib).search(q, maxRecords) }
                    total = t; records = r
                } catch (e: Throwable) {
                    error = friendlyError(e)
                }
            }
            Platform.NTNU_HOLDING -> {
                try {
                    val (t, r) = retryOnce { NtnuSource(lib).search(q, maxRecords) }
                    total = t; records = r
                } catch (e: Throwable) {
                    error = friendlyError(e)
                }
            }
            Platform.PRIMO -> {
                try {
                    val cfg = PrimoSource.CONFIGS[lib.id] ?: throw IllegalStateException("沒有設定 Primo 參數")
                    val (t, r) = retryOnce { PrimoSource(lib, cfg).search(q, maxRecords) }
                    total = t; records = r
                } catch (e: Throwable) {
                    error = friendlyError(e)
                }
            }
            Platform.LINK_ONLY -> Unit
        }

        // 電子書（udn、雲端書庫、iRead、Pubu）都改在各自的平台卡片，這裡只放館藏

        // 各館 ISBN 寫法不同，統一在這裡整理（唯一的出口）
        records = records.map { it.copy(isbns = Isbn.all(it.isbn), isbn = Isbn.normalize(it.isbn), isMedia = it.isMedia || MediaKind.fromText(it.title, it.author)) }

        return LibraryResult(
            library = lib, records = records, totalHits = total,
            error = error, searchUrl = searchUrl,
            linkOnly = lib.platform == Platform.LINK_ONLY, viaWebView = viaWeb, apiError = apiError
        )
    }

    companion object {
        val RECORD_CHOICES = listOf(3, 10, 20)
        const val DEFAULT_RECORDS = 10

        /** 國資圖電子書服務平台，當成一張獨立的卡片。 */
        val NATIONAL_EBOOK = Library(
            NLPI_EBOOK_ID, "國資圖電子書（全國讀者）", "電子書", Platform.LINK_ONLY,
            "https://ebook.nlpi.edu.tw", listOf(Libraries.NLPI_READER_APP),
            linkTemplate = "https://ebook.nlpi.edu.tw/search?searchField=FullText&searchInput={q}"
        )
        val UDN_EBOOK = Library(
            UDN_EBOOK_ID, "udn 讀書館（各館彙整）", "電子書", Platform.LINK_ONLY,
            "https://reading.udn.com", listOf(Libraries.UDN_APP),
            note = "用該館的借書證借"
        )
        val EBS_EBOOK = Library(
            EBS_EBOOK_ID, "台灣雲端書庫（各館彙整）", "電子書", Platform.LINK_ONLY,
            "https://www.ebookservice.tw", listOf(Libraries.EBOOKSERVICE_APP),
            note = "各縣市共用，計次借閱"
        )
        val IREAD_EBOOK = Library(
            IREAD_EBOOK_ID, "iRead 華藝電子書（各館彙整）", "電子書", Platform.LINK_ONLY,
            IreadSource.BASE, emptyList(),
            note = "用該館的借書證借；網站連結先開${IreadSource.HOME_LIBRARY}的入口"
        )
        val PUBU_EBOOK = Library(
            PUBU_EBOOK_ID, "Pubu 電子書（各館彙整）", "電子書", Platform.LINK_ONLY,
            "https://www.pubu.com.tw", emptyList(),
            linkTemplate = "https://www.pubu.com.tw/search?kw={q}",
            note = "只查有開放免登入搜尋的館（新竹縣、桃園市、苗栗縣）；宜蘭縣、澎湖縣要登入"
        )
        val EBOOK_CARDS = listOf(NATIONAL_EBOOK, UDN_EBOOK, EBS_EBOOK, IREAD_EBOOK, PUBU_EBOOK)
    }
}
