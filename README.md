# 館藏查詢（LibraryFinder）

一次查全台公共圖書館的館藏，把每個館的結果整理成：

- **在架可借**：書在館、可外借的冊數
- **限館內**：在館但只能館內閱覽／不外借
- **借出**：借出冊數和最快到期日（14 天內會顯示還有幾天）
- **可預約**：有沒有能預約的冊，和目前排隊人數
- **電子版**：用該館借書證能借的電子書（udn 讀書館、台灣雲端書庫、HyRead），另有「國資圖電子書」全國讀者都能借

每筆結果都有「館藏頁」按鈕直接開該館的書目詳情頁；手機有裝館方 App 時會多一個「用 App 開」，沒裝時是「下載館方 App」。有書在架的館排在最前面。也可以從其他 App 用「分享」把書名傳進來直接查。

## 安裝

`LibraryFinder-debug.apk` 是除錯簽章的 APK，Android 10 以上都能裝（為 Android 15 調整過全螢幕邊距）。第一次安裝時手機會要求允許「安裝不明應用程式」。

## 各館支援程度

| 查法 | 圖書館 | 能拿到什麼 |
|---|---|---|
| 直接查詢（館方 API） | 臺北市、桃園市、臺中市、高雄市、新竹市、新竹縣、苗栗縣、雲林縣、嘉義市、嘉義縣、屏東縣、澎湖縣、金門縣、花蓮縣、臺東縣（尚未實測）、國資圖 | 每一冊的館別、索書號、狀態、到期日、預約人數 |
| 官網搜尋 API ＋ 網頁讀取 | 新北市 | 搜尋走官網前端用的公開 API（`NtpcSource`，請求以 AES-128-CBC 加密、帶 Api-Sign 標頭，金鑰由伺服器 `NewWebPac/isEncryption` 提供），拿到總冊數與在架數；每一冊的館別、狀態、到期日用 `CatGetBibByBibId`（同樣加密）直接查，失敗才退回背景開書目頁讀取 |
| 直接讀 HTML（CfmSource） | 基隆市；臺南市、南投縣、連江縣（同系統，未實測） | 搜尋頁與書目頁都是伺服器產生的 HTML，直接用 HTTP 讀；格式不符或連不到時改用背景網頁 |
| 只開網站 | 5 所大學（台大、政大、師大、清大、成大，預設不勾） | 直接開該館的查詢結果頁 |

右上角「選擇圖書館」可以勾選要查的館，設定會記住。

### 為什麼有些館只能開網站

- **國家圖書館、大學**：用 Ex Libris Primo，查詢需要登入權杖或 JavaScript 大量運算，沒有公開 API。
- **HyRead**：網站有 Cloudflare 防護，自動查詢會被擋，只能開它的搜尋頁。

## 已知限制

- 每個館預設只顯示最相關的前 3 筆（App 會先抓 50 筆再自己依書名相關度排序），其餘按「網站」看。
- 館方 App 大多不支援從外部直接開到某本書，「用 App 開」在不支援時會開到 App 首頁，需要在 App 裡再搜一次。國資圖電子書的書籍頁可以直接開到 iLib Reader。
- udn 讀書館和台灣雲端書庫把「台」「臺」當成不同字，App 會兩種寫法都查。台灣雲端書庫是各館共用的書庫，所以各館查到的結果相同。
- 館方伺服器偶爾逾時或回 5xx，App 會自動重試一次；花蓮縣的伺服器特別慢（一次查詢常要 1 分鐘）。

## 實測結果（2026-12-14，關鍵字「原子習慣」「村上春樹」）

直接查詢 API，結果正確（書名、每冊館別、狀態、到期日、預約）：
臺北市、桃園市、新竹市、新竹縣、國資圖、臺中市、苗栗縣、雲林縣、嘉義市、嘉義縣、高雄市、屏東縣、澎湖縣、金門縣、花蓮縣（慢，偶爾 503）。

電子書：國資圖電子書（GraphQL）、udn 讀書館、台灣雲端書庫，皆實際查詢成功。

開發環境連不到、需在手機上確認：臺東縣（API）、臺南市、南投縣、基隆市、連江縣、彰化縣（直接讀 HTML）、宜蘭縣（HyLib API）。
新北市（2026-12-15 改版）：搜尋改用官網的 MiracleRwdApi `simpleSerach`，開發環境實測「特殊傳說」18 筆、「原子習慣」27 筆，約 5 秒；伺服器回傳順序不是相關度，App 抓 50 筆後自行排序。API 失敗時退回原本的網頁讀取。逐冊資料改用 `CatGetBibByBibId`（使用者從瀏覽器抓到的端點），實測「特殊傳說」第一筆 208 冊全部讀到分館、狀態、到期日，三筆含逐冊約 10 到 12 秒。`reserveAmount` 欄位意義不明，未顯示。

手機實測（2026-12-14，「特殊傳說」）後修正：網頁讀取的正規表示式在 Android 上無法編譯（新北、基隆、臺南、連江全數失敗）、國資圖電子書在手機上的 EOFException（網站把空白回應標成 gzip，Android 自動解壓時出錯，改成 App 自己解壓）、舊版 cfm 網頁等待時間延長並接受改版後的書目連結。

