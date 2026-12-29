package tw.codedolphin.tls

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/** 書卡上的書名和它的來源（畫面標「書名：[source]」）。 */
data class CardTitle(val text: String, val source: String)

/**
 * 書卡的書店資料載入。
 * 書名：先三民，三民明確沒有這本才用博客來。封面：三民和各館都沒圖時，才問博客來（[loadBooksCover]）。
 * 博客來查一次同時拿到書名和封面，兩邊共用同一個佇列，同一本不會查兩次。
 * 查到的存在手機上，同一個 ISBN 不重查；「沒有」只記在這次執行期間（之後可能上架）。
 * 查詢失敗 5 分鐘內不再試。三民同時最多兩個請求；博客來一次一頁，要求驗證就整個停 30 分鐘。
 * 所有欄位只在主執行緒碰，公開的函式只能在主執行緒呼叫。
 */
object TitleLoader {
    private const val SANMIN = "三民"
    const val BOOKS = "博客來"
    private const val ASKING = "三民沒有，正在問博客來"
    /** 來源 → 存檔名稱，順序就是優先順序。 */
    private val PREFS = linkedMapOf(SANMIN to "sanmin_titles_v1", BOOKS to "books_titles_v2")
    private const val COVER_PREFS = "books_covers_v2"
    private const val RETRY_AFTER_MS = 5 * 60 * 1000L
    private const val BLOCKED_MS = 30 * 60 * 1000L
    private const val BOOKS_GAP_MS = 1000L

    private class Waiter(val view: TextView, val onNote: (String) -> Unit, val onTitle: (CardTitle) -> Unit)
    private class CoverWaiter(val view: View, val onCover: (String) -> Unit)

    private val known = HashMap<String, CardTitle>()
    private val notInSanmin = HashSet<String>()
    /** 博客來沒有可用結果的 ISBN → 畫面上的說明（沒有這本，或只有套書）。 */
    private val notInBooks = HashMap<String, String>()
    /** 這次執行期間博客來讀到的書名；三民確定沒有這本時才拿來用（那時才存到手機上）。 */
    private val booksTitles = HashMap<String, String>()
    private val booksCovers = HashMap<String, String>()
    private val sanminFailed = HashMap<String, Long>()
    private val booksFailed = HashMap<String, Long>()
    private var booksBlockedAt: Long? = null
    private val waiting = HashMap<String, MutableList<Waiter>>()
    private val coverWaiting = HashMap<String, MutableList<CoverWaiter>>()
    /** 已經排進博客來佇列、還沒查完的 ISBN。 */
    private val booksQueued = HashSet<String>()
    private val sanminPool = Executors.newFixedThreadPool(2)
    private val booksPool = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** 已經知道的書店書名；不知道或書店都沒有回 null。 */
    fun cached(context: Context, isbn: String): CardTitle? {
        known[isbn]?.let { return it }
        for ((source, file) in PREFS) {
            val text = context.getSharedPreferences(file, Context.MODE_PRIVATE).getString(isbn, null) ?: continue
            return CardTitle(text, source).also { known[isbn] = it }
        }
        return null
    }

    /** 已經知道的博客來封面網址；不知道回 null。 */
    fun cachedBooksCover(context: Context, isbn: String): String? =
        booksCovers[isbn] ?: context.getSharedPreferences(COVER_PREFS, Context.MODE_PRIVATE).getString(isbn, null)?.also { booksCovers[isbn] = it }

    /**
     * 查到書名時呼叫 [onTitle]；查不到就保留畫面原本的書名，博客來那一步的原因用 [onNote] 回報。
     * 已經知道的結果在這次呼叫裡同步回報，畫面重畫不會閃。
     */
    fun load(view: TextView, isbn: String, scraper: WebScraper, onNote: (String) -> Unit, onTitle: (CardTitle) -> Unit) {
        view.tag = isbn
        cached(view.context, isbn)?.let { onTitle(it); return }
        val waiter = Waiter(view, onNote, onTitle)
        waiting[isbn]?.let {
            it += waiter
            if (isbn in notInSanmin) onNote(ASKING)
            return
        }
        if (isbn !in notInSanmin && recent(sanminFailed[isbn], RETRY_AFTER_MS)) return
        waiting[isbn] = mutableListOf(waiter)
        val app = view.context.applicationContext
        if (isbn in notInSanmin) askBooks(app, isbn, scraper) else askSanmin(app, isbn, scraper)
    }

