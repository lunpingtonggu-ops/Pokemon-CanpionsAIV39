package jp.championsai.v6

fun main() {
    val own = """
        ガブリアス|ドラゴン/じめん|先発/崩し/物理
        ゲンガー|ゴースト/どく|高速/特殊
        カイリュー|ドラゴン/ひこう|掃除役/物理
        バシャーモ|ほのお/かくとう|崩し/物理
        ドヒドイデ|どく/みず|受け/サポート
        ガルーラ|ノーマル|先発/物理
    """.trimIndent()
    val foe = """
        ハッサム|むし/はがね|物理
        サーフゴー|はがね/ゴースト|特殊
        カイリュー|ドラゴン/ひこう|物理
        ウーラオス|かくとう/あく|物理
        ランドロス|じめん/ひこう|物理
        ミロカロス|みず|受け
    """.trimIndent()
    val result = V31TeamSelectionOptimizer.analyze(own, foe)
    check(result.ranking.size == 10)
    check(result.ranking.all { it.members.size == 3 })
    check(result.ranking.zipWithNext().all { it.first.score >= it.second.score })
    check(V31TeamSelectionOptimizer.analyze("ガブリアス|ドラゴン/じめん|先発", foe).ranking.isEmpty())
    check(V31TeamSelectionOptimizer.analyze(own, "").ranking.isEmpty())
    println("V31 tests passed; top=${result.ranking.first().members}; score=${result.ranking.first().score}")
}
