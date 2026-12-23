package tw.codedolphin.tls

import org.json.JSONArray
import org.json.JSONObject

/** 電子書平台。都是公開、不用登入的查詢介面。 */
object EbookSources {

    /**
     * 國資圖電子書服務平台（ebook.nlpi.edu.tw）：先 GET /api/csid 拿 ecid／esid cookie，再 POST /api/graphql。
     * 書籍頁 /book/{id} 有 App Links，裝了「iLib Reader」會直接用 App 開。
     */
    fun nlpi(q: Query, max: Int = 6): List<EbookItem> {
        val http = HttpSession()
        val origin = "https://ebook.nlpi.edu.tw"
        http.get("$origin/api/csid")
        val field = when (q.mode) {
            SearchMode.TITLE -> "TI"
            SearchMode.AUTHOR -> "PN"
            SearchMode.ISBN -> "ISBN"
            SearchMode.KEYWORD -> "FullText"
        }
        val query = "query search(\$form: SearchForm!) { result: search(form: \$form) { " +
            "data { id title author pubyear isbn status { canBorrow canReserve } " +
            "authorization { reservations libraryLicenses { libraryCode libraryName licensedCopies availableCopies } } } " +
            "info { total } } }"
        val vars = JSONObject().put(
            "form", JSONObject()
                .put("searchField", JSONArray().put(field))
                .put("searchInput", JSONArray().put(q.text))
                .put("pageNo", 1)
        )
        val text = http.postJson(
            "$origin/api/graphql", JSONObject().put("query", query).put("variables", vars).toString(),
            mapOf("Origin" to origin, "Referer" to "$origin/search")
        )
        val data = JSONObject(text).optJSONObject("data")?.optJSONObject("result")?.optJSONArray("data")
            ?: return emptyList()
        val out = mutableListOf<EbookItem>()
        for (i in 0 until data.length()) {
            if (out.size >= max) break
            val b = data.getJSONObject(i)
            if (!relevant(q, HyLibSource.cleanTitle(b.optString("title")), b.optString("author"))) continue
            val lic = b.optJSONObject("authorization")?.optJSONArray("libraryLicenses") ?: JSONArray()
            var natAvail: Int? = null
            var natTotal: Int? = null
            var otherAvail = 0
            for (j in 0 until lic.length()) {
                val l = lic.getJSONObject(j)
                if (l.optString("libraryCode") == "A09110000E") {
                    natAvail = l.optInt("availableCopies")
                    natTotal = l.optInt("licensedCopies")
                } else otherAvail += l.optInt("availableCopies")
            }
            val st = b.optJSONObject("status")
            val canBorrow = st?.optBoolean("canBorrow")
            val resv = b.optJSONObject("authorization")?.optInt("reservations", 0) ?: 0
            val parts = mutableListOf<String>()
            if (natTotal != null) parts += "全國可借 $natAvail/$natTotal 冊"
            if (otherAvail > 0) parts += "縣市授權另有 $otherAvail 冊（限該縣市讀者）"
            if (canBorrow != true && st?.optBoolean("canReserve") == true) parts += "可預約"
            if (resv > 0) parts += "預約 $resv 人"
            out += EbookItem(
                platform = "國資圖電子書",
                title = HyLibSource.cleanTitle(b.optString("title")),
                author = b.optString("author"),
                isbns = bookIsbns(b.optString("isbn")),
                url = "$origin/book/${b.optString("id")}",
                availability = parts.joinToString("・").ifEmpty { if (canBorrow == true) "可借" else "目前借不到" },
                available = canBorrow,
                appPackages = listOf(Libraries.NLPI_READER_APP)
            )
        }
        return out
    }

    /**
     * 國資圖電子書平台是模糊比對（單字相符就回，加引號也沒用）：查「特殊傳說」回 131 筆，第一頁沒有一筆書名含這四個字。
     * 書名查詢要書名含每個查詢詞、作者查詢要作者含每個查詢詞（全半形、臺／台、標點視為相同）。
     * 關鍵字查詢比對的是全文，ISBN 由平台比對，都不過濾。
     */
    fun relevant(q: Query, title: String, author: String): Boolean {
        val field = when (q.mode) {
            SearchMode.TITLE -> title
            SearchMode.AUTHOR -> author
            SearchMode.ISBN, SearchMode.KEYWORD -> return true
        }
        val hay = Titles.key(field)
        return q.text.split(Regex("\\s+")).all { Titles.key(it) in hay }
    }

    /** 只留書的 ISBN-13（978／979 開頭）：雜誌條碼（977）和內部編號不算。 */
    fun bookIsbns(raw: String): List<String> = Isbn.all(raw).filter { it.startsWith("978") || it.startsWith("979") }

