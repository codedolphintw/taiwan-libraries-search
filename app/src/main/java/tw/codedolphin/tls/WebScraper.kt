package tw.codedolphin.tls

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONArray
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * 給使用者看的查詢畫面：網頁改放在 [box] 裡、看得見也載圖，讀完不關，直到 [close]。
 * 只在主執行緒用。
 */
class WebStage(val box: ViewGroup, /** 只准停在這個網域（含子網域）；點到別的網站改用瀏覽器開。 */ val domain: String) {
    var closed = false
        private set
    internal var onClose: (() -> Unit)? = null

    fun close() {
        if (closed) return
        closed = true
        onClose?.invoke()
    }
}

/**
 * 用看不見的 WebView 開圖書館網頁，等頁面的 JavaScript 跑完，再用一段 JS 把資料讀出來。
 * 給沒有公開 API 的系統（新北 Miracle、舊版 cfm）用，也當 HyLib API 失敗時的備援。
 * WebView 疊在主畫面下面（alpha 0），這樣頁面會被當成「可見」，計時器不會被暫停。
 */
class WebScraper(private val context: Context, private val host: ViewGroup) {
    private val main = Handler(Looper.getMainLooper())
    private val slots = Semaphore(3)

    /**
     * 在背景執行緒呼叫，會等到讀到資料或逾時。
     * @param js 每次輪詢執行的 JS，資料還沒好就回傳 null，好了就回傳 JSON 字串
     * @param stable 連續幾次讀到一樣的結果才算穩定
     * @param onHttpError 有給時，主頁面一回 HTTP 錯誤就結束，用它的回傳值當結果（不等頁面自己重新載入）
     * @param quick 給一般網頁用：開始載入就每 0.3 秒讀一次，並使用快取（圖書館那些慢網頁維持原本的節奏、不用快取）
     * @param stage 有給時在那個畫面上查，不放背景
     */
    fun extract(url: String, js: String, timeoutMs: Long = 25000, stable: Int = 2, onHttpError: ((Int) -> String)? = null, quick: Boolean = false, stage: WebStage? = null): String? {
        // 名額是留給圖書館網頁的；quick 的呼叫端自己控制一次開幾頁，不佔名額，也不被圖書館查詢卡住
        if (!quick) slots.acquire()
        try {
            val latch = CountDownLatch(1)
            var result: String? = null
            main.post { start(url, js, timeoutMs, stable, onHttpError, quick, stage) { result = it; latch.countDown() } }
            latch.await(timeoutMs + 10000, TimeUnit.MILLISECONDS)
            return result
        } finally {
            if (!quick) slots.release()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun start(url: String, js: String, timeoutMs: Long, stable: Int, onHttpError: ((Int) -> String)?, quick: Boolean, stage: WebStage?, done: (String?) -> Unit) {
        if (stage?.closed == true) { done(null); return }
        val wv = WebView(context)
        if (stage == null) wv.alpha = 0f
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.loadsImagesAutomatically = stage != null
        wv.settings.blockNetworkImage = stage == null
        // 預設不用快取：花蓮的瀏覽器開著快取時常 503、停用快取才正常（原因不明），其他館也沒有靠快取省到什麼
        if (!quick) wv.settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        if (stage == null) host.addView(wv, FrameLayout.LayoutParams(1080, 1900))
        else stage.box.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val t0 = System.currentTimeMillis()
        var last: String? = null
        var same = 0
        var finished = false

        fun finish(v: String?) {
            if (finished) return
            finished = true
            if (stage == null) dispose(host, wv) // 給人看的畫面留著，關閉時才收
            done(v)
        }
        stage?.onClose = { finish(last); dispose(stage.box, wv) }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                stage != null && leaves(stage, request)

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                // 不能在 WebView 自己的回呼裡銷毀它，排到下一輪
                if (onHttpError != null && request.isForMainFrame) main.post { finish(onHttpError(response.statusCode)) }
            }
        }

        val poll = object : Runnable {
            override fun run() {
                if (finished) return
                wv.evaluateJavascript(js) { raw ->
                    val v = decode(raw)
                    if (v != null) {
                        if (v == last) same++ else { last = v; same = 1 }
                        if (same >= stable) { finish(v); return@evaluateJavascript }
                    }
                    if (System.currentTimeMillis() - t0 > timeoutMs) finish(last)
                    else main.postDelayed(this, if (quick) 300 else 900)
                }
            }
        }
        wv.loadUrl(url)
        main.postDelayed(poll, if (quick) 300 else 2000)
    }

