package tw.codedolphin.tls

import org.json.JSONObject

/**
 * Google Books 的書名：用 ISBN 查公開的 volumes API（不碰網路、不碰 Android，可以單元測試）。
 * 使用者自己的 API key（[GoogleKey]，選填）用 [KEY_HEADER] 標頭送，不放在網址裡。
 */
object GoogleTitles {
    const val KEY_HEADER = "X-goog-api-key"

    fun url(isbn: String) = "https://www.googleapis.com/books/v1/volumes?q=isbn:$isbn"

    /**
     * 回傳書名；Google 沒有這本回空字串；看不出來（不是預期的格式、回的書都沒標這個 ISBN）回 null，不能當成沒有。
     */
    fun parse(json: String, isbn: String): String? {
        val root = try { JSONObject(json) } catch (e: org.json.JSONException) { return null }
        if (root.optInt("totalItems", -1) == 0) return ""
        val items = root.optJSONArray("items") ?: return null
        for (i in 0 until items.length()) {
            val info = items.optJSONObject(i)?.optJSONObject("volumeInfo") ?: continue
            val ids = info.optJSONArray("industryIdentifiers") ?: continue
            if ((0 until ids.length()).none { ids.optJSONObject(it)?.optString("identifier") == isbn }) continue
            val title = info.optString("title").trim()
            if (title.isEmpty()) continue
            val sub = info.optString("subtitle").trim()
            return if (sub.isEmpty()) title else "$title : $sub"
        }
        return null
    }
}

/** 書名標示裡「哪些來源沒給、為什麼」的寫法。[misses] 是（來源, 原因），照問的順序。 */
object TitleNote {
    /** 原因都一樣就合併寫：「三民/博客來無」；不一樣分開寫：「三民無/博客來403」。 */
    fun of(misses: List<Pair<String, String>>): String {
        val why = misses.map { it.second }.distinct()
        return if (why.size == 1) misses.joinToString("/") { it.first } + why[0]
        else misses.joinToString("/") { it.first + it.second }
    }
}
