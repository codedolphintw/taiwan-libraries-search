package tw.codedolphin.tls

import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocketFactory

class HttpException(val code: Int, msg: String) : IOException(msg)

/** 一個查詢工作階段：自己保存 cookie，不和其他館混用。 */
class HttpSession {
    private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)

    fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 15000): String =
        request(url, "GET", null, headers, timeoutMs)

    fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 20000): String =
        request(url, "POST", json, headers + ("Content-Type" to "application/json"), timeoutMs)

    fun request(url: String, method: String, body: String?, headers: Map<String, String>, timeoutMs: Int): String =
        try {
            try {
                requestWithDnsRetry(url, method, body, headers, timeoutMs, tls12 = false)
            } catch (e: SSLHandshakeException) {
                // 有些館的伺服器（國立臺灣圖書館 cis2.ntl.edu.tw）收到 TLS 1.3 的連線開頭就直接中斷，只能用 TLS 1.2
                requestWithDnsRetry(url, method, body, headers, timeoutMs, tls12 = true)
            }
        } catch (e: IOException) {
            // Android 內建的 HTTP 會重用已被伺服器關掉的連線，第一次讀就拿到 EOFException 或
            // 「unexpected end of stream」。換一條新連線重試一次就好（查詢都是唯讀的，重送無害）。
            if (!isStaleConnection(e)) throw e
            requestOnce(url, method, body, headers + ("Connection" to "close"), timeoutMs)
        }

    /**
     * 域名解析偶爾失敗（高雄 ksml.edu.tw 只有一台自己網域內的 NS，手機的 DNS 快取過期時會逾時，
     * 表現成 UnknownHostException「找不到網站」）。隔一下重試兩次，通常第二次就解析得到。
     */
    private fun requestWithDnsRetry(
        url: String, method: String, body: String?, headers: Map<String, String>, timeoutMs: Int, tls12: Boolean
    ): String {
        var last: java.net.UnknownHostException? = null
        repeat(3) { attempt ->
            try {
                return requestOnce(url, method, body, headers, timeoutMs, tls12)
            } catch (e: java.net.UnknownHostException) {
                last = e
                if (attempt < 2) Thread.sleep(700L * (attempt + 1))
            }
        }
        throw last ?: java.net.UnknownHostException(url)
    }

    private fun isStaleConnection(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is java.io.EOFException) return true
            val m = t.message.orEmpty()
            if (m.contains("unexpected end of stream", true) || m.contains("Connection reset", true) ||
                m.contains("Broken pipe", true)
            ) return true
            t = t.cause
        }
        return false
    }

    private fun requestOnce(url: String, method: String, body: String?, headers: Map<String, String>, timeoutMs: Int, tls12: Boolean = false): String {
        var current = url
        repeat(5) {
            val uri = URI(current)
            val conn = URL(current).openConnection() as HttpURLConnection
            if (tls12 && conn is HttpsURLConnection) conn.sslSocketFactory = Tls12Factory
            conn.instanceFollowRedirects = false
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept-Language", "zh-TW,zh;q=0.9")
            conn.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            // 自己要 gzip、自己解壓：Android 自動解壓時遇到「標示 gzip 但內容是空的」回應
            // （國資圖電子書 /api/csid 就是這樣）會丟 EOFException，瀏覽器則不會。
            conn.setRequestProperty("Accept-Encoding", "gzip")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            for ((k, v) in cookies.get(uri, emptyMap())) {
                if (v.isNotEmpty()) conn.setRequestProperty(k, v.joinToString("; "))
            }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            cookies.put(uri, conn.headerFields.filterKeys { it != null })
            if (code in 300..399 && method == "GET") {
                val loc = conn.getHeaderField("Location") ?: throw HttpException(code, "HTTP $code")
                current = uri.resolve(loc).toString()
                conn.disconnect()
                return@repeat
            }
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val raw = stream?.use { it.readBytes() } ?: ByteArray(0)
            val text = decodeBody(raw, conn.getHeaderField("Content-Encoding"))
            conn.disconnect()
            if (code >= 400) throw HttpException(code, "HTTP $code")
            return text
        }
        throw IOException("太多次轉址")
    }

    companion object {
        /** 依 Content-Encoding 解壓。空內容或其實沒壓縮的內容直接當文字，不丟例外。 */
        fun decodeBody(raw: ByteArray, encoding: String?): String {
            if (raw.isEmpty()) return ""
            val gz = encoding?.contains("gzip", true) == true &&
                raw.size >= 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()
            val bytes = if (gz) {
                try {
                    java.util.zip.GZIPInputStream(raw.inputStream()).use { it.readBytes() }
                } catch (e: java.io.EOFException) {
                    raw
                }
            } else raw
            return bytes.toString(Charsets.UTF_8)
        }

        const val UA = "Mozilla/5.0 (Linux; Android 15; Pixel) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}

/** 只開 TLS 1.2 的 socket：包住系統預設的工廠，建好 socket 後限制協定版本。 */
private object Tls12Factory : SSLSocketFactory() {
    private val d = SSLSocketFactory.getDefault() as SSLSocketFactory
    private fun <T : java.net.Socket> T.v12(): T {
        (this as? javax.net.ssl.SSLSocket)?.enabledProtocols = arrayOf("TLSv1.2")
        return this
    }
    override fun getDefaultCipherSuites(): Array<String> = d.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = d.supportedCipherSuites
    override fun createSocket() = d.createSocket().v12()
    override fun createSocket(s: java.net.Socket, host: String, port: Int, autoClose: Boolean) = d.createSocket(s, host, port, autoClose).v12()
    override fun createSocket(host: String, port: Int) = d.createSocket(host, port).v12()
    override fun createSocket(host: String, port: Int, la: java.net.InetAddress, lp: Int) = d.createSocket(host, port, la, lp).v12()
    override fun createSocket(host: java.net.InetAddress, port: Int) = d.createSocket(host, port).v12()
    override fun createSocket(a: java.net.InetAddress, port: Int, la: java.net.InetAddress, lp: Int) = d.createSocket(a, port, la, lp).v12()
}

/** 把例外變成給人看的一句話。 */
fun friendlyError(e: Throwable): String = when (e) {
    is HttpException -> when (e.code) {
        403 -> "網站拒絕自動查詢（HTTP 403）"
        404 -> "找不到查詢頁（HTTP 404）"
        in 500..599 -> "對方伺服器暫時故障（HTTP ${e.code}）"
        else -> "連線錯誤（HTTP ${e.code}）"
    }
    is java.net.SocketTimeoutException -> "連線逾時"
    is java.net.UnknownHostException -> "找不到網站（請檢查網路）"
    is javax.net.ssl.SSLException -> "安全連線失敗（憑證問題）"
    is java.net.ConnectException -> "連不上網站"
    is java.io.EOFException -> "連線被對方中斷，請再查一次"
    else -> e.message?.take(80) ?: e.javaClass.simpleName
}

/** 同時處理清單裡每一項（多半是各自等網路），結果維持原順序；任一項丟例外就原樣丟出來。 */
fun <T, R> List<T>.parallelMap(f: (T) -> R): List<R> {
    if (size <= 1) return map(f)
    val pool = java.util.concurrent.Executors.newFixedThreadPool(size)
    try {
        return pool.invokeAll(map { item -> java.util.concurrent.Callable { f(item) } }).map { it.get() }
    } finally {
        pool.shutdownNow()
    }
}
