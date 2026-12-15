# Third-Party Licenses

本專案（taiwan-libraries-search，MIT）沒有使用任何第三方程式套件。以下是參考過、並從中取用資料或做法的專案。

## tw-ebook-mcp

- 來源：https://github.com/lunkerchen/tw-ebook-mcp
- 授權：MIT
- 參考版本：2026-12-09 的 `main`（`ed4f8ef`）；資料查核日 2026-12-15

### 取用了什麼

- **館別代碼**：`libraries.json` 裡台灣雲端書庫、udn 讀書館、華藝 iRead、Pubu 各平台的館代碼與合作館名單。
  - 用在 `Libraries.kt` 的 `IREAD_CODES`、`PUBU_CODES`。
  - 用在 `README.new.md` 的合作館表格。
- **查詢流程**（只參考流程，程式用 Kotlin 重寫，沒有複製原始碼）：
  - `platforms/airiti.py`：iRead 各館子網域的搜尋參數（`IreadSource.kt`）。
  - `platforms/pubu.py`：Pubu 先讀登入頁取館內部 id、綁館、再搜尋的三步流程，以及用 `#logoutRedirectUrl` 確認有綁到館（`PubuSource.kt`）。

### 授權全文

```
MIT License

Copyright (c) 2026 lunkerchen

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
