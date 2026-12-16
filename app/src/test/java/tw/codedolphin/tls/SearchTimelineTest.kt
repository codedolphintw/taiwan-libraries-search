package tw.codedolphin.tls

import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTimelineTest {
    @Test
    fun slowestFirstAndUnfinishedShown() {
        var now = 0L
        val tl = SearchTimeline("原子習慣") { now }
        val fast = tl.begin("快的館")
        val slow = tl.begin("慢的館")
        val stuck = tl.begin("卡住的館")
        val sub = tl.begin("iRead｜某館", sub = true)
        now = 1_000; tl.end(fast, true)
        now = 9_500; tl.end(slow, false, "連線逾時")
        now = 12_000
        val running = tl.render()
        assertTrue(running.contains("查詢中，已 12.0 秒，2 項還沒回來"))
        assertTrue(running.indexOf("卡住的館") < running.indexOf("慢的館"))   // 12.0s > 9.5s
        assertTrue(running.indexOf("慢的館") < running.indexOf("快的館"))
        assertTrue(running.contains("⏳ 卡住的館") && running.contains("✗ 慢的館") && running.contains("連線逾時"))
        assertTrue(running.indexOf("【電子書平台內各館】") > running.indexOf("快的館"))
        now = 15_000; tl.end(stuck, true); tl.end(sub, true); tl.finish()
        assertTrue(tl.render().contains("全部完成，共 15.0 秒"))
    }
}
