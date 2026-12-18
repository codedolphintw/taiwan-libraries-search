package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RetryTest {
    private fun runs(vararg failures: Exception): Pair<Int, Result<String>> {
        var n = 0
        val r = runCatching {
            retryOnce(delayMs = 0) {
                val i = n++
                if (i < failures.size) throw failures[i]
                "ok"
            }
        }
        return n to r
    }

    @Test
    fun retriesTransientFailureOnce() {
        val (n1, r1) = runs(HttpException(503, "x"))
        assertEquals(2, n1); assertEquals("ok", r1.getOrNull())
        val (n2, r2) = runs(java.net.SocketTimeoutException(), java.io.EOFException())
        assertEquals(2, n2) // 只多試一次，第二次再失敗就照原樣丟出
        assertTrue(r2.exceptionOrNull() is java.io.EOFException)
    }

    @Test
    fun doesNotRetryPermanentFailure() {
        for (e in listOf<Exception>(HttpException(403, "x"), HttpException(404, "x"), javax.net.ssl.SSLException("x"), IllegalStateException("x"))) {
            val (n, r) = runs(e)
            assertEquals(e.toString(), 1, n)
            if (r.isSuccess) fail("should throw")
        }
    }
}
