package tw.codedolphin.tls

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 新北市立圖書館（Miracle）的公開館藏搜尋 API，就是官網前端自己用的那支，不需登入。
 * 前端協定：每個請求帶 Api-Sign 標頭；搜尋條件和回應用 AES-128-CBC 加密，
 * 金鑰由伺服器的 NewWebPac/isEncryption 公開提供。
 * 搜尋結果只有冊數與在架數，逐冊的館別、狀態、到期日用 CatGetBibByBibId 查；失敗才退回 WebSource 讀書目頁。
 */
class NtpcSource(private val lib: Library, private val web: WebSource?) {
    private val http = HttpSession()
    private val origin = HyLibSource.originOf(lib.base)
    private val api = "$origin/MiracleRwdApi/"

    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        check(Crypto.configured) { "沒有設定新北簽章常數" }
        val k = encryptionKeys().also { keys = it }
        val form = JSONObject()
            .put("searchsQuerys", JSONArray())
            .put("q", q.text)
            .put("type", "1")
            .put("start", 1)
            .put("rows", 50)
            .put("facet", false)
            .put("fqs", JSONArray())
            .put("lang", 4)
            .put("facetOrders", JSONArray().put("relevance").put("des"))
        val raw = http.postJson(api + "simpleSerach", encode(form, k), headers(post = true), timeoutMs = 25000)
        val resp = decodeResponse(raw, k)
        val data = resp.optJSONObject("serach") ?: throw IllegalStateException("新北查詢介面格式改變")
        val total = if (data.has("total")) data.optInt("total") else null
        val books = data.optJSONArray("bookinfo") ?: JSONArray()
        val rows = (0 until books.length()).map { toRow(books.getJSONObject(it)) }
        val records = HyLibSource.rank(rows, q).take(maxRecords).flatMap { r ->
            val isE = r["feaName"] == "eresource"
            val url = "${lib.base}/content?mId=${r["sid"]}"
            var isbnLines: List<String> = emptyList()
            val copies = if (isE) null else try {
                bibDetail(r["sid"].orEmpty()).let { (c, lines) -> isbnLines = lines; c }
            } catch (e: Exception) {
                try { web?.detail(url) } catch (e2: Exception) { null }
            }
            val counts = ListCounts(total = r["holdNum"]?.toIntOrNull(), available = r["onShelveNum"]?.toIntOrNull())
            val base = Record(
                title = HyLibSource.cleanTitle(r["title"].orEmpty()).removeSuffix("=").trim().ifBlank { "（無題名）" },
                author = r["author"].orEmpty(),
                year = r["year"].orEmpty(),
                isbn = r["isbn"].orEmpty(),
                detailUrl = url,
                copies = copies ?: emptyList(),
                listCounts = if (isE) null else counts,
                isEResource = isE,
                cover = Covers.clean(r["cover"], lib.base),
                isMedia = MediaKind.fromHyLibFea(r["feaName"].orEmpty()),
                note = when {
                    isE -> "電子書／電子資源，請開館藏頁借閱"
                    copies == null && (counts.total ?: 0) > 0 -> "逐冊狀態讀取失敗，下面是搜尋結果上的冊數"
                    copies?.isEmpty() == true && (counts.total ?: 0) == 0 -> "這筆目前沒有實體館藏（可能已下架或還在處理中）"
                    else -> ""
                }
            )
            // 整套多冊收在一筆書目（噩盡島 13 冊 486 本館藏）：書目上每個 ISBN 標了冊次，館藏冊的索書號也有，拆成一冊一筆
            val perVolume = if (copies != null && Isbn.all(base.isbn).size >= 2)
                VolumeIsbns.fromIsbnLines(isbnLines)?.let { VolumeIsbns.split(base, it, copies) } else null
            perVolume ?: listOf(base)
        }
        return total to records
    }

    private fun toRow(b: JSONObject): Map<String, String> {
        fun arr(k: String) = b.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it).trim().trimEnd(',', ';', ' ') } }
            ?.filter { it.isNotBlank() }.orEmpty()
        val isE = b.optString("recordType").contains("電子") || b.optString("onlineUrl").isNotBlank()
        return mapOf(
            "sid" to b.optString("mId"),
            "title" to b.optString("title"),
            "author" to arr("authors").distinct().let { a -> a.filter { x -> a.none { it != x && it.startsWith(x) } } }.joinToString("、"),
            "isbn" to arr("isbns").joinToString(" ; "),
            "year" to b.optString("year"),
            "cover" to b.optString("externalCoverUrl"),
            "feaName" to when {
                isE -> "eresource"
                b.optString("recordType").let { it.contains("視聽") || it.contains("影音") } -> "media"
                else -> "book"
            },
            "holdNum" to b.optInt("itemCount", 0).toString(),
            "onShelveNum" to b.optInt("onshelfItemCount", 0).toString()
        )
    }

    /** 逐冊館藏：官網書目頁「館藏」分頁用的 CatGetBibByBibId。 */
    fun items(bibId: String): List<Copy> = bibDetail(bibId).first

    /** 逐冊館藏，加上書目上「ISBN」欄的每一行（有的整套書每行標了冊次）。 */
    fun bibDetail(bibId: String): Pair<List<Copy>, List<String>> {
        val k = keys ?: encryptionKeys().also { keys = it }
        val form = JSONObject()
            .put("langId", 4).put("bibId", bibId).put("locations", "").put("itemStatus", "")
            .put("recordsPerpage", "500").put("page", "1").put("year", "").put("volumeNumber", "")
        val raw = http.postJson(api + "CatGetBibByBibId", encode(form, k), headers(post = true), timeoutMs = 25000)
        val bib = decodeResponse(raw, k).optJSONObject("bibliographic")
            ?: throw IllegalStateException("新北館藏介面格式改變")
        val isbnLines = bib.optJSONObject("briefBib")?.optJSONArray("record")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("caption") == "ISBN" }.map { it.optString("value") }
        }.orEmpty()
        val arr = bib.optJSONArray("items") ?: return emptyList<Copy>() to isbnLines
        val copies = (0 until arr.length()).map { i ->
            val it = arr.getJSONObject(i)
            val vol = it.optString("volume_number").trim()
            Classifier.copy(
                branch = it.optString("area_name"),
                callNo = it.optString("call_number"),
                usage = it.optString("item_class_name"),
                status = it.optString("book_status"),
                extra = if (it.optString("allow_reserve") == "0") "不可預約" else "",
                dueHint = it.optString("borrowduedate")
            ).let { c -> if (vol.isNotEmpty() && !c.callNo.contains(vol)) c.copy(callNo = "${c.callNo} $vol".trim()) else c }
        }
        return copies to isbnLines
    }

    private var keys: Pair<ByteArray, ByteArray>? = null

    private fun encode(form: JSONObject, keys: Pair<ByteArray, ByteArray>?): String =
        if (keys == null) form.toString()
        // 不能用 JSONObject.quote：它會把 base64 裡的 "/" 跳脫成 "\/"，伺服器收到就回 HTTP 400（實測）。base64 本身沒有需要跳脫的字元。
        else "\"" + b64(Crypto.aes(form.toString().toByteArray(Charsets.UTF_8), keys.first, keys.second, true)) + "\""

    /** 回傳 (key, iv)；伺服器說不加密時回傳 null。 */
    private fun encryptionKeys(): Pair<ByteArray, ByteArray>? {
        val j = JSONObject(http.get(api + "NewWebPac/isEncryption", headers(post = false)))
        val k = j.optJSONObject("aesKey") ?: throw IllegalStateException("新北查詢介面格式改變")
        if (k.optString("isEncryption") != "true") return null
        return unb64(k.getString("secretKey")) to unb64(k.getString("iv"))
    }

    private fun decodeResponse(raw: String, keys: Pair<ByteArray, ByteArray>?): JSONObject {
        val t = raw.trim()
        if (t.startsWith("{")) return JSONObject(t)
        // 回應可能是 JSON 字串，也可能是沒加引號的 base64
        val cipherText = if (t.startsWith("\"")) JSONTokener(t).nextValue() as String else t
        val k = keys ?: throw IllegalStateException("新北查詢介面格式改變")
        return JSONObject(String(Crypto.aes(unb64(cipherText), k.first, k.second, false), Charsets.UTF_8))
    }

    private fun headers(post: Boolean): Map<String, String> {
        val h = mutableMapOf(
            "Accept" to "application/json, text/plain, */*",
            "Api-Sign" to Crypto.sign(),
            "Api-Sign-Key" to "1",
            "Language" to "4",
            "Referer" to "${lib.base}/"
        )
        if (post) h["Origin"] = origin
        return h
    }

    object Crypto {
        // 簽章常數不放在原始碼裡：編譯時從 local.properties 的 ntpc.signKey／ntpc.signIv 讀進 BuildConfig。
        // 沒填的話新北直連 API 不能用，App 會自動改用背景網頁讀取。
        private val SIGN_KEY = BuildConfig.NTPC_SIGN_KEY.toByteArray()
        private val SIGN_IV = BuildConfig.NTPC_SIGN_IV.toByteArray()
        val configured get() = SIGN_KEY.size == 16 && SIGN_IV.size == 16

        fun aes(data: ByteArray, key: ByteArray, iv: ByteArray, encrypt: Boolean): ByteArray {
            val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
            c.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return c.doFinal(data)
        }

        fun sign(now: Long = System.currentTimeMillis(), key: ByteArray = SIGN_KEY, iv: ByteArray = SIGN_IV): String {
            check(key.size == 16 && iv.size == 16) { "沒有設定新北簽章常數" }
            val v = "$now,${UUID.randomUUID()}".toByteArray()
            return b64(b64(aes(v, key, iv, true)).toByteArray())
        }
    }

    companion object {
        fun b64(b: ByteArray): String = java.util.Base64.getEncoder().encodeToString(b)
        fun unb64(s: String): ByteArray = java.util.Base64.getDecoder().decode(s.trim())
    }
}
