package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Test

class EbookRelevanceTest {
    @Test
    fun fuzzyHitsAreDropped() {
        val t = SearchMode.TITLE
        val cases = listOf(
            Triple(Query("特殊傳說", t), "聖嬰傳說.2 : 異界歷險" to "萬壑著", false),
            Triple(Query("原子習慣", t), "怡慧老師的原子習慣實踐之旅" to "宋怡慧著", true),
            Triple(Query("臺灣 信仰", t), "台灣的民間信仰" to "姜義鎮編著", true),
            Triple(Query("詹姆斯克利爾", SearchMode.AUTHOR), "原子習慣" to "詹姆斯.克利爾(James Clear)著", true),
            Triple(Query("蔣勳", SearchMode.AUTHOR), "蔣勳談美" to "某某著", false),
            Triple(Query("特殊傳說", SearchMode.KEYWORD), "傳說" to "蔣勳著", true),
        )
        for ((q, book, want) in cases) assertEquals("${q.text} / ${book.first}", want, EbookSources.relevant(q, book.first, book.second))
    }
}
