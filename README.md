# Taiwan Libraries Search

[![License](https://img.shields.io/badge/License-MIT-yellow)](LICENSE)
[![README](https://img.shields.io/badge/README-Chinese-green)](README.md)
![Platform](https://img.shields.io/badge/Platform-Android-blue)

>[!IMPORTANT]
>禁止用於盜版或違法用途\
>請注意不要過於頻繁地發送請求

>[!NOTE]
>因為 HyRead 使用 Cloudflare 防護，因此目前不支援查詢

>[!WARNING]
>使用 Quad9 DNS(9.9.9.9/dns.quad9.net) 可能引發 DNS 解析失敗的問題(高雄市立圖書館尤為嚴重)，可考慮 Cloudflare DNS(1.1.1.1/one.one.one.one) 或 Google DNS(8.8.8.8/dns.google)

**透過單一 App 查詢台灣各圖書館館藏**

| 圖書館 | 狀態 | 查詢方式 | 館藏查詢 | 台灣雲端書庫 | udn | iRead | Pubu | 管理系統 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| 臺北市立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 新北市立圖書館 | ⚠️ | 官網 API（需金鑰，否則網頁讀取） | ✅ | ✅ | ✅ | ✅ | ❌ | Miracle RWD |
| 桃園市立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ✅ | 凌網 HyLib |
| 基隆市公共圖書館 | ✅ | 直接讀取 HTML | ✅ | ✅ | ✅ | ✅ | ❌ | 舊版 CFM WebPAC |
| 新竹市圖書館 | ❌ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 新竹縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ❌ | ✅ | ✅ | 凌網 HyLib |
| 宜蘭縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ⚠️ | 凌網 HyLib |
| 國立公共資訊圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ✅ | ❌ | ❌ | 凌網 HyLib |
| 臺中市立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 苗栗縣立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ❌ | ✅ | ✅ | 凌網 HyLib |
| 彰化縣公共圖書館 | ✅ | 直接讀取 HTML | ✅ | ✅ | ❌ | ❌ | ❌ | 舊版 CFM WebPAC |
| 南投縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ❌ | ✅ | ❌ | 凌網 HyLib |
| 雲林縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 嘉義市立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 嘉義縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ❌ | ❌ | ❌ | 凌網 HyLib |
| 臺南市立圖書館 | ✅ | 直接讀取 HTML | ✅ | ✅ | ✅ | ✅ | ❌ | 舊版 CFM WebPAC |
| 高雄市立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 屏東縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 澎湖縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ❌ | ⚠️ | 凌網 HyLib |
| 金門縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ❌ | ❌ | ❌ | 凌網 HyLib |
| 連江縣公共圖書館 | ✅ | 直接讀取 HTML | ✅ | ❌ | ❌ | ❌ | ❌ | 舊版 CFM WebPAC |
| 花蓮縣公共圖書館 | ⚠️ | 直接查詢 | ✅ | ✅ | ✅ | ❌ | ❌ | 凌網 HyLib |
| 臺東縣公共圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 國立臺灣圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | NTL 館藏查詢系統 |
| 國家圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ✅ | ✅ | ❌ | Ex Libris Primo |
| 臺灣大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 政治大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 臺灣師範大學圖書館 | ✅ | 直接讀取 HTML | ✅ | ❌ | ❌ | ❌ | ❌ | Innovative WebPAC |
| 清華大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 成功大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 中央大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 陽明交通大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 東吳大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 銘傳大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 淡江大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 中原大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 中興大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 逢甲大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 高雄科技大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 高雄餐旅大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 中山大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 中正大學圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 國家衛生研究院圖書館 | ✅ | 直接查詢 | ✅ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |

✅ 該館與此平台合作　❌ 沒有合作　⚠️ 查詢需登入帳號，本 App 不查詢

「狀態」是 2026-12-18 實測的伺服器狀況：✅ 正常　⚠️ 不穩定（時好時壞）　❌ 目前故障。這只是當下快照，不代表之後。\
*花蓮好山好水好網路*

## 使用

可直接下載 Release APK or 自己編譯

1. 到 [Releases](https://github.com/codedolphintw/taiwan-libraries-search/releases) 下載最新的 APK ，或自行編譯（見下方「[編譯](#編譯)」）。
2. 安裝。需要 Android 10 以上；第一次安裝時，手機會要求允許「安裝不明應用程式」。
3. 輸入書名後送出，可切換成作者、ISBN 或關鍵字查詢。每一館的結果會陸續出現，有書在架的館排在最前面。
4. 每筆結果可按「館藏頁」開該館的書目詳情，或按「用 App 開」用館方 App 開。
5. 右上角「選擇圖書館」可以勾選要查的館，設定會記住；預設全選（含大學圖書館）。也可以從其他 App 用「分享」把書名傳進來直接查。

### Google Books API key（選填）

書卡上的書名依序向三民、Google Books、博客來查。沒填 API key 時，App 用匿名額度問 Google：那是所有匿名使用者共用的每日額度，常常已經用完（回 429），所以建議填自己的 key。

申請（免費，Google 的畫面名稱可能略有不同）：

1. 登入 [Google Cloud Console](https://console.cloud.google.com/)，建立一個專案。
2. 「API 和服務」→「程式庫」，搜尋 `Books API`，按「啟用」。
3. 「API 和服務」→「憑證」→「建立憑證」→「API 金鑰」。
4. 編輯這把金鑰：「API 限制」只勾 `Books API`；「應用程式限制」選「無」（選 Android 應用程式的話，本 App 的查詢會被拒絕）。
5. 在 App 的「每館筆數」那一列按「Google 金鑰」，貼上後儲存。

注意：

- 這把金鑰等於用你的專案額度查詢，不要貼到公開的地方。App 用 Android Keystore 加密後存在手機上，換手機要重貼。
- 查詢時書的 ISBN 會送給 Google。
- 每日有額度上限，實際數字看 Console 的「配額」頁。金鑰被拒或超過額度時，App 停問 Google 30 分鐘，書卡標出 HTTP 代碼（例如 `Google429`），改用下一個來源。
- Google 的部分繁體書會回簡體書名。

查詢進行中可以切到別的 App：App 會掛一則「查詢進行中」通知，查完時若不在畫面上會再通知一次。Android 13 以上第一次查詢時會問通知權限；不同意一樣能查，只是看不到通知。封面圖會存在手機的快取資料夾（最多 50 MB），可從系統設定清除。

已知限制：每個館預設只顯示最相關的前 10 筆（可選 3／10／20），其餘按「網站」到該館查看；iRead 會對每個合作館送出請求，請不要短時間內連續查詢。

## 編譯

>[!NOTE]
>自行編譯時，新北市立圖書館的查詢簽章常數（signKey、signIv）請自行抓包取得，未填入將退回網頁搜尋

需要 JDK 17 和 Android SDK（platform 35）。App 本身沒有第三方套件，只用系統內建的 HttpURLConnection、org.json 和 WebView。

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

**正式版（release）**：要用自己的簽章金鑰，金鑰遺失就不能再更新同一個 App，請另外備份。

1. 產生金鑰（只做一次）：

```
keytool -genkeypair -keystore release.jks -alias tls -keyalg RSA -keysize 2048 -validity 10000
```

2. 在專案根目錄建立 `keystore.properties`（已列在 `.gitignore`，不會進 git）：

```
storeFile=release.jks
storePassword=你的密碼
keyAlias=tls
keyPassword=你的密碼
```

3. 執行 `./gradlew :app:assembleRelease`，產出在 `app/build/outputs/apk/release/app-release.apk`。沒有 `keystore.properties` 時會產生未簽章的 `app-release-unsigned.apk`。

**新北市直連**：在專案根目錄的 `local.properties`（不進 git）填入簽章常數，沒填會自動改用背景網頁讀取：

```
ntpc.signKey=（16 個字元）
ntpc.signIv=（16 個字元）
```

**GitHub Actions**：`.github/workflows/release.yml` 在推 `v*` 標籤或手動執行時，會跑測試、編簽章版 APK、驗簽並建立 GitHub Release。fork 後要在 Settings → Secrets and variables → Actions 設定 `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（選填 `NTPC_SIGN_KEY`、`NTPC_SIGN_IV`）。`tools/new-keystore.ps1` 可產生隨機金鑰並逐一印出這些值。

**連線實測**（沒設 `LIVE=1` 會自動跳過）：

```
LIVE=1 [LIVE_LIB=館代碼] [LIVE_Q=關鍵字] LC_ALL=C.UTF-8 ./gradlew :app:testDebugUnitTest
```

## 第三方授權

第三方資料與參考專案的授權見 [THIRD-PARTY-LICENSES.md](THIRD-PARTY-LICENSES.md)

## 授權

[MIT License](LICENSE)

## ~~Status Site (Github Pages)~~

***部分圖書館不允許台灣以外地區的網路訪問，因此放棄狀態網頁***

