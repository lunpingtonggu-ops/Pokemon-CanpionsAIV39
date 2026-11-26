package jp.championsai.v6

import kotlin.math.floor
import kotlin.math.roundToInt

/** Explainable, manual-input support tools for 3v3 singles. No hidden game-state assumptions. */
object SingleBattleV14Engine {
    data class Member(val name: String, val types: List<String>, val role: String)
    data class TeamResult(val members: List<Member>, val score: Int, val reasons: List<String>)
    data class DamageResult(val min: Int, val max: Int, val minPercent: Int, val maxPercent: Int)

    private val knownTypes = setOf("ノーマル","ほのお","みず","でんき","くさ","こおり","かくとう","どく","じめん","ひこう","エスパー","むし","いわ","ゴースト","ドラゴン","あく","はがね","フェアリー")
    private val chart: Map<String, Set<String>> = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("くさ","こおり","むし","はがね"),
        "みず" to setOf("ほのお","じめん","いわ"), "でんき" to setOf("みず","ひこう"),
        "くさ" to setOf("みず","じめん","いわ"), "こおり" to setOf("くさ","じめん","ひこう","ドラゴン"),
        "かくとう" to setOf("ノーマル","こおり","いわ","あく","はがね"), "どく" to setOf("くさ","フェアリー"),
        "じめん" to setOf("ほのお","でんき","どく","いわ","はがね"), "ひこう" to setOf("くさ","かくとう","むし"),
        "エスパー" to setOf("かくとう","どく"), "むし" to setOf("くさ","エスパー","あく"),
        "いわ" to setOf("ほのお","こおり","ひこう","むし"), "ゴースト" to setOf("エスパー","ゴースト"),
        "ドラゴン" to setOf("ドラゴン"), "あく" to setOf("エスパー","ゴースト"),
        "はがね" to setOf("こおり","いわ","フェアリー"), "フェアリー" to setOf("かくとう","ドラゴン","あく")
    )
    private val resists: Map<String, Set<String>> = mapOf(
        "ノーマル" to setOf("ゴースト"), "ほのお" to setOf("ほのお","くさ","こおり","むし","はがね","フェアリー"),
        "みず" to setOf("ほのお","みず","こおり","はがね"), "でんき" to setOf("でんき","ひこう","はがね"),
        "くさ" to setOf("みず","でんき","くさ","じめん"), "こおり" to setOf("こおり"),
        "かくとう" to setOf("むし","いわ","あく"), "どく" to setOf("くさ","かくとう","どく","むし","フェアリー"),
        "じめん" to setOf("でんき","どく","いわ"), "ひこう" to setOf("くさ","かくとう","むし"),
        "エスパー" to setOf("かくとう","エスパー"), "むし" to setOf("くさ","かくとう","じめん"),
        "いわ" to setOf("ノーマル","ほのお","どく","ひこう"), "ゴースト" to setOf("どく","むし"),
        "ドラゴン" to setOf("ほのお","みず","でんき","くさ"), "あく" to setOf("ゴースト","あく"),
        "はがね" to setOf("ノーマル","くさ","こおり","ひこう","エスパー","むし","いわ","ドラゴン","はがね","フェアリー"),
        "フェアリー" to setOf("かくとう","むし","あく")
    )
    private val immune: Map<String, Set<String>> = mapOf(
        "ノーマル" to setOf("ゴースト"), "でんき" to setOf("じめん"), "かくとう" to setOf("ゴースト"),
        "どく" to setOf("はがね"), "じめん" to setOf("ひこう"), "エスパー" to setOf("あく"),
        "ゴースト" to setOf("ノーマル"), "ドラゴン" to setOf("フェアリー")
    )

    fun parseMembers(raw: String): List<Member> = raw.lines().mapNotNull { line ->
        val p = line.trim().split('|')
        if (p.isEmpty() || p[0].isBlank()) null else {
            val types = p.getOrNull(1).orEmpty().split('/', ',', '、').map { it.trim() }.filter { it in knownTypes }.distinct()
            Member(p[0].trim(), types, p.getOrNull(2).orEmpty().trim())
        }
    }.take(6)

    fun selectThree(ownRaw: String, foeRaw: String): List<TeamResult> {
        val own = parseMembers(ownRaw)
        val foes = parseMembers(foeRaw)
        if (own.size < 3) return emptyList()
        val combos = mutableListOf<TeamResult>()
        for (a in 0 until own.size - 2) for (b in a + 1 until own.size - 1) for (c in b + 1 until own.size) {
            val trio = listOf(own[a], own[b], own[c])
            var score = 50
            val reasons = mutableListOf<String>()
            val roles = trio.flatMap { roleTokens(it.role) }.toSet()
            val roleKinds = listOf("先発","崩し","受け","ストッパー","掃除役","高速")
            val roleCount = roleKinds.count { k -> trio.any { it.role.contains(k) } }
            score += roleCount * 4
            if (roleCount >= 3) reasons += "先発・崩し・受け/ストッパーなど役割が分散"
            val types = trio.flatMap { it.types }.toSet()
            score += (types.size.coerceAtMost(6) * 2)
            if (types.size >= 4) reasons += "タイプの幅を確保"
            val duplicateTypes = trio.flatMap { it.types }.groupingBy { it }.eachCount().filterValues { it >= 2 }
            score -= duplicateTypes.size * 3
            if (foes.isNotEmpty()) {
                var bestCoverage = 0.0
                var danger = 0.0
                foes.forEach { foe ->
                    if (foe.types.isNotEmpty()) {
                        val best = trio.maxOf { member ->
                            if (member.types.isEmpty()) 1.0 else member.types.maxOf { attack -> foe.types.fold(1.0) { m, defend -> m * effectiveness(attack, defend) } }
                        }
                        bestCoverage += when { best >= 2.0 -> 2.5; best > 1.0 -> 1.5; best == 1.0 -> 0.5; else -> 0.0 }
                        val worstIncoming = trio.minOf { member ->
                            if (member.types.isEmpty()) 1.0 else foe.types.maxOf { attack -> member.types.fold(1.0) { m, defend -> m * effectiveness(attack, defend) } }
                        }
                        if (worstIncoming >= 4.0) danger += 2.0 else if (worstIncoming >= 2.0) danger += 1.0
                    }
                }
                score += (bestCoverage * 2).roundToInt() - (danger * 3).roundToInt()
                reasons += "相手の入力タイプに対する攻撃範囲・弱点集中を簡易評価"
            } else reasons += "相手6匹のタイプ入力があると対面評価を追加可能"
            if (roles.isEmpty()) reasons += "役割タグ未入力：先発/崩し/受け/ストッパー/掃除役/高速を追加すると精度向上"
            combos += TeamResult(trio, score.coerceIn(0, 100), reasons.distinct())
        }
        return combos.sortedByDescending { it.score }.take(5)
    }

    fun effectiveness(attack: String, defend: String): Double {
        if (attack !in knownTypes || defend !in knownTypes) return 1.0
        if (defend in immune[attack].orEmpty()) return 0.0
        if (defend in chart[attack].orEmpty()) return 2.0
        if (attack in resists[defend].orEmpty()) return 0.5
        // Reverse immunities and standard exceptions are not fully represented by a single defender map.
        return 1.0
    }

    fun calculateDamage(level: Int, power: Int, attack: Int, defense: Int, stab: Double, effectiveness: Double, targetHp: Int): DamageResult? {
        if (level !in 1..100 || power !in 1..300 || attack !in 1..2000 || defense !in 1..2000 || stab !in 1.0..2.0 || effectiveness !in 0.0..4.0 || targetHp !in 1..2000) return null
        val base = floor(floor((2.0 * level / 5.0 + 2.0) * power * attack / defense) / 50.0 + 2.0)
        val low = floor(base * stab * effectiveness * 0.85).toInt().coerceAtLeast(0)
        val high = floor(base * stab * effectiveness).toInt().coerceAtLeast(0)
        return DamageResult(low, high, (low * 100.0 / targetHp).roundToInt(), (high * 100.0 / targetHp).roundToInt())
    }

    fun inferSet(revealedMoves: String): List<String> {
        val moves = revealedMoves.split(',', '、', '/', ' ').map { it.trim() }.filter { it.isNotBlank() }
        val hints = mutableListOf<String>()
        if (moves.any { it in setOf("つるぎのまい","りゅうのまい","ビルドアップ","こうそくいどう","わるだくみ","めいそう","ちょうのまい","からをやぶる") }) hints += "積み型の可能性：積み技後の全抜きルート・能力上昇を消す手段を警戒"
        if (moves.any { it in setOf("とんぼがえり","ボルトチェンジ","クイックターン","すてゼリフ") }) hints += "対面操作型の可能性：交代先を想定し、安易な受け出しを避ける"
        if (moves.any { it in setOf("じこさいせい","はねやすめ","タマゴうみ","こうごうせい","ねむる","ちからをすいとる") }) hints += "耐久・回復寄りの可能性：回復ターンを与えない崩し方を検討"
        if (moves.any { it in setOf("ステルスロック","まきびし","どくびし","ねばねばネット") }) hints += "設置技採用：交代回数・除去手段・設置ターンの価値を考慮"
        if (moves.any { it in setOf("こだわりトリック","トリック","すりかえ") }) hints += "こだわり系・妨害持ち物の可能性：技固定後の起点化に注意"
        if (moves.any { it in setOf("おにび","でんじは","どくどく","あくび","アンコール","ちょうはつ") }) hints += "状態異常・行動制限型の可能性：ラムのみ等の未確認対策を断定せず警戒"
        if (hints.isEmpty()) hints += "公開技だけでは型を絞れません。未公開技・特性・持ち物は候補として扱い、断定しないでください。"
        return hints
    }

    fun predictSwitch(foeRevealedMoves: String, incomingType: String): String {
        val moves = foeRevealedMoves.split(',', '、', '/', ' ').map { it.trim() }
        val hasPivot = moves.any { it in setOf("とんぼがえり","ボルトチェンジ","クイックターン","すてゼリフ") }
        val hasSetup = moves.any { it in setOf("つるぎのまい","りゅうのまい","わるだくみ","めいそう","ちょうのまい") }
        val hasRecovery = moves.any { it in setOf("じこさいせい","はねやすめ","タマゴうみ","こうごうせい","ねむる") }
        val lines = mutableListOf<String>()
        if (hasPivot) lines += "相手に対面操作技が見えているため、交代先への負荷や再度の有利対面を警戒。"
        if (hasSetup) lines += "相手が居座って積む選択肢もある。交代読みだけに偏らず、積みを許すリスクを比較。"
        if (hasRecovery) lines += "相手の回復による長期戦も想定し、回復ターンに崩し役を合わせられるか検討。"
        if (incomingType in knownTypes) lines += "交代先のタイプ『$incomingType』は入力済み。相手の公開技との相性を別途確認。"
        if (lines.isEmpty()) lines += "公開情報が少ないため交代先の断定は不可。相手の選出傾向・残HP・公開技から候補を絞ってください。"
        return lines.joinToString("\n")
    }

    private fun roleTokens(role: String): List<String> = listOf("先発","崩し","受け","ストッパー","掃除役","高速","物理","特殊","クッション").filter { role.contains(it) }
}
