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
        // 系統的 DNS 三次都解析不到：改問 DNS-over-HTTPS（1.1.1.1、8.8.8.8），拿到 IP 後直接連，
        // SNI 和憑證仍然驗證原本的網域。問不到才把原本的錯誤丟出去。
        val host = URI(url).host
        val ip = host?.let { DohResolver.lookup(it) } ?: throw (last ?: java.net.UnknownHostException(url))
        return requestOnce(url, method, body, headers, timeoutMs, tls12, connectIp = ip)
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

    private fun requestOnce(
        url: String, method: String, body: String?, headers: Map<String, String>, timeoutMs: Int, tls12: Boolean = false,
        connectIp: String? = null
    ): String {
        var current = url
        val originalHost = URI(url).host
        repeat(5) {
            val uri = URI(current)
            // 只有第一個網域用 DoH 查到的 IP 連；轉址到別的網域時回到系統 DNS
            val ipUrl = if (connectIp != null && uri.host == originalHost) URL(current).let { URL(it.protocol, connectIp, it.port, it.file) } else null
            val viaIp = ipUrl != null
            val conn = (ipUrl ?: URL(current)).openConnection() as HttpURLConnection
            if (conn is HttpsURLConnection) {
                if (tls12 || viaIp) conn.sslSocketFactory = TlsFactory(tls12, if (viaIp) originalHost else null)
                if (viaIp) {
                    // 憑證鏈仍由系統驗證；網域比對改成對「原本的網域」（連的是 IP，預設比對會拿 IP 去比）
                    conn.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, session -> CertHost.matches(originalHost, session) }
                }
            }
            if (viaIp) conn.setRequestProperty("Host", if (uri.port > 0) "$originalHost:${uri.port}" else originalHost)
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

/**
 * 包住系統預設的 TLS 工廠，建好 socket 後調整：[tls12] 只開 TLS 1.2；[sniHost] 把 SNI 設成原本的網域
 * （用 IP 連線時，不然伺服器不知道要給哪個網站的憑證）。
 */
private class TlsFactory(private val tls12: Boolean, private val sniHost: String?) : SSLSocketFactory() {
    private val d = SSLSocketFactory.getDefault() as SSLSocketFactory
    private fun <T : java.net.Socket> T.tune(): T {
        (this as? javax.net.ssl.SSLSocket)?.let { s ->
            if (tls12) s.enabledProtocols = arrayOf("TLSv1.2")
            if (sniHost != null) s.sslParameters = s.sslParameters.also { it.serverNames = listOf(javax.net.ssl.SNIHostName(sniHost)) }
        }
        return this
    }
    override fun getDefaultCipherSuites(): Array<String> = d.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = d.supportedCipherSuites
    override fun createSocket() = d.createSocket().tune()
    override fun createSocket(s: java.net.Socket, host: String, port: Int, autoClose: Boolean) = d.createSocket(s, sniHost ?: host, port, autoClose).tune()
    override fun createSocket(host: String, port: Int) = d.createSocket(host, port).tune()
    override fun createSocket(host: String, port: Int, la: java.net.InetAddress, lp: Int) = d.createSocket(host, port, la, lp).tune()
    override fun createSocket(host: java.net.InetAddress, port: Int) = d.createSocket(host, port).tune()
    override fun createSocket(a: java.net.InetAddress, port: Int, la: java.net.InetAddress, lp: Int) = d.createSocket(a, port, la, lp).tune()
}

/** 憑證的網域比對（用 IP 連線時，預設的比對是拿 IP 去比，所以自己對原本的網域比）。只看 SAN 的 DNS 名稱。 */
object CertHost {
    fun matches(host: String, session: javax.net.ssl.SSLSession): Boolean = try {
        (session.peerCertificates.firstOrNull() as? java.security.cert.X509Certificate)?.let { matches(host, it) } ?: false
    } catch (e: javax.net.ssl.SSLPeerUnverifiedException) {
        false
    }

    fun matches(host: String, cert: java.security.cert.X509Certificate): Boolean {
        val names = try {
            cert.subjectAlternativeNames.orEmpty()
        } catch (e: java.security.cert.CertificateParsingException) {
            return false
        }
        return names.any { it.size >= 2 && it[0] == 2 && (it[1] as? String)?.let { n -> matchName(host, n) } == true }
    }

    /** 完全相同，或萬用字元 `*.example.com` 只代表一層（`a.example.com`，不含 `a.b.example.com`），且至少要兩層網域。 */
    fun matchName(host: String, pattern: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val p = pattern.lowercase().trimEnd('.')
        if (!p.startsWith("*.")) return h == p
        val suffix = p.substring(1) // ".example.com"
        if (suffix.count { it == '.' } < 2 || !h.endsWith(suffix)) return false
        val label = h.substring(0, h.length - suffix.length)
        return label.isNotEmpty() && !label.contains('.')
    }
}

/**
 * 系統 DNS 解析不到時的備援：問 DNS-over-HTTPS 服務（連它們的 IP，不需要先解析）。
 * 結果記在記憶體裡，同一個網域之後直接用。問不到回 null。
 */
object DohResolver {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val ENDPOINTS = listOf("https://1.1.1.1/dns-query?name=%s&type=A", "https://8.8.8.8/resolve?name=%s&type=A")

    /** 同時最多幾個 DoH 查詢：十幾個館一起查時全部同時問，常有幾個逾時拿不到答案（狀態頁實測）。 */
    private val slots = java.util.concurrent.Semaphore(3)

    fun lookup(host: String): String? {
        cache[host]?.let { return it }
        slots.acquire()
        try {
            cache[host]?.let { return it }
            // 兩個服務各問一輪；第一輪全失敗就等一下再問一輪（實測同一個網域隔幾秒再問就查得到）
            repeat(2) { round ->
                if (round > 0) Thread.sleep(800)
                queryOnce(host)?.let { return it }
            }
            return null
        } finally {
            slots.release()
        }
    }

    private fun queryOnce(host: String): String? {
        for (endpoint in ENDPOINTS) {
            val ip = try {
                val conn = URL(endpoint.format(java.net.URLEncoder.encode(host, "UTF-8"))).openConnection() as HttpURLConnection
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.setRequestProperty("Accept", "application/dns-json")
                parse(conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            } catch (e: IOException) {
                null
            } catch (e: org.json.JSONException) {
                null // 服務回了不是 JSON 的內容（被限流或擋掉）
            }
            if (ip != null) { cache[host] = ip; return ip }
        }
        return null
    }

    /** DoH 的 JSON 回應：Answer 裡 type=1 的 A 記錄（type=5 是 CNAME，略過）。 */
    fun parse(json: String): String? {
        val answers = org.json.JSONObject(json).optJSONArray("Answer") ?: return null
        for (i in 0 until answers.length()) {
            val a = answers.optJSONObject(i) ?: continue
            val data = a.optString("data")
            if (a.optInt("type") == 1 && Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(data)) return data
        }
        return null
    }
}

/** 這種失敗再試一次可能就好：逾時、連線被中斷、對方 5xx 或 429。403、404、憑證問題再試也一樣，不算。 */
fun isTransient(e: Throwable): Boolean = when (e) {
    is HttpException -> e.code >= 500 || e.code == 429
    is javax.net.ssl.SSLException -> false
    is java.net.SocketTimeoutException, is java.net.SocketException, is java.io.EOFException -> true
    else -> false
}

/** 先跑一次；碰到暫時性失敗就等一下再跑一次，第二次的結果（成功或例外）照原樣給出。 */
fun <T> retryOnce(delayMs: Long = 1500, block: () -> T): T = try {
    block()
} catch (e: Exception) {
    if (!isTransient(e)) throw e
    Thread.sleep(delayMs)
    block()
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
    // 每館筆數可以到 20：同一台伺服器最多同時 5 個請求，慢館才不會被打到 503
    val pool = java.util.concurrent.Executors.newFixedThreadPool(minOf(size, 5))
    try {
        return pool.invokeAll(map { item -> java.util.concurrent.Callable { f(item) } }).map { it.get() }
    } finally {
        pool.shutdownNow()
    }
}
