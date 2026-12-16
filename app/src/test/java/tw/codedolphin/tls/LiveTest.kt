package tw.codedolphin.tls

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 真的連到各館查詢。只在環境變數 LIVE=1 時執行：LIVE=1 ./gradlew :app:testDebugUnitTest */
class LiveTest {
    private val kw = System.getenv("LIVE_Q")?.takeIf { it.isNotBlank() } ?: "原子習慣"
    private val q = Query(kw, SearchMode.TITLE)

    private fun <T> parallel(items: List<T>, f: (T) -> String) {
        val pool = Executors.newFixedThreadPool(12)
        val futures = items.map { pool.submit(Callable { f(it) }) }
        for (fu in futures) {
            val out = try { fu.get(120, TimeUnit.SECONDS) } catch (e: Exception) { "TIMEOUT ${e.javaClass.simpleName}" }
            println(out); println()
        }
        pool.shutdownNow()
    }

    private fun fmt(r: Record): String {
        val s = r.summary
        val sb = StringBuilder("  * ${r.title.take(40)} | ${r.author.take(20)} | isbn=${Isbn.normalize(r.isbn)} | copies=${r.copies.size} 在架=${s.onShelf} 館內=${s.inLibraryOnly} 借出=${s.checkedOut} 不可借=${s.unavailable} 不明=${s.unknown} due=${s.earliestDue} holds=${s.holds} 可預約=${s.reservable} list=${r.listCounts} ${r.note}\n    ${r.detailUrl}")
        r.copies.take(4).forEach { sb.append("\n      - ${it.branch} | ${it.usage} | ${it.status} -> ${it.category} ${it.dueDate ?: ""} h=${it.holds}") }
        val unknown = r.copies.filter { it.category == Category.UNKNOWN }.map { it.status }.distinct()
        if (unknown.isNotEmpty()) sb.append("\n      UNKNOWN statuses: $unknown")
        return sb.toString()
    }

    @Test fun hylib() {
        assumeTrue(System.getenv("LIVE") == "1")
        val only = System.getenv("LIVE_LIB")
        parallel(Libraries.ALL.filter { it.platform == Platform.HYLIB && (only.isNullOrBlank() || it.id == only) }) { lib ->
            val t0 = System.currentTimeMillis()
            try {
                val (total, recs) = HyLibSource(lib).search(q, 2)
                "[OK] ${lib.name} total=$total ${System.currentTimeMillis() - t0}ms\n" + recs.joinToString("\n") { fmt(it) }
            } catch (e: Throwable) {
                "[FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(200)} (${friendlyError(e)})"
            }
        }
    }

    @Test fun ntpc() {
        assumeTrue(System.getenv("LIVE") == "1")
        val lib = Libraries.ALL.first { it.id == "ntpc" }
        val t0 = System.currentTimeMillis()
        println(try {
            val (total, recs) = NtpcSource(lib, null).search(q, 3)
            "[OK] ${lib.name} API total=$total ${System.currentTimeMillis() - t0}ms\n" + recs.joinToString("\n") { fmt(it) }
        } catch (e: Throwable) {
            "[FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(200)}"
        })
    }

    @Test fun ntl() {
        assumeTrue(System.getenv("LIVE") == "1")
        val lib = Libraries.ALL.first { it.id == "ntl" }
        val t0 = System.currentTimeMillis()
        println(try {
            val (total, recs) = NtlSource(lib).search(q, 3)
            "[OK] ${lib.name} total=$total ${System.currentTimeMillis() - t0}ms\n" + recs.joinToString("\n") { fmt(it) }
        } catch (e: Throwable) {
            "[FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(200)}"
        })
    }

    @Test fun cfm() {
        assumeTrue(System.getenv("LIVE") == "1")
        parallel(Libraries.ALL.filter { it.platform == Platform.CFM }) { lib ->
            val t0 = System.currentTimeMillis()
            try {
                val (total, recs) = CfmSource(lib).search(q, 3)
                "[OK] ${lib.name} total=$total ${System.currentTimeMillis() - t0}ms\n" + recs.joinToString("\n") { fmt(it) }
            } catch (e: Throwable) {
                "[FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(200)}"
            }
        }
    }

    @Test fun ntnu() {
        assumeTrue(System.getenv("LIVE") == "1")
        val lib = Libraries.ALL.first { it.id == "ntnu" }
        val (total, recs) = NtnuSource(lib).search(q, 3)
        println("[OK] ${lib.name} total=$total\n" + recs.joinToString("\n") { fmt(it) })
    }

    @Test fun ncl() = primo("ncl")
    @Test fun ntu() = primo("ntu")

