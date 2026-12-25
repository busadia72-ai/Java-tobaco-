package com.example.audio

import kotlin.math.PI
import kotlin.math.abs

/**
 * One-Euro Filter (Casiez et al., 2012) — ultra-lightweight adaptive low-pass filter
 * that removes touch-gesture jitter on slow movements while staying razor-responsive on fast slides.
 * Eliminates audible zipper noise on MPE pitch bends, CC74 slides, and mod matrix signals.
 */
class OneEuroFilter(
    var beta: Float = 0.85f,
    var minCutoff: Float = 1.2f
) {
    private var prevX: Float = 0f
    private var prevDx: Float = 0f
    private var prevTimeSec: Double = -1.0
    private var initialized = false

    fun reset() {
        initialized = false
        prevX = 0f
        prevDx = 0f
        prevTimeSec = -1.0
    }

    fun filter(x: Float, timeSec: Double): Float {
        if (!x.isFinite()) return prevX
        if (!initialized) {
            initialized = true
            prevX = x
            prevDx = 0f
            prevTimeSec = timeSec
            return x
        }
        val dt = (timeSec - prevTimeSec).toFloat().coerceIn(0.0005f, 0.25f)
        prevTimeSec = timeSec

        val derivAlpha = alpha(1.0f / (1.0f + beta * 0.6f), dt)
        val dx = (x - prevX) / dt
        prevDx += derivAlpha * (dx - prevDx)

        val cutoff = (minCutoff + beta * abs(prevDx)).coerceIn(0.2f, 40f)
        val sigAlpha = alpha(cutoff, dt)
        prevX += sigAlpha * (x - prevX)
        return prevX
    }

    private fun alpha(cutoffHz: Float, dtSec: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoffHz.coerceAtLeast(0.05f))
        return (1f / (1f + tau / dtSec)).coerceIn(0.01f, 1f)
    }
}

/**
 * Fibonacci harmonic timing helper (from Abu Sanj V15 / Aura-Multi V2).
 * Snaps envelope durations (ms) to the nearest Fibonacci value and scales modulation rates by phi.
 */
object FibonacciTiming {
    const val PHI = 1.6180339887f
    private val FIB_MS = floatArrayOf(5f, 8f, 13f, 21f, 34f, 55f, 89f, 144f, 233f, 377f, 610f, 987f, 1597f, 2584f)

    fun snapSeconds(seconds: Float): Float {
        val ms = (seconds * 1000f).coerceIn(4f, 3000f)
        var best = FIB_MS[0]
        var bestDiff = abs(ms - best)
        for (i in 1 until FIB_MS.size) {
            val d = abs(ms - FIB_MS[i])
            if (d < bestDiff) {
                bestDiff = d
                best = FIB_MS[i]
            }
        }
        return best / 1000f
    }
}
