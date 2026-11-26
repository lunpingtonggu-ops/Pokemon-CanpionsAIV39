package jp.championsai.v6

import android.content.Context

class BattleReviewStore(context: Context) {
    private val prefs = context.getSharedPreferences("v14_battle_review", Context.MODE_PRIVATE)
    fun save(text: String) {
        val old = prefs.getString("items", "").orEmpty().lines().filter { it.isNotBlank() }
        prefs.edit().putString("items", (listOf(text.trim()) + old).take(30).joinToString("\n")).apply()
    }
    fun export(): String = prefs.getString("items", "").orEmpty()
    fun clear() = prefs.edit().remove("items").apply()
}