    private fun primo(id: String) {
        assumeTrue(System.getenv("LIVE") == "1")
        val lib = Libraries.ALL.first { it.id == id }
        val t0 = System.currentTimeMillis()
        println(try {
            val (total, recs) = PrimoSource(lib, PrimoSource.CONFIGS.getValue(id)).search(q, 3)
            "[OK] ${lib.name} total=$total ${System.currentTimeMillis() - t0}ms\n" + recs.joinToString("\n") { fmt(it) }
        } catch (e: Throwable) {
            "[FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(200)}"
        })
    }

    @Test fun nccu() = primo("nccu")
    @Test fun ncku() = primo("ncku")
    @Test fun nthu() = primo("nthu")

    @Test fun iread() {
        assumeTrue(System.getenv("LIVE") == "1")
        val t0 = System.currentTimeMillis()
        println("[iRead] " + try {
            val r = IreadSource.search(q)
            "${System.currentTimeMillis() - t0}ms\n" + r.joinToString("\n") { "  ${it.title.take(30)} | ${it.author} | ${it.availability}" }
        } catch (e: Throwable) { "FAIL $e" })
    }

    /** iRead 逐館：每個有代碼的館各查一次。 */
    @Test fun ireadPerLibrary() {
        assumeTrue(System.getenv("LIVE") == "1")
        parallel(Libraries.ALL.filter { it.id in Libraries.IREAD_CODES }) { lib ->
            val t0 = System.currentTimeMillis()
            try {
                val r = IreadSource.search(q, Libraries.IREAD_CODES.getValue(lib.id), lib.name, 3)
                "[iRead OK] ${lib.name} ${System.currentTimeMillis() - t0}ms\n" +
                    r.joinToString("\n") { "  ${it.title.take(30)} | ${it.availability}" }
            } catch (e: Throwable) {
                "[iRead FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(120)}"
            }
        }
    }

    /** Pubu 逐館：要實測免登入搜尋（綁館 → 搜尋）真的能用。 */
    @Test fun pubuPerLibrary() {
        assumeTrue(System.getenv("LIVE") == "1")
        parallel(Libraries.ALL.filter { it.id in Libraries.PUBU_CODES }) { lib ->
            val t0 = System.currentTimeMillis()
            try {
                val r = PubuSource.search(q, Libraries.PUBU_CODES.getValue(lib.id), lib.name, 3)
                "[Pubu OK] ${lib.name} ${System.currentTimeMillis() - t0}ms ${r.size} 筆\n" +
                    r.joinToString("\n") { "  ${it.title.take(30)} | ${it.author} | ${it.availability} | ${it.url}" }
            } catch (e: Throwable) {
                "[Pubu FAIL] ${lib.name} ${e.javaClass.simpleName}: ${e.message?.take(120)}"
            }
        }
    }

    @Test fun udnAggregate() {
        assumeTrue(System.getenv("LIVE") == "1")
        val t0 = System.currentTimeMillis()
        val per = Libraries.ALL.filter { it.udnCode != null }.parallelStream().map { lib ->
            lib.name to try { EbookSources.udn(lib.udnCode!!, q, 4) } catch (e: Throwable) { emptyList() }
        }.toList()
        val r = EbookSources.aggregate("udn 讀書館", per)
        println("[udn] ${System.currentTimeMillis() - t0}ms " + r.joinToString("\n") { e ->
            "${e.title.take(30)} | ${e.availability}\n" + e.holders.joinToString("\n") { "    ${it.library}：${it.availability}" }
        })
    }

    @Test fun ebooks() {
        assumeTrue(System.getenv("LIVE") == "1")
        println(try { "[NLPI] " + EbookSources.nlpi(q, 3).joinToString("\n  ") { "${it.title} | ${it.availability} | ${it.url}" } } catch (e: Throwable) { "[NLPI FAIL] $e" })
        parallel(Libraries.ALL.filter { it.udnCode != null || it.ebookService != null }) { lib ->
            val sb = StringBuilder(lib.name)
            lib.udnCode?.let { c -> sb.append("\n  udn: ").append(try { EbookSources.udn(c, q).joinToString("; ") { "${it.title.take(25)} ${it.availability}" }.ifEmpty { "0 筆" } } catch (e: Throwable) { "FAIL $e" }) }
            lib.ebookService?.let { c -> sb.append("\n  雲端: ").append(try { EbookSources.ebookService(c, q).joinToString("; ") { "${it.title.take(25)}" }.ifEmpty { "0 筆" } } catch (e: Throwable) { "FAIL $e" }) }
            sb.toString()
        }
    }
}
