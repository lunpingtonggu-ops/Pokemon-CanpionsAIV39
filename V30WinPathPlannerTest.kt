package jp.championsai.v6

fun main() {
    val raw = "対面維持|15|10|20|5|8|12|15\n積み展開|8|25|30|12|10|18|20\nサイクル|12|14|16|4|5|6|8"
    val r = V30WinPathPlanner.analyze(raw, "りゅうのまい,じこさいせい", 80, 60, "ステロ")
    check(r.ranking.size == 3)
    check(r.opponent.values.sum() == 100)
    check(r.ranking.all { it.turns.size == 3 })
    check(r.bestLine.contains(r.ranking.first().name))
    val missing = V30WinPathPlanner.analyze("", "", 80, 60)
    check(missing.ranking.isEmpty())
    println("V30 tests passed")
}
