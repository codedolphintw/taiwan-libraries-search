package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class HttpDecodeTest {
    private fun gzip(s: String): ByteArray =
        ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(s.toByteArray()) } }.toByteArray()

    /** 國資圖電子書 /api/csid：Content-Encoding: gzip 但內容 0 位元組，Android 自動解壓會 EOFException。 */
    @Test fun emptyBodyMarkedGzip() = assertEquals("", HttpSession.decodeBody(ByteArray(0), "gzip"))

    @Test fun gzipBody() = assertEquals("{\"a\":\"館藏\"}", HttpSession.decodeBody(gzip("{\"a\":\"館藏\"}"), "gzip"))

    @Test fun plainBodyMislabeledGzip() = assertEquals("ok", HttpSession.decodeBody("ok".toByteArray(), "gzip"))

    @Test fun plainBody() = assertEquals("館藏", HttpSession.decodeBody("館藏".toByteArray(), null))
}
