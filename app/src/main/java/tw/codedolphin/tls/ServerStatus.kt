package tw.codedolphin.tls

/** 各館網站現在連不連得上、要等多久。給「狀態」頁用，也看得出是館方伺服器的問題還是 App 的問題。 */
object ServerStatus {
    enum class Level { OK, SLOW, WARN, DOWN }

    data class Result(val level: Level, val ms: Long, val text: String)

    /** 超過這麼久才讀完首頁就算「很慢」。 */
    const val SLOW_MS = 8000L
    const val TIMEOUT_MS = 20000

    /** [code] 是伺服器回的 HTTP 狀態（連不上就是 null），[error] 是連不上時給人看的原因。 */
    fun classify(code: Int?, ms: Long, error: String?): Result {
        val sec = String.format(java.util.Locale.US, "%.1f 秒", ms / 1000.0)
        return when {
            code == null -> Result(Level.DOWN, ms, error ?: "連不上")
            code in 500..599 -> Result(Level.DOWN, ms, "伺服器故障（HTTP $code），$sec")
            code in 400..499 -> Result(Level.WARN, ms, "有回應但首頁被拒絕（HTTP $code）")
            ms >= SLOW_MS -> Result(Level.SLOW, ms, "很慢，$sec")
            else -> Result(Level.OK, ms, sec)
        }
    }

    /** Primo 館用和查詢一樣的 API 網址（查 1 筆）；其他館讀首頁。首頁在 Primo 會一路轉址，測不到查詢實際走的路徑。 */
    fun probeUrl(lib: Library): String {
        val cfg = PrimoSource.CONFIGS[lib.id]
        return if (lib.platform == Platform.PRIMO && cfg != null)
            PrimoSource.apiUrl(lib.base.trimEnd('/'), cfg, "any", "a", 1)
        else lib.base
    }

    /** 找不到網站時把系統回的原話附上（「No address associated」是網域查無、「Unable to resolve」常是 DNS 逾時），方便分辨原因。 */
    private fun detail(e: Exception, url: String): String {
        if (e !is java.net.UnknownHostException) return ""
        // 查詢時系統 DNS 失敗後會改問 DoH；這裡再問一次，看 DoH 有沒有答案
        val host = java.net.URI(url).host.orEmpty()
        val doh = try { DohResolver.lookup(host)?.let { "DoH 查到 $it" } ?: "DoH 沒答案" } catch (x: Exception) { "DoH 出錯 ${x.javaClass.simpleName}" }
        return "［${e.message.orEmpty().take(50)}；$doh］"
    }

    /** 用 App 查詢時同一套連線方式（含 DNS 備援）讀一次該館首頁。 */
    fun check(lib: Library): Result {
        val t0 = System.currentTimeMillis()
        fun ms() = System.currentTimeMillis() - t0
        return try {
            HttpSession().get(probeUrl(lib), timeoutMs = TIMEOUT_MS)
            classify(200, ms(), null)
        } catch (e: HttpException) {
            classify(e.code, ms(), null)
        } catch (e: Exception) {
            // 連江：首頁 https 轉址到 http，Android 不給連明文。伺服器有回應，查詢頁本身是 https，不受影響
            if (e.message.orEmpty().contains("Cleartext HTTP traffic")) Result(Level.OK, ms(), "有回應（首頁轉到 http，被 Android 擋下，查詢不受影響）")
            else classify(null, ms(), friendlyError(e) + detail(e, probeUrl(lib)))
        }
    }
}
