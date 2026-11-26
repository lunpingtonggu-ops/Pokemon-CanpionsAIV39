import jp.championsai.v6.*
fun main() {
    val r = V25ConditionalTurnAnalyzer.analyze(V25ConditionalTurnAnalyzer.Input(
        plannedAction="りゅうせいぐん", ownHpAfterAction=70, foeHpAfterAction=35,
        revealedMoves="りゅうのまい、じしん、はねやすめ", resultingField="ステロ設置済み",
        ownFollowUp="交代：ドヒドイデ", ownHpAfterFollowUp=55, foeHpAfterFollowUp=35,
        followUpField="ステロ設置済み", historicalCounts=emptyMap()
    ))
    check(r.firstResponses.sumOf { it.probability } == 100)
    check(r.followUpResponses.sumOf { it.probability } == 100)
    check(r.firstResponses.isNotEmpty() && r.followUpResponses.isNotEmpty())
    check(r.mostLikelyLine.contains("りゅうせいぐん"))
    println("V25 tests passed")
}
