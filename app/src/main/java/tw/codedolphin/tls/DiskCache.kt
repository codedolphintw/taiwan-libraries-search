package tw.codedolphin.tls

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * 存在手機上的小檔案快取：總量超過 [maxBytes] 就從最久沒用的開始刪。
 * 掉了無所謂（系統空間不足時也會清快取資料夾），所以讀寫失敗只當作沒有。
 */
class DiskCache(private val dir: File, private val maxBytes: Long) {
    @Synchronized
    fun get(key: String): ByteArray? {
        val file = file(key)
        return try {
            if (!file.isFile) null else file.readBytes().also { file.setLastModified(System.currentTimeMillis()) }
        } catch (e: IOException) {
            null
        }
    }

    @Synchronized
    fun put(key: String, bytes: ByteArray) {
        try {
            dir.mkdirs()
            // 先寫暫存檔再改名，中途被系統停掉不會留下半張圖
            val tmp = File(dir, "write.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file(key))) tmp.delete()
            trim()
        } catch (e: IOException) {
            // 空間不足等：這次不存
        }
    }

    @Synchronized
    fun remove(key: String) {
        file(key).delete()
    }

    private fun trim() {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) return
            val size = f.length()
            if (f.delete()) total -= size
        }
    }

    private fun file(key: String) =
        File(dir, MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) })
}
