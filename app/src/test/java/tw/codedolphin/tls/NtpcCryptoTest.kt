package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NtpcCryptoTest {
    // 測試用的假常數；真正的簽章常數不在原始碼裡（見 README）
    private val signKey = "0123456789abcdef".toByteArray()
    private val signIv = "fedcba9876543210".toByteArray()

    @Test fun matchesOpenssl() {
        // 用 openssl enc -aes-128-cbc 算出的對照值
        val c = NtpcSource.Crypto.aes("1700000000000,test".toByteArray(), signKey, signIv, true)
        assertEquals("ySrqaZsSJC1ec6YFnJctpvA0yzu41UlgllaJa2GSjbw=", NtpcSource.b64(c))
    }

    @Test fun roundTripChinese() {
        val key = ByteArray(16) { it.toByte() }
        val iv = ByteArray(16) { (15 - it).toByte() }
        val text = """{"q":"特殊傳說","rows":50}"""
        val enc = NtpcSource.Crypto.aes(text.toByteArray(Charsets.UTF_8), key, iv, true)
        val dec = NtpcSource.Crypto.aes(NtpcSource.unb64(NtpcSource.b64(enc)), key, iv, false)
        assertEquals(text, String(dec, Charsets.UTF_8))
    }

    @Test fun signFormat() {
        val s = NtpcSource.Crypto.sign(1700000000123, signKey, signIv)
        val inner = String(NtpcSource.unb64(s))
        val plain = String(NtpcSource.Crypto.aes(NtpcSource.unb64(inner), signKey, signIv, false))
        assertTrue(plain, Regex("^1700000000123,[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(plain))
    }
}
