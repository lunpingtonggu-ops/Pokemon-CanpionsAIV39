package jp.championsai.v6

fun main() {
    val own = """
        ガブリアス|ドラゴン/じめん|先発/物理|169|じしん:じめん:100:物理;げきりん:ドラゴン:120:物理
        ゲンガー|ゴースト/どく|高速/特殊|178|シャドーボール:ゴースト:80:特殊;ヘドロばくだん:どく:90:特殊
    """.trimIndent()
    val foe = """
        ヒードラン|ほのお/はがね|特殊|97|かえんほうしゃ:ほのお:90:特殊;ラスターカノン:はがね:80:特殊
        カイリュー|ドラゴン/ひこう|物理|132|しんそく:ノーマル:80:物理;げきりん:ドラゴン:120:物理
    """.trimIndent()
    val r = V33OpeningTacticalAnalyzer.analyze(own, foe)
    check(r.pairings.isNotEmpty())
    check(r.pairings.any { it.bestMove != "技情報不足" })
    check(r.pairings.any { it.speedOrder == "自分が先手目安" })
    check(r.actions.isNotEmpty())
    check(r.actions.zipWithNext().all { it.first.score >= it.second.score })
    val bad = V33OpeningTacticalAnalyzer.analyze("", foe)
    check(bad.pairings.isEmpty() && bad.notes.isNotEmpty())
    println("V33 tests passed")
}
