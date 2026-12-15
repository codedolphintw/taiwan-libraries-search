package tw.codedolphin.tls

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** 同時查多個館，每查完一館就回報一次。 */
class SearchEngine(private val scraper: WebScraper) {
    private val pool = Executors.newFixedThreadPool(8)
    /** 平台卡片要同時問很多館，另開一組執行緒，避免和各館查詢互相卡住。 */
    private val fan = Executors.newFixedThreadPool(12)
    private val main = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger(0)

    var maxRecords = 3

    fun cancel() {
        generation.incrementAndGet()
    }

    fun search(
        q: Query,
        libraries: List<Library>,
        ebookCards: Set<String>,
        onResult: (LibraryResult) -> Unit,
        onDone: () -> Unit
    ) {
        val gen = generation.incrementAndGet()
        val cards = EBOOK_CARDS.filter { it.id in ebookCards }
        val jobs = libraries.size + cards.size
        if (jobs == 0) {
            onDone(); return
        }
        val left = AtomicInteger(jobs)
        fun deliver(r: LibraryResult) {
            main.post {
                if (gen != generation.get()) return@post
                onResult(r)
                if (left.decrementAndGet() == 0) onDone()
            }
        }
        for (card in cards) pool.execute {
            if (gen != generation.get()) return@execute
            deliver(
                when (card.id) {
                    UDN_EBOOK_ID -> platformCard(card, q, "udn 讀書館", Libraries.ALL.filter { it.udnCode != null }) {
                        EbookSources.udn(it.udnCode!!, q, 4)
                    }
                    EBS_EBOOK_ID -> cloudBooks(card, q, libraries)
                    IREAD_EBOOK_ID -> try {
                        LibraryResult(card, ebooks = IreadSource.search(q), searchUrl = IreadSource.searchUrl(q))
                    } catch (e: Throwable) {
                        LibraryResult(card, error = friendlyError(e), searchUrl = IreadSource.searchUrl(q))
                    }
                    PUBU_EBOOK_ID -> LibraryResult(
                        card, searchUrl = card.searchPageUrl(q), ebooks = listOf(
                            EbookItem(
                                platform = "Pubu", title = "在 Pubu 查「${q.text}」", url = card.searchPageUrl(q),
                                availability = "Pubu 擋自動查詢，請點開看", available = null
                            )
                        )
                    )
                    HYREAD_EBOOK_ID -> hyreadCard(card, q, libraries)
                    else -> nationalEbooks(q)
                }
            )
        }
        for (lib in libraries) pool.execute {
            if (gen != generation.get()) return@execute
            val r = try {
                searchLibrary(lib, q)
            } catch (e: Throwable) {
                LibraryResult(lib, error = friendlyError(e), searchUrl = lib.searchPageUrl(q))
            }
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

    /**
     * HyRead 有 Cloudflare 擋自動查詢，查不到結果，
     * 所以列出每個館的 HyRead 搜尋連結，按了直接看那館有沒有。
     */
    private fun hyreadCard(card: Library, q: Query, selected: List<Library>): LibraryResult {
        val libs = selected.filter { it.hyreadSub != null }.ifEmpty { Libraries.ALL.filter { it.hyreadSub != null } }
        val holders = libs.map { EbookHolder(it.name, "點開看這館的 HyRead", null, it.hyreadSearchUrl(q)!!) }
        val item = EbookItem(
            platform = "HyRead", title = "在 HyRead 查「${q.text}」", url = holders.first().url,
            availability = "HyRead 擋自動查詢，請點開各館連結", available = null,
            appPackages = listOf(Libraries.HYREAD_APP), holders = holders
        )
        return LibraryResult(card, ebooks = listOf(item), searchUrl = holders.first().url)
    }

    /** 同一個平台各館分別查，再合併成一本一筆，列出哪些館有。 */
    private fun platformCard(
        card: Library, q: Query, platform: String, libs: List<Library>, one: (Library) -> List<EbookItem>
    ): LibraryResult {
        val futures = libs.map { lib -> lib to fan.submit<List<EbookItem>> { one(lib) } }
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

        when (lib.platform) {
            Platform.HYLIB -> {
                try {
                    val (t, r) = HyLibSource(lib).search(q, maxRecords)
                    total = t; records = r
                } catch (e: Throwable) {
                    // API 不通時改用背景網頁讀取
                    try {
                        val (t, r) = WebSource(lib, scraper).search(q, maxRecords)
                        total = t; records = r; viaWeb = true
                    } catch (e2: Throwable) {
                        error = friendlyError(e)
                    }
                }
            }
            Platform.MIRACLE_RWD, Platform.CFM -> if (lib.id == "ntpc") {
                try {
                    // 新北：直接呼叫官網的搜尋 API，逐冊狀態再讀書目頁
                    val (t, r) = NtpcSource(lib, WebSource(lib, scraper)).search(q, maxRecords)
                    total = t; records = r
                } catch (e: Throwable) {
                    try {
                        val (t, r) = WebSource(lib, scraper).search(q, maxRecords)
                        total = t; records = r; viaWeb = true
                    } catch (e2: Throwable) {
                        error = friendlyError(e)
                    }
                }
            } else if (lib.platform == Platform.CFM) {
                try {
                    // 舊版 CFM 系統：頁面是伺服器產生的 HTML，直接讀，不開背景網頁
                    val (t, r) = CfmSource(lib).search(q, maxRecords)
                    total = t; records = r
                } catch (e: Throwable) {
                    try {
                        val (t, r) = WebSource(lib, scraper).search(q, maxRecords)
                        total = t; records = r; viaWeb = true
                    } catch (e2: Throwable) {
                        error = friendlyError(e)
                    }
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
                    val (t, r) = NtlSource(lib).search(q, maxRecords)
                    total = t; records = r
                } catch (e: Throwable) {
                    error = friendlyError(e)
                }
            }
            Platform.PRIMO -> {
                try {
                    val cfg = PrimoSource.CONFIGS[lib.id] ?: throw IllegalStateException("沒有設定 Primo 參數")
                    val (t, r) = PrimoSource(lib, cfg).search(q, maxRecords)
                    total = t; records = r
                } catch (e: Throwable) {
                    error = friendlyError(e)
                }
            }
            Platform.LINK_ONLY -> Unit
        }

        // 電子書（udn、雲端書庫、HyRead）都改在各自的平台卡片，這裡只放館藏

        return LibraryResult(
            library = lib, records = records, totalHits = total,
            error = error, searchUrl = searchUrl,
            linkOnly = lib.platform == Platform.LINK_ONLY, viaWebView = viaWeb
        )
    }

    companion object {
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
            IREAD_EBOOK_ID, "iRead 華藝電子書", "電子書", Platform.LINK_ONLY,
            IreadSource.BASE, emptyList(),
            note = "連到${IreadSource.HOME_LIBRARY}的入口"
        )
        val PUBU_EBOOK = Library(
            PUBU_EBOOK_ID, "Pubu 電子書", "電子書", Platform.LINK_ONLY,
            "https://www.pubu.com.tw", emptyList(),
            linkTemplate = "https://www.pubu.com.tw/search?kw={q}",
            note = "只能開網站查詢"
        )
        val HYREAD_EBOOK = Library(
            HYREAD_EBOOK_ID, "HyRead 電子書（各館連結）", "電子書", Platform.LINK_ONLY,
            "https://www.hyread.com.tw", listOf(Libraries.HYREAD_APP),
            note = "擋自動查詢，列出你勾選各館的搜尋連結"
        )
        val EBOOK_CARDS = listOf(NATIONAL_EBOOK, UDN_EBOOK, EBS_EBOOK, IREAD_EBOOK, PUBU_EBOOK, HYREAD_EBOOK)
    }
}
