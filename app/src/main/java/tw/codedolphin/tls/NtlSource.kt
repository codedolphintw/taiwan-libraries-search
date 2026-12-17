package tw.codedolphin.tls

import org.json.JSONArray
import org.json.JSONObject

/**
 * 國立臺灣圖書館「館藏查詢系統」（cis2.ntl.edu.tw，後端 Aleph）。
 * 搜尋結果是一般 HTML；網站自己的前端再用兩支公開的 JSON 介面補資料：
 *  - /ajax/docids/?docids=a,b   每筆的館藏總數與「已借出或不能外借」數
 *  - /ajax/detail/?docid=x      逐冊的館藏地、借閱方式、狀態（到期日）、預約人數
 */
class NtlSource(private val lib: Library) {
    private val http = HttpSession()
    private val base = lib.base.trimEnd('/')
    private val ajaxHeaders = mapOf("X-Requested-With" to "XMLHttpRequest", "Referer" to "$base/search/")

    fun search(q: Query, maxRecords: Int): Pair<Int?, List<Record>> {
        val html = http.get(searchUrl(q, 40), timeoutMs = 25000)
        val (total, hits) = parseSearch(html)
        val top = HyLibSource.rank(hits, q).take(maxRecords)
        val counts = try {
            docCounts(top.mapNotNull { it["docid"]?.takeIf { d -> d.isNotBlank() } })
        } catch (e: Exception) {
            emptyMap()
        }
        val records = top.parallelMap { h ->
            val docid = h["docid"].orEmpty()
            val copies = if (docid.isBlank()) null else try {
                items(docid)
            } catch (e: Exception) {
                null
            }
            val c = counts[docid]
            Record(
                title = h["title"].orEmpty().ifBlank { "（無題名）" },
                author = h["author"].orEmpty(),
                year = h["year"].orEmpty(),
                isbn = try {
                    detailIsbn(http.get("$base/detail/${h["sid"]}/", timeoutMs = 20000))
                } catch (e: Exception) {
                    "" // 讀不到只是少一個 ISBN：這筆留在「沒有 ISBN」的卡片，不影響館藏
                },
                detailUrl = "$base/detail/${h["sid"]}/",
                isEResource = h["eres"] == "1",
                copies = copies ?: emptyList(),
                // 搜尋頁的冊數有時和逐冊清單對不上，逐冊讀得到時以逐冊為準
                listCounts = if (copies == null) c else null,
                note = when {
                    copies == null && c != null -> "逐冊狀態讀取失敗，下面是搜尋結果上的冊數"
                    copies == null -> "逐冊狀態讀取失敗，請開館藏頁查看"
                    copies.isEmpty() -> "這筆目前沒有實體館藏（可能是電子資源，請開館藏頁）"
                    else -> ""
                }
            )
        }
        return total to records
    }

    fun searchUrl(q: Query, pageSize: Int = 10): String =
        "$base/search/?query_term=${Library.enc(q.text)}&query_field=${field(q.mode)}" +
            "&query_op=and&match_type=phrase&page_size=$pageSize"

