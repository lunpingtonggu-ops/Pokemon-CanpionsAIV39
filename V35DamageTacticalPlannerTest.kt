package jp.championsai.v6

fun main() {
    val r = V35DamageTacticalPlanner.analyze(100, 50, 45, 55, 30, 40, true,
        "ドヒドイデ|100|15|25|5\nカイリュー|80|25|40|2")
    check(r.attackKoChance == 54) { "KO estimate=${r.attackKoChance}" }
    check(r.foeHpAfterMin == 0 && r.foeHpAfterMax == 5)
    check(r.ownHpAfterMin == 60 && r.ownHpAfterMax == 70)
    check(r.plans.isNotEmpty())
    check(r.plans.first().score >= r.plans.last().score)
    val empty = V35DamageTacticalPlanner.analyze(100, 100, 10, 20, 30, 40, null, "")
    check(empty.plans.size == 1)
    println("V35 tests passed")
}
