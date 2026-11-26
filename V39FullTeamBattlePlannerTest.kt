package jp.championsai.v6

fun main() {
    val own = """
        ガブリアス|ドラゴン/じめん|先発/物理/崩し
        ゲンガー|ゴースト/どく|高速/特殊/掃除役
        ドヒドイデ|どく/みず|受け/サポート
        カイリュー|ドラゴン/ひこう|積み/掃除役/物理
        バシャーモ|ほのお/かくとう|積み/崩し/物理
        ナットレイ|くさ/はがね|受け/サポート
    """.trimIndent()
    val foe = """
        カイリュー|ドラゴン/ひこう|積み/物理
        サーフゴー|はがね/ゴースト|特殊
        ウーラオス|かくとう/あく|物理/崩し
        """.trimIndent()
    val r = V39FullTeamBattlePlanner.analyze(own, foe)
    check(r.ranking.isNotEmpty())
    check(r.ranking.size <= 10)
    check(r.ranking.all { it.members.size == 3 })
    check(r.ranking.zipWithNext().all { it.first.totalScore >= it.second.totalScore })
    check(r.recommendation.contains("推奨選出"))
    val invalid = V39FullTeamBattlePlanner.analyze("bad", foe)
    check(invalid.ranking.isEmpty())
    println("V39 tests passed")
}
