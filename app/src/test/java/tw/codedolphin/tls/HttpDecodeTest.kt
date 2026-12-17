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

    /** DoH 回應：CNAME（type 5）略過，取第一個 A 記錄（type 1）；沒有 A 記錄回 null。 */
    @Test fun dohAnswer() {
        val json = """{"Status":0,"Answer":[{"name":"a.example","type":5,"data":"b.example."},{"name":"b.example","type":1,"data":"163.32.124.91"}]}"""
        assertEquals("163.32.124.91", DohResolver.parse(json))
        assertEquals(null, DohResolver.parse("""{"Status":3}"""))
        assertEquals(null, DohResolver.parse("""{"Answer":[{"type":28,"data":"2001:db8::1"}]}"""))
    }

    /** 用 IP 連線時自己比對憑證網域（band 3：驗證不嚴就是中間人）。每個條件各一筆：關掉那個條件，對應那筆就會失敗。 */
    @Test fun certHostMatching() {
        listOf(
            Triple("webpacx.ksml.edu.tw", "webpacx.ksml.edu.tw", true),
            Triple("WEBPACX.ksml.edu.tw", "webpacx.ksml.edu.tw", true),     // 大小寫不分
            Triple("webpacx.ksml.edu.tw", "*.ksml.edu.tw", true),
            Triple("a.b.ksml.edu.tw", "*.ksml.edu.tw", false),               // 萬用字元只代表一層
            Triple("ksml.edu.tw", "*.ksml.edu.tw", false),                   // 萬用字元不含網域本身
            Triple("evil.com", "*.com", false),                              // 只有一層的萬用字元不認
            Triple("webpacx.ksml.edu.tw", "ksml.edu.tw", false),
            Triple("webpacx.ksml.edu.tw.evil.com", "webpacx.ksml.edu.tw", false),
            Triple("163.32.124.91", "webpacx.ksml.edu.tw", false)            // 拿 IP 比不會過
        ).forEach { (h, p, want) -> assertEquals("$h vs $p", want, CertHost.matchName(h, p)) }
    }
}
