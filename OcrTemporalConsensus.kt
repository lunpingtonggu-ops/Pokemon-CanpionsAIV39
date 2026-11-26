package jp.championsai.v6

import java.util.ArrayDeque

/** Three-frame consensus. Stable items need to appear in at least 2 of the last 3 OCR frames. */
object OcrTemporalConsensus {
    data class Result(
        val stablePokemon: List<String>,
        val tentativePokemon: List<String>,
        val stableMoves: List<String>,
        val tentativeMoves: List<String>,
        val frames: Int
    )

    private data class Frame(val pokemon: Set<String>, val moves: Set<String>)
    private val frames = ArrayDeque<Frame>()
    private const val WINDOW = 3
    private var lastPhase: String = ""

    @Synchronized
    fun update(pokemon: List<String>, moves: List<String>, phase: String = ""): Result {
        if (lastPhase.isNotBlank() && phase.isNotBlank() && phase != lastPhase) frames.clear()
        if (phase.isNotBlank()) lastPhase = phase
        frames.addLast(Frame(pokemon.toSet(), moves.toSet()))
        while (frames.size > WINDOW) frames.removeFirst()
        fun stable(selector: (Frame) -> Set<String>): Set<String> {
            val counts = mutableMapOf<String, Int>()
            frames.forEach { frame -> selector(frame).forEach { name -> counts[name] = (counts[name] ?: 0) + 1 } }
            return counts.filterValues { it >= 2 }.keys
        }
        val stablePokemon = stable { it.pokemon }
        val stableMoves = stable { it.moves }
        return Result(
            stablePokemon.toList(), pokemon.filterNot { it in stablePokemon }.distinct(),
            stableMoves.toList(), moves.filterNot { it in stableMoves }.distinct(), frames.size
        )
    }

    @Synchronized fun reset() { frames.clear(); lastPhase = "" }
}
