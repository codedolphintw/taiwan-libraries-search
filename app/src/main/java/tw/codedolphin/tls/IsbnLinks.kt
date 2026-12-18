package tw.codedolphin.tls

/**
 * 把一批紀錄（館藏紀錄、電子書項目）用 ISBN 連成同一本。書卡和電子書平台共用這一份規則。
 *
 * - 主要 ISBN（列表第一個）和紙本／電子旗標都相同：同一本。
 * - 列了兩個 ISBN 的（紙本和電子、平裝和精裝）：另一個 ISBN 對得上別筆時，要兩筆的主書名（「 = 」前面）
 *   也一模一樣才連。不然「哈利波特」列了第 1、2 集的紀錄，會把「神秘的魔法石」和「消失的密室」連成一本。
 * - 列了兩個 ISBN、而這兩個 ISBN 在別的館各自標著不同冊次（第1冊、第2冊）的，是兩冊合在一起的套書，照下一條處理。
 * - 列了三個以上 ISBN 的是套書或合集（有的館只寫「哈利波特」就把多集塞在一筆）：每一集都有份，哪一集都不是，
 *   不連任何一本，[root] 回 null，由呼叫端留在原處。
 */
class IsbnLinks<T>(
    items: List<T>,
    isbns: (T) -> List<String>,
    private val kind: (T) -> String,
    private val title: (T) -> String
) {
    companion object {
        /** 一筆紀錄最多列幾個 ISBN 才當成「同一本書的不同形式」。 */
        const val MAX_PER_ITEM = 2
    }

    private val ids: List<List<String>> = run {
        val raw = items.map { isbns(it).distinct().takeIf { l -> l.size <= MAX_PER_ITEM }.orEmpty() }
        // 各 ISBN（當主要 ISBN 時）在書名裡出現過哪些冊次
        val labels = HashMap<String, MutableSet<String>>()
        items.forEachIndexed { i, it ->
            val first = raw[i].firstOrNull() ?: return@forEachIndexed
            VolumeIsbns.volumeOf(title(it))?.let { v -> labels.getOrPut("$first|${kind(it)}") { mutableSetOf() } += v }
        }
        // 兩個 ISBN 在別的館各自對應不同冊次（第1冊、第2冊）：這筆是兩冊合在一起的套書，當成套書處理
        items.mapIndexed { i, it ->
            val l = raw[i]
            val k = kind(it)
            val la = labels["${l.firstOrNull()}|$k"].orEmpty()
            val lb = labels["${l.getOrNull(1)}|$k"].orEmpty()
            if (l.size == 2 && la.isNotEmpty() && lb.isNotEmpty() && la.none { v -> v in lb }) emptyList() else l
        }
    }
    private val keys: List<List<String>> = items.mapIndexed { i, it -> ids[i].map { id -> "$id|${kind(it)}" } }
    private val mainTitles: List<String> = items.map { Titles.mainKey(title(it)) }
    private val parent = HashMap<String, String>()

    init {
        val index = HashMap<String, MutableList<Int>>()
        keys.forEachIndexed { i, ks -> ks.forEach { index.getOrPut(it) { mutableListOf() } += i; find(it) } }
        for ((i, ks) in keys.withIndex()) for (extra in ks.drop(1)) for (j in index.getValue(extra)) {
            if (j != i && mainTitles[i] == mainTitles[j]) union(ks[0], keys[j][0])
        }
    }

    private fun find(x: String): String {
        var r = parent.getOrPut(x) { x }
        while (r != parent.getValue(r)) r = parent.getValue(r)
        var c = x
        while (c != r) { val n = parent.getValue(c); parent[c] = r; c = n }
        return r
    }

    private fun union(a: String, b: String) { val ra = find(a); val rb = find(b); if (ra != rb) parent[rb] = ra }

    /** 第 [i] 筆所屬那一本的代表；這筆沒有可用的 ISBN（沒有、或是套書）就回 null。 */
    fun root(i: Int): String? = keys[i].firstOrNull()?.let { find(it) }

    /** 第 [i] 筆可用來連結的 ISBN-13（套書回空）。 */
    fun isbns(i: Int): List<String> = ids[i]
}
