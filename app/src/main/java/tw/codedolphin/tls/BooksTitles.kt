package tw.codedolphin.tls

import org.json.JSONArray
import org.json.JSONObject

/**
 * 博客來的書名：三民沒有這本時，用一般 WebView 開 ISBN 搜尋頁來讀。
 * 博客來有 Cloudflare 驗證：一遇到驗證頁或被拒絕就算失敗並停手，不等、不解、不改瀏覽器身分。
 */
object BooksTitles {
    /** 同一個 ISBN 最多就紙本、電子幾筆；比這多代表網站沒照 ISBN 篩（或混進推薦商品），不能信。 */
    private const val MAX_HITS = 3
    /**
     * 套書商品的書名：用單集的 ISBN 搜，博客來會回收錄那一集的套書，而且排第一
     * （實例：9789863190882 是亙古潛夜篇第 1 冊，第一筆是「特殊傳說II 亙古潛夜篇 (1-4)完」）。
     * 寫法取自實際搜尋頁：(1-4)、(6-10)(完)、【2026珍藏特裝組】，另加「套書」「全十冊」。
     */
    private val SET = Regex("""[(（]\s*\d+\s*[-~～]\s*\d+\s*[)）]|套書|全[\d一二三四五六七八九十百]+[冊集卷]|[組套]】""")
    private val EBOOK = Regex("""\s*[(（【\[]電子書[)）】\]]\s*""")

    sealed interface Outcome {
        /** [cover] 是這個商品的封面網址；商品編號不是算得出網址的那種就是 null。 */
        data class Found(val title: String, val cover: String?) : Outcome
        /** 網站明確說沒有這本。 */
        object NotFound : Outcome
        /** 只搜到套書：書卡是單一本，套書的書名和封面都不能用。 */
        object SetOnly : Outcome
        /** 要求驗證或拒絕連線。 */
        object Blocked : Outcome
        /** 逾時或頁面看不懂，不能當成沒有。 */
        object Unknown : Outcome
    }

    /** 「看博客來」畫面只准停在這個網域。 */
    const val DOMAIN = "books.com.tw"

    const val BLOCKED = """{"state":"blocked"}"""

    fun searchUrl(isbn: String) = "https://search.books.com.tw/search/query/key/$isbn/cat/all"

    /** 主頁面回 HTTP 錯誤時直接結束，回這個當結果；403、429、503 是驗證或拒絕，其他算看不懂。 */
    fun onHttpError(code: Int): String =
        JSONObject(if (code == 403 || code == 429 || code == 503) BLOCKED else """{"state":"error"}""").put("code", code).toString()

    /** 書名標示裡接在「博客來」後面的原因：查無是「無」，HTTP 錯誤是代碼，沒有代碼的是「驗證」或「失敗」。 */
    fun why(outcome: Outcome, raw: String?): String {
        val code = raw?.let { JSONObject(it).optInt("code") }?.takeIf { it > 0 }?.toString()
        return when (outcome) {
            is Outcome.Found -> ""
            Outcome.NotFound -> "無"
            Outcome.SetOnly -> "只有套書"
            Outcome.Blocked -> code ?: "驗證"
            Outcome.Unknown -> code ?: "失敗"
        }
    }

    /** 每次輪詢執行；驗證頁馬上回報，結果還沒出來回 null。 */
    val JS = """
(function(){
 // 網頁開始載入前 WebView 停在空白頁：還不是博客來的頁面就繼續等，不能當成看不懂
 if(!/(^|\.)books\.com\.tw$/.test(location.hostname))return null;
 if(window._cf_chl_opt||/just a moment|attention required|請稍候/i.test(document.title))return JSON.stringify({state:'blocked'});
 // 只認搜尋結果的書名連結（rel=mid_name）。頁面下方「搜尋推薦」的商品和每筆的「電子書」按鈕
 // 連結格式一樣（/redirect/move/…/item/…），但不是搜尋結果（對照 2026-12-25 手機版實際頁面）
 var as=document.querySelectorAll('a[rel="mid_name"]'),map={},ids=[];
 for(var i=0;i<as.length;i++){
  var m=as[i].href.match(/\/item\/([A-Za-z0-9]+)/);if(!m)continue;
  var t=(as[i].textContent||'').replace(/\s+/g,' ').trim();
  if(!(m[1] in map)){map[m[1]]='';ids.push(m[1]);}
  if(t.length>map[m[1]].length)map[m[1]]=t;
 }
 if(document.readyState==='loading')return null; // 還在下載，清單可能只到一半
 var body=document.body?document.body.innerText:'';
 // 查無頁面的原話（2026-12-25 手機實測）；只比對這一句，書名裡有「找不到」的書才不會被當成沒有
 if(body.indexOf('找不到您所查詢')>=0)return JSON.stringify({state:'none'});
 // 網頁載完 3 秒還是沒有認得的內容，就不等到逾時了
 if(!ids.length){
  if(document.readyState!=='complete')return null;
  // 被擋時博客來也可能顯示「連線異常」：當成要求驗證，整個停問，不要每 5 分鐘再敲一次
  if(/連線異常/.test(document.title+body))return JSON.stringify({state:'blocked'});
  window.__tlsDone=window.__tlsDone||Date.now();
  return Date.now()-window.__tlsDone<3000?null:JSON.stringify({state:'unrecognized',page:document.title});
 }
 return JSON.stringify({state:'items',items:ids.map(function(k){return {id:k,title:map[k]};})});
})()
""".trimIndent()

    /**
     * 商品封面網址，由商品編號算出來，走博客來的圖片主機（www 主機直接拿圖會被擋）。
     * 只認 10 碼數字的編號（2026-12-25 實測兩本都拿得到圖）；電子書等其他編號沒驗證過，不猜。
     */
    fun cover(id: String): String? {
        if (id.length != 10 || !id.all { it.isDigit() }) return null
        val path = "${id.substring(0, 3)}/${id.substring(3, 6)}/${id.substring(6, 8)}/$id.jpg"
        return "https://im1.book.com.tw/image/getImage?i=https://www.books.com.tw/img/$path&w=400"
    }

    /** 紙本優先；電子書的商品編號是 E 開頭。 */
    fun parse(raw: String?): Outcome {
        if (raw == null) return Outcome.Unknown
        val json = JSONObject(raw)
        return when (json.optString("state")) {
            "blocked" -> Outcome.Blocked
            "none" -> Outcome.NotFound
            "items" -> pick(json.optJSONArray("items") ?: JSONArray())
            else -> Outcome.Unknown
        }
    }

    private fun pick(items: JSONArray): Outcome {
        if (items.length() > MAX_HITS) return Outcome.Unknown
        val all = (0 until items.length()).map { items.getJSONObject(it) }.filter { it.optString("title").isNotBlank() }
        val hits = all.filter { !SET.containsMatchIn(it.optString("title")) }
        if (hits.isEmpty() && all.isNotEmpty()) return Outcome.SetOnly
        val best = hits.firstOrNull { !it.optString("id").startsWith("E") } ?: hits.firstOrNull() ?: return Outcome.Unknown
        return Outcome.Found(best.optString("title").replace(EBOOK, " ").trim(), cover(best.optString("id")))
    }
}
