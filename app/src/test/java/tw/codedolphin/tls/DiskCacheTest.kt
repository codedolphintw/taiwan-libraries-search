package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiskCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun keepsRecentlyUsedWithinLimit() {
        val dir = File(folder.root, "covers")
        val cache = DiskCache(dir, 10)
        cache.put("a", ByteArray(4) { 1 })
        cache.put("b", ByteArray(4) { 2 })
        // 檔案時間只到秒的系統上也分得出先後
        dir.listFiles()!!.forEach { it.setLastModified(if (it.readBytes()[0].toInt() == 1) 1000 else 2000) }
        assertEquals(4, cache.get("a")!!.size) // a 剛用過，變成最新的
        cache.put("c", ByteArray(4) { 3 })
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a")!![0].toInt())
        assertEquals(3, cache.get("c")!![0].toInt())
    }
}
