package tw.codedolphin.tls

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * 書卡的三民書名載入。查到的存在手機上，同一個 ISBN 不重查；「三民沒有」只記在這次執行期間（之後可能上架）。
 * 查詢失敗 5 分鐘內不再試。同時最多兩個請求，避免對三民送太快。
 * [cached]、[load] 只能在主執行緒呼叫。
 */
object TitleLoader {
    private const val PREFS = "sanmin_titles_v1"
    private const val RETRY_AFTER_MS = 5 * 60 * 1000L
    private val known = HashMap<String, String>() // ISBN → 書名；空字串 = 三民沒有
    private val failed = HashMap<String, Long>()
    private val waiting = HashMap<String, MutableList<(String) -> Unit>>()
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    /** 已經知道的三民書名；不知道或三民沒有回 null。 */
    fun cached(context: Context, isbn: String): String? =
        (known[isbn] ?: prefs(context).getString(isbn, null)?.also { known[isbn] = it })?.ifEmpty { null }

    /** 查到書名時呼叫 [onTitle]（已知的在這次呼叫裡同步完成）；沒有或查詢失敗就不呼叫，畫面保留原本的書名。 */
    fun load(view: TextView, isbn: String, onTitle: (String) -> Unit) {
        view.tag = isbn
        cached(view.context, isbn)?.let { onTitle(it); return }
        if (isbn in known || failed[isbn]?.let { System.currentTimeMillis() - it < RETRY_AFTER_MS } == true) return
        val first = isbn !in waiting
        waiting.getOrPut(isbn) { mutableListOf() } += { title -> if (view.tag == isbn) onTitle(title) }
        if (!first) return
        val app = view.context.applicationContext
        pool.execute {
            val title = try {
                SanminTitles.parse(HttpSession().get(SanminTitles.searchUrl(isbn), timeoutMs = 10000))
            } catch (e: Exception) {
                android.util.Log.w("TitleLoader", "$isbn ${e.javaClass.simpleName}")
                null
            }
            main.post {
                val callbacks = waiting.remove(isbn).orEmpty()
                if (title == null) {
                    failed[isbn] = System.currentTimeMillis()
                } else {
                    known[isbn] = title
                    if (title.isNotEmpty()) {
                        prefs(app).edit().putString(isbn, title).apply()
                        callbacks.forEach { it(title) }
                    }
                }
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