實測時修正的問題：搜尋結果排序（原本第一筆常是不相關的書）、「可外借」「館內」「僅供現場借閱」「調閱中」「長期逾期」「退回更換」等狀態分類、國資圖「線上閱讀」被當成實體書、雲端書庫臺北代碼、沒有實體館藏的書目改顯示「沒有實體館藏」。

### 自己跑實測

```
LIVE=1 [LIVE_LIB=館代碼] [LIVE_Q=關鍵字] LC_ALL=C.UTF-8 ./gradlew :app:testDebugUnitTest
```

結果在 `app/build/test-results/testDebugUnitTest/TEST-*LiveTest.xml`。沒設 `LIVE=1` 時會跳過。


### Android 正規表示式相容性

手機上的 java.util.regex 底層是 ICU，跟桌機 JVM 有差異（例如字元類別開頭的 `[:` 會被當成屬性語法）。
`RegexAndroidCompatTest` 會掃描所有 Regex 字串並擋下這類寫法；機器上有 ICU 函式庫時，會再用 `tools/icu_regex_check.py` 以真正的 ICU 編譯一次。

## 編譯

```
./gradlew :app:assembleDebug
```

需要 Android SDK（platform 35）。App 本身沒有任何第三方套件，只用系統內建的 HttpURLConnection、org.json 和 WebView。

## 程式結構

- `Libraries.kt`：各館設定（網址、系統類型、館方 App、電子書平台代碼）
- `HyLibSource.kt`：凌網 HyLib 新版的 GraphQL 查詢
- `WebSource.kt`、`WebScraper.kt`：用隱藏的 WebView 讀網頁
- `EbookSources.kt`：國資圖電子書、udn 讀書館、台灣雲端書庫
- `Classifier.kt`：把各館的狀態文字分成在架／限館內／借出／暫時借不到
- `SearchEngine.kt`：同時查多館
- `MainActivity.kt`：畫面

### 國立臺灣圖書館（2026-12-15 新增）

查詢系統 cis2.ntl.edu.tw（後端 Aleph）。`NtlSource` 不用背景網頁：搜尋讀一般 HTML（一次 40 筆，App 自行排序），逐冊資料用網站前端自己呼叫的 `/ajax/detail/?docid=`（館藏地、借閱方式、到期日、預約人數），讀不到時退回 `/ajax/docids/` 的冊數。實測「原子習慣」「特殊傳說」「村上春樹」都能讀到逐冊狀態，約 5 到 7 秒。沒有實體館藏的書目多半是電子資源，會提示開館藏頁。

### 基隆等舊版 CFM 系統改成直接讀 HTML（2026-12-15）

- 搜尋：`search.cfm?m=ss&k0=字&t0=k|t|a|i&c0=and&list_num=50`，每個 `div.list_box` 一筆：`content.cfm?mid=` 的 mid、`a[title]` 題名、「作者:」「出版資料:」「ISBN/ISSN:」、`館藏量 (N)`；總筆數取「共 N 筆」。
- 逐冊：`content.cfm?mid=…&contentlistcurrent_page=N&contentlist_num=100`，表格 `table.list.list_border` 依表頭取「館藏地／索書號／館藏狀態／使用類型／預約人數」；狀態如「仍在館內」「借出 2027/01/03」。伺服器若仍每頁 10 冊，就依頁碼連結逐頁讀（上限 15 頁）。
- 解析測試用的是使用者 2026-12-15 從基隆抓回的原始頁面（`app/src/test/resources/cfm/`）。南投、臺南、連江是同一套系統但開發環境連不到，格式不符時自動改回背景網頁讀取。

### 國家圖書館改成直接查詢（2026-12-15）

- 用 Primo VE 的公開介面 `primaws/rest/pub/pnxs`（inst=886NCL_INST、vid=886NCL_INST:LIB、skipDelivery=N），不需登入；書名／作者／ISBN／關鍵字分別對應 title／creator／isbn／any。
- 狀態來自 `delivery.holding`：每個館藏地一列（主館藏地、子館藏地、索書號、available／unavailable／check_holdings），不是逐冊。國圖是閉架參考館，可調閱的一律歸「限館內」。只有電子版的書目（Alma-E）標成電子資源。
- 逐冊資料在需要登入憑證的 priv 介面，沒有使用。
- 實測：「原子習慣」24 筆、「特殊傳說」書名 8 筆，各約 2 到 3 秒。

### 彰化縣（2026-12-15）

使用者提供查詢系統網址 `library.toread.bocach.gov.tw/webpac_rwd/search.cfm`，和基隆同屬 search.cfm 系統，所以改用 CfmSource 直接讀，讀不到再用背景網頁。開發環境連不到，格式未實測。

### 宜蘭縣（2026-12-15）

使用者提供的查詢結果網址是 `webpac.ilccb.gov.tw/search?searchInput=…&searchField=FullText`，和其他 HyLib 館相同格式，所以改用 HyLib API 直接查，讀不到再用背景網頁。開發環境連不到，未實測。
