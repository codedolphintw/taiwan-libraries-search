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
 * 書卡封面載入：依序試候選網址，第一張載得到、解得開、夠大的就顯示；全部失敗就回報每個網址失敗的原因（畫面顯示 [NO IMAGE] 和原因）。
 * 載過的圖留在記憶體快取，畫面重畫時同步貼上，不會閃；也存一份在手機的快取資料夾（最多 50 MB），重開 App 不用重抓。失敗的網址 5 分鐘內不再試（斷網一下不該讓整個執行期間都沒圖）。
 */
object CoverLoader {
    private const val MAX_BYTES = 3 * 1024 * 1024
    private const val TARGET_PX = 480 // 顯示框約 72x100dp，解到長邊 480px 內已夠清楚
    private const val MIN_PX = 80 // 比這小的多半是占位小圖或縮圖，當作沒圖
    private const val DISK_BYTES = 50L * 1024 * 1024
    @Volatile private var disk: DiskCache? = null

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private class Failure(val at: Long, val reason: String)
    private class CoverFailure(msg: String) : Exception(msg)
    private val failed = ConcurrentHashMap<String, Failure>() // 網址 → 失敗時間和原因
    private const val RETRY_AFTER_MS = 5 * 60 * 1000L
    private val waiting = HashMap<String, MutableList<() -> Unit>>() // 只在主執行緒碰
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    /**
     * 把 [urls] 裡第一張可用的圖貼到 [view]（貼上時呼叫 [onShown]，帶實際用的網址）；
     * 全部都不能用時呼叫 [onNone]，帶每個網址失敗的原因（網址 to 原因）。
     * 快取裡有圖、或網址已知失敗時，兩個回呼都在這次呼叫裡同步完成（畫面重畫不會閃、不會跳）。
     */
    fun load(view: ImageView, urls: List<String>, onNone: (List<Pair<String, String>>) -> Unit = {}, onShown: (String) -> Unit = {}) {
        view.tag = urls
        next(view, urls, 0, onShown, onNone)
    }

    private fun next(view: ImageView, urls: List<String>, from: Int, onShown: (String) -> Unit, onNone: (List<Pair<String, String>>) -> Unit) {
        var i = from
        while (i < urls.size) {
            val url = urls[i]
            if (recentlyFailed(url)) { i++; continue }
            cache.get(url)?.let { show(view, it); onShown(url); return }
            // 搜尋途中畫面會重畫很多次：同一個網址只下載一次，其他要用它的 view 等結果出來再各自接著處理
            val first = waiting[url] == null
            val at = i
            waiting.getOrPut(url) { mutableListOf() } += { if (view.tag === urls) next(view, urls, at, onShown, onNone) }
            val store = disk ?: DiskCache(java.io.File(view.context.cacheDir, "covers"), DISK_BYTES).also { disk = it }
            if (first) pool.execute {
                var bmp: Bitmap? = null
                var why = ""
                try { bmp = fetch(url, store) } catch (e: CoverFailure) { why = e.message.orEmpty() } catch (e: Exception) { why = friendlyError(e).take(40) }
                main.post {
                    if (bmp == null) failed[url] = Failure(System.currentTimeMillis(), why) else cache.put(url, bmp!!)
                    waiting.remove(url)?.forEach { it() }
                }
            }
            return
        }
        onNone(urls.map { it to (failed[it]?.reason ?: "") })
    }

    private fun recentlyFailed(url: String): Boolean = failed[url]?.let { System.currentTimeMillis() - it.at < RETRY_AFTER_MS } ?: false

    private fun show(view: ImageView, bmp: Bitmap) {
        view.setImageBitmap(bmp)
        view.visibility = android.view.View.VISIBLE
    }

    /** 手機上有就用手機上的，沒有才下載；解得開的下載結果才存。 */
    private fun fetch(url: String, store: DiskCache): Bitmap {
        store.get(url)?.let { saved ->
            try {
                return decode(saved)
            } catch (e: CoverFailure) {
                store.remove(url)
            }
        }
        val bytes = download(url)
        return decode(bytes).also { store.put(url, bytes) }
    }

    /** 下載；太大、伺服器回錯誤丟 [CoverFailure]，訊息就是畫面上要顯示的原因。 */
    private fun download(url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36")
            val code = conn.responseCode
            if (code != 200) throw CoverFailure(if (code == 404) "沒有這張圖（404）" else "伺服器回 HTTP $code")
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw CoverFailure("檔案太大")
                }
            }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    /** 縮小解碼；不是圖、太小丟 [CoverFailure]。 */
    private fun decode(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) {
            // 三民編號不存在時回的是 HTTP 200 的網頁（標題「檔案不存在」），不是 404
            val head = String(bytes, 0, minOf(bytes.size, 2000), Charsets.UTF_8)
            throw CoverFailure(if ("檔案不存在" in head) "沒有這本的圖（網站回「檔案不存在」）" else "回傳的不是圖片")
        }
        if (bounds.outWidth < MIN_PX || bounds.outHeight < MIN_PX) throw CoverFailure("圖太小（${bounds.outWidth}x${bounds.outHeight}）")
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sampleSize(maxOf(bounds.outWidth, bounds.outHeight))
        }) ?: throw CoverFailure("圖片解不開")
    }

    internal fun sampleSize(longSide: Int): Int {
        var s = 1
        while (longSide / (s * 2) >= TARGET_PX) s *= 2
        return s
    }

}
