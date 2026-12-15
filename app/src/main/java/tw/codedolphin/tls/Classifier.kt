package tw.codedolphin.tls

import java.time.LocalDate

/**
 * 把各館不同寫法的狀態文字歸成幾類。各館實際看到的寫法：
 *  - HyLib（北市圖、桃園、臺中、高雄…）：書在館、可借閱、仍在館內、已被外借/2027-01-03、
 *    預約待取、待移送他館、找尋中、不可外借、書在館，但僅提供班級借閱
 *  - 新北 Miracle：在架、借出 2027/01/06、預約保留、盤點未到、等待轉送其他館藏地、送回原館藏地、廠商加工中
 */
object Classifier {
    private val DATE = Regex("""(\d{4})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})""")
    private val HOLDS = Regex("""預約\s*[（(]\s*(\d+)\s*[)）]""")

    /** 「不可外借」也含「外借」兩字，要先排除。 */
    private val NOT_LENDABLE = Regex("不(?:可|得|提供|能)?(?:外借|借出|借閱)")
    /** 「可外借」「可借閱」「僅供現場借閱」都表示書在館可借，要比「外借」「通閱」先判斷。 */
    private val AVAILABLE_FIRST = Regex("可外借|可借閱|現場借閱|^館內$")
    private val OUT = Regex("外借|借出|已借|借閱中|出借中|已被借")
    private val UNAVAILABLE = Regex(
        "遺失|去向不明|下落不明|長期逾期|調閱中|毀損|破損|註銷|停用|報廢|找尋中|尋找中|整理中|裝訂|修補|預約保留|預約待取|預約架|待取|保留中|" +
            "移送|調撥|通閱|展覽|處理中|在途|運送|編目中|訂購中|館際|退回|更換|送修|盤點|轉送|送回|配送|加工"
    )
    private val IN_LIBRARY = Regex(
        "館內閱覽|館內使用|限館內|僅供館內|館內參考|不外借|不可外借|不得外借|不提供外借|參考書|參考資料|限閱|閉架|班級借閱|限班級"
    )
    private val ON_SHELF = Regex("在架|在館|可借|書在|仍在|上架|可外借|架上|Available|On shelf", RegexOption.IGNORE_CASE)

    fun parseDate(s: String): LocalDate? {
        val m = DATE.find(s) ?: return null
        return try {
            LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        } catch (e: Exception) {
            null
        }
    }

    fun parseHolds(s: String): Int? = HOLDS.find(s)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * @param status 狀態欄文字
     * @param usage  用途／流通類別欄文字（例如 館內閱覽、圖書可借30天）
     * @param extra  其他欄位（預約欄、備註等），用來抓預約人數和「不可預約」
     * @param dueHint 從別的欄位拿到的到期日文字
     */
    fun copy(
        branch: String,
        callNo: String,
        usage: String,
        status: String,
        extra: String = "",
        dueHint: String = ""
    ): Copy {
        val s = status.trim()
        val due = parseDate(s) ?: parseDate(dueHint)
        val cat = when {
            NOT_LENDABLE.containsMatchIn(s) -> Category.IN_LIBRARY_ONLY
            AVAILABLE_FIRST.containsMatchIn(s) && parseDate(s) == null ->
                if (IN_LIBRARY.containsMatchIn(usage)) Category.IN_LIBRARY_ONLY else Category.ON_SHELF
            OUT.containsMatchIn(s) -> Category.CHECKED_OUT
            due != null && !ON_SHELF.containsMatchIn(s) && !UNAVAILABLE.containsMatchIn(s) -> Category.CHECKED_OUT
            UNAVAILABLE.containsMatchIn(s) -> Category.UNAVAILABLE
            IN_LIBRARY.containsMatchIn(s) || IN_LIBRARY.containsMatchIn(usage) -> Category.IN_LIBRARY_ONLY
            ON_SHELF.containsMatchIn(s) -> Category.ON_SHELF
            else -> Category.UNKNOWN
        }
        val all = "$s $usage $extra"
        return Copy(
            branch = branch.trim(),
            callNo = callNo.trim(),
            usage = usage.trim(),
            status = s,
            category = cat,
            dueDate = if (cat == Category.CHECKED_OUT) due else null,
            holds = parseHolds(all),
            notReservable = all.contains("不可預約") || all.contains("不提供預約")
        )
    }

    private val COUNT_PATTERNS = listOf(
        // 北市圖等 HyLib 搜尋結果：館藏數量 : 13 ； 書在館 : 0 ； 外借數量 : 11 ； 可預約數量 : 13 ； 預約等待人數 : 12
        "total" to Regex("""館藏數量\s*[\:：]\s*(\d+)"""),
        "available" to Regex("""書在館\s*[\:：]\s*(\d+)"""),
        "checkedOut" to Regex("""外借數量\s*[\:：]\s*(\d+)"""),
        "reservable" to Regex("""可預約數量\s*[\:：]\s*(\d+)"""),
        "holds" to Regex("""預約等待人數\s*[\:：]\s*(\d+)"""),
        // 新北 Miracle：館藏量 (8) 館藏可借數量 (1)
        "total" to Regex("""館藏量\s*[（(]\s*(\d+)"""),
        "available" to Regex("""可借數量\s*[（(]\s*(\d+)"""),
        "total" to Regex("""總(?:件數|數量)\s*[\:：]?\s*(\d+)"""),
        "available" to Regex("""借閱\s*[\:：]\s*(\d+)""")
    )

    /** 從搜尋結果列的文字抓出館藏數字。抓不到任何數字就回傳 null。 */
    fun listCounts(text: String): ListCounts? {
        val found = mutableMapOf<String, Int>()
        for ((k, re) in COUNT_PATTERNS) {
            if (k in found) continue
            re.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { found[k] = it }
        }
        if (found.isEmpty()) return null
        return ListCounts(found["total"], found["available"], found["checkedOut"], found["reservable"], found["holds"])
    }
}
