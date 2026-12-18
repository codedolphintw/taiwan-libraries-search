package tw.codedolphin.tls

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

/** 「狀態」頁：一次檢查所有圖書館網站，逐館顯示結果。 */
class StatusPanel(private val ctx: Context, private val runOnUi: (() -> Unit) -> Unit) {
    private val summary = TextView(ctx).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setPadding(0, 0, 0, dp(6)) }
    private val rows = LinkedHashMap<String, TextView>()
    private val results = HashMap<String, ServerStatus.Result>()
    private var pool: java.util.concurrent.ExecutorService? = null
    private var generation = 0

    val view = ScrollView(ctx).apply {
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(summary)
            for (lib in Libraries.ALL) {
                val row = TextView(ctx).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(0, dp(3), 0, dp(3)) }
                rows[lib.id] = row
                addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        })
    }

    /** 重新檢查全部。上一輪還沒跑完的結果會被丟掉。 */
    fun start() {
        stop()
        val gen = ++generation
        results.clear()
        for (lib in Libraries.ALL) show(lib, null)
        updateSummary()
        val p = Executors.newFixedThreadPool(8).also { pool = it }
        for (lib in Libraries.ALL) p.execute {
            val r = ServerStatus.check(lib)
            runOnUi {
                if (gen != generation) return@runOnUi
                results[lib.id] = r
                show(lib, r)
                updateSummary()
            }
        }
    }

    fun stop() {
        pool?.shutdownNow()
        pool = null
        generation++
    }

    private fun show(lib: Library, r: ServerStatus.Result?) {
        val (mark, color, text) = if (r == null) Triple("…", GREY, "檢查中") else Triple(
            "●",
            when (r.level) {
                ServerStatus.Level.OK -> GREEN
                ServerStatus.Level.SLOW, ServerStatus.Level.WARN -> ORANGE
                ServerStatus.Level.DOWN -> RED
            },
            r.text
        )
        rows.getValue(lib.id).text = android.text.SpannableStringBuilder().apply {
            val s = length
            append(mark)
            setSpan(android.text.style.ForegroundColorSpan(color), s, length, 0)
            append(" ${lib.name}  ")
            val t = length
            append(text)
            setSpan(android.text.style.ForegroundColorSpan(GREY), t, length, 0)
        }
    }

    private fun updateSummary() {
        val n = Libraries.ALL.size
        val by = results.values.groupingBy { it.level }.eachCount()
        summary.text = "已檢查 ${results.size}／$n：正常 ${by[ServerStatus.Level.OK] ?: 0}、" +
            "很慢或被拒絕 ${(by[ServerStatus.Level.SLOW] ?: 0) + (by[ServerStatus.Level.WARN] ?: 0)}、" +
            "連不上 ${by[ServerStatus.Level.DOWN] ?: 0}\n（讀各館首頁，不代表查詢一定成功或失敗）"
    }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private companion object {
        val GREEN = Color.rgb(0x2E, 0xA0, 0x43)
        val ORANGE = Color.rgb(0xF5, 0x7C, 0x00)
        val RED = Color.rgb(0xE5, 0x39, 0x35)
        val GREY = Color.rgb(0x90, 0x90, 0x90)
    }
}
