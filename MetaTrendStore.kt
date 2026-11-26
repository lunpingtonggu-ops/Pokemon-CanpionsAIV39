package jp.championsai.v6

import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Fetches public Singles ladder data from Champions Battle Data API with modest caching. */
class MetaTrendStore(private val context: Context) {
    companion object {
        const val BASE = "https://championsbattledata.com"
        private const val PREF = "meta_trends_v15"
        private const val CACHE_MS = 6L * 60L * 60L * 1000L
    }

    data class Entry(val rank: Int, val name: String, val id: String, val details: String)

    fun isFresh(): Boolean = System.currentTimeMillis() - context.getSharedPreferences(PREF, 0).getLong("updated", 0L) < CACHE_MS

    @Synchronized fun refresh(force: Boolean = false): String {
        if (!force && isFresh()) return summary()
        val prefs = context.getSharedPreferences(PREF, 0)
        val index = getJson("$BASE/api")
        val typeMap = JSONObject()
        val indexPokemon = index.optJSONArray("pokemon")
        if (indexPokemon != null) for (i in 0 until indexPokemon.length()) {
            val item = indexPokemon.optJSONObject(i) ?: continue
            val summary = item.optJSONObject("summary") ?: JSONObject()
            val types = summary.optJSONArray("types") ?: item.optJSONArray("types")
            val typeNames = if (types != null) (0 until types.length()).mapNotNull { types.optString(it).takeIf(String::isNotBlank) } else emptyList()
            val names = listOf("name", "battleName", "showdownName", "showdownId", "slug")
            names.forEach { key -> item.optString(key).takeIf(String::isNotBlank)?.let { typeMap.put(it.lowercase(Locale.ROOT), org.json.JSONArray(typeNames)) } }
        }
        val ranking = getJson("$BASE/api/rankings?format=Singles&limit=100")
        val season = ranking.optString("season", "Current")
        val arr = ranking.optJSONArray("rankings") ?: throw IllegalStateException("ランキングデータの形式が違います")
        val names = mutableListOf<Entry>()
        val detailCount = minOf(20, arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rank = item.optInt("position", i + 1)
            val name = item.optString("name", "").ifBlank { item.optString("battleName", "") }
            val id = item.optString("showdownId", "")
            if (name.isBlank()) continue
            var detail = ""
            if (i < detailCount && id.isNotBlank()) {
                try {
                    val battle = getJson("$BASE/api/battle/Singles/$id")
                    val rows = battle.optJSONArray("rows")
                    val groups = linkedMapOf<String, MutableList<String>>()
                    if (rows != null) for (j in 0 until rows.length()) {
                        val row = rows.optJSONObject(j) ?: continue
                        val cat = row.optString("category")
                        if (cat !in setOf("move", "item", "ability", "teammate", "nature", "spread")) continue
                        val value = row.optString("name", "")
                        if (value.isBlank()) continue
                        val pct = row.optString("percentage", "")
                        val list = groups.getOrPut(cat) { mutableListOf() }
                        if (list.size < 3) list.add(if (pct.isNotBlank()) "$value $pct" else value)
                    }
                    detail = groups.entries.joinToString(" / ") { (k, v) -> "${label(k)}: ${v.joinToString(", ")}" }
                } catch (e: Exception) { Log.w("ChampionsMeta", "detail fetch failed: $id", e) }
            }
            names.add(Entry(rank, name, id, detail))
        }
        val encoded = names.joinToString("\n") { "${it.rank}\t${it.name}\t${it.id}\t${it.details}" }
        prefs.edit().putString("season", season).putString("rows", encoded)
            .putString("types", typeMap.toString())
            .putLong("updated", System.currentTimeMillis()).putString("source", BASE).apply()
        return summary()
    }

    fun cachedNames(): List<String> {
        val rows = context.getSharedPreferences(PREF, 0).getString("rows", "").orEmpty()
        return rows.lines().mapNotNull { it.split('\t').getOrNull(1)?.takeIf(String::isNotBlank) }
    }

