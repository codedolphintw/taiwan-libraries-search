package tw.codedolphin.tls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeIsbnsTest {
    private val a = "9789869573818"
    private val b = "9789869573849"

    @Test fun fromMarc() {
        // 各館 020 欄的實際寫法（北市圖、嘉義市、屏東、花蓮）
        listOf(
            "020    |a$a|q(第1冊 ;|q平裝) :|cNT\$240\n020    |a$b|q(第2冊 ;|q平裝) :|cNT\$240" to listOf(a to "1", b to "2"),
            "020    |a$a|cNT\$240|q (v.1;平裝) :\n020    |a$b |cNT\$240|q(v.2;平裝) :" to listOf(a to "1", b to "2"),
            "020    |a${a}v.1|q(第1冊 : 平裝) : |cNT\$240\n020    |a${b}v.2|cNT\$240" to listOf(a to "1", b to "2"),
            // 有一欄沒標冊次、只有一欄、冊次重複：不拆
            "020    |a$a|q(第1冊 : 平裝) :|cNT\$240\n020    |a$b|cNT\$240" to null,
            "020    |a$a|q(第1冊)" to null,
            "020    |a$a|q(第1冊)\n020    |a$b|q(第1冊)" to null,
            // UNIMARC（基隆舊版 CFM）：010 + $a/$b，同一頁還有別的欄位
            "001 317569\n010 0 \$a$a\$b第1冊:平裝\$d新臺幣240元\n010 0 \$a$b\$b第2冊:平裝\n200 1 \$a除魔派對" to listOf(a to "1", b to "2"),
            // 同一頁印了兩次 MARC（基隆實測）
            "010 0 \$a$a\$b第1冊\n010 0 \$a$b\$b第2冊\n010 0 \$a$a\$b第1冊\n010 0 \$a$b\$b第2冊" to listOf(a to "1", b to "2"),
            // MARC21 的 010 是 LCCN，不能當 ISBN
            "010    |a  2018012345\n020    |a$a|q(第1冊)\n020    |a$b|q(第2冊)" to listOf(a to "1", b to "2"),
            // 屏東：冊次打成 v,4、最後一個 ISBN 是番外
            "020    |a$a|cNT\$240|q (v.1;平裝) :\n020    |a$b|cNT\$240|q(v,2:平裝) :\n020    |a9789869752404|q (番外:平裝) :" to listOf(a to "1", b to "2", "9789869752404" to "番外"),
            // 嘉義縣、新竹市：異體字「册」；卷、vol.
            "020    |a$a|q第1册 : 平裝\n020    |a$b|q第2册 : 平裝" to listOf(a to "1", b to "2"),
            "020    |a$a|q(卷1 ;|q平裝)\n020    |a$b|q(vol.2;平裝)" to listOf(a to "1", b to "2"),
            // 上下冊、寫法怪異的不處理（對應哪個 ISBN 要猜）
            "020    |a$a|q(上冊 ;|q平裝)\n020    |a$b|q(下冊 ;|q平裝)" to null,
            // 雲林：UNIMARC 的 010，但子欄用 |（不是 $），ISBN 帶連字號
            "010 0  |a978-986-95738-1-8|b第1冊 : 平裝|d新臺幣240元\n010 0  |a$b|b第2冊 : 平裝|d新臺幣240元" to listOf("9789869573818" to "1", b to "2"),
            "245 10 |a除魔派對" to null
        ).forEach { (marc, want) -> assertEquals(marc, want, VolumeIsbns.fromMarc(marc)) }
    }

    @Test fun volumeOf() {
        assertEquals("4", VolumeIsbns.volumeOf("857.7 1011  V.4"))
        assertEquals("2", VolumeIsbns.volumeOf("861.57 8433 v.2"))
        assertEquals("7", VolumeIsbns.volumeOf("第7冊"))
        assertEquals("7", VolumeIsbns.volumeOf("857.7 8553 v.7完"))
        assertEquals("番外", VolumeIsbns.volumeOf("  857.7 8553  番外  "))
        assertEquals("1", VolumeIsbns.volumeOf("v.01"))
        assertNull(VolumeIsbns.volumeOf("857.7 1011"))
    }
    @Test fun newTaipeiSet() {
        // 新北書目的 ISBN 欄：一行一個、冊次在括號裡
        val lines = listOf("9789866157042 (第1冊 : 平裝) : NT$220", "9789866157059 (第2冊 : 平裝) : NT$220", "9789866157066 (第3冊 : 平裝) : NT$220")
        assertEquals(listOf("9789866157042" to "1", "9789866157059" to "2", "9789866157066" to "3"), VolumeIsbns.fromIsbnLines(lines))
        assertNull(VolumeIsbns.fromIsbnLines(listOf("9789866157042 (平裝)", "9789866157059 (第2冊)")))
        // 館藏索書號：v.2:5 是第 2 部第 5 冊（取 5）；v.2-8 是合訂本（2 到 8 每冊都有一份）
        assertEquals("5", VolumeIsbns.volumeOf("859.6 8473 v.2:5"))
        assertEquals(setOf("2", "3", "4"), VolumeIsbns.volumesOf("v.2-4"))
        val vols = lines.map { l -> l.substringBefore(" ") to VolumeIsbns.volumeOf(l.substringAfter(" "))!! }
        fun copy(callNo: String) = Copy(branch = "A", callNo = callNo, usage = "", status = "在架", category = Category.ON_SHELF, dueDate = null, holds = null, notReservable = false)
        val base = Record(title = "噩盡島", isbn = "9789866157042 ; 9789866157059 ; 9789866157066", detailUrl = "u", cover = "https://x.tw/set.jpg")
        val copies = List(10) { copy("859.6 v.1") } + List(10) { copy("859.6 v.2:2") } + List(10) { copy("859.6 v.3") } + copy("859.6 v.1-3") + copy("859.6 v.13")
        val split = VolumeIsbns.split(base, vols, copies)!!
        assertEquals(listOf(11, 11, 11), split.map { it.copies.size })           // 合訂本每集一份；v.13 這一本不放進任何一集
        assertEquals(listOf("噩盡島 第1冊", "噩盡島 第2冊", "噩盡島 第3冊"), split.map { it.title })
        assertEquals(listOf("", "", ""), split.map { it.cover })                  // 整套那一張圖不屬於任何一集
        // 對得到某一集的不到九成：不拆
        assertNull(VolumeIsbns.split(base, vols, List(5) { copy("859.6 v.1") } + List(5) { copy("859.6 x") }))
    }
}
