# 館藏查詢（LibraryFinder）

一次查全台公共圖書館的館藏，把每個館的結果整理成：

- **在架可借**：書在館、可外借的冊數
- **限館內**：在館但只能館內閱覽／不外借
- **借出**：借出冊數和最快到期日（14 天內會顯示還有幾天）
- **可預約**：有沒有能預約的冊，和目前排隊人數
- **電子版**：電子書區有五張平台卡片：國資圖電子書（全國讀者）、udn 讀書館（各館彙整，列出哪些館有、各館可不可借）、台灣雲端書庫（各縣市共用的計次書庫）、iRead 華藝電子書（各館彙整）、Pubu（各館彙整，只查免登入的館）。各館卡片只放實體館藏

每筆結果都有「館藏頁」按鈕直接開該館的書目詳情頁；手機有裝館方 App 時會多一個「用 App 開」，沒裝時是「下載館方 App」。有書在架的館排在最前面。也可以從其他 App 用「分享」把書名傳進來直接查。

## 安裝

自己編譯出的 `app-debug.apk` 是除錯簽章的 APK，Android 10 以上都能裝（為 Android 15 調整過全螢幕邊距）。第一次安裝時手機會要求允許「安裝不明應用程式」。

## 各館支援程度

| 查法 | 圖書館 | 能拿到什麼 |
|---|---|---|
| 直接查詢（凌網 HyLib） | 臺北市、桃園市、臺中市、高雄市、新竹市、新竹縣、苗栗縣、雲林縣、嘉義市、嘉義縣、屏東縣、澎湖縣、金門縣、花蓮縣、臺東縣、宜蘭縣、國資圖 | 每一冊的館別、索書號、狀態、到期日、預約人數 |
| 官網搜尋 ＋ 網頁讀取 | 新北市 | 需要自行設定簽章常數（見下方「新北市」）；沒設定時改用背景網頁讀取 |
| 直接讀 HTML | 基隆市、彰化縣；臺南市、南投縣、連江縣 | 搜尋頁與書目頁都是伺服器產生的 HTML，直接讀；格式不符或連不到時改用背景網頁 |
| 直接查詢（Ex Libris Primo） | 國家圖書館；臺大、政大、清大、成大（預設不勾） | 依館藏地顯示 |
| 直接查詢 | 國立臺灣圖書館 | 每一冊的館藏地、狀態、到期日、預約人數 |
| 只開網站 | 師大（預設不勾） | 直接開該館的查詢結果頁 |

右上角「選擇圖書館」可以勾選要查的館，設定會記住。

### 電子書平台

| 平台 | 做法 |
|---|---|
| 國資圖電子書 | 直接查詢，全國讀者都能借 |
| udn 讀書館 | 各館分別查，合併成一本一筆，列出哪些館有、各館可不可借 |
| 台灣雲端書庫 | 各縣市共用書庫，查一次 |
| iRead 華藝 | 各合作館分別查搜尋頁與書頁，合併成一本一筆，列出哪些館有 |
| Pubu | 新竹縣、桃園市、苗栗縣免登入搜尋，逐館查；宜蘭縣、澎湖縣要登入，不查 |

## 已知限制

- 每個館預設只顯示最相關的前 3 筆（App 會先抓 50 筆再自己依書名相關度排序），其餘按「網站」看。
- 館方 App 大多不支援從外部直接開到某本書，「用 App 開」在不支援時會開到 App 首頁，需要在 App 裡再搜一次。國資圖電子書的書籍頁可以直接開到 iLib Reader。
- udn 讀書館和台灣雲端書庫把「台」「臺」當成不同字，App 會兩種寫法都查。台灣雲端書庫是各館共用的書庫，所以各館查到的結果相同。
- 館方伺服器偶爾逾時或回 5xx，App 會自動重試一次；花蓮縣的伺服器特別慢（一次查詢常要 1 分鐘）。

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

### 新北市

新北市立圖書館官網的搜尋 API 需要一組簽章常數。這組常數不放在原始碼裡；要用直連查詢的話，自己從新北官網的前端程式找出來，寫進 `local.properties`（這個檔案不進 git）：

```
ntpc.signKey=（16 個字元）
ntpc.signIv=（16 個字元）
```

沒填也能正常編譯與使用，新北會自動改用背景網頁讀取，只是比較慢。

### 正式版（release）

正式版要用你自己的簽章金鑰。金鑰一旦遺失，之後就不能用同一個 App 更新，請另外備份。

1. 產生金鑰（只做一次）：

```
keytool -genkeypair -keystore release.jks -alias tls -keyalg RSA -keysize 2048 -validity 10000
```

2. 在專案根目錄建立 `keystore.properties`（已列在 .gitignore，不會進 git）：

```
storeFile=release.jks
storePassword=你的密碼
keyAlias=tls
keyPassword=你的密碼
```

3. 編譯：

```
./gradlew :app:assembleRelease
```

產出在 `app/build/outputs/apk/release/app-release.apk`。沒有 `keystore.properties` 時會產生未簽章的 `app-release-unsigned.apk`，可以再用 Android SDK 的 `apksigner sign --ks release.jks 檔案.apk` 自己簽。

## 程式結構

- `Libraries.kt`：各館設定（網址、系統類型、館方 App、電子書平台代碼）
- `HyLibSource.kt`：凌網 HyLib 新版的 GraphQL 查詢
- `CfmSource.kt`：舊版 CFM 系統（基隆、彰化等）的 HTML 解析
- `PrimoSource.kt`：Ex Libris Primo（國圖、大學）
- `NtlSource.kt`：國立臺灣圖書館
- `NtpcSource.kt`：新北市官網搜尋 API
- `WebSource.kt`、`WebScraper.kt`：用隱藏的 WebView 讀網頁
- `EbookSources.kt`、`IreadSource.kt`：電子書平台
- `Classifier.kt`：把各館的狀態文字分成在架／限館內／借出／暫時借不到
- `SearchEngine.kt`：同時查多館
- `MainActivity.kt`：畫面

## 授權

[MIT License](LICENSE)

第三方資料與參考專案的授權見 [THIRD-PARTY-LICENSES.md](THIRD-PARTY-LICENSES.md)。
