package tw.codedolphin.tls

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class MainActivity : Activity() {

    private lateinit var engine: SearchEngine
    private lateinit var scraper: WebScraper
    private lateinit var input: EditText
    private lateinit var modes: RadioGroup
    private lateinit var searchBtn: Button
    private lateinit var progress: TextView
    private lateinit var resultsBox: LinearLayout
    private lateinit var scroll: ScrollView

    private val results = mutableListOf<LibraryResult>()
    private val expanded = mutableSetOf<String>()
    private var running = false
    private var visible = false
    private var expectedJobs = 0
    private var lastQuery: Query? = null

    private val prefs by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        // 背景 WebView 放最底層，上面蓋不透明的介面
        val webHost = FrameLayout(this)
        root.addView(webHost, FrameLayout.LayoutParams(MATCH, MATCH))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(themeColor(android.R.attr.colorBackground))
            isClickable = true
        }
        root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)

        content.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        scraper = WebScraper(this, webHost)
        engine = SearchEngine(scraper)

        // 標題列
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(8), dp(4))
        }
        top.addView(TextView(this).apply {
            text = "全台圖書館館藏查詢"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(smallButton("狀態") { showStatus() })
        top.addView(smallButton("紀錄") { showTimeline() })
        top.addView(smallButton("選擇圖書館") { showLibraryPicker() })
        content.addView(top)

        // 搜尋列
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        input = EditText(this).apply {
            hint = "書名、作者或 ISBN"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    startSearch(); true
                } else false
            }
        }
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
        searchBtn = Button(this).apply {
            text = "查詢"
            setOnClickListener { if (running) stopSearch() else startSearch() }
        }
        bar.addView(searchBtn)
        content.addView(bar)

        modes = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        SearchMode.values().forEachIndexed { i, m ->
            modes.addView(RadioButton(this).apply {
                id = 1000 + i
                text = m.label
            })
        }
        modes.check(1000 + prefs.getInt("mode", 0).coerceIn(0, SearchMode.values().size - 1))
        content.addView(HorizontalScrollView(this).apply { addView(modes) })
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(12), 0)
            addView(TextView(this@MainActivity).apply { text = "每館筆數"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f) })
            addView(RadioGroup(this@MainActivity).apply {
                orientation = RadioGroup.HORIZONTAL
                // id 就用筆數本身（查詢模式那組用 1000 起跳，不會撞）
                SearchEngine.RECORD_CHOICES.forEach { n -> addView(RadioButton(this@MainActivity).apply { id = n; text = "$n" }) }
                check(maxRecords())
                setOnCheckedChangeListener { _, n -> prefs.edit().putInt("maxRecords", n).apply() }
            })
            addView(smallButton("Google 金鑰") { showGoogleKey() })
        })

        progress = TextView(this).apply {
            setPadding(dp(16), dp(4), dp(16), dp(4))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            text = "已選 ${selectedIds().size} 個來源。結果依「有書在架」優先排序。"
        }
        content.addView(progress)

        resultsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(10), dp(24))
        }
        scroll = ScrollView(this).apply { addView(resultsBox) }
        content.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // 從其他 App 分享文字進來就直接查
        intent?.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
            input.setText(it.trim().take(100)); startSearch()
        }

        if (!prefs.getBoolean("booksGuideShown", false)) showBooksGuide()
    }

    /** 填自己的 Google Books API key。存過的 key 不顯示出來。 */
    private fun showGoogleKey() {
        val field = EditText(this).apply {
            hint = "貼上 API key"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val state = when {
            GoogleKey.get(this) != null -> "目前：已設定"
            GoogleKey.saved(this) -> "目前：存過的 key 讀不出來，請重新貼上"
            else -> "目前：未設定（用匿名額度試）"
        }
        AlertDialog.Builder(this)
            .setTitle("Google Books API key")
            .setMessage("$state\n\n三民查不到書名時會問 Google Books（把 ISBN 送給 Google）。" +
                "沒填 key 用大家共用的匿名額度，常常已經用完；填自己的 key 比較穩。申請方法見專案 README。")
            .setView(field)
            .setPositiveButton("儲存") { _, _ -> if (field.text.isNotBlank()) saveGoogleKey(field.text.toString()) }
            .setNeutralButton("清除") { _, _ -> saveGoogleKey("") }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun saveGoogleKey(key: String) {
        if (!GoogleKey.set(this, key)) {
            Toast.makeText(this, "無法加密儲存，沒有存", Toast.LENGTH_LONG).show()
            return
        }
        TitleLoader.googleKeyChanged()
        Toast.makeText(this, if (key.isBlank()) "已清除" else "已儲存", Toast.LENGTH_SHORT).show()
        render()
    }

    /** 第一次使用時請使用者自己開一次博客來。 */
    private fun showBooksGuide() {
        AlertDialog.Builder(this)
            .setTitle("先開一次博客來")
            .setMessage("三民查不到書名時，App 會到博客來查。博客來有時會要求驗證，App 不會代為處理；" +
                "先在這裡開一次，看到驗證就自己點過，看到搜尋結果後按「關閉」。")
            .setPositiveButton("開啟博客來") { _, _ -> showBooksSite() }
            .setNegativeButton("略過", null)
            .setOnDismissListener { prefs.edit().putBoolean("booksGuideShown", true).apply() }
            .show()
    }

    private fun showBooksSite() {
        val status = body("看到搜尋結果後按「關閉」").apply { setTextColor(Color.BLACK) }
        // 開和實際查詢同一個主機的搜尋頁，通過驗證留下的 cookie 才用得上
        stageDialog(status, onClosed = { TitleLoader.booksOpened() }) { scraper.browse(BooksTitles.searchUrl("9789573317241"), it) }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        SearchService.clearDone(this)
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    override fun onDestroy() {
        SearchService.stop(this)
        engine.cancel()
        super.onDestroy()
    }

    // ---------- 查詢 ----------

    private fun maxRecords(): Int =
        prefs.getInt("maxRecords", SearchEngine.DEFAULT_RECORDS).takeIf { it in SearchEngine.RECORD_CHOICES } ?: SearchEngine.DEFAULT_RECORDS

    private fun currentMode(): SearchMode {
        val idx = (modes.checkedRadioButtonId - 1000).coerceIn(0, SearchMode.values().size - 1)
        return SearchMode.values()[idx]
    }

    private fun startSearch() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        var mode = currentMode()
        val digits = text.replace("-", "").replace(" ", "")
        if (Regex("^(\\d{9}[\\dXx]|\\d{13})$").matches(digits)) {
            mode = SearchMode.ISBN
            modes.check(1000 + SearchMode.ISBN.ordinal)
        }
        prefs.edit().putInt("mode", mode.ordinal).apply()
        val q = Query(if (mode == SearchMode.ISBN) digits else text, mode)
        engine.maxRecords = maxRecords()
        lastQuery = q

        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()

        val ids = selectedIds()
        val libs = Libraries.ALL.filter { it.id in ids }
        val cards = ids.filter { it in EBOOK_CARD_IDS }.toSet()
        results.clear(); expanded.clear()
        expectedJobs = libs.size + cards.size
        if (expectedJobs == 0) {
            progress.text = "還沒選任何圖書館，請按右上角「選擇圖書館」。"
            render(); return
        }
        running = true
        searchBtn.text = "停止"
        askNotifications()
        SearchService.start(this, "查詢中…")
        updateProgress()
        render()
        engine.search(q, libs, cards, onResult = { r ->
            results += r
            updateProgress()
            render()
        }, onDone = {
            running = false
            searchBtn.text = "查詢"
            updateProgress()
            SearchService.stop(this)
            if (!visible) SearchService.done(this, "「${q.text}」${progress.text}")
        })
    }

    /** Android 13 起通知要使用者同意；只問一次，不同意查詢照樣能在背景跑，只是看不到通知。 */
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < 33 || prefs.getBoolean("askedNotifications", false)) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        prefs.edit().putBoolean("askedNotifications", true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun stopSearch() {
        SearchService.stop(this)
        engine.cancel()
        running = false
        searchBtn.text = "查詢"
        updateProgress()
    }

    private fun updateProgress() {
        val withBooks = results.count { r -> r.records.any { it.summary.onShelf > 0 || (it.copies.isEmpty() && (it.listCounts?.available ?: 0) > 0) } }
        val failed = results.count { it.error != null }
        val head = if (running) "查詢中… 已完成 ${results.size}/$expectedJobs" else "完成 ${results.size}/$expectedJobs"
        progress.text = buildString {
            append(head)
            append("。$withBooks 館有書在架")
            if (failed > 0) append("，$failed 館查詢失敗")
            append("。")
        }
        if (running) SearchService.update(this, progress.text.toString())
    }

    // ---------- 畫面 ----------

    private fun render() {
        resultsBox.removeAllViews()
        // 有 ISBN 的紀錄併成「書」（館為輔）；沒有 ISBN 的、電子書平台、失敗的館維持一館一張卡
        val g = BookAggregate.group(results)
        if (g.books.isNotEmpty()) {
            resultsBox.addView(sectionTitle("書（${g.books.size} 本）"))
            for (b in g.books) resultsBox.addView(bookCard(b))
        }
        val sorted = g.rest.sortedWith(compareBy<LibraryResult> { it.rank }.thenBy { Libraries.ALL.indexOfFirst { l -> l.id == it.library.id } })
        if (g.books.isNotEmpty() && sorted.isNotEmpty()) resultsBox.addView(sectionTitle("沒有 ISBN 的結果、電子書平台、查詢狀況"))
        for (r in sorted) resultsBox.addView(card(r))
    }

    private fun sectionTitle(t: String) = TextView(this).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), dp(14), 0, dp(2))
    }

    private fun cardBox() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(0x1A808080)
        }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) }
    }

    /** 一本書一張卡：書名、作者、ISBN、幾館有；館的清單預設收合，展開才列各館。 */
    private fun bookCard(b: Book): View {
        val card = cardBox()
        // 書名、作者、幾館有：有封面時圖在左、文字在右
        val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // 書名以三民為準，三民沒有或查不了才看 Google、博客來；都沒有或還沒查到時，用各館書名比對出來的
        val mark = if (b.electronic) "［電子版］" else ""
        val titleView = TextView(this).apply {
            this.text = mark + b.title.ifBlank { "（無書名）" }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 3
        }
        // 書名下面標來源，和封面下面的「圖：…」同一個樣子
        val titleSource = TextView(this).apply {
            this.text = "書名：圖書館"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            alpha = 0.6f
        }
        // 走到博客來這一步的書才出現；加在下面「展開」那一排，出現時卡片高度不變
        val watch = smallButton("看博客來") { showBooksLive(b.isbn) }.apply { visibility = View.GONE }
        TitleLoader.load(titleView, b.isbn, scraper, onNote = {
            titleSource.text = "書名：圖書館（$it）"
            watch.visibility = View.VISIBLE
        }) {
            watch.visibility = if (it.source == TitleLoader.BOOKS) View.VISIBLE else View.GONE
            titleView.text = mark + it.text
            titleSource.text = "書名：${it.label}"
        }
        text.addView(titleView)
        text.addView(titleSource)
        val meta = listOf(b.author, b.year, "ISBN ${b.isbn}").filter { it.isNotBlank() }.joinToString("・")
        text.addView(muted(meta))
        val sb = SpannableStringBuilder()
        sb.append("${b.holders.size} 館有")
        if (b.ebooks.isNotEmpty()) sb.append("，另有 ${b.ebooks.joinToString("、") { it.platform }}")
        val avail = b.availableLibraries
        val start = sb.length
        sb.append("   ● ").append(if (avail > 0) "$avail 館現在可借" else "現在都借不到")
        sb.setSpan(ForegroundColorSpan(if (avail > 0) GREEN else ORANGE), start + 3, start + 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(StyleSpan(Typeface.BOLD), start + 5, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.addView(TextView(this).apply {
            this.text = sb
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(4), 0, dp(2))
        })
        // 每張書卡固定留一格封面位置：載到圖就顯示圖，沒有就顯示 [NO IMAGE]，下面列出原因。
        // 位置從一開始就留著，載好或失敗只改格子裡的東西：按「展開」整個重畫時卡片高度不會變，畫面不會上下跳
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "封面"
        }
        val noImage = TextView(this).apply {
            this.text = "[NO IMAGE]"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            alpha = 0.6f
            visibility = View.GONE
            background = GradientDrawable().apply {
                setStroke(dp(1), 0x66808080)
                cornerRadius = dp(4).toFloat()
            }
        }
        val frame = FrameLayout(this).apply {
            addView(cover, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(noImage, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        // 圖下面標這張圖是哪裡來的（實際載到的那一個）
        val source = TextView(this).apply {
            this.text = " " // 先占一行的高度
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            alpha = 0.6f
        }
        val coverBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(frame, LinearLayout.LayoutParams(dp(72), dp(100)))
            addView(source, LinearLayout.LayoutParams(dp(72), WRAP))
        }
        head.addView(coverBox, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(12) })
        head.addView(text, LinearLayout.LayoutParams(0, WRAP, 1f))
        card.addView(head)
        val reason = muted("").apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); visibility = View.GONE }
        card.addView(reason)
        // 最後一個候選是博客來：已經知道網址就直接排進去（畫面重畫不會閃）；不知道時，前面的都失敗才去問
        val booksCover = TitleLoader.cachedBooksCover(this, b.isbn)
        val candidates = (b.covers + listOfNotNull(booksCover)).distinct()
        var askedBooks = booksCover != null
        val shown = { url: String ->
            noImage.visibility = View.GONE
            reason.visibility = View.GONE
            source.text = "圖：" + Covers.sourceName(url)
        }
        fun none(failures: List<Pair<String, String>>) {
            cover.visibility = View.GONE
            noImage.visibility = View.VISIBLE
            val why = failures.filter { it.second.isNotBlank() }.map { "${Covers.sourceName(it.first)}：${it.second}" } + b.coverNotes
            reason.text = "沒有封面" + if (why.isEmpty()) "" else "：" + why.joinToString("；")
            reason.visibility = View.VISIBLE
            if (!askedBooks) {
                askedBooks = true
                TitleLoader.loadBooksCover(cover, b.isbn, scraper) { url ->
                    CoverLoader.load(cover, (candidates + url).distinct(), onNone = ::none, onShown = shown)
                }
            }
        }
        if (candidates.isEmpty()) none(emptyList())
        else CoverLoader.load(cover, candidates, onNone = ::none, onShown = shown)
        val key = "bk:${b.key}"
        val open = key in expanded
        card.addView(HorizontalScrollView(this).apply {
            addView(LinearLayout(this@MainActivity).apply {
                addView(smallButton(if (open) "收起各館" else "展開 ${b.holders.size} 館") {
                    if (!expanded.remove(key)) expanded += key
                    render()
                })
                addView(watch)
            })
        })
        if (open) {
            for (h in b.holders) {
                card.addView(divider())
                card.addView(holderView(h, "$key/${h.library.id}", TitleLoader.cached(this, b.isbn)?.text ?: b.title))
            }
            for (e in b.ebooks) {
                card.addView(divider())
                card.addView(ebookView(e))
            }
        }
        return card
    }

    /** 全螢幕開博客來的 ISBN 搜尋頁，當場查一次；上面一行寫 App 判斷的結果，網頁留著到關閉為止。 */
    private fun showBooksLive(isbn: String) {
        val status = body("查詢中…（ISBN $isbn）").apply { setTextColor(Color.BLACK) }
        stageDialog(status) { stage ->
            TitleLoader.watchBooks(this, isbn, scraper, stage) { outcome, raw ->
                status.text = when (outcome) {
                    is BooksTitles.Outcome.Found -> "讀到書名：${outcome.title}"
                    BooksTitles.Outcome.NotFound -> "博客來沒有這本"
                    BooksTitles.Outcome.SetOnly -> "博客來只有套書，不採用"
                    BooksTitles.Outcome.Blocked -> "博客來要求驗證，App 已停止讀取"
                    BooksTitles.Outcome.Unknown -> "讀不到書名" + if (raw == null) "（逾時，頁面上找不到認得的內容）" else "，讀到的內容：${raw.take(200)}"
                }
            }
        }
    }

    /** 全螢幕網頁畫面：上面一列 [status] 和「關閉」，下面的網頁由 [open] 放進去。關閉時重畫結果。 */
    private fun stageDialog(status: TextView, onClosed: () -> Unit = {}, open: (WebStage) -> Unit) {
        val box = FrameLayout(this)
        val stage = WebStage(box, BooksTitles.DOMAIN)
        val dialog = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_Light_NoActionBar)
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(4), dp(4))
            addView(status, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(smallButton("關閉") { dialog.dismiss() }.apply { setTextColor(Color.BLACK) })
        }
        dialog.setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(box, LinearLayout.LayoutParams(MATCH, 0, 1f))
        })
        dialog.setOnDismissListener { stage.close(); onClosed(); render() }
        dialog.show()
        open(stage)
    }

    /** 書卡展開後的一館：館名、狀態、開館藏頁、冊明細。 */
    private fun holderView(h: BookHolder, key: String, cardTitle: String): View {
        val rec = h.record
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(4)) }
        box.addView(TextView(this).apply {
            text = h.library.name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = statusLine(rec)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(2), 0, dp(2))
        })
        // 這一館回傳的書名和卡片上的不同時才列出來（卡片上是書店或多數館的寫法）
        if (rec.title.isNotBlank() && rec.title != cardTitle) box.addView(muted("該館書名：${rec.title}"))
        if (rec.note.isNotEmpty()) box.addView(muted(rec.note))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(smallButton("館藏頁") { openUrl(rec.detailUrl) })
        val app = installedApp(h.library.appPackages)
        if (app != null) buttons.addView(smallButton("用 App 開") { launchApp(app, rec.detailUrl) })
        if (rec.copies.isNotEmpty()) {
            val isOpen = key in expanded
            buttons.addView(smallButton(if (isOpen) "收起明細" else "${rec.copies.size} 冊明細") {
                if (!expanded.remove(key)) expanded += key
                render()
            })
        }
        box.addView(HorizontalScrollView(this).apply { addView(buttons) })
        if (key in expanded) for (c in rec.copies.sortedBy { it.category.ordinal }) box.addView(copyView(c))
        return box
    }

    private fun card(r: LibraryResult): View {
        val lib = r.library
        val card = cardBox()

        // 館名列
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = lib.name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        val app = installedApp(lib.appPackages)
        if (app != null) head.addView(smallButton("開 App") { launchApp(app) })
        r.searchUrl?.let { url -> head.addView(smallButton("網站") { openUrl(url) }) }
        card.addView(head)

        val sub = mutableListOf(lib.region)
        if (r.totalHits != null && r.records.isNotEmpty()) {
            sub += if (r.totalHits > r.records.size) "共 ${r.totalHits} 筆，顯示前 ${r.records.size} 筆" else "共 ${r.totalHits} 筆"
        }
        if (r.viaWebView) sub += "網頁讀取" + (r.apiError?.let { "（API 失敗：$it）" } ?: "")
        if (lib.note.isNotEmpty()) sub += lib.note
        card.addView(muted(sub.joinToString("・")))

        when {
            r.error != null -> {
                card.addView(colored("查詢失敗：${r.error}。可以按「網站」自己查。", RED))
            }
            r.linkOnly && lib.id !in EBOOK_CARD_IDS -> {
                card.addView(body("這個館沒辦法自動讀取館藏，按「網站」會直接開該館的查詢結果。"))
            }
            lib.id !in EBOOK_CARD_IDS && r.records.isEmpty() -> {
                card.addView(body("沒有找到符合的館藏。"))
            }
        }

        for ((i, rec) in r.records.withIndex()) {
            if (i > 0) card.addView(divider())
            card.addView(recordView(r, rec, "${lib.id}#$i"))
        }

        if (r.ebooks.isNotEmpty() || r.ebookErrors.isNotEmpty()) {
            card.addView(divider())
            card.addView(TextView(this).apply {
                text = if (lib.id in EBOOK_CARD_IDS) "電子書" else "電子版（用這館的借書證）"
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(4), 0, dp(2))
            })
            if (lib.id in EBOOK_CARD_IDS && r.ebooks.isEmpty() && r.error == null) card.addView(body("沒有找到。"))
            for (e in r.ebooks) card.addView(ebookView(e))
            for (err in r.ebookErrors) card.addView(muted(err))
        }
        return card
    }

    private fun recordView(r: LibraryResult, rec: Record, key: String): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(4)) }
        box.addView(TextView(this).apply {
            text = (if (rec.isMedia) "[media] " else "") + rec.title.ifBlank { "（無書名）" }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 3
        })
        val meta = listOf(rec.author, rec.year).filter { it.isNotBlank() }.joinToString("・")
        if (meta.isNotEmpty()) box.addView(muted(meta))

        box.addView(TextView(this).apply {
            text = statusLine(rec)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(4), 0, dp(2))
        })
        if (rec.note.isNotEmpty()) box.addView(muted(rec.note))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(smallButton("館藏頁") { openUrl(rec.detailUrl) })
        val app = installedApp(r.library.appPackages)
        if (app != null) buttons.addView(smallButton("用 App 開") { launchApp(app, rec.detailUrl) })
        else if (r.library.appPackages.isNotEmpty()) buttons.addView(smallButton("下載館方 App") { openStore(r.library.appPackages.first()) })
        if (rec.copies.isNotEmpty()) {
            val isOpen = key in expanded
            buttons.addView(smallButton(if (isOpen) "收起明細" else "${rec.copies.size} 冊明細") {
                if (!expanded.remove(key)) expanded += key
                render()
            })
        }
        box.addView(HorizontalScrollView(this).apply { addView(buttons) })

        if (key in expanded) {
            val sorted = rec.copies.sortedBy { it.category.ordinal }
            for (c in sorted) box.addView(copyView(c))
        }
        return box
    }

    private fun statusLine(rec: Record): CharSequence {
        val s = rec.summary
        val sb = SpannableStringBuilder()
        fun chip(t: String, color: Int) {
            if (sb.isNotEmpty()) sb.append("   ")
            val start = sb.length
            sb.append("● ").append(t)
            sb.setSpan(ForegroundColorSpan(color), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(StyleSpan(Typeface.BOLD), start + 2, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (rec.copies.isNotEmpty()) {
            if (s.onShelf > 0) chip("在架可借 ${s.onShelf}", GREEN)
            if (s.inLibraryOnly > 0) chip("限館內 ${s.inLibraryOnly}", BLUE)
            if (s.checkedOut > 0) {
                val due = s.earliestDue?.let { "，最快 ${fmtDue(it)} 到期" } ?: ""
                val od = if (s.overdue > 0) "，${s.overdue} 冊逾期" else ""
                chip("借出 ${s.checkedOut}$due$od", ORANGE)
            }
            if (s.unavailable > 0) chip("暫時借不到 ${s.unavailable}", RED)
            if (s.unknown > 0) chip("狀態不明 ${s.unknown}", GREY)
            if (s.onShelf == 0 && s.reservable) {
                chip("可預約" + (s.holds?.let { "（$it 人排隊）" } ?: ""), PURPLE)
            } else if (s.holds != null && s.holds > 0) {
                chip("預約 ${s.holds} 人", PURPLE)
            }
        } else {
            val c = rec.listCounts
            if (c != null) {
                c.available?.let { chip("可借 $it", if (it > 0) GREEN else GREY) }
                c.checkedOut?.let { if (it > 0) chip("外借 $it", ORANGE) }
                c.total?.let { chip("館藏 $it 冊", GREY) }
                c.reservable?.let { if (it > 0) chip("可預約", PURPLE) }
                c.holds?.let { if (it > 0) chip("預約 $it 人", PURPLE) }
            }
        }
        if (rec.isEResource) chip("電子資源", TEAL)
        if (sb.isEmpty()) sb.append(if (rec.note.startsWith("這筆目前沒有實體館藏")) "沒有實體館藏" else "沒讀到館藏狀態，請開館藏頁查看")
        return sb
    }

    private fun fmtDue(d: LocalDate): String {
        val days = ChronoUnit.DAYS.between(LocalDate.now(), d)
        val md = d.format(DateTimeFormatter.ofPattern("M/d"))
        return if (days <= 14) "$md（$days 天後）" else md
    }

    private fun copyView(c: Copy): View {
        val color = when (c.category) {
            Category.ON_SHELF -> GREEN
            Category.IN_LIBRARY_ONLY -> BLUE
            Category.CHECKED_OUT -> ORANGE
            Category.UNAVAILABLE -> RED
            Category.UNKNOWN -> GREY
        }
        val sb = SpannableStringBuilder("● ")
        sb.setSpan(ForegroundColorSpan(color), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append(c.branch.ifBlank { "（館別不明）" }).append("｜")
        val st = sb.length
        sb.append(c.status.ifBlank { "?" })
        sb.setSpan(StyleSpan(Typeface.BOLD), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (c.usage.isNotBlank()) sb.append("｜").append(c.usage)
        if (c.callNo.isNotBlank()) sb.append("\n    ").append(c.callNo)
        return TextView(this).apply {
            text = sb
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(4), dp(3), 0, dp(3))
            setTextIsSelectable(true)
        }
    }

    private fun ebookView(e: EbookItem): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val color = when (e.available) { true -> GREEN; false -> ORANGE; null -> GREY }
        val sb = SpannableStringBuilder("● ")
        sb.setSpan(ForegroundColorSpan(color), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val st = sb.length
        sb.append(e.platform)
        sb.setSpan(StyleSpan(Typeface.BOLD), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append("｜").append(e.title)
        if (e.author.isNotBlank()) sb.append("／").append(e.author)
        sb.append("\n    ").append(e.availability)
        row.addView(TextView(this).apply {
            text = sb
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (e.holders.isEmpty()) {
            row.addView(smallButton("開啟") { openUrl(e.url) })
            installedApp(e.appPackages)?.let { pkg -> row.addView(smallButton("App") { launchApp(pkg, e.url) }) }
            row.setPadding(0, dp(3), 0, dp(3))
            return row
        }
        // 平台卡片：書名下面一館一行，各自開該館的書頁
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
        box.addView(row)
        // 各館那幾行預設收合（udn、iRead 這類一本書常有十幾館），按鈕展開
        val key = "eb:${e.platform}|${e.title}|${e.url}"
        val open = key in expanded
        box.addView(HorizontalScrollView(this).apply {
            addView(LinearLayout(this@MainActivity).apply {
                setPadding(dp(14), 0, 0, 0)
                addView(smallButton(if (open) "收起各館" else "展開 ${e.holders.size} 館") {
                    if (!expanded.remove(key)) expanded += key
                    render()
                })
            })
        })
        if (!open) return box
        val app = installedApp(e.appPackages)
        for (h in e.holders) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, 0, 0)
            }
            val c = when (h.available) { true -> GREEN; false -> ORANGE; null -> GREY }
            val t = SpannableStringBuilder("・").append(h.library).append("：").append(h.availability)
            if (h.title.isNotBlank() && h.title != e.title) t.append("\n    該館書名：").append(h.title)
            t.setSpan(ForegroundColorSpan(c), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            line.addView(TextView(this).apply {
                text = t
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
            line.addView(smallButton("開啟") { openUrl(h.url) })
            app?.let { pkg -> line.addView(smallButton("App") { launchApp(pkg, h.url) }) }
            box.addView(line)
        }
        return box
    }

    // ---------- 設定：選圖書館 ----------

    private fun selectedIds(): Set<String> {
        val saved = prefs.getStringSet("libraries", null)?.toSet() ?: return Libraries.defaultSelection
        // 舊版存的選擇沒有後來加的平台卡片，第一次補上
        if (!prefs.getBoolean("ebookCardsAdded2", false)) {
            val merged = saved + UDN_EBOOK_ID + EBS_EBOOK_ID + IREAD_EBOOK_ID + PUBU_EBOOK_ID
            prefs.edit().putStringSet("libraries", merged).putBoolean("ebookCardsAdded2", true).apply()
            return merged
        }
        return saved
    }

    /** 右上角「紀錄」：最近一次查詢裡每個來源花多久、誰還沒回來。 */
    private fun showTimeline() {
        val tl = engine.timeline
        val text = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setTextIsSelectable(true)
            this.text = tl?.render() ?: "還沒查詢過。查一次再來看每個來源花了多久。"
        }
        AlertDialog.Builder(this)
            .setTitle("查詢紀錄")
            .setView(ScrollView(this).apply { addView(text) })
            .setPositiveButton("關閉", null)
            .setNeutralButton("重新整理") { _, _ -> showTimeline() }
            .show()
    }

    /** 右上角「狀態」：各館網站現在連不連得上、要等多久。 */
    private fun showStatus() {
        val panel = StatusPanel(this) { runOnUiThread(it) }
        AlertDialog.Builder(this)
            .setTitle("圖書館網站狀態")
            .setView(panel.view)
            .setPositiveButton("關閉", null)
            .setNeutralButton("重新檢查", null)
            .setOnDismissListener { panel.stop() }
            .create().also { d ->
                d.show()
                // 按「重新檢查」不關視窗
                d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { panel.start() }
            }
        panel.start()
    }

    private fun showLibraryPicker() {
        val all = SearchEngine.EBOOK_CARDS + Libraries.ALL
        val labels = all.map { l ->
            val how = when {
                l.id in EBOOK_CARD_IDS -> "電子書"
                l.platform == Platform.HYLIB || l.platform == Platform.NTL_CIS || l.platform == Platform.PRIMO || l.platform == Platform.NTNU_HOLDING || l.id == "ntpc" -> "直接查詢"
                l.platform == Platform.MIRACLE_RWD -> "網頁讀取"
                l.id == "klccab" -> "直接查詢"
                l.platform == Platform.CFM -> "直接查詢，未實測"
                else -> "只開網站"
            }
            "${l.name}（$how）"
        }.toTypedArray()
        val sel = selectedIds()
        val checked = all.map { it.id in sel }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("要查哪些圖書館")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("儲存") { _, _ ->
                val ids = all.filterIndexed { i, _ -> checked[i] }.map { it.id }.toSet()
                prefs.edit().putStringSet("libraries", ids).apply()
                if (!running) progress.text = "已選 ${ids.size} 個來源。"
            }
            .setNeutralButton("恢復預設") { _, _ ->
                prefs.edit().remove("libraries").apply()
                if (!running) progress.text = "已恢復預設（公共圖書館、大學圖書館、電子書平台全選）。"
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 跳轉 ----------

    private fun installedApp(pkgs: List<String>): String? =
        pkgs.firstOrNull { packageManager.getLaunchIntentForPackage(it) != null }

    /** 先試著讓 App 直接開這個網址（App 有支援連結時會到書目頁），不行就開 App 首頁。 */
    private fun launchApp(pkg: String, url: String? = null) {
        if (url != null) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg))
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) {
            startActivity(i)
            if (url != null) Toast.makeText(this, "已開啟館方 App，請在 App 內搜尋這本書", Toast.LENGTH_LONG).show()
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "找不到可以開網頁的 App", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openStore(pkg: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (_: ActivityNotFoundException) {
            openUrl("https://play.google.com/store/apps/details?id=$pkg")
        }
    }

    // ---------- 小工具 ----------

    private fun smallButton(label: String, onClick: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        minWidth = 0; minimumWidth = 0
        minHeight = dp(36); minimumHeight = dp(36)
        setPadding(dp(10), 0, dp(10), 0)
        setOnClickListener { onClick() }
    }

    private fun body(t: String) = TextView(this).apply {
        text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(0, dp(4), 0, dp(2))
    }

    private fun muted(t: String) = TextView(this).apply {
        text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f
    }

    private fun colored(t: String, c: Int) = body(t).apply { setTextColor(c) }

    private fun divider() = View(this).apply {
        setBackgroundColor(0x33808080)
        layoutParams = LinearLayout.LayoutParams(MATCH, dp(1)).apply { topMargin = dp(6); bottomMargin = dp(2) }
    }

    private fun themeColor(attr: Int): Int {
        val a = obtainStyledAttributes(intArrayOf(attr))
        val c = a.getColor(0, Color.WHITE)
        a.recycle()
        return c
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private val GREEN = Color.rgb(0x2E, 0xA0, 0x43)
        private val BLUE = Color.rgb(0x1E, 0x88, 0xE5)
        private val ORANGE = Color.rgb(0xF5, 0x7C, 0x00)
        private val RED = Color.rgb(0xE5, 0x39, 0x35)
        private val PURPLE = Color.rgb(0x8E, 0x24, 0xAA)
        private val TEAL = Color.rgb(0x00, 0x89, 0x7B)
        private val GREY = Color.rgb(0x90, 0x90, 0x90)
    }
}
