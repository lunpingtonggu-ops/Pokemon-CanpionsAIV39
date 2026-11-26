package jp.championsai.v6

fun main() {
    val own = "ガブリアス|90|7|5|8\nドヒドイデ|95|4|-5|9\nゲンガー|80|6|8|6"
    val foe = "カイリュー|80|20|35|-3|40\nサーフゴー|75|15|25|2|20"
    val r = V38AdaptiveMatchupPlanner.analyze(own, foe, 80, 70, 55)
    check(r.ranking.size == 6)
    check(r.ownCount == 3 && r.foeCount == 2)
    check(r.ranking.first().expectedScore >= r.ranking.last().expectedScore)
    check(r.bestLine.contains("交代先候補"))
    val invalid = V38AdaptiveMatchupPlanner.analyze("bad", foe, 80, 70, 50)
    check(invalid.ranking.isEmpty())
    println("V38 tests passed")
}
