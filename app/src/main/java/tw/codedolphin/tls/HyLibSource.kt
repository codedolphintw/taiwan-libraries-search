package tw.codedolphin.tls

import org.json.JSONArray
import org.json.JSONObject

/**
 * 凌網 HyLib 新版 WebPAC 的 GraphQL API（/api/HyLibWS/graphql）。
 * 流程：先開首頁拿 HYSESSION cookie 和頁面裡的 csrfToken，之後每個 POST 都帶 X-CSRF-Token。
 * 查詢回傳的每一列都是 key/value 清單（LayoutReturnResult）。
 */
class HyLibSource(private val lib: Library) {
    private var http = HttpSession()
    private var csrf = ""
    private var fromCache = false

    init {
        // 慢館（花蓮）的首頁要等十幾秒、還會 503，但取得 token 之後的查詢只要不到一秒：工作階段留著下次用
        if (lib.slow) SESSIONS[lib.id]?.takeIf { System.currentTimeMillis() - it.at < SESSION_TTL_MS }?.let {
            http = it.http; csrf = it.csrf; fromCache = true
        }
    }
    private val api get() = "${lib.base}/api/HyLibWS/graphql"

    private fun ensureSession() {
        if (csrf.isNotEmpty()) return
        val html = retryOnce { http.get("${lib.base}/index", mapOf("Accept" to "text/html"), timeoutMs = if (lib.slow) 60000 else 15000) }
        csrf = Regex(""""csrfToken"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1) ?: ""
        if (lib.slow && csrf.isNotEmpty()) SESSIONS[lib.id] = Saved(http, csrf, System.currentTimeMillis())
    }

    private fun gql(op: String, query: String, variables: JSONObject, referer: String): JSONObject {
        val body = JSONObject()
            .put("operationName", op)
            .put("query", query)
            .put("variables", variables)
        val headers = mapOf(
            "x-csrf-token" to csrf,
            "Referer" to referer,
            "Origin" to originOf(lib.base)
        )
        // 有些館的伺服器偶爾逾時或回 5xx，重試一次
        val text = retryOnce { http.postJson(api, body.toString(), headers, timeoutMs = if (lib.slow) 60000 else 25000) }
        val json = JSONObject(text)
        val errors = json.optJSONArray("errors")
        if (json.isNull("data") && errors != null && errors.length() > 0) {
            throw IllegalStateException("查詢介面回報錯誤：" + errors.optJSONObject(0)?.optString("message"))
        }
        return json.optJSONObject("data") ?: JSONObject()
    }

    /** 回傳（總筆數, 書目清單），每筆書目附上逐冊館藏。用舊的工作階段失敗時，丟掉它、重新取得再查一次。 */
    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        if (!fromCache) return doSearch(q, maxRecords)
        return try {
            doSearch(q, maxRecords)
        } catch (e: Exception) {
            SESSIONS.remove(lib.id)
            http = HttpSession(); csrf = ""; fromCache = false
            doSearch(q, maxRecords)
        }
    }

    private fun doSearch(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        ensureSession()
        val field = Library.hylibField(q.mode)
        fun fetch(pageNo: Int): JSONObject? {
            val form = JSONObject()
                .put("searchField", JSONArray().put(field))
                .put("searchInput", JSONArray().put(q.text))
                .put("op", JSONArray())
                .put("keepsite", JSONArray())
                .put("cln", JSONArray())
                .put("queryString", "searchField=$field&searchInput=${Library.enc(q.text)}")
                .put("pageNo", pageNo)
                .put("limit", PAGE_LIMIT)
            return gql("search", SEARCH_QUERY, JSONObject().put("searchForm", form), lib.searchPageUrl(q)).optJSONObject("search")
        }
        val result = fetch(1) ?: return null to emptyList()
        val total = result.optJSONObject("info")?.optInt("total", -1)?.takeIf { it >= 0 }
        // 伺服器的排序不是依相關度（書名完全相同的常排在很後面，紙本書常排在影音、點字書後面），
        // 所以多拿一些自己排：一頁最多 100 筆，筆數更多時再拿第二頁（北市圖查「哈利波特」160 筆，紙本書大半在第 2 頁以後）
        var all = rows(result)
        if ((total ?: 0) > PAGE_LIMIT) {
            // 第二頁只是多拿一些來排序；它失敗不該讓第一頁的結果也作廢（會誤退回很慢的網頁讀取）
            try { fetch(2)?.let { all = all + rows(it) } } catch (e: Exception) { /* 只用第一頁 */ }
        }
        val rows = rank(all, q).take(maxRecords)
        // 每筆的逐冊館藏各自等網路，同時讀（高雄一筆就要幾秒，三筆接力會變很久）
        val records = rows.parallelMap { r ->
            val sid = r["sid"] ?: r["id"] ?: return@parallelMap emptyList<Record>()
            val detail = "${lib.base}/bookDetail/$sid"
            val isE = r["feaName"].orEmpty().contains("eresource", true)
            var copies = if (isE) emptyList() else try {
                holdings(sid, detail)
            } catch (e: Exception) {
                null
            }
            // 國資圖等館把電子書也列成館藏，狀態是「線上閱讀」
            val online = copies?.filter { it.status.contains("線上") }.orEmpty()
            val eByCopies = online.isNotEmpty() && online.size == copies?.size
            if (online.isNotEmpty()) copies = copies?.minus(online.toSet())
            val isbnField = r["isbn"].orEmpty().ifBlank { bookInfoIsbn(sid) }
            val base = Record(
                title = cleanTitle(r["title"] ?: "（無題名）"),
                author = r["author"].orEmpty(),
                year = r["pubyear"] ?: r["pubYear"] ?: Regex("(1[89]|20)\\d{2}").find(r["imprint"].orEmpty())?.value.orEmpty(),
                isbn = isbnField,
                detailUrl = detail,
                copies = copies ?: emptyList(),
                listCounts = if (isE) null else rowCounts(r)
                    ?: Classifier.listCounts(r.entries.joinToString(" ") { "${it.key} : ${it.value}" }),
                isEResource = isE || eByCopies,
                cover = Covers.clean(r["bookImg"], lib.base),
                isMedia = MediaKind.fromHyLibFea(r["feaName"].orEmpty()) || MediaKind.fromHyLibRow(r["ExecCode1"].orEmpty(), r["description"].orEmpty()),
                note = when {
                    isE || eByCopies -> "電子書／電子資源，請開館藏頁借閱"
                    copies == null -> "逐冊狀態讀取失敗，請開館藏頁查看"
                    copies!!.isEmpty() && rowCounts(r) == null -> "這筆目前沒有實體館藏（可能已下架或還在處理中）"
                    else -> ""
                }
            )
            val perVolume = if (!isE && copies != null && Isbn.all(isbnField).size >= 2) splitByVolume(sid, detail, copies!!, base) else null
            perVolume ?: listOf(base)
        }
        return total to records.flatten()
    }

    /**
     * 搜尋結果列沒有 ISBN 的館（北市圖、國資圖、嘉義市、花蓮）：用書目頁自己的 getBookInfo 查詢補。
     * s_isbn 是乾淨的 ISBN，isbn 欄可能帶「(平裝) :」。查不到就留空，不影響其他資料。
     */
    private fun bookInfoIsbn(sid: String): String = try {
        val vars = JSONObject().put("marcId", sid.toLong()).put("field", JSONArray().put("s_isbn").put("isbn"))
        val arr = gql("getBookInfo", BOOKINFO_QUERY, vars, "${lib.base}/bookDetail/$sid").optJSONArray("getBookInfo")
        val m = (0 until (arr?.length() ?: 0)).associate { arr!!.getJSONObject(it).optString("key") to arr.getJSONObject(it).optString("value") }
        m["s_isbn"].orEmpty().ifBlank { m["isbn"].orEmpty() }
    } catch (e: Exception) {
        ""
    }

    /**
     * 整套多集收在一筆的書目（每集各有 ISBN）：讀 MARC 的 020 冊次，再用每冊館藏索書號上的冊次把實體冊分到各集，
     * 回傳一集一筆。MARC 讀不出冊次、或有任何一冊對不到集數，就回 null，維持整套一筆（寧可不拆也不猜錯）。
     */
    private fun splitByVolume(sid: String, detail: String, copies: List<Copy>, base: Record): List<Record>? {
        val vols = try {
            val data = gql("getBookDetail", MARC_QUERY, JSONObject().put("id", sid.toLong()), detail)
            VolumeIsbns.fromMarc(data.optJSONObject("getBookDetail")?.optString("marc").orEmpty())
        } catch (e: Exception) {
            null
        } ?: return null
        return VolumeIsbns.split(base, vols, copies)
    }

    private fun holdings(sid: String, referer: String): List<Copy> {
        val all = mutableListOf<Copy>()
        var page = 1
        while (page <= 3) {
            val form = JSONObject()
                .put("marcId", sid.toLong())
                .put("pageNo", page)
                .put("limit", 100)
                .put("sort", "")
                .put("order", "")
                .put("keepSiteId", 0)
                .put("canShowHoldLendAndRead", 0)
                .put("keepSiteIdList", "")
                .put("holdVolumnDesc", "")
            val data = gql("getHoldByKeepSite", HOLD_QUERY, JSONObject().put("HoldForm", form), referer)
            val res = data.optJSONObject("getHoldByKeepSite") ?: break
            val rows = rows(res)
            rows.forEach { all += toCopy(it) }
            val total = res.optJSONObject("info")?.optInt("total", 0) ?: 0
            if (rows.size < 100 || all.size >= total) break
            page++
        }
        return all
    }

    private fun toCopy(r: Map<String, String>): Copy {
        val site = r["keepSiteLabelName"] ?: r["keepsiteName"] ?: ""
        val room = r["keepRoomLabelName"] ?: ""
        val branch = if (room.isNotBlank() && !room.startsWith(site)) "$site／$room" else room.ifBlank { site }
        val status = r["bookStatusLabelName"] ?: r["bookStatus"] ?: r["status"] ?: ""
        // purposeName 常是沒翻譯的代碼（common:webpac.purpose.2），這種就不顯示
        val usage = listOf(r["purposeName"], r["collectionDefLabelName"])
            .firstOrNull { !it.isNullOrBlank() && !it.startsWith("common:") }.orEmpty()
        val dueHint = r.entries.filter {
            it.key.contains("return", true) || it.key.contains("due", true) || it.key.contains("expire", true)
        }.joinToString(" ") { it.value }
        val extra = r.entries.filter {
            it.key.contains("reserv", true) || it.key.contains("read", true) || it.key.contains("note", true) ||
                it.key.contains("remark", true)
        }.joinToString(" ") { it.value }
        // 有些館把預約人數放成純數字欄位
        val holdNum = r.entries.firstOrNull {
            (it.key.contains("reserv", true) || it.key.contains("readCount", true)) && it.value.trim().matches(Regex("\\d+"))
        }?.value?.trim()
        // 冊次有時只在 volumeNumber 欄（索書號沒有），併進索書號，拆套書時才對得上
        val vol = r["volumeNumber"].orEmpty().trim()
        val rawCall = r["callNumber"] ?: r["callNo"] ?: ""
        val callNo = if (vol.isNotEmpty() && !rawCall.contains(vol, true)) "$rawCall $vol".trim() else rawCall
        val c = Classifier.copy(branch, callNo, usage, status, extra, dueHint)
        return if (c.holds == null && holdNum != null) c.copy(holds = holdNum.toInt()) else c
    }

    private class Saved(val http: HttpSession, val csrf: String, val at: Long)

    companion object {
        private val SESSIONS = java.util.concurrent.ConcurrentHashMap<String, Saved>()
        private const val SESSION_TTL_MS = 20 * 60 * 1000L
        /** 伺服器一頁最多回 100 筆（要求更多也只給 100）。 */
        private const val PAGE_LIMIT = 100
        private const val SEARCH_QUERY =
            "query search(\$searchForm: SearchForm) { search(Input: \$searchForm) { " +
                "list { values { ref { key value } } } info { total } } }"
        private const val MARC_QUERY =
            "query getBookDetail(\$id: Int) { getBookDetail(id: \$id) { marc } }"
        private const val BOOKINFO_QUERY =
            "query getBookInfo(\$marcId: Int, \$field: [String]) { getBookInfo(marcId: \$marcId, field: \$field) { key value } }"
        private const val HOLD_QUERY =
            "query getHoldByKeepSite(\$HoldForm: HoldForm) { getHoldByKeepSite(Input: \$HoldForm) { " +
                "list { values { ref { key value } } } info { total count } } }"

        fun originOf(url: String): String {
            val u = java.net.URI(url)
            return "${u.scheme}://${u.host}"
        }

        fun rows(result: JSONObject): List<Map<String, String>> {
            val values = result.optJSONObject("list")?.optJSONArray("values") ?: return emptyList()
            val out = mutableListOf<Map<String, String>>()
            for (i in 0 until values.length()) {
                val ref = values.optJSONObject(i)?.optJSONArray("ref") ?: continue
                val m = LinkedHashMap<String, String>()
                for (j in 0 until ref.length()) {
                    val kv = ref.optJSONObject(j) ?: continue
                    val k = kv.optString("key")
                    val v = if (kv.isNull("value")) "" else kv.opt("value").toString()
                    if (k.isNotEmpty()) m[k] = v
                }
                out += m
            }
            return out
        }

        /** 搜尋結果列上的數字欄位（館藏、在架、借出、可預約、預約人數）。 */
        fun rowCounts(r: Map<String, String>): ListCounts? {
            fun n(k: String) = r[k]?.trim()?.toIntOrNull()
            val total = n("holdNum") ?: return null
            return ListCounts(total, n("onShelveNum"), n("checkoutNum"), n("allowBookingNum"), n("waitBookingNum"))
        }

        private fun norm(t: String) = t.replace(Regex("<[^>]+>|&[a-z]+;|[\\s\\p{P}\\p{S}]"), "")
            .replace('臺', '台').lowercase()

        /**
         * 資料類型的順序：紙本圖書 ＜ 其他 ＜ 電子 ＜ 影音 ＜ 點字書。HyLib 的 feaName 結尾是 book／media／brj／eresource／other；
         * 沒有這個欄位的來源（新北、CFM 等）視為圖書，不扣分，電子資源照舊排後面。
         */
        private fun typeTier(feaName: String): Int = when (feaName.substringAfterLast('.').lowercase()) {
            "", "book" -> 0
            "other" -> 1
            "eresource" -> 2
            "media" -> 3
            "brj" -> 4
            else -> 1
        }

        /** 依相關度排序：書名完全相同 > 開頭相同 > 包含；同級時紙本圖書優先、再影音、點字書最後，再看館藏多的。 */
        fun rank(rows: List<Map<String, String>>, q: Query): List<Map<String, String>> {
            if (q.mode == SearchMode.ISBN) return rows
            val key = norm(q.text)
            return rows.withIndex().sortedWith(compareBy<IndexedValue<Map<String, String>>>({ (_, r) ->
                val title = r["title"].orEmpty()
                val main = norm(title.split(" : ", " = ", " / ", "：")[0])
                val full = norm(title)
                val au = norm(r["author"].orEmpty())
                when {
                    main == key -> 0
                    main.startsWith(key) -> 1
                    q.mode == SearchMode.AUTHOR && au.contains(key) -> 1
                    full.contains(key) -> 2
                    else -> 3
                }
            }, { typeTier(it.value["feaName"].orEmpty()) },
                { -(it.value["holdNum"]?.toIntOrNull() ?: 0) }, { it.index })).map { it.value }
        }

        fun cleanTitle(t: String) = EbookSources.unescape(t.replace(Regex("<[^>]+>"), "")).replace(Regex("\\s+"), " ")
            .trim().removeSuffix("/").trim()
    }
}