    private fun docCounts(docids: List<String>): Map<String, ListCounts> {
        if (docids.isEmpty()) return emptyMap()
        val j = JSONObject(http.get("$base/ajax/docids/?docids=${docids.joinToString(",")}", ajaxHeaders))
        val out = HashMap<String, ListCounts>()
        for (k in j.keys()) {
            val arr = j.optJSONArray(k) ?: continue
            var total = 0
            var out2 = 0
            var any = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val f = o.optString("f").toIntOrNull() ?: continue
                total += f
                out2 += o.optString("g").toIntOrNull() ?: 0
                any = true
            }
            if (any) out[k] = ListCounts(total = total, available = (total - out2).coerceAtLeast(0))
        }
        return out
    }

    fun items(docid: String): List<Copy> =
        parseItems(JSONArray(http.get("$base/ajax/detail/?docid=$docid", ajaxHeaders + ("Referer" to "$base/"), timeoutMs = 20000)))

    companion object {
        fun field(m: SearchMode) = when (m) {
            SearchMode.TITLE -> "title"
            SearchMode.AUTHOR -> "author"
            SearchMode.ISBN -> "issn_isbn"
            SearchMode.KEYWORD -> "text"
        }

        private val DUE = Regex("""^(\d{4})(\d{2})(\d{2})""")

        /** 書目頁（/detail/<sid>/）的「ISBN： 9789861757278 (平裝)」；搜尋結果頁沒有這欄。沒有就回空字串。 */
        fun detailIsbn(html: String): String {
            val text = html.replace(Regex("<script.*?</script>", RegexOption.DOT_MATCHES_ALL), " ")
                .replace(Regex("<[^>]+>"), " ")
            val seg = Regex("""ISBN\s*[：:]\s*(.{0,80})""").find(text)?.groupValues?.get(1) ?: return ""
            return Isbn.all(seg).joinToString(" ; ")
        }

        /** 搜尋結果頁：每筆的系統號、題名、作者、年份、Aleph docid。 */
        fun parseSearch(html: String): Pair<Int?, List<Map<String, String>>> {
            val text = html.replace(Regex("<[^>]+>"), " ")
            val total = Regex("""共\s*([\d,]+)\s*筆""").find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            val start = html.indexOf("searchResult")
            if (start < 0) return total to emptyList()
            val blocks = html.substring(start).split("<li class=\"list-group-item").drop(1)
            val hits = blocks.mapNotNull { b ->
                val a = Regex("""<a href="/detail/(\d+)/[^"]*">(.*?)</a>""", RegexOption.DOT_MATCHES_ALL).find(b)
                    ?: return@mapNotNull null
                val full = clean(a.groupValues[2])
                fun p(label: String) = Regex("""<p[^>]*>\s*$label\s*[\:：]\s*(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
                    .find(b)?.groupValues?.get(1)?.let { clean(it) }.orEmpty()
                mapOf(
                    "sid" to a.groupValues[1],
                    "title" to Titles.display(full),
                    "eres" to if (full.contains("[電子資源]")) "1" else "",
                    "author" to p("作者"),
                    "year" to (Regex("""(\d{4})""").findAll(p("出版")).lastOrNull()?.value ?: ""),
                    "docid" to (Regex("""id="detial_(\d+)"""").find(b)?.groupValues?.get(1) ?: ""),
                    "callNo" to p("索書號")
                )
            }
            return total to hits
        }

        /** /ajax/detail 的逐冊資料。網站前端的狀態寫法：postitemstatus 有值就照它，否則看到期日、預約架、處理狀態。 */
        fun parseItems(arr: JSONArray): List<Copy> = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val post = o.optString("postitemstatus").trim()
            val dueRaw = o.optString("loan_duedate").ifBlank { o.optString("load_duedate") }.trim()
            val dueFromPost = DUE.find(post)
            val ips = o.optString("itemprocessstatus").trim().takeUnless { it.equals("not in process", true) }.orEmpty()
            val status = when {
                dueFromPost != null -> "借出 ${dueFromPost.groupValues[1]}/${dueFromPost.groupValues[2]}/${dueFromPost.groupValues[3]}"
                post.isNotEmpty() -> post
                dueRaw.isNotEmpty() -> "借出 " + (DUE.find(dueRaw)?.let { "${it.groupValues[1]}/${it.groupValues[2]}/${it.groupValues[3]}" } ?: dueRaw)
                o.optString("onhold") == "Y" -> "在預約架上"
                ips.isNotEmpty() -> ips
                else -> "館內架上"
            }
            val req = o.optString("requestcount").toIntOrNull() ?: 0
            val extra = buildString {
                if (req > 0) append("預約($req) ")
                if (o.optString("bookable") == "N") append("不可預約")
            }
            val branch = listOf(o.optString("sublibrary"), o.optString("collection")).filter { it.isNotBlank() }.joinToString(" ")
            val vol = o.optString("description").trim()
            Classifier.copy(
                branch = branch,
                callNo = listOf(o.optString("callno"), vol).filter { it.isNotBlank() }.joinToString(" "),
                usage = o.optString("itemstatus"),
                status = status,
                extra = extra
            )
        }

        private fun clean(s: String) = EbookSources.unescape(s.replace(Regex("<[^>]+>"), "")).replace(Regex("\\s+"), " ").trim()
    }
}
