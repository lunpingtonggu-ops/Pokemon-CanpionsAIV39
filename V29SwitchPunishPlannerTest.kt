package jp.championsai.v6

fun main() {
    val bench = "カイリュー|30|80|積みエース|10\nドヒドイデ|10|65|受け|5"
    val actions = "れいとうビーム|10|2|8|カイリュー:42,ドヒドイデ:-8\nりゅうのまい|20|8|10|カイリュー:5,ドヒドイデ:12"
    val r = V29SwitchPunishPlanner.analyze(bench, actions, "とんぼがえり", 80, 60)
    check(r.targets.size == 2)
    check(r.targets.sumOf { it.probability } == 100)
    check(r.ranking.size == 2)
    check(r.branches.size == 4)
    check(r.switchProbability in 0..100)
    check(r.bestLine.isNotBlank())
    check(V29SwitchPunishPlanner.analyze("", "", "", 80, 60).ranking.isEmpty())
    println("V29 tests passed")
}
