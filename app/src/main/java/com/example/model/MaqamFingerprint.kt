package com.example.model

import kotlin.math.roundToInt

/**
 * Real-time Maqam Fingerprint Analyzer (بصمة المقام).
 * Tracks played pitches in a 24-bin quarter-tone histogram (50¢ resolution)
 * and scores every scale × root combination to suggest the active Maqam / Taboo'.
 */
data class MaqamDetectionResult(
    val scale: MaqamScale,
    val rootOffset: Int,
    val confidencePercent: Int
)

class MaqamFingerprint {
    private val histogram = FloatArray(24)
    var totalNotes: Int = 0
        private set

    fun recordFrequency(floatMidi: Float) {
        if (!floatMidi.isFinite()) return
        val quarterBin = ((floatMidi * 2f).roundToInt() % 24 + 24) % 24
        histogram[quarterBin] += 1f
        totalNotes++
    }

    fun reset() {
        histogram.fill(0f)
        totalNotes = 0
    }

    fun analyze(): MaqamDetectionResult? {
        if (totalNotes < 4) return null
        var bestScale: MaqamScale? = null
        var bestRoot = 0
        var bestScore = -1f

        val total = totalNotes.toFloat().coerceAtLeast(1f)
        for (scale in MaqamLibrary.all) {
            if (scale.id == "chromatic") continue // Skip trivial chromatic match
            val scaleQuarterSteps = scale.centsOffsets.map { (it / 50f).roundToInt() }
            for (root in 0 until 12) {
                val rootBin = root * 2
                val activeBins = HashSet<Int>(scaleQuarterSteps.size)
                for (st in scaleQuarterSteps) {
                    activeBins.add((rootBin + st) % 24)
                }
                var hits = 0f
                for (b in activeBins) {
                    hits += histogram[b]
                }
                val rootBonus = histogram[rootBin] * 0.16f
                // Slight preference for compact 7-note diatonic/maqam scales over 12-tone
                val score = (hits + rootBonus) / total
                if (score > bestScore) {
                    bestScore = score
                    bestScale = scale
                    bestRoot = root
                }
            }
        }

        val s = bestScale ?: return null
        val pct = (bestScore * 100f).roundToInt().coerceIn(0, 100)
        return MaqamDetectionResult(scale = s, rootOffset = bestRoot, confidencePercent = pct)
    }
}
