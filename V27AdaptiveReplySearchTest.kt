package jp.championsai.v6

fun main() {
    val input = """
りゅうせいぐん|70|45|晴れ|攻撃で押す|55|20|晴れ|ドヒドイデに交代|62|45|晴れ
ドヒドイデに交代|90|80|ステロ|どくどく|90|80|ステロ|じこさいせい|100|80|ステロ
""".trimIndent()
    val parsed = V27AdaptiveReplySearch.parse(input)
    check(parsed.size == 2)
    check(parsed.all { it.replies.size == 2 })
    val result = V27AdaptiveReplySearch.search(input, "りゅうのまい、とんぼがえり、じこさいせい")
    check(result.ranking.size == 2)
    check(result.choices.size == 12) // 2 opening actions x 6 opponent categories
    check(result.choices.all { it.chosenReply.isNotBlank() })
    check(result.ranking.all { it.branches == 6 })
    check(result.bestLine.contains("相手"))
    check(V27AdaptiveReplySearch.search("bad|x", "").ranking.isEmpty())
    println("V27 adaptive reply tests passed")
}