    fun japaneseTypesFor(name: String): String {
        val p = context.getSharedPreferences(PREF, 0)
        val map = try { JSONObject(p.getString("types", "{}")) } catch (_: Exception) { JSONObject() }
        val jpToId = mapOf(
            "ガブリアス" to "garchomp", "アシレーヌ" to "primarina", "カバルドン" to "hippowdon", "ブリジュラス" to "archaludon",
            "ルカリオ" to "lucario", "ミミッキュ" to "mimikyu", "グソクムシャ" to "golisopod", "リザードン" to "charizard",
            "イダイトウ" to "basculegion", "サーフゴー" to "gholdengo", "アーマーガア" to "corviknight", "カイリュー" to "dragonite",
            "メタグロス" to "metagross", "セグレイブ" to "baxcalibur", "ボーマンダ" to "salamence", "マスカーニャ" to "meowscarada",
            "イエッサン" to "indeedee", "キラフロル" to "glimmora", "ゴリランダー" to "rillaboom", "エースバーン" to "cinderace",
            "ギャラドス" to "gyarados", "ゲンガー" to "gengar", "ライチュウ" to "raichu", "オオニューラ" to "sneasler",
            "ブラッキー" to "umbreon", "ゲッコウガ" to "greninja", "サザンドラ" to "hydreigon", "ギルガルド" to "aegislash",
            "パーモット" to "pawmot", "アローラキュウコン" to "ninetalesalola", "ウルガモス" to "volcarona", "ドヒドイデ" to "toxapex",
            "ラグラージ" to "swampert", "ドドゲザン" to "kingambit", "ハッサム" to "scizor", "カメックス" to "blastoise",
            "バシャーモ" to "blaziken", "ヒスイダイケンキ" to "samurotthisui", "ピクシー" to "clefable", "バンギラス" to "tyranitar",
            "ラウドボーン" to "skeledirge", "ムクホーク" to "staraptor", "エンペルト" to "empoleon", "マフォクシー" to "delphox",
            "ペリッパー" to "pelipper", "フシギバナ" to "venusaur", "ニンフィア" to "sylveon", "ドラパルト" to "dragapult",
            "ドリュウズ" to "excadrill", "ハバタクカミ" to "fluttermane", "パオジアン" to "chienpao", "イーユイ" to "chi yu"
        )
        val canonical = jpToId[name] ?: name
        val keys = listOf(canonical.lowercase(Locale.ROOT), canonical.replace(" ", "").lowercase(Locale.ROOT), name.lowercase(Locale.ROOT))
        val arr = keys.firstNotNullOfOrNull { map.optJSONArray(it) } ?: return ""
        val ja = mapOf("Normal" to "ノーマル", "Fire" to "ほのお", "Water" to "みず", "Electric" to "でんき", "Grass" to "くさ", "Ice" to "こおり", "Fighting" to "かくとう", "Poison" to "どく", "Ground" to "じめん", "Flying" to "ひこう", "Psychic" to "エスパー", "Bug" to "むし", "Rock" to "いわ", "Ghost" to "ゴースト", "Dragon" to "ドラゴン", "Dark" to "あく", "Steel" to "はがね", "Fairy" to "フェアリー")
        return (0 until arr.length()).mapNotNull { ja[arr.optString(it)] }.joinToString("/")
    }

    fun summary(): String {
        val p = context.getSharedPreferences(PREF, 0)
        val rows = p.getString("rows", "").orEmpty().lines().filter { it.isNotBlank() }
        if (rows.isEmpty()) return "まだ環境データがありません。『最新環境を取得』を押してください。"
        val parsed = rows.mapNotNull { line ->
            val a = line.split('\t', limit = 4)
            if (a.size >= 2) "#${a[0]} ${a[1]}" + a.getOrNull(3)?.takeIf { it.isNotBlank() }?.let { "\n   $it" }.orEmpty() else null
        }
        val updated = p.getLong("updated", 0L)
        val date = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date(updated))
        return "シングル環境：${p.getString("season", "Current")}\n最終取得：$date\n\n" + parsed.take(30).joinToString("\n") +
            "\n\n出典：Champions Battle Data API（非公式）\n順位は取得元の集計に基づきます。型・技・持ち物は上位20匹について取得できた範囲のみ表示。"
    }

    private fun getJson(address: String): JSONObject {
        val c = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 12000; readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ChampionsAI-Android/15.0 (personal companion)")
        }
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("API HTTP $code")
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    private fun label(key: String) = when (key) {
        "move" -> "技"; "item" -> "持ち物"; "ability" -> "特性"; "teammate" -> "味方"; "nature" -> "性格"; "spread" -> "努力値"
        else -> key
    }
}

class MetaTrendWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        MetaTrendStore(applicationContext).refresh(force = true)
        Result.success()
    } catch (e: Exception) {
        Log.w("ChampionsMeta", "scheduled refresh failed", e)
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}
