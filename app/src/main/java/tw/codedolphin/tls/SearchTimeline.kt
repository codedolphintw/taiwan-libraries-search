package tw.codedolphin.tls

import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 一次查詢裡每個來源（各館、電子書平台、平台內各館）何時開始、花多久、成不成功。
 * 給畫面右上角的「紀錄」用：看是誰卡住、卡多久。查到一半也能看，沒結束的算到現在。
 */
class SearchTimeline(val query: String, private val clock: () -> Long = System::currentTimeMillis) {
    class Entry(val label: String, val sub: Boolean, val startMs: Long) {
        @Volatile var endMs: Long = -1
        @Volatile var ok: Boolean = true
        @Volatile var note: String = ""
    }

    private val t0 = clock()
    private val entries = CopyOnWriteArrayList<Entry>()
    @Volatile private var finishedMs: Long = -1
    @Volatile private var stopped = false

    fun begin(label: String, sub: Boolean = false): Entry =
        Entry(label, sub, clock() - t0).also { entries += it }

    fun end(e: Entry, ok: Boolean, note: String = "") {
        e.ok = ok; e.note = note; e.endMs = clock() - t0
    }

    /** 包住一段工作計時；丟例外時記為失敗再原樣丟出去。 */
    fun <T> track(label: String, sub: Boolean = false, block: () -> T): T {
        val e = begin(label, sub)
        try {
            return block().also { end(e, true) }
        } catch (t: Throwable) {
            end(e, false, t.javaClass.simpleName)
            throw t
        }
    }

    fun finish(wasStopped: Boolean = false) {
        if (finishedMs < 0) { finishedMs = clock() - t0; stopped = wasStopped }
    }

    private fun sec(ms: Long) = String.format(Locale.US, "%.1f", ms / 1000.0)

    fun render(): String {
        val now = clock() - t0
        fun dur(e: Entry) = (if (e.endMs >= 0) e.endMs else now) - e.startMs
        fun line(e: Entry): String {
            val mark = when { e.endMs < 0 -> "⏳"; e.ok -> "✓"; else -> "✗" }
            val span = if (e.endMs < 0) "${sec(e.startMs)}→（還沒結束）" else "${sec(e.startMs)}→${sec(e.endMs)}"
            val tail = if (e.note.isNotBlank()) "\n      ${e.note}" else ""
            return "${sec(dur(e)).padStart(5)}s $mark ${e.label}\n      $span$tail"
        }
        val all = entries.toList()
        val head = when {
            finishedMs < 0 -> "查詢中，已 ${sec(now)} 秒，${all.count { it.endMs < 0 }} 項還沒回來"
            stopped -> "已停止（${sec(finishedMs)} 秒）"
            else -> "全部完成，共 ${sec(finishedMs)} 秒"
        }
        return buildString {
            append("「$query」$head\n每項是「花費秒數、結果、起訖時間（從按下查詢算起）」，最慢的排最前。")
            for ((title, sub) in listOf("各館與電子書卡片" to false, "電子書平台內各館" to true)) {
                val group = all.filter { it.sub == sub }.sortedByDescending { dur(it) }
                if (group.isEmpty()) continue
                append("\n\n【$title】")
                for (e in group) append("\n").append(line(e))
            }
        }
    }
}