    /**
     * 其他來源都沒圖時用：問博客來有沒有這本的封面，有就呼叫 [onCover]（那時 [view] 已不在畫面上就不叫）。
     * 沒有、被擋、剛失敗都不呼叫。
     */
    fun loadBooksCover(view: View, isbn: String, scraper: WebScraper, onCover: (String) -> Unit) {
        cachedBooksCover(view.context, isbn)?.let { onCover(it); return }
        if (isbn in booksTitles || booksNote(isbn) != null) return // 查過了沒有封面，或現在不能問
        coverWaiting.getOrPut(isbn) { mutableListOf() } += CoverWaiter(view, onCover)
        enqueueBooks(view.context.applicationContext, isbn, scraper)
    }

    /** 畫面上還有卡片在等這本書的書名；換了關鍵字之後，上一輪排隊中的書就不用查了。 */
    private fun wanted(isbn: String) = waiting[isbn]?.any { it.view.tag == isbn && it.view.isAttachedToWindow } == true

    private fun coverWanted(isbn: String) = coverWaiting[isbn]?.any { it.view.isAttachedToWindow } == true

    /** 從背景執行緒到主執行緒問一件事（主執行緒正在畫畫面時會等它畫完，卡片那時已經在畫面上）。 */
    private fun <T> onMain(ask: () -> T): T = FutureTask(ask).also { main.post(it) }.get()

    private fun askSanmin(app: Context, isbn: String, scraper: WebScraper) = sanminPool.execute {
        if (!onMain { wanted(isbn) }) { main.post { waiting.remove(isbn) }; return@execute }
        val title = try {
            SanminTitles.parse(HttpSession().get(SanminTitles.searchUrl(isbn), timeoutMs = 10000))
        } catch (e: Exception) {
            android.util.Log.w("TitleLoader", "sanmin $isbn ${e.javaClass.simpleName}")
            null
        }
        main.post {
            when {
                title == null -> { sanminFailed[isbn] = System.currentTimeMillis(); waiting.remove(isbn) }
                title.isEmpty() -> { notInSanmin += isbn; askBooks(app, isbn, scraper) }
                else -> found(app, isbn, CardTitle(title, SANMIN))
            }
        }
    }

    /** 三民沒有這本：博客來已經讀過就直接用；不能問（已知沒有、剛失敗、正在要求驗證）就回報原因；否則排隊。 */
    private fun askBooks(app: Context, isbn: String, scraper: WebScraper) {
        booksTitles[isbn]?.let { found(app, isbn, CardTitle(it, BOOKS)); return }
        booksNote(isbn)?.let { settle(isbn, it); return }
        waiting[isbn]?.forEach { if (it.view.tag == isbn) it.onNote(ASKING) }
        enqueueBooks(app, isbn, scraper)
    }

    private fun enqueueBooks(app: Context, isbn: String, scraper: WebScraper) {
        if (!booksQueued.add(isbn)) return
        booksPool.execute {
            // 排隊期間可能已經有結果、前一本遇到驗證，或使用者換了關鍵字：開網頁前再問一次
            val skip = onMain { isbn in booksTitles || booksNote(isbn) != null || !(wanted(isbn) || coverWanted(isbn)) }
            val outcome = if (skip) null else fetchBooks(isbn, scraper, null).first
            main.post {
                booksQueued -= isbn
                if (outcome != null) record(app, isbn, outcome)
                deliverBooks(app, isbn)
            }
            if (outcome != null) Thread.sleep(BOOKS_GAP_MS)
        }
    }

