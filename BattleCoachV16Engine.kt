package jp.championsai.v6

import android.content.Context

/** One-tap, explainable coach. Uses only the saved roster and visible OCR candidates. */
class BattleCoachV16Engine(private val context: Context) {
    private val prefs = context.getSharedPreferences("coach_v16", Context.MODE_PRIVATE)

    fun saveRoster(raw: String) {
        prefs.edit().putString("roster", raw.trim()).putLong("roster_saved", System.currentTimeMillis()).apply()
    }

    fun roster(): String = prefs.getString("roster", "").orEmpty()

    data class Report(val text: String, val selected: List<String>)

    fun analyze(snapshot: AutoCaptureStore.Snapshot, meta: MetaTrendStore): Report {
        val saved = roster()
        val own = SingleBattleV14Engine.parseMembers(saved)
        val foeNames = snapshot.upperCandidates.distinct().take(6)
        val foeRaw = foeNames.joinToString("\n") { name -> "$name|${meta.japaneseTypesFor(name)}|" }
        val rawCandidates = if (own.size >= 3) SingleBattleV14Engine.selectThree(saved, foeRaw) else emptyList()
        val learning = LearningStore(context)
        val candidates = rawCandidates.map { candidate ->
            val trio = candidate.members.map { it.name }
            val adjustment = learning.historicalAdjustment(trio.joinToString("、"), foeNames.joinToString("、"))
            val note = if (adjustment.samples >= 2) "過去ログ補正 ${adjustment.points}点（${adjustment.samples}戦・参考勝率${adjustment.winRate}%）" else "過去ログ補正なし（同じ3匹の記録が2戦未満）"
            candidate.copy(score = (candidate.score + adjustment.points).coerceIn(0, 100), reasons = candidate.reasons + note)
        }.sortedByDescending { it.score }
        val chosen = candidates.firstOrNull()?.members?.map { it.name }.orEmpty()
        val ownNow = snapshot.lowerCandidates.firstOrNull().orEmpty()
        val foeNow = snapshot.upperCandidates.firstOrNull().orEmpty()
        val hpValues = snapshot.hp.mapNotNull { Regex("(\\d{1,3})\\s*%").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0,100) }
        val advice = SingleBattleAdvisor.advise(SingleBattleAdvisor.Input(
            ownNow, foeNow, hpValues.getOrNull(0), hpValues.getOrNull(1),
            snapshot.moves.joinToString("、"), "", "", "", snapshot.phase
        ))
        val metaLines = (foeNames + snapshot.lowerCandidates).distinct().mapNotNull { name ->
            val type = meta.japaneseTypesFor(name)
            if (type.isBlank()) null else "$name：$type"
        }
        val out = buildString {
            append("【V21 ワンタップ総合判断】\n")
            append("画面状態：${snapshot.phase}／OCR：${snapshot.confidence}\n")
            append("\n【選出候補】\n")
            if (chosen.isNotEmpty()) {
                append("推奨3匹：${chosen.joinToString("・")}\n")
                append("評価：${candidates.first().score}点\n")
                append(candidates.first().reasons.joinToString("\n・", prefix = "・"))
            } else append("保存済み6匹が未登録、または3匹未満です。最初に6匹を登録してください。\n")
            append("\n【現在の対面候補】\n自分側（画面下側推定）：${snapshot.lowerCandidates.joinToString("、").ifBlank { "未検出" }}\n")
            append("相手側（画面上側推定）：${snapshot.upperCandidates.joinToString("、").ifBlank { "未検出" }}\n")
            append("技候補：${snapshot.moves.joinToString("、").ifBlank { "未検出" }}\n")
            append("HP候補：${snapshot.hp.joinToString("、").ifBlank { "未検出" }}\n")
            if (metaLines.isNotEmpty()) append("タイプ参考：\n${metaLines.joinToString("\n")}\n")
            append("\n【技選択・交代の判断材料】\n${advice.headline}\n")
            append(advice.actions.joinToString("\n・", prefix = "・"))
            val learned = LearningStore(context).personalAdvice(chosen.joinToString("、").ifBlank { ownNow })
            if (learned.isNotBlank()) append("\n\n【自分の過去ログからの参考】\n$learned")
            append("\n\n【確認】\n")
            append("・技候補は画面上のOCR文字列で、技ボタンの位置や選択状態を保証しません。\n")
            append("・交代先は自分の控え全員を画面から確定できないため、選出候補と残HPを確認してください。\n")
            append("・相手の未公開技、持ち物、特性、控えは推測で補いません。\n")
            append("・上下位置判定は推定です。誤認識があれば画面を優先してください。")
        }
        return Report(out, chosen)
    }
}
