package jp.championsai.v6

fun main() {
    val sample = """
りゅうせいぐん|65|40|晴れ|ドヒドイデに交代|58|40|晴れ
交代してドヒドイデ|90|80|ステルスロック|どくどく|90|80|ステルスロック
""".trimIndent()
    val parsed = V26BranchSearchEngine.parseCandidates(sample)
    check(parsed.size == 2)
    val result = V26BranchSearchEngine.search(sample, "りゅうのまい、とんぼがえり、じこさいせい")
    check(result.ranking.size == 2)
    check(result.branches.size == 12) // two own actions x six opponent categories
    check(result.ranking.all { it.branches == 6 })
    check(result.branches.all { it.probability in 0..100 })
    check(result.bestLine.contains("相手"))
    val invalid = V26BranchSearchEngine.search("bad|x", "")
    check(invalid.ranking.isEmpty())
    println("V26 branch search tests passed")
}
