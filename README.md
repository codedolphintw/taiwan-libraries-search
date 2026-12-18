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
| 新北市立圖書館 | ✅ | 官網 API（需金鑰，否則網頁讀取） | ✅ | ✅ | ✅ | ✅ | ❌ | Miracle RWD |
| 桃園市立圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ✅ | 凌網 HyLib |
| 基隆市公共圖書館 | ✅ | 直接讀取 HTML | ✅ | ✅ | ✅ | ✅ | ❌ | 舊版 CFM WebPAC |
| 新竹市圖書館 | ✅ | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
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

可直接下載 Release or 自己編譯

1. 到 [Releases](https://github.com/codedolphintw/taiwan-libraries-search/releases) 下載最新的 APK ，或自行編譯（見下方「[編譯](#編譯)」）。
2. 安裝。需要 Android 10 以上；第一次安裝時，手機會要求允許「安裝不明應用程式」。
3. 輸入書名後送出，可切換成作者、ISBN 或關鍵字查詢。每一館的結果會陸續出現，有書在架的館排在最前面。
4. 每筆結果可按「館藏頁」開該館的書目詳情，或按「用 App 開」用館方 App 開。
5. 右上角「選擇圖書館」可以勾選要查的館，設定會記住；預設全選（含大學圖書館）。也可以從其他 App 用「分享」把書名傳進來直接查。

已知限制：每個館預設只顯示最相關的前 3 筆，其餘按「網站」到該館查看；彰化縣、南投縣、臺南市、連江縣、宜蘭縣、臺東縣、基隆市還沒有在手機上實測過；iRead 會對每個合作館送出請求，請不要短時間內連續查詢。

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


## Status<sup>Beta</sup>

![tpml](https://img.shields.io/website?url=https://book.tpml.edu.tw&label=tpml)
![ntpc](https://img.shields.io/website?url=https://webpac.ntpclib.gov.tw/Miracle_rwd/&label=ntpc)
![typl](https://img.shields.io/website?url=https://webpac.typl.gov.tw&label=typl)
![klccab](https://img.shields.io/website?url=https://webpac.klccab.gov.tw/webpac&label=klccab)
![hccg](https://img.shields.io/website?url=https://webpac.hccg.gov.tw&label=hccg)
![hchcc](https://img.shields.io/website?url=https://webpac.hchcc.gov.tw&label=hchcc)
![ilccb](https://img.shields.io/website?url=https://webpac.ilccb.gov.tw&label=ilccb)
![nlpi](https://img.shields.io/website?url=https://ipac.nlpi.edu.tw&label=nlpi)
![taichung](https://img.shields.io/website?url=https://webpac.taichung.gov.tw&label=taichung)
![miaoli](https://img.shields.io/website?url=https://webpacx.miaoli.gov.tw&label=miaoli)
![chc](https://img.shields.io/website?url=https://library.toread.bocach.gov.tw/webpac_rwd&label=chc)
![nthcc](https://img.shields.io/website?url=https://webpac.nthcc.gov.tw&label=nthcc)
![ylccb](https://img.shields.io/website?url=https://webpacx.ylccb.gov.tw&label=ylccb)
![chiayi](https://img.shields.io/website?url=https://webpacx.chiayi.gov.tw&label=chiayi)
![cycab](https://img.shields.io/website?url=https://lib.cycab.gov.tw&label=cycab)
![tnml](https://img.shields.io/website?url=https://lib.tnml.tn.edu.tw/webpac&label=tnml)
![ksml](https://img.shields.io/website?url=https://webpacx.ksml.edu.tw&label=ksml)
![pthg](https://img.shields.io/website?url=https://library.pthg.gov.tw&label=pthg)
![phlib](https://img.shields.io/website?url=https://webpac.phlib.nat.gov.tw&label=phlib)
![km](https://img.shields.io/website?url=https://webpacx.km.edu.tw&label=km)
![matsu](https://img.shields.io/website?url=https://matsucc.e2center.com.tw/webpac&label=matsu)
![hccc](https://img.shields.io/website?url=https://center.hccc.gov.tw&label=hccc)
![ttct](https://img.shields.io/website?url=https://libraryx.ccl.ttct.edu.tw&label=ttct)
![ntl](https://img.shields.io/website?url=https://cis2.ntl.edu.tw&label=ntl)
![ncl](https://img.shields.io/website?url=https://ncltw.primo.exlibrisgroup.com&label=ncl)
![ntu](https://img.shields.io/website?url=https://ntu.primo.exlibrisgroup.com&label=ntu)
![nccu](https://img.shields.io/website?url=https://nccu.primo.exlibrisgroup.com&label=nccu)
![ntnu](https://img.shields.io/website?url=https://www.lib.ntnu.edu.tw&label=ntnu)
![nthu](https://img.shields.io/website?url=https://nthu.primo.exlibrisgroup.com&label=nthu)
![ncku](https://img.shields.io/website?url=https://ncku.primo.exlibrisgroup.com&label=ncku)
![ncu](https://img.shields.io/website?url=https://ncu.primo.exlibrisgroup.com&label=ncu)
![nycu](https://img.shields.io/website?url=https://nycu.primo.exlibrisgroup.com&label=nycu)
![scu](https://img.shields.io/website?url=https://uco-scu.primo.exlibrisgroup.com&label=scu)
![mcu](https://img.shields.io/website?url=https://uco-mcu.primo.exlibrisgroup.com&label=mcu)
![tku](https://img.shields.io/website?url=https://uco-network.primo.exlibrisgroup.com&label=tku)
![cycu](https://img.shields.io/website?url=https://cycu.primo.exlibrisgroup.com&label=cycu)
![nchu](https://img.shields.io/website?url=https://nchu.primo.exlibrisgroup.com&label=nchu)
![fcu](https://img.shields.io/website?url=https://fcu.primo.exlibrisgroup.com&label=fcu)
![nkust](https://img.shields.io/website?url=https://nkust.primo.exlibrisgroup.com&label=nkust)
![nkuht](https://img.shields.io/website?url=https://nkuht.primo.exlibrisgroup.com&label=nkuht)
![nsysu](https://img.shields.io/website?url=https://nsysu.primo.exlibrisgroup.com&label=nsysu)
![ccu](https://img.shields.io/website?url=https://ccu.primo.exlibrisgroup.com&label=ccu)
![nhri](https://img.shields.io/website?url=https://nhri.primo.exlibrisgroup.com&label=nhri)