import jp.championsai.v6.V34SpeedStrategyPlanner

fun main() {
    val own = """
ガブリアス|ドラゴン/じめん|先発/物理|102|31|252|ようき|50|0|じしん:じめん:100:物理;げきりん:ドラゴン:120:物理
カビゴン|ノーマル|受け|30|31|0|無補正|50|0|のしかかり:ノーマル:85:物理
""".trimIndent()
    val foe = """
ヒードラン|ほのお/はがね|特殊|77|31|252|おくびょう|50|0|かえんほうしゃ:ほのお:90:特殊
""".trimIndent()
    val r = V34SpeedStrategyPlanner.analyze(own, foe)
    check(r.pairings.isNotEmpty())
    val garchomp = r.pairings.first { it.own == "ガブリアス" }
    check(garchomp.ownSpeed.stat == 169) { "Expected level-50 max-speed Garchomp 169, got ${garchomp.ownSpeed.stat}" }
    check(garchomp.ownSpeed.tier == "最速配分")
    check(garchomp.foeSpeed.stat == 141) { "Expected level-50 max-speed Timid Heatran 141, got ${garchomp.foeSpeed.stat}" }
    check(r.strategies.isNotEmpty())
    check(r.notes.any { it.contains("準速") })
    val neutral = V34SpeedStrategyPlanner.analyze("ガブリアス|ドラゴン/じめん|物理|102|31|252|無補正|50|0|じしん:じめん:100:物理", foe)
    check(neutral.pairings.first().ownSpeed.stat == 154)
    check(neutral.pairings.first().ownSpeed.tier == "準速配分")
    val missing = V34SpeedStrategyPlanner.analyze("", foe)
    check(missing.pairings.isEmpty())
    println("V34 tests passed")
}
