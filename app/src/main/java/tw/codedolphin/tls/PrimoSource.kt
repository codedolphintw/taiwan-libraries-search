package tw.codedolphin.tls

import org.json.JSONArray
import org.json.JSONObject

/**
 * Ex Libris Primo VE（新版 NDE 介面）的公開查詢介面，用於國家圖書館和幾所大學。
 *  GET {base}/primaws/rest/pub/pnxs?q=any,contains,字&inst=…&vid=…&skipDelivery=N
 * 不需登入。skipDelivery=N 時每筆會附 delivery.holding：各館藏地（主館藏地／子館藏地／索書號）與
 * availabilityStatus（available／unavailable／check_holdings）。這是「每個館藏地」一列，不是逐冊；
 * 逐冊資料在需要登入憑證的 priv 介面，不使用。
 */
class PrimoSource(private val lib: Library, private val cfg: Config) {
    /** nde：新版 NDE 介面（館藏頁在 /nde/），否則是舊版 /discovery/。 */
    data class Config(val inst: String, val vid: String, val inLibraryOnly: Boolean, val nde: Boolean = true)

    private val http = HttpSession()
    private val base = lib.base.trimEnd('/')

    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        val url = apiUrl(base, cfg, field(q.mode), queryText(q.text, q.mode), 20)
        val j = JSONObject(http.get(url, mapOf("Accept" to "application/json"), timeoutMs = 30000))
        val total = j.optJSONObject("info")?.optInt("total", -1)?.takeIf { it >= 0 }
        val docs = parseDocs(j.optJSONArray("docs") ?: JSONArray(), cfg.inLibraryOnly)
        val byId = docs.associateBy { it.first["rid"] }
        val top = HyLibSource.rank(docs.map { it.first }, q).take(maxRecords)
        return total to top.mapNotNull { h -> byId[h["rid"]]?.let { toRecord(it.first, it.second) } }
    }

    private fun toRecord(h: Map<String, String>, copies: List<Copy>): Record {
        val eOnly = copies.isEmpty() && h["eres"] == "1"
        return Record(
            title = h["title"].orEmpty().ifBlank { "（無題名）" },
            author = h["author"].orEmpty(),
            year = h["year"].orEmpty(),
            isbn = h["isbn"].orEmpty(),
            detailUrl = "$base/${if (cfg.nde) "nde" else "discovery"}/fulldisplay?docid=${h["rid"]}&context=L&vid=${Library.enc(cfg.vid)}&lang=zh-tw",
            copies = copies,
            isEResource = eOnly,
            isMedia = h["media"] == "1",
            note = when {
                eOnly -> "電子版或數位資源，請開館藏頁查看取用方式"
                copies.isEmpty() -> "這筆沒有實體館藏資訊，請開館藏頁"
                else -> "依館藏地顯示，不是逐冊；同一館藏地可能不只一冊"
            }
        )
    }

    companion object {
        /**
         * 字詞相鄰：每個詞各自加雙引號。Primo 的 contains 不加引號時會把查詢詞拆開、不相鄰地比對，
         * 查「特殊傳說」在中央、臺大、成大、國衛院各回 1～6 筆不相關的論文（書名沒有這個詞），淡江回 142 筆；加引號後是 0 筆（實際沒有這本）。
         * 查詢詞中間有空白時要逐詞加引號、不能整串：整串要求整串相鄰，「哈利波特 魔法石」變 0 筆（書名是「哈利波特：神秘的魔法石」）；
         * 逐詞加引號時詞和詞之間仍是「且」。抽樣 5 個書名、18 校，書名真的有查詢詞的筆數加引號前後沒有減少。ISBN 不加。
         */
        fun queryText(text: String, mode: SearchMode): String {
            if (mode == SearchMode.ISBN) return text
            val words = text.split(Regex("\\s+")).map { it.replace("\"", "") }.filter { it.isNotBlank() }
            return if (words.isEmpty()) text else words.joinToString(" ") { "\"$it\"" }
        }

        /** 查詢用的 API 網址（搜尋和「狀態」頁共用，狀態頁才會測到和查詢一樣的路徑）。 */
        fun apiUrl(base: String, cfg: Config, field: String, text: String, limit: Int) =
            "$base/primaws/rest/pub/pnxs?q=$field,contains,${Library.enc(text)}" +
                "&limit=$limit&offset=0&scope=MyInstitution&tab=LibraryCatalog&inst=${cfg.inst}" +
                "&vid=${Library.enc(cfg.vid)}&lang=zh-tw&pcAvailability=true&skipDelivery=N&sort=rank&rtaLinks=true"

        val CONFIGS = mapOf(
            "ncl" to Config("886NCL_INST", "886NCL_INST:LIB", inLibraryOnly = true),
            "ntu" to Config("886NTU_INST", "886NTU_INST:886NTU_INST_NDE", inLibraryOnly = false),
            "nccu" to Config("886NCCU_INST", "886NCCU_INST:886NCCU_INST", inLibraryOnly = false, nde = false),
            "ncku" to Config("886NCKU_INST", "886NCKU_INST:886NCKU_INST", inLibraryOnly = false, nde = false),
            "ncu" to Config("886UST_NCU", "886UST_NCU:886UST_NCU", inLibraryOnly = false, nde = false),
            "nycu" to Config("886UST_NYCU", "886UST_NYCU:886UST_NYCU", inLibraryOnly = false, nde = false),
            "scu" to Config("886UCO_SCU", "886UCO_SCU:886SCU_INST", inLibraryOnly = false, nde = false),
            "mcu" to Config("886UCO_MCU", "886UCO_MCU:886MCU_INST", inLibraryOnly = false, nde = false),
            "tku" to Config("886UCO_TKU", "886UCO_TKU:886TKU_INST", inLibraryOnly = false, nde = false),
            "cycu" to Config("886CYCU_INST", "886CYCU_INST:886CYCU_INST", inLibraryOnly = false, nde = false),
            "nchu" to Config("886NCHU_INST", "886NCHU_INST:886NCHU_INST", inLibraryOnly = false, nde = false),
            "fcu" to Config("886FCU_INST", "886FCU_INST:886FCU_INST", inLibraryOnly = false, nde = false),
            "nkust" to Config("886NKUST_INST", "886NKUST_INST:86NKUST", inLibraryOnly = false, nde = false),
            "nkuht" to Config("886NKUHT_INST", "886NKUHT_INST:886NKUHT_INST", inLibraryOnly = false, nde = false),
            "nsysu" to Config("886NSYSU_INST", "886NSYSU_INST:886NSYSU_INST", inLibraryOnly = false, nde = false),
            "ccu" to Config("886CCU_INST", "886CCU_INST:886CCU_INST", inLibraryOnly = false, nde = false),
            "nhri" to Config("886NHRI_INST", "886NHRI_INST:886NHRI_INST", inLibraryOnly = false, nde = false),
            "nthu" to Config("886UST_NTHU", "886UST_NTHU:886UST_NTHU", inLibraryOnly = false, nde = false)
        )

        fun field(m: SearchMode) = when (m) {
            SearchMode.TITLE -> "title"
            SearchMode.AUTHOR -> "creator"
            SearchMode.ISBN -> "isbn"
            SearchMode.KEYWORD -> "any"
        }

        private fun JSONObject?.first(key: String): String {
            val v = this?.opt(key) ?: return ""
            return when (v) {
                is JSONArray -> if (v.length() > 0) v.optString(0) else ""
                JSONObject.NULL -> ""
                else -> v.toString()
            }.trim()
        }

        private fun JSONObject?.all(key: String): List<String> {
            val v = this?.opt(key) ?: return emptyList()
            return when (v) {
                is JSONArray -> (0 until v.length()).map { v.optString(it).trim() }.filter { it.isNotEmpty() && it != "null" }
                JSONObject.NULL -> emptyList()
                else -> listOf(v.toString().trim())
            }
        }

        /** pnxs 回應的 docs：每筆題名、作者等欄位，加上館藏地狀態。 */
        fun parseDocs(docs: JSONArray, inLibraryOnly: Boolean): List<Pair<Map<String, String>, List<Copy>>> =
            (0 until docs.length()).mapNotNull { i ->
                val d = docs.optJSONObject(i) ?: return@mapNotNull null
                val pnx = d.optJSONObject("pnx") ?: return@mapNotNull null
                val display = pnx.optJSONObject("display")
                val addata = pnx.optJSONObject("addata")
                val control = pnx.optJSONObject("control")
                val rid = control.first("recordid").ifBlank { return@mapNotNull null }
                val delivery = d.optJSONObject("delivery")
                val cats = delivery.all("deliveryCategory")
                val holdings = delivery?.optJSONArray("holding") ?: JSONArray()
                val copies = (0 until holdings.length()).mapNotNull { k ->
                    holdings.optJSONObject(k)?.let { holding(it, inLibraryOnly) }
                }
                val authors = display.all("creator").ifEmpty { display.all("contributor") }
                val h = mapOf(
                    "rid" to rid,
                    // 有些館（台大）題名後面帶「 / 著者敘述」，去掉
                    "title" to HyLibSource.cleanTitle(display.first("title").substringBefore(" / ")),
                    "author" to authors.joinToString("; ").replace(Regex("[$][$]Q.*"), "").trim(),
                    "year" to (Regex("""\d{4}""").find(display.first("creationdate"))?.value ?: ""),
                    "isbn" to addata.all("isbn").joinToString(" ; "),
                    "media" to if (MediaKind.fromPrimoType(display.all("type"))) "1" else "",
                    "eres" to if (cats.any { it.startsWith("Alma-E") || it.startsWith("Alma-D") || it.contains("Remote") }) "1" else "0",
                    "holdNum" to copies.size.toString(),
                    "feaName" to if (copies.isEmpty() && cats.none { it == "Alma-P" }) "eresource" else ""
                )
                h to copies
            }

        fun holding(o: JSONObject, inLibraryOnly: Boolean): Copy {
            val branch = listOf(o.optString("mainLocation"), o.optString("subLocation"))
                .filter { it.isNotBlank() && it != "null" }.joinToString(" ")
            val call = o.optString("callNumber").takeUnless { it == "null" }.orEmpty().trim()
            val st = o.optString("availabilityStatus")
            val (status, cat) = when (st) {
                "available" -> if (inLibraryOnly) "可調閱（限館內閱覽）" to Category.IN_LIBRARY_ONLY
                else "在架" to Category.ON_SHELF
                "unavailable" -> (if (inLibraryOnly) "目前不可調閱" else "不在架（借出或處理中）") to Category.UNAVAILABLE
                else -> "請開館藏頁查看" to Category.UNKNOWN
            }
            return Copy(
                branch = branch,
                callNo = call,
                usage = if (inLibraryOnly) "限館內閱覽" else "",
                status = status,
                category = cat,
                dueDate = null,
                holds = null,
                // 國圖限館內；大學的預約只給該校讀者，所以一律不標可預約
                notReservable = true
            )
        }
    }
}
