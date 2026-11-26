package jp.championsai.v6

fun main() {
    val bench = "カイリュー|35|80|積みエース|10\nドヒドイデ|20|65|受け|5\nゲンガー|10|90|高速|0"
    val plans = "居座って攻撃|20|交代先A|15|0\n交代してガブリアス|10|ガブリアス|35|5"
    val result = V28SwitchReadAnalyzer.analyze(bench, plans)
    check(result.targets.size == 3)
    check(result.targets.sumOf { it.probability } == 100)
    check(result.plans.size == 2)
    check(result.plans.all { it.expected in -100..100 && it.worst in -100..100 })
    check(result.bestPlan.isNotBlank())
    check(V28SwitchReadAnalyzer.analyze("", "").plans.isEmpty())
    println("V28 tests passed")
}