    /**
     * 使用者按「看博客來」：在 [stage] 上當場查這一本，不管之前失敗或停問。
     * 結束時回報結果，和網頁讀到的原始內容（看不懂頁面時用來查原因）。
     */
    fun watchBooks(context: Context, isbn: String, scraper: WebScraper, stage: WebStage, onDone: (BooksTitles.Outcome, String?) -> Unit) {
        val app = context.applicationContext
        Thread {
            val (outcome, raw) = fetchBooks(isbn, scraper, stage)
            main.post {
                if (stage.closed) return@post // 中途關掉，不是查詢失敗
                // 讀到博客來的正常頁面才算不擋了；逾時、看不懂不能證明
                if (outcome !is BooksTitles.Outcome.Blocked && outcome !is BooksTitles.Outcome.Unknown) booksBlockedAt = null
                record(app, isbn, outcome)
                deliverBooks(app, isbn)
                onDone(outcome, raw)
            }
        }.start()
    }

    private fun fetchBooks(isbn: String, scraper: WebScraper, stage: WebStage?): Pair<BooksTitles.Outcome, String?> = try {
        val raw = scraper.extract(BooksTitles.searchUrl(isbn), BooksTitles.JS, 15000, onHttpError = BooksTitles::onHttpError, quick = true, stage = stage)
        BooksTitles.parse(raw) to raw
    } catch (e: Exception) {
        android.util.Log.w("TitleLoader", "books $isbn ${e.javaClass.simpleName}")
        BooksTitles.Outcome.Unknown to null
    }

    private fun record(app: Context, isbn: String, outcome: BooksTitles.Outcome) {
        when (outcome) {
            is BooksTitles.Outcome.Found -> {
                booksTitles[isbn] = outcome.title
                if (outcome.cover != null) {
                    booksCovers[isbn] = outcome.cover
                    app.getSharedPreferences(COVER_PREFS, Context.MODE_PRIVATE).edit().putString(isbn, outcome.cover).apply()
                }
            }
            BooksTitles.Outcome.NotFound -> notInBooks[isbn] = "三民、博客來都沒有"
            BooksTitles.Outcome.SetOnly -> notInBooks[isbn] = "三民沒有，博客來只有套書"
            BooksTitles.Outcome.Blocked -> booksBlockedAt = System.currentTimeMillis()
            BooksTitles.Outcome.Unknown -> booksFailed[isbn] = System.currentTimeMillis()
        }
    }

    /** 博客來查完（或決定不查）之後，把目前知道的交給等待的卡片。書名只在三民確定沒有這本時才用博客來的。 */
    private fun deliverBooks(app: Context, isbn: String) {
        if (isbn in notInSanmin) {
            val title = booksTitles[isbn]
            if (title != null) found(app, isbn, CardTitle(title, BOOKS))
            else if (isbn in waiting) settle(isbn, booksNote(isbn).orEmpty())
        }
        val cover = booksCovers[isbn]
        coverWaiting.remove(isbn)?.forEach { if (cover != null && it.view.isAttachedToWindow) it.onCover(cover) }
    }

    private fun booksNote(isbn: String): String? = when {
        isbn in notInBooks -> notInBooks[isbn]
        recent(booksBlockedAt, BLOCKED_MS) -> "三民沒有，博客來要求驗證"
        recent(booksFailed[isbn], RETRY_AFTER_MS) -> "三民沒有，博客來讀取失敗"
        else -> null
    }

    private fun found(app: Context, isbn: String, title: CardTitle) {
        known[isbn] = title
        app.getSharedPreferences(PREFS.getValue(title.source), Context.MODE_PRIVATE).edit().putString(isbn, title.text).apply()
        waiting.remove(isbn)?.forEach { if (it.view.tag == isbn) it.onTitle(title) }
    }

    private fun settle(isbn: String, note: String) {
        waiting.remove(isbn)?.forEach { if (it.view.tag == isbn && note.isNotEmpty()) it.onNote(note) }
    }

    private fun recent(at: Long?, within: Long) = at != null && System.currentTimeMillis() - at < within
}
