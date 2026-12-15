# Taiwan Libraries Search

![License](https://img.shields.io/badge/License-MIT-yellow)
![README](https://img.shields.io/badge/README-Chinese-green)
![Platform](https://img.shields.io/badge/Platform-Android-lightgrey)

>[!IMPORTANT]
>禁止用於盜版或違法用途
>請注意不要請求過於頻繁

透過單一App查詢台灣各圖書館館藏

| 圖書館 | 查詢方式 | Hyread | 台灣雲端書庫 | udn | iRead | Pubu | 管理系統 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| 臺北市立圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 新北市立圖書館 | 官網 API（需金鑰，否則網頁讀取） | ✅ | ✅ | ✅ | ✅ | ❌ | Miracle RWD |
| 桃園市立圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ✅ | 凌網 HyLib |
| 基隆市公共圖書館 | 直接讀取 HTML | ✅ | ✅ | ✅ | ✅ | ❌ | 舊版 CFM WebPAC |
| 新竹市圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 新竹縣公共圖書館 | 直接查詢 | ✅ | ✅ | ❌ | ✅ | ✅ | 凌網 HyLib |
| 宜蘭縣公共圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ✅ | 凌網 HyLib |
| 國立公共資訊圖書館 | 直接查詢 | ❌ | ❌ | ✅ | ❓ | ❌ | 凌網 HyLib |
| 臺中市立圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 苗栗縣立圖書館 | 直接查詢 | ✅ | ✅ | ❌ | ✅ | ✅ | 凌網 HyLib |
| 彰化縣公共圖書館 | 直接讀取 HTML | ✅ | ✅ | ❌ | ❌ | ❌ | 舊版 CFM WebPAC |
| 南投縣公共圖書館 | 直接讀取 HTML | ✅ | ✅ | ❌ | ✅ | ❌ | 舊版 CFM WebPAC |
| 雲林縣公共圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 嘉義市立圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 嘉義縣公共圖書館 | 直接查詢 | ❌ | ✅ | ❌ | ❌ | ❌ | 凌網 HyLib |
| 臺南市立圖書館 | 直接讀取 HTML | ✅ | ✅ | ✅ | ✅ | ❌ | 舊版 CFM WebPAC |
| 高雄市立圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 屏東縣公共圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 澎湖縣公共圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ❌ | ✅ | 凌網 HyLib |
| 金門縣公共圖書館 | 直接查詢 | ✅ | ✅ | ❌ | ❌ | ❌ | 凌網 HyLib |
| 連江縣公共圖書館 | 直接讀取 HTML | ✅ | ❌ | ❌ | ❌ | ❌ | 舊版 CFM WebPAC |
| 花蓮縣公共圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ❌ | ❌ | 凌網 HyLib |
| 臺東縣公共圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | 凌網 HyLib |
| 國立臺灣圖書館 | 直接查詢 | ✅ | ✅ | ✅ | ✅ | ❌ | NTL 館藏查詢系統 |
| 國家圖書館 | 直接查詢 | ✅ | ❌ | ✅ | ✅ | ❌ | Ex Libris Primo |
| 臺灣大學圖書館 | 直接查詢 | ❌ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 政治大學圖書館 | 直接查詢 | ❌ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 臺灣師範大學圖書館 | 只開網站 | ❌ | ❌ | ❌ | ❌ | ❌ | 自建系統 |
| 清華大學圖書館 | 直接查詢 | ❌ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |
| 成功大學圖書館 | 直接查詢 | ❌ | ❌ | ❌ | ❌ | ❌ | Ex Libris Primo |

✅ 該館與此平台合作　❌ 沒有合作　❓ 待確認

- 雲林縣的 iRead 為「雲林縣鄉鎮(市)圖書館」站台。
- 宜蘭縣、澎湖縣的 Pubu 需登入後才能搜尋。
- 國立公共資訊圖書館的 iRead 對應「教育雲電子書」入口，是否算該館合作待確認。
- 資料來源：[tw-ebook-mcp](https://github.com/lunkerchen/tw-ebook-mcp)（libids.json、libraries.json）、[文化部電子書計次借閱](https://ebook.moc.gov.tw/)、[台灣雲端書庫](https://event.ebookservice.tw/ranking2025/info.html)，查核日 2026-12-15。

>[!NOTE]
>自行編譯時，新北市立圖書館的查詢key簽名金鑰請自行抓包取得，未填入將退回網頁搜尋