    /** 只把網頁開在 [stage] 上給使用者自己操作：不讀內容、不設時限，關閉時才收。只在主執行緒呼叫。 */
    @SuppressLint("SetJavaScriptEnabled")
    fun browse(url: String, stage: WebStage) {
        if (stage.closed) return
        val wv = WebView(context)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = leaves(stage, request)
        }
        stage.box.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stage.onClose = {
            android.webkit.CookieManager.getInstance().flush()
            dispose(stage.box, wv)
        }
        wv.loadUrl(url)
    }

    /** 主頁面要離開 [stage] 准許的網域：改用瀏覽器開，回 true 表示 WebView 不要跟過去。 */
    private fun leaves(stage: WebStage, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return false
        val to = request.url.host.orEmpty().lowercase()
        if (to == stage.domain || to.endsWith("." + stage.domain)) return false
        if (request.url.scheme == "https" || request.url.scheme == "http") {
            try {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, request.url).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: android.content.ActivityNotFoundException) {
                android.util.Log.w("WebScraper", "no browser for external link")
            }
        }
        return true
    }

    private fun dispose(parent: ViewGroup, wv: WebView) {
        parent.removeView(wv)
        wv.stopLoading()
        wv.destroy()
    }

    private fun decode(raw: String?): String? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        return try {
            JSONArray("[$raw]").optString(0).takeIf { it.isNotEmpty() && it != "null" }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        /** 搜尋結果頁：找出符合 linkRegex 的書目連結，以及每筆周圍的文字（含館藏數字）。 */
        fun searchJs(linkRegex: String): String = """
(function(){
 var re=new RegExp(${JSONArray().put(linkRegex).toString().removePrefix("[").removeSuffix("]")});
 var as=document.querySelectorAll('a[href]');var map={},order=[];
 function clean(t){return (t||'').replace(/\s+/g,' ').trim();}
 function ctxOf(a,h){var c=a;while(c.parentElement&&c.parentElement!==document.body){var p=c.parentElement;var ls=p.querySelectorAll('a[href]');var other=false;for(var j=0;j<ls.length;j++){if(re.test(ls[j].href)&&ls[j].href!==h){other=true;break;}}if(other)break;c=p;}return c;}
 for(var i=0;i<as.length;i++){var a=as[i];var h=a.href.split('#')[0];if(!re.test(h))continue;
  var t=clean(a.innerText||a.textContent);
  if(!map[h]){map[h]={url:h,title:'',ctx:''};order.push(h);}
  if(t.length>map[h].title.length)map[h].title=t;
  if(!map[h].ctx){map[h].ctx=clean(ctxOf(a,h).innerText).substring(0,900);}
 }
 var body=clean(document.body?document.body.innerText:'');
 var total=null;var m=body.match(/(?:總共|共)\s*([\d,]+)\s*筆/);if(m)total=parseInt(m[1].replace(/,/g,''));
 var empty=/查無|沒有符合|無符合|找不到|(?:總共|共)\s*0\s*筆|0\s*筆資料/.test(body);
 if(order.length===0&&!empty)return null;
 return JSON.stringify({total:total,items:order.slice(0,20).map(function(h){return map[h];})});
})()
""".trimIndent()

        /**
         * 書目詳細頁：找出表頭含「狀態／館藏地」的表格，回傳表頭和每一列。
         * clickText 有值時（新北要切到「詳細」模式才有逐冊清單），先點一次那個文字的元素。
         */
        fun detailJs(clickText: String?): String = """
(function(){
 function clean(t){return (t||'').replace(/\s+/g,' ').trim();}
 var CLICK=${if (clickText == null) "null" else "'$clickText'"};
 var tables=document.querySelectorAll('table');var out=[];var sawHeader=false;
 for(var i=0;i<tables.length;i++){var tb=tables[i];var trs=tb.querySelectorAll('tr');if(trs.length===0)continue;
  var hs=[];var ths=tb.querySelectorAll('thead th');if(ths.length===0)ths=trs[0].querySelectorAll('th,td');
  for(var j=0;j<ths.length;j++)hs.push(clean(ths[j].innerText));
  var hj=hs.join('|');
  if(!/狀態|館藏地|典藏地|卷期號/.test(hj))continue;
  sawHeader=true;
  if(CLICK&&/卷期號/.test(hj)&&!/狀態/.test(hj)){
    if(window.__lfClicked)continue;
    var els=document.querySelectorAll('p,button,a,span,li,label');
    for(var k=0;k<els.length;k++){if(clean(els[k].textContent)===CLICK&&els[k].children.length===0){els[k].click();break;}}
    window.__lfClicked=1;
    return null;}
  if(CLICK&&!window.__lfSized){var sels=document.querySelectorAll('select');
    for(var s=0;s<sels.length;s++){var o=sels[s].options;for(var x=0;x<o.length;x++){if(o[x].value==='100'||clean(o[x].text)==='100'){
      if(sels[s].value!==o[x].value){var setter=Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype,'value').set;setter.call(sels[s],o[x].value);sels[s].dispatchEvent(new Event('change',{bubbles:true}));}
      window.__lfSized=1;break;}}if(window.__lfSized)break;}
    window.__lfSized=1;
    return null;}
  var rows=[];for(var r=0;r<trs.length;r++){var tds=trs[r].querySelectorAll('td');if(tds.length<2)continue;
   var row=[];for(var c=0;c<tds.length;c++)row.push(clean(tds[c].innerText));rows.push(row);}
  if(rows.length)out.push({headers:hs,rows:rows});
 }
 var body=clean(document.body?document.body.innerText:'');
 var m=body.match(/共\s*([\d,]+)\s*(?:筆|件)/);
 var im=body.match(/ISBN\s*[:：]\s*([0-9][0-9\- ]{8,}[0-9Xx])/);
 if(out.length===0)return sawHeader&&/共\s*0\s*筆|無館藏|查無館藏/.test(body)?JSON.stringify({tables:[],total:0}):null;
 return JSON.stringify({tables:out,total:m?parseInt(m[1].replace(/,/g,'')):null,isbn:im?im[1]:'',text:body.substring(0,1500)});
})()
""".trimIndent()
    }
}
