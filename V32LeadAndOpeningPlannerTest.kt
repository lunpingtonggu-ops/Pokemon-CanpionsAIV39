package jp.championsai.v6

fun main() {
    val own = """
        Garchomp|ドラゴン/じめん|先発/物理
        Gengar|ゴースト/どく|高速/特殊
        Toxapex|どく/みず|受け/サポート
    """.trimIndent()
    val foe = """
        Dragonite|ドラゴン/ひこう|物理
        Heatran|ほのお/はがね|特殊
        GreatTusk|じめん/かくとう|先発/物理
    """.trimIndent()
    val result = V32LeadAndOpeningPlanner.analyze(own, foe)
    check(result.ownLeads.size == 3)
    check(result.ownLeads.first().score >= result.ownLeads.last().score)
    check(result.opponentLeads.isNotEmpty())
    check(result.openings.isNotEmpty())
    check(result.openings.first().score >= result.openings.last().score)
    val invalid = V32LeadAndOpeningPlanner.analyze("", foe)
    check(invalid.ownLeads.isEmpty() && invalid.notes.isNotEmpty())
    println("V32 tests passed")
}
