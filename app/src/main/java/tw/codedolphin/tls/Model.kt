package tw.codedolphin.tls

import java.time.LocalDate

/** 一冊實體館藏的狀態分類。 */
enum class Category {
    ON_SHELF,        // 在架、可外借
    IN_LIBRARY_ONLY, // 在館但限館內閱覽／不外借／限制借閱
    CHECKED_OUT,     // 借出（通常有到期日）
    UNAVAILABLE,     // 預約保留、移送中、找尋中、遺失等暫時拿不到
    UNKNOWN
}

enum class SearchMode(val label: String) {
    TITLE("書名"), AUTHOR("作者"), ISBN("ISBN"), KEYWORD("關鍵字")
}

data class Query(val text: String, val mode: SearchMode)

data class Copy(
    val branch: String,
    val callNo: String,
    val usage: String,
    val status: String,
    val category: Category,
    val dueDate: LocalDate?,
    val holds: Int?,
    val notReservable: Boolean
)

data class Record(
    val title: String,
    val author: String = "",
    val year: String = "",
    val isbn: String = "",
    /** 這筆紀錄列出的所有 ISBN-13（含換算過的 10 碼），[isbn] 是其中第一個。併書用。 */
    val isbns: List<String> = emptyList(),
    val detailUrl: String,
    val copies: List<Copy> = emptyList(),
    /** 館藏清單沒抓到時，用搜尋結果頁上的數字（館藏數量／在館數量等）當備援。 */
    val listCounts: ListCounts? = null,
    val isEResource: Boolean = false,
    /** 影音資料（DVD、錄影、錄音）。不併進書卡，畫面標 [media]。 */
    val isMedia: Boolean = false,
    val totalCopies: Int? = null,
    val note: String = "",
    /** 這一筆紀錄自己帶的封面網址（館方回傳的，已用 [Covers.clean] 整理過）；沒有就空。整套一筆的紀錄拆成一集一筆時要清掉。 */
    val cover: String = ""
) {
    val summary: Summary by lazy { Summary.of(this) }
}

data class ListCounts(
    val total: Int? = null,
    val available: Int? = null,
    val checkedOut: Int? = null,
    val reservable: Int? = null,
    val holds: Int? = null
)

data class Summary(
    val onShelf: Int,
    val inLibraryOnly: Int,
    val checkedOut: Int,
    val unavailable: Int,
    val unknown: Int,
    val earliestDue: LocalDate?,
    val overdue: Int,
    val holds: Int?,
    val reservable: Boolean
) {
    val total get() = onShelf + inLibraryOnly + checkedOut + unavailable + unknown

    companion object {
        fun of(r: Record): Summary {
            val c = r.copies
            val today = LocalDate.now()
            val dues = c.filter { it.category == Category.CHECKED_OUT }.mapNotNull { it.dueDate }
            val holdList = c.mapNotNull { it.holds }
            return Summary(
                onShelf = c.count { it.category == Category.ON_SHELF },
                inLibraryOnly = c.count { it.category == Category.IN_LIBRARY_ONLY },
                checkedOut = c.count { it.category == Category.CHECKED_OUT },
                unavailable = c.count { it.category == Category.UNAVAILABLE },
                unknown = c.count { it.category == Category.UNKNOWN },
                earliestDue = dues.filter { !it.isBefore(today) }.minOrNull(),
                overdue = dues.count { it.isBefore(today) },
                // 搜尋結果列有書目層級的預約人數／可預約冊數時優先用（逐冊資料常是 0）
                holds = r.listCounts?.holds ?: if (holdList.isEmpty()) null else holdList.sum(),
                reservable = r.listCounts?.reservable?.let { it > 0 } ?: c.any {
                    it.category != Category.IN_LIBRARY_ONLY && !it.notReservable
                }
            )
        }
    }
}

/** 電子書一筆結果。 */
data class EbookItem(
    val platform: String,
    val title: String,
    val author: String = "",
    val url: String,
    val availability: String,
    val available: Boolean?,
    val appPackages: List<String> = emptyList(),
    /** 平台給的 ISBN-13（搜尋結果就有的才算；沒有就空）。併書時優先於書名。 */
    val isbns: List<String> = emptyList(),
    /** 平台卡片用：哪些館有這本，各館的借閱狀態與書頁。 */
    val holders: List<EbookHolder> = emptyList()
)

/** 電子書在某一館的狀態（平台卡片裡一館一行）。 */
data class EbookHolder(
    val library: String,
    val availability: String,
    val available: Boolean?,
    val url: String,
    /** 這一館回傳的原始書名（卡片上顯示的是多數館的寫法，可能和這裡不同）。 */
    val title: String = ""
)

data class LibraryResult(
    val library: Library,
    val records: List<Record> = emptyList(),
    val totalHits: Int? = null,
    val ebooks: List<EbookItem> = emptyList(),
    val error: String? = null,
    val ebookErrors: List<String> = emptyList(),
    val searchUrl: String? = null,
    val linkOnly: Boolean = false,
    val viaWebView: Boolean = false,
    /** 直接讀取（API）失敗的原因和耗時；只有退回網頁讀取時才有。 */
    val apiError: String? = null
) {
    /** 排序用：越小越前面。 */
    val rank: Int
        get() = when {
            records.any { it.summary.onShelf > 0 || (it.copies.isEmpty() && (it.listCounts?.available ?: 0) > 0) } -> 0
            ebooks.any { it.available == true } -> 1
            records.any { it.summary.total > 0 || it.listCounts != null } -> 2
            ebooks.isNotEmpty() -> 3
            records.isNotEmpty() -> 4
            error == null && !linkOnly -> 5
            linkOnly -> 6
            else -> 7
        }
}
