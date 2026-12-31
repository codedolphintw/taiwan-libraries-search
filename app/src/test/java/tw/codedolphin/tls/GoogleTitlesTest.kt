package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleTitlesTest {
    private val isbn = "9789573317241"
    private fun volume(info: String, code: String = isbn) =
        """{"totalItems":1,"items":[{"volumeInfo":{$info,"industryIdentifiers":[{"type":"ISBN_13","identifier":"$code"}]}}]}"""

    @Test
    fun parse() {
        val cases = listOf(
            volume(""" "title":"哈利波特","subtitle":"神秘的魔法石" """) to "哈利波特 : 神秘的魔法石",
            volume(""" "title":"哈利波特魔法學院" """) to "哈利波特魔法學院",
            """{"totalItems":0}""" to "",
            volume(""" "title":"別本" """, "9780000000000") to null, // 回的不是這個 ISBN
            """{"error":{"code":429}}""" to null,
            "<html>" to null
        )
        for ((json, expected) in cases) assertEquals(json, expected, GoogleTitles.parse(json, isbn))
    }

    @Test
    fun note() {
        val cases = listOf(
            listOf("三民" to "無") to "三民無",
            listOf("三民" to "無", "Google" to "無", "博客來" to "無") to "三民/Google/博客來無",
            listOf("三民" to "無", "博客來" to "403") to "三民無/博客來403"
        )
        for ((misses, expected) in cases) assertEquals(expected, TitleNote.of(misses))
    }
}
