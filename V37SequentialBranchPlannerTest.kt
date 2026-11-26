package jp.championsai.v6

fun main() {
    val raw = "高火力技で居座る|72|48|先制技で詰める|18|8|12|10\n交代で有利対面|88|70|弱点技で圧力|14|5|7|8"
    val r = V37SequentialBranchPlanner.analyze(raw, "とんぼがえり,じこさいせい,つるぎのまい", 82, 75, "ステルスロック")
    check(r.ranking.size == 2)
    check(r.firstPrediction != null)
    check(r.ranking.first().branches.isNotEmpty())
    check(r.ranking.first().branches.all { it.probability >= 0 && it.secondProbability in 0..100 })
    check(r.bestLine.contains("さらに相手の反応"))
    val invalid = V37SequentialBranchPlanner.analyze("invalid", "", 100, 100)
    check(invalid.ranking.isEmpty())
    println("V37 tests passed")
}
