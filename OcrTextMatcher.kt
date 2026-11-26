package jp.championsai.v6

/** Conservative OCR string matching. Fuzzy hits are explicitly tracked as uncertain. */
object OcrTextMatcher {
    data class Hit(val name: String, val fuzzy: Boolean)

    fun normalize(value: String): String = value
        .replace("０", "0").replace("１", "1").replace("２", "2")
        .replace("３", "3").replace("４", "4").replace("５", "5")
        .replace("６", "6").replace("７", "7").replace("８", "8").replace("９", "9")
        .replace("　", " ").replace(" ", "")
        .replace("・", "").replace("･", "").replace("－", "-")
        .lowercase()

    fun find(text: String, dictionary: List<String>): List<Hit> {
        val source = normalize(text)
        if (source.isBlank()) return emptyList()
        val hits = mutableListOf<Hit>()
        for (name in dictionary.distinct().sortedByDescending { normalize(it).length }) {
            val target = normalize(name)
            if (target.isBlank()) continue
            if (source.contains(target)) {
                hits += Hit(name, false)
                continue
            }
            // Keep approximate matching conservative to avoid inventing a Pokemon from unrelated UI text.
            val maxDistance = when {
                target.length >= 7 -> 1
                target.length >= 5 -> 1
                else -> 0
            }
            if (maxDistance == 0) continue
            if (containsNear(source, target, maxDistance)) hits += Hit(name, true)
        }
        return hits.distinctBy { it.name }
    }

    private fun containsNear(source: String, target: String, maxDistance: Int): Boolean {
        val minLength = (target.length - maxDistance).coerceAtLeast(1)
        val maxLength = target.length + maxDistance
        for (length in minLength..maxLength) {
            if (length > source.length) continue
            for (start in 0..(source.length - length)) {
                if (distanceAtMost(source.substring(start, start + length), target, maxDistance)) return true
            }
        }
        return false
    }

    private fun distanceAtMost(a: String, b: String, limit: Int): Boolean {
        if (kotlin.math.abs(a.length - b.length) > limit) return false
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            var rowMin = current[0]
            for (j in b.indices) {
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1,
                    previous[j] + if (a[i] == b[j]) 0 else 1)
                rowMin = minOf(rowMin, current[j + 1])
            }
            if (rowMin > limit) return false
            previous = current
        }
        return previous[b.length] <= limit
    }
}
