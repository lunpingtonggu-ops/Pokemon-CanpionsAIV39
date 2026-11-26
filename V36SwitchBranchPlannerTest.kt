package jp.championsai.v6

fun main() {
    val r = V36SwitchBranchPlanner.analyze(
        foeHp = 65, ownHp = 82, damageToCurrentMin = 40, damageToCurrentMax = 50,
        incomingIfStayMin = 25, incomingIfStayMax = 35, opponentSwitchProbability = 60,
        foeSwitchTargetsRaw = "カイリュー|80|55|65|7\nドヒドイデ|100|20|30|1",
        ownSwitchesRaw = "ゲンガー|100|30|40|4\nドヒドイデ|90|10|20|6"
    )
    check(r.opponentSwitchProbability == 60)
    check(r.predictedTarget == "カイリュー")
    check(r.plans.size >= 4)
    check(r.plans.first().score >= r.plans.last().score)
    check(r.plans.any { it.title.contains("交代読み") })
    check(r.plans.any { it.title.contains("ゲンガー") || it.title.contains("ドヒドイデ") })
    val noSwitchInfo = V36SwitchBranchPlanner.analyze(50, 100, 60, 70, 10, 20, 0, "", "")
    check(noSwitchInfo.predictedTarget == null)
    check(noSwitchInfo.plans.isNotEmpty())
    println("V36 tests passed")
}