    /** 書頁上「ISBN」字樣後面接著的 ISBN（iRead、Pubu 的書頁有標籤）。書頁其他地方（推薦的書）的不算。 */
    fun isbnsAfterLabel(html: String): List<String> {
        val text = html.replace(Regex("<script.*?</script>", RegexOption.DOT_MATCHES_ALL), " ").replace(Regex("<[^>]+>"), " ")
        // 標籤和數字之間只能隔符號、空白（不能夾別的字），標籤後面是空的就不去拿旁邊別本書的號碼
        for (m in ISBN_AFTER_LABEL.findAll(text)) {
            val found = bookIsbns(m.groupValues[1])
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    private val ISBN_AFTER_LABEL = Regex("""ISBN(?:/ISSN)?[^A-Za-z0-9\u4e00-\u9fff]{0,400}([0-9][0-9\- ]{9,20}[0-9Xx])""")

    private val udnIsbnCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /**
     * udn 的書頁沒有 ISBN 標籤（網頁用 JS 畫，原始碼裡只有一串資料），整頁只有紙本和電子版兩個 ISBN，全取。
     * 同一本書各館的書 id（iid）一樣，每個 iid 只讀一次；讀不到不記，下次再試。
     */
    private fun udnIsbns(code: String, iid: String): List<String> {
        udnIsbnCache[iid]?.let { return it }
        val found = try {
            val page = HttpSession().get("https://reading.udn.com/udnlib/$code/B/$iid", timeoutMs = 20000)
            bookIsbns(Regex("97[89]\\d{10}").findAll(page).map { it.value }.distinct().joinToString(" ; "))
        } catch (e: Exception) { return emptyList() }
        udnIsbnCache[iid] = found
        return found
    }

    /** udn 讀書館：各館有自己的 siteId。copy/maxCopy 是可借冊數/總冊數。 */
    fun udn(code: String, q: Query, max: Int = 3): List<EbookItem> =
        variants(q).flatMap { udnOnce(code, it, max) }.distinctBy { it.url }.take(max)

    /** udn 和雲端書庫把「台」「臺」當不同字，兩種寫法都查。 */
    private fun variants(q: Query): List<Query> {
        val alt = when {
            q.text.contains('臺') -> q.text.replace('臺', '台')
            q.text.contains('台') -> q.text.replace('台', '臺')
            else -> return listOf(q)
        }
        return listOf(q, q.copy(text = alt))
    }

    /** 解 HTML 字元參照（雲端書庫偶爾會雙重編碼，像 &amp;#33;）。 */
    fun unescape(s: String): String {
        var t = s
        repeat(3) {
            val u = t.replace(Regex("&#(x?)([0-9a-fA-F]+);")) { m ->
                val n = if (m.groupValues[1].isEmpty()) m.groupValues[2].toIntOrNull() else m.groupValues[2].toIntOrNull(16)
                if (n == null) m.value else String(Character.toChars(n))
            }.replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
                .replace("&apos;", "'").replace("&amp;", "&")
            if (u == t) return t.trim()
            t = u
        }
        return t.trim()
    }

    private fun udnOnce(code: String, q: Query, max: Int): List<EbookItem> {
        val url = "https://reading.udn.com/udnLibService/libraryProduct/v4/searchBookData/$code" +
            "?kw=${Library.enc(q.text)}&opt=0&page=1&amount=$max"
        val j = JSONObject(HttpSession().get(url))
        if (j.optInt("status") != 200) throw IllegalStateException("udn 回應 ${j.optInt("status")}")
        val products = j.optJSONObject("data")?.optJSONArray("products") ?: return emptyList()
        return (0 until minOf(max, products.length())).map { products.getJSONObject(it) }.parallelMap { p ->
            val has = p.optString("hasCopy") == "Y"
            val copy = p.optString("copy")
            val maxCopy = p.optString("maxCopy")
            EbookItem(
                platform = "udn 讀書館",
                title = unescape(p.optString("name")),
                url = "https://reading.udn.com/udnlib/$code/B/${p.optString("iid")}",
                availability = if (has) "可借 $copy/$maxCopy" else "已全部借出（共 $maxCopy 冊），可預約",
                available = has,
                appPackages = listOf(Libraries.UDN_APP),
                isbns = udnIsbns(code, p.optString("iid"))
            )
        }
    }

    /** 台灣雲端書庫（遠流）：計次借閱，不用排隊，沒有逐冊狀態。 */
    fun ebookService(code: Pair<String, String>, q: Query, max: Int = 3): List<EbookItem> =
        variants(q).flatMap { ebookServiceOnce(code, it, max) }.distinctBy { it.url }.take(max)

    private fun ebookServiceOnce(code: Pair<String, String>, q: Query, max: Int): List<EbookItem> {
        // 範圍：0 全文、1 書名、2 全部欄位
        val scope = if (q.mode == SearchMode.TITLE) 1 else 2
        val url = "https://www.ebookservice.tw/api/1.00/search/web/${code.first}/$scope/$max/1?q=${Library.enc(q.text)}"
        val j = JSONObject(HttpSession().get(url))
        if (!j.optBoolean("success")) throw IllegalStateException("雲端書庫查詢失敗")
        val hits = j.optJSONObject("payload")?.optJSONObject("hits")?.optJSONArray("hit") ?: return emptyList()
        val out = mutableListOf<EbookItem>()
        for (i in 0 until minOf(max, hits.length())) {
            val h = hits.getJSONObject(i)
            val f = h.optJSONObject("fields") ?: JSONObject()
            val creators = f.optJSONArray("creators")
            val author = if (creators == null) "" else (0 until creators.length()).joinToString("、") {
                val c = creators.opt(it)
                if (c is JSONObject) c.optString("name", c.toString()) else c.toString()
            }
            out += EbookItem(
                platform = "台灣雲端書庫",
                title = unescape(f.optString("title")),
                author = author,
                // isbn 欄是紙本、電子版的 ISBN 混在一起的陣列，也會有雜誌條碼（977 開頭）和內部編號，只留書的 ISBN-13
                isbns = Isbn.all(f.optJSONArray("isbn")?.let { a -> (0 until a.length()).joinToString(" ; ") { a.optString(it) } }.orEmpty())
                    .filter { it.startsWith("978") || it.startsWith("979") },
                url = "https://www.ebookservice.tw/${code.second}/book/${h.optString("id")}",
                availability = "計次借閱，不用排隊（依該館每月額度）",
                available = true,
                appPackages = listOf(Libraries.EBOOKSERVICE_APP)
            )
        }
        return out
    }

    /** 比對用的書名，規則和書卡共用（[Titles.key]）：標點空白全半形大小寫臺台不分，文字和數字一個都不能少。 */
    fun titleKey(t: String): String = Titles.key(t)

    /**
     * 把各館在同一平台查到的書合併成一本一筆，底下列出哪幾館有、各館能不能借。
     * 先看 ISBN（規則見 [IsbnLinks]）。沒有 ISBN（或是套書）的才看書名，而且只在書名剛好對上一本有 ISBN 的書
     * （不是兩本以上）時併進去，不然就自己用書名併。
     * 排序：各館結果裡最前面的名次（相關度）優先，同名次再看有幾館可借。
     */
    fun aggregate(platform: String, perLib: List<Pair<String, List<EbookItem>>>, max: Int = 8): List<EbookItem> {
        class G(val first: EbookItem, var best: Int, val holders: MutableList<EbookHolder>, val items: MutableList<EbookItem>)
        val all = perLib.flatMap { (_, items) -> items }
        val links = IsbnLinks(all, { it.isbns }, { "e" }, { it.title })
        val index = java.util.IdentityHashMap<EbookItem, Int>().also { m -> all.forEachIndexed { i, e -> m[e] = i } }
        fun root(e: EbookItem): String? = links.root(index.getValue(e))
        // 書名 -> 有 ISBN 的書（以 ISBN 群的代表表示）
        val isbnGroupsByTitle = HashMap<String, MutableSet<String>>()
        for (e in all) root(e)?.let { isbnGroupsByTitle.getOrPut(titleKey(e.title)) { mutableSetOf() } += it }
        fun groupKey(e: EbookItem): String {
            root(e)?.let { return "i:$it" }
            val t = titleKey(e.title)
            val hit = isbnGroupsByTitle[t]
            return if (hit != null && hit.size == 1) "i:" + hit.first() else "t:" + t.ifEmpty { e.url }
        }
        val groups = LinkedHashMap<String, G>()
        for ((libName, items) in perLib) for ((i, e) in items.withIndex()) {
            val g = groups.getOrPut(groupKey(e)) { G(e, i, mutableListOf(), mutableListOf()) }
            g.best = minOf(g.best, i)
            g.items += e
            if (g.holders.none { it.library == libName }) g.holders += EbookHolder(libName, e.availability, e.available, e.url, e.title)
        }
        return groups.values
            .sortedWith(compareBy<G> { it.best }.thenByDescending { g -> g.holders.count { it.available == true } }
                .thenByDescending { it.holders.size })
            .take(max)
            .map { g ->
                val hs = g.holders.sortedWith(compareBy { h -> when (h.available) { true -> 0; null -> 1; false -> 2 } })
                val ok = hs.count { it.available == true }
                EbookItem(
                    platform = platform,
                    title = Titles.pickMajority(g.items.map { it.title }),
                    author = g.first.author,
                    url = hs.first().url,
                    availability = if (ok > 0) "${hs.size} 館有，$ok 館現在可借" else "${hs.size} 館有，目前都借出",
                    available = if (ok > 0) true else if (hs.any { it.available == false }) false else null,
                    appPackages = g.first.appPackages,
                    isbns = g.items.flatMap { links.isbns(index.getValue(it)) }.distinct(),
                    holders = hs
                )
            }
    }
}
