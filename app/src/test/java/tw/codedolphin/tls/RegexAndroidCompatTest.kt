package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Android 的 java.util.regex 底層是 ICU，跟桌機 JVM 有幾處語法不同。
 * 最常見的坑：ICU 把字元類別裡的「[:」當成 [:Letter:] 這種屬性語法開頭，
 * 例如 [:：]\s*([^：:] 在 JVM 正常、在手機上直接丟 PatternSyntaxException。
 * 這個測試掃描 app/src/main 裡所有 Regex(...) 與 col(...) 的字串常數：
 *  1. 用 JVM 編譯一次；
 *  2. 擋下 ICU 會誤讀的寫法（字元類別以 : 開頭、[[: 等）；
 *  3. 機器上有 python3 和 ICU 函式庫時，呼叫 tools/icu_regex_check.py 用真正的 ICU 編譯一次。
 */
class RegexAndroidCompatTest {
    private val moduleDir = File(".").absoluteFile.let { if (File(it, "src/main").isDirectory) it else File(it, "app") }
    private val sources = File(moduleDir, "src/main").walkTopDown().filter { it.extension == "kt" }.toList()

    private val lit = Regex("\"\"\"(.*?)\"\"\"|\"((?:[^\"\\\\\\n]|\\\\.)*)\"", RegexOption.DOT_MATCHES_ALL)
    private val plus = Regex("\\s*\\+\\s*")

    private fun unescape(s: String) = Regex("\\\\(u[0-9a-fA-F]{4}|.)").replace(s) { m ->
        val g = m.groupValues[1]
        when {
            g == "n" -> "\n"; g == "t" -> "\t"; g == "r" -> "\r"
            g.length == 5 && g[0] == 'u' -> g.substring(1).toInt(16).toChar().toString()
            else -> g
        }
    }

    private fun patterns(): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        for (f in sources) {
            val src = f.readText()
            for (m in Regex("\\b(?:Regex|col)\\(\\s*").findAll(src)) {
                var i = m.range.last + 1
                val sb = StringBuilder()
                var got = false
                while (true) {
                    val lm = lit.matchAt(src, i) ?: break
                    got = true
                    sb.append(lm.groups[1]?.value ?: unescape(lm.groupValues[2]))
                    val pm = plus.matchAt(src, lm.range.last + 1)
                    if (pm != null && lit.matchAt(src, pm.range.last + 1) != null) i = pm.range.last + 1 else break
                }
                if (got) out += "${f.name}:${src.substring(0, m.range.first).count { it == '\n' } + 1}" to sb.toString()
            }
        }
        return out
    }

    /** 找出未跳脫、緊接在 [ 或 [^ 之後的 :，ICU 會當成 POSIX 屬性語法。 */
    private fun icuColonPitfall(p: String): Boolean {
        var i = 0
        while (i < p.length) {
            when (p[i]) {
                '\\' -> i += 2
                '[' -> {
                    var j = i + 1
                    if (j < p.length && p[j] == '^') j++
                    if (j < p.length && p[j] == ':') return true
                    i++
                }
                else -> i++
            }
        }
        return false
    }

    @Test
    fun everyPatternCompilesAndAvoidsIcuPitfalls() {
        val ps = patterns()
        if (ps.size < 20) fail("只找到 ${ps.size} 個樣式，掃描可能壞了")
        val problems = ps.mapNotNull { (where, p) ->
            try {
                Regex(p)
                if (icuColonPitfall(p)) "$where: 字元類別以 : 開頭，Android(ICU) 會誤讀，請改成 \\: → $p" else null
            } catch (e: Exception) {
                "$where: ${e.message}"
            }
        }
        assertEquals(problems.joinToString("\n"), 0, problems.size)
    }

    @Test
    fun compilesWithRealIcu() {
        val script = File(moduleDir, "../tools/icu_regex_check.py")
        val hasIcu = File("/usr/lib").walkTopDown().maxDepth(2).any { it.name.startsWith("libicui18n.so.") }
        val hasPy = try { ProcessBuilder("python3", "--version").start().waitFor() == 0 } catch (e: Exception) { false }
        assumeTrue("沒有 python3 或 ICU，略過真實 ICU 檢查", script.isFile && hasIcu && hasPy)
        val p = ProcessBuilder("python3", "-I", script.absolutePath, File(moduleDir, "src/main").absolutePath)
            .redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().readText()
        p.waitFor(60, TimeUnit.SECONDS)
        println(text)
        assertEquals(text, 0, p.exitValue())
    }
}
