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
            "data { id title author pubyear status { canBorrow canReserve } " +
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
        for (i in 0 until minOf(max, data.length())) {
            val b = data.getJSONObject(i)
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
                url = "$origin/book/${b.optString("id")}",
                availability = parts.joinToString("・").ifEmpty { if (canBorrow == true) "可借" else "目前借不到" },
                available = canBorrow,
                appPackages = listOf(Libraries.NLPI_READER_APP)
            )
        }
        return out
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
        val out = mutableListOf<EbookItem>()
        for (i in 0 until minOf(max, products.length())) {
            val p = products.getJSONObject(i)
            val has = p.optString("hasCopy") == "Y"
            val copy = p.optString("copy")
            val maxCopy = p.optString("maxCopy")
            out += EbookItem(
                platform = "udn 讀書館",
                title = unescape(p.optString("name")),
                url = "https://reading.udn.com/udnlib/$code/B/${p.optString("iid")}",
                availability = if (has) "可借 $copy/$maxCopy" else "已全部借出（共 $maxCopy 冊），可預約",
                available = has,
                appPackages = listOf(Libraries.UDN_APP)
            )
        }
        return out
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
                url = "https://www.ebookservice.tw/${code.second}/book/${h.optString("id")}",
                availability = "計次借閱，不用排隊（依該館每月額度）",
                available = true,
                appPackages = listOf(Libraries.EBOOKSERVICE_APP)
            )
        }
        return out
    }

    /** 比對用的書名：去掉空白標點、臺→台、全形轉半形、大小寫不分。 */
    fun titleKey(t: String): String =
        java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFKC)
            .replace('臺', '台').lowercase()
            .replace(Regex("[\\s\\p{P}\\p{S}]"), "")

    /**
     * 把各館在同一平台查到的書合併成一本一筆，底下列出哪幾館有、各館能不能借。
     * 排序：各館結果裡最前面的名次（相關度）優先，同名次再看有幾館可借。
     */
    fun aggregate(platform: String, perLib: List<Pair<String, List<EbookItem>>>, max: Int = 8): List<EbookItem> {
        data class G(val first: EbookItem, var best: Int, val holders: MutableList<EbookHolder>)
        val groups = LinkedHashMap<String, G>()
        for ((libName, items) in perLib) for ((i, e) in items.withIndex()) {
            val k = titleKey(e.title).ifEmpty { e.url }
            val g = groups.getOrPut(k) { G(e, i, mutableListOf()) }
            g.best = minOf(g.best, i)
            if (g.holders.none { it.library == libName }) g.holders += EbookHolder(libName, e.availability, e.available, e.url)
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
                    title = g.first.title,
                    author = g.first.author,
                    url = hs.first().url,
                    availability = if (ok > 0) "${hs.size} 館有，$ok 館現在可借" else "${hs.size} 館有，目前都借出",
                    available = if (ok > 0) true else if (hs.any { it.available == false }) false else null,
                    appPackages = g.first.appPackages,
                    holders = hs
                )
            }
    }
}
