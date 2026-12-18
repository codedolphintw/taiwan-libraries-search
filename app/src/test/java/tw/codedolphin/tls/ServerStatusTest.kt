package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test
import tw.codedolphin.tls.ServerStatus.Level

class ServerStatusTest {
    @Test
    fun classifyByCodeAndTime() {
        listOf(
            Triple(200, 1500L, Level.OK),
            Triple(200, 8000L, Level.SLOW),
            Triple(404, 500L, Level.WARN),
            Triple(403, 500L, Level.WARN),
            Triple(503, 600L, Level.DOWN)
        ).forEach { (code, ms, want) -> assertEquals("$code $ms", want, ServerStatus.classify(code, ms, null).level) }
        assertEquals(Level.DOWN, ServerStatus.classify(null, 20000, "連線逾時").level)
        assertEquals("連線逾時", ServerStatus.classify(null, 20000, "連線逾時").text)
    }
}
