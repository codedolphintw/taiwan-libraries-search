package tw.codedolphin.tls

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 書卡封面載入：依序試候選網址，第一張載得到、解得開、夠大的就顯示；全部失敗就把圖隱藏（卡片回到沒有圖的樣子）。
 * 載過的圖留在記憶體快取，畫面重畫時同步貼上，不會閃。失敗的網址 5 分鐘內不再試（斷網一下不該讓整個執行期間都沒圖）。
 */
object CoverLoader {
    private const val MAX_BYTES = 3 * 1024 * 1024
    private const val TARGET_PX = 480 // 顯示框約 72x100dp，解到長邊 480px 內已夠清楚
    private const val MIN_PX = 80 // 比這小的多半是占位小圖或縮圖，當作沒圖

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val failed = ConcurrentHashMap<String, Long>() // 網址 → 失敗時間
    private const val RETRY_AFTER_MS = 5 * 60 * 1000L
    private val waiting = HashMap<String, MutableList<() -> Unit>>() // 只在主執行緒碰
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    /**
     * 把 [urls] 裡第一張可用的圖貼到 [view]（貼上時呼叫 [onShown]，帶實際用的網址）；
     * 全部都不能用時呼叫 [onNone]。快取裡有圖、或網址已知失敗時，兩個回呼都在這次呼叫裡同步完成（畫面重畫不會閃、不會跳）。
     */
    fun load(view: ImageView, urls: List<String>, onNone: () -> Unit = {}, onShown: (String) -> Unit = {}) {
        view.tag = urls
        next(view, urls, 0, onShown, onNone)
    }

    private fun next(view: ImageView, urls: List<String>, from: Int, onShown: (String) -> Unit, onNone: () -> Unit) {
        var i = from
        while (i < urls.size) {
            val url = urls[i]
            if (recentlyFailed(url)) { i++; continue }
            cache.get(url)?.let { show(view, it); onShown(url); return }
            // 搜尋途中畫面會重畫很多次：同一個網址只下載一次，其他要用它的 view 等結果出來再各自接著處理
            val first = waiting[url] == null
            val at = i
            waiting.getOrPut(url) { mutableListOf() } += { if (view.tag === urls) next(view, urls, at, onShown, onNone) }
            if (first) pool.execute {
                val bmp = try { fetch(url) } catch (e: Exception) { null }
                main.post {
                    if (bmp == null) failed[url] = System.currentTimeMillis() else cache.put(url, bmp)
                    waiting.remove(url)?.forEach { it() }
                }
            }
            return
        }
        onNone()
    }

    private fun recentlyFailed(url: String): Boolean = failed[url]?.let { System.currentTimeMillis() - it < RETRY_AFTER_MS } ?: false

    private fun show(view: ImageView, bmp: Bitmap) {
        view.setImageBitmap(bmp)
        view.visibility = android.view.View.VISIBLE
    }

    /** 下載並縮小解碼；不是圖、太大、太小都回 null。 */
    private fun fetch(url: String): Bitmap? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36")
            if (conn.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            }
            val bytes = out.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth < MIN_PX || bounds.outHeight < MIN_PX) return null
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sampleSize(maxOf(bounds.outWidth, bounds.outHeight))
            })
        } finally {
            conn.disconnect()
        }
    }

    internal fun sampleSize(longSide: Int): Int {
        var s = 1
        while (longSide / (s * 2) >= TARGET_PX) s *= 2
        return s
    }

}
