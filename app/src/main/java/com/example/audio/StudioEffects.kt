package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Unified resource-optimized Master Effects Processor fusing concepts from:
 * - PROBLEM 6: BBD stereo chorus + warm analog saturation
 * - OFFWORLD: endless reverb with FREEZE latch + synthesized stereo neon rain
 * - STRANGER SYNTH / SIX MACHINES: live performance FX
 *   (TAPE STOP, VHS, FREEZE, LIGHTS OUT, WALKIE, ECHO THROW, RAIN, GATED)
 *
 * Strictly zero per-sample allocations.
 */
class StereoSpaceProcessor(private val sampleRate: Int) {

    // BBD Stereo Chorus (tiny 2048-sample ring buffer)
    private val chorusSize = 2048
    private val chorusBufL = FloatArray(chorusSize)
    private val chorusBufR = FloatArray(chorusSize)
    private var chorusWriteIdx = 0
    private var chorusLfoPhase = 0.0
    private var chorusLpL = 0f
    private var chorusLpR = 0f

    // Stereo ping-pong tape delay (max 0.88s)
    private val maxDelaySamples = (sampleRate * 0.88f).toInt()
    private val delayBufL = FloatArray(maxDelaySamples)
    private val delayBufR = FloatArray(maxDelaySamples)
    private var delayWriteIdx = 0
    private var delayLpL = 0f
    private var delayLpR = 0f
    private var smoothDelaySamples = sampleRate * 0.36f

    // Freeverb-inspired parallel comb filters (offset L/R for lush stereo space)
    private val combDelaysL = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491)
    private val combDelaysR = intArrayOf(1139, 1211, 1300, 1379, 1445, 1514)
    private val scale = sampleRate / 44100f

    private val combsL = Array(combDelaysL.size) { CombFilter((combDelaysL[it] * scale).toInt()) }
    private val combsR = Array(combDelaysR.size) { CombFilter((combDelaysR[it] * scale).toInt()) }

    private val allpassL = arrayOf(
        AllpassFilter((556 * scale).toInt()),
        AllpassFilter((441 * scale).toInt()),
        AllpassFilter((341 * scale).toInt())
    )
    private val allpassR = arrayOf(
        AllpassFilter((579 * scale).toInt()),
        AllpassFilter((464 * scale).toInt()),
        AllpassFilter((364 * scale).toInt())
    )

    // Tape stop & VHS warble master ring buffer (compact 1.2s stereo)
    private val tapeSize = (sampleRate * 1.2f).toInt()
    private val tapeBufL = FloatArray(tapeSize)
    private val tapeBufR = FloatArray(tapeSize)
    private var tapeWriteIdx = 0
    private var tapeReadOffset = 0f
    private var tapeSpeed = 1f
    private var vhsLfoPhase = 0.0

    // Performance filter states
    private var lightsOutLpL = 0f
    private var lightsOutLpR = 0f
    private var lightsOutMix = 0f
    private var walkieHpL = 0f
    private var walkieHpR = 0f
    private var walkieLpL = 0f
    private var walkieLpR = 0f
    private var gatedPhase = 0.0

    // Offworld Rain synthesizer state (3-pole pink filter)
    private val rainRng = Random(2084)
    private var rainB0L = 0f
    private var rainB1L = 0f
    private var rainB0R = 0f
    private var rainB1R = 0f
    private var dropEnv = 0f

    // 18Hz subsonic 1-pole HPF (Abu Sanj master headroom protection)
    private val subHpfR = (1f - (2f * PI.toFloat() * 18f / sampleRate)).coerceIn(0.99f, 0.999f)
    private var subPrevInL = 0f
    private var subPrevOutL = 0f
    private var subPrevInR = 0f
    private var subPrevOutR = 0f

    // DC blocker
    private var dcPrevInL = 0f
    private var dcPrevOutL = 0f
    private var dcPrevInR = 0f
    private var dcPrevOutR = 0f

    fun reset() {
        chorusBufL.fill(0f)
        chorusBufR.fill(0f)
        delayBufL.fill(0f)
        delayBufR.fill(0f)
        tapeBufL.fill(0f)
        tapeBufR.fill(0f)
        delayWriteIdx = 0
        chorusWriteIdx = 0
        tapeWriteIdx = 0
        tapeReadOffset = 0f
        tapeSpeed = 1f
        combsL.forEach { it.reset() }
        combsR.forEach { it.reset() }
        allpassL.forEach { it.reset() }
        allpassR.forEach { it.reset() }
        subPrevInL = 0f
        subPrevOutL = 0f
        subPrevInR = 0f
        subPrevOutR = 0f
        dcPrevInL = 0f
        dcPrevOutL = 0f
        dcPrevInR = 0f
        dcPrevOutR = 0f
        lightsOutLpL = 0f
        lightsOutLpR = 0f
        walkieHpL = 0f
        walkieHpR = 0f
        walkieLpL = 0f
        walkieLpR = 0f
    }

    fun processFrame(
        inL: Float,
        inR: Float,
        scarDrive: Float,
        chorusMix: Float,
        rainLevel: Float,
        reverbMix: Float,
        reverbSize: Float,
        delayMix: Float,
        delayTimeSec: Float,
        delayFeedback: Float,
        fxTapeStop: Boolean,
        fxVhs: Boolean,
        fxFreeze: Boolean,
        fxLightsOut: Boolean,
        fxWalkie: Boolean,
        fxEchoThrow: Boolean,
        fxRain: Boolean,
        fxGated: Boolean,
        bpm: Int,
        lowCpu: Boolean = false,
        outPair: FloatArray
    ) {
        // 1. Offworld synthesized stereo rain bed
        val effectiveRain = (rainLevel + if (fxRain) 0.36f else 0f).coerceIn(0f, 0.9f)
        var rL = 0f
        var rR = 0f
        if (effectiveRain > 0.01f) {
            val wL = rainRng.nextFloat() * 2f - 1f
            val wR = rainRng.nextFloat() * 2f - 1f
            rainB0L = 0.985f * rainB0L + wL * 0.045f
            rainB1L = 0.90f * rainB1L + rainB0L * 0.25f
            rainB0R = 0.985f * rainB0R + wR * 0.045f
            rainB1R = 0.90f * rainB1R + rainB0R * 0.25f
            if (rainRng.nextInt(4200) == 0) dropEnv = 0.35f + rainRng.nextFloat() * 0.45f
            dropEnv *= 0.9965f
            val drop = (rainRng.nextFloat() * 2f - 1f) * dropEnv * 0.14f
            rL = (rainB1L + drop) * effectiveRain * 0.32f
            rR = (rainB1R + drop * 0.7f) * effectiveRain * 0.32f
        }

        val srcL = inL + rL
        val srcR = inR + rR

        // 2. Analog scar saturation (fast rational tanh — 10x faster than Math.tanh on low-end ARM)
        val effDrive = (scarDrive + if (fxVhs) 0.26f else 0f).coerceIn(0f, 1.2f)
        val driveGain = 1f + effDrive * 2.1f
        val satL = if (effDrive > 0.01f) {
            fastTanh(srcL * driveGain) / (1f + effDrive * 0.42f)
        } else srcL
        val satR = if (effDrive > 0.01f) {
            fastTanh(srcR * driveGain) / (1f + effDrive * 0.42f)
        } else srcR

        // 3. BBD Stereo Chorus (auto-bypassed under lowCpu guard to save weak CPUs)
        var postChorusL = satL
        var postChorusR = satR
        if (!lowCpu && (chorusMix > 0.01f || fxVhs)) {
            val effChorus = (chorusMix + if (fxVhs) 0.35f else 0f).coerceIn(0f, 1f)
            chorusBufL[chorusWriteIdx] = satL
            chorusBufR[chorusWriteIdx] = satR
            chorusLfoPhase += 0.62 / sampleRate
            if (chorusLfoPhase >= 1.0) chorusLfoPhase -= 1.0
            val lfo = fastSinUnit(chorusLfoPhase)
            val modDepth = if (fxVhs) 210f else 135f
            val delayL = (310f + lfo * modDepth).coerceIn(20f, (chorusSize - 4).toFloat())
            val delayR = (340f - lfo * modDepth).coerceIn(20f, (chorusSize - 4).toFloat())
            val rawCL = readLinear(chorusBufL, wrapPos(chorusWriteIdx - delayL, chorusSize))
            val rawCR = readLinear(chorusBufR, wrapPos(chorusWriteIdx - delayR, chorusSize))
            chorusLpL += (rawCL - chorusLpL) * 0.32f
            chorusLpR += (rawCR - chorusLpR) * 0.32f
            chorusWriteIdx = (chorusWriteIdx + 1) % chorusSize
            postChorusL = satL * (1f - effChorus * 0.32f) + chorusLpL * effChorus * 0.56f
            postChorusR = satR * (1f - effChorus * 0.32f) + chorusLpR * effChorus * 0.56f
        }

        // 4. Stereo Ping-Pong Tape Delay (boosted by ECHO THROW)
        val targetDelay = (delayTimeSec * sampleRate).coerceIn(256f, (maxDelaySamples - 4).toFloat())
        smoothDelaySamples += (targetDelay - smoothDelaySamples) * 0.0006f
        val dL = readLinear(delayBufL, wrapPos(delayWriteIdx - smoothDelaySamples, maxDelaySamples))
        val dR = readLinear(delayBufR, wrapPos(delayWriteIdx - smoothDelaySamples * 0.992f, maxDelaySamples))
        delayLpL += (dL - delayLpL) * (if (fxVhs) 0.20f else 0.34f)
        delayLpR += (dR - delayLpR) * (if (fxVhs) 0.20f else 0.34f)

        val fb = (delayFeedback + if (fxEchoThrow) 0.38f else 0f).coerceIn(0f, 0.90f)
        val dSend = if (fxEchoThrow) 1.35f else 1f
        delayBufL[delayWriteIdx] = (postChorusL * dSend + delayLpR * fb).coerceIn(-1.6f, 1.6f)
        delayBufR[delayWriteIdx] = (postChorusR * dSend + delayLpL * fb).coerceIn(-1.6f, 1.6f)
        delayWriteIdx = (delayWriteIdx + 1) % maxDelaySamples

        val effDelayMix = (delayMix + if (fxEchoThrow) 0.45f else 0f).coerceIn(0f, 1f)
        val postDelayL = postChorusL + dL * effDelayMix * 0.72f
        val postDelayR = postChorusR + dR * effDelayMix * 0.72f

        // 5. Lush Dark Ambient Reverb with Offworld FREEZE latch
        val revInGain = if (fxFreeze) 0f else 0.16f
        val revInL = (postDelayL * 0.75f + postDelayR * 0.25f) * revInGain
        val revInR = (postDelayR * 0.75f + postDelayL * 0.25f) * revInGain
        val roomFb = if (fxFreeze) 0.9985f else (0.72f + reverbSize.coerceIn(0f, 1f) * 0.23f)
        val damp = if (fxFreeze) 0.08f else (0.28f + (1f - reverbSize) * 0.24f)

        var revL = 0f
        var revR = 0f
        val combCount = if (lowCpu) 4 else combsL.size
        for (i in 0 until combCount) {
            revL += combsL[i].process(revInL, roomFb, damp)
            revR += combsR[i].process(revInR, roomFb, damp)
        }
        val apCount = if (lowCpu) 2 else allpassL.size
        for (i in 0 until apCount) {
            revL = allpassL[i].process(revL)
            revR = allpassR[i].process(revR)
        }

        val wetMix = if (fxFreeze) (reverbMix.coerceAtLeast(0.76f)) else reverbMix.coerceIn(0f, 1f)
        val dryMix = 1f - wetMix * 0.36f
        var busL = postDelayL * dryMix + revL * wetMix * 0.95f
        var busR = postDelayR * dryMix + revR * wetMix * 0.95f

        // 6. Performance FX: TAPE STOP & VHS Pitch Warble
        tapeBufL[tapeWriteIdx] = busL
        tapeBufR[tapeWriteIdx] = busR
        if (fxTapeStop) {
            tapeSpeed = (tapeSpeed - 0.000048f).coerceAtLeast(0f)
            tapeReadOffset = (tapeReadOffset + (1f - tapeSpeed)).coerceAtMost((tapeSize - 8).toFloat())
            busL = readLinear(tapeBufL, wrapPos(tapeWriteIdx - tapeReadOffset, tapeSize)) * (tapeSpeed.coerceAtLeast(0.05f))
            busR = readLinear(tapeBufR, wrapPos(tapeWriteIdx - tapeReadOffset, tapeSize)) * (tapeSpeed.coerceAtLeast(0.05f))
        } else {
            tapeSpeed += (1f - tapeSpeed) * 0.002f
            tapeReadOffset *= 0.985f
            if (fxVhs) {
                vhsLfoPhase += 2.35 / sampleRate
                if (vhsLfoPhase >= 1.0) vhsLfoPhase -= 1.0
                val warp = (sin(2.0 * PI * vhsLfoPhase).toFloat() * 140f + 160f)
                busL = readLinear(tapeBufL, wrapPos(tapeWriteIdx - warp, tapeSize))
                busR = readLinear(tapeBufR, wrapPos(tapeWriteIdx - warp * 1.04f, tapeSize))
            }
        }
        tapeWriteIdx = (tapeWriteIdx + 1) % tapeSize

        // 7. Performance FX: LIGHTS OUT (swept dark low-pass kill)
        val targetLights = if (fxLightsOut) 1f else 0f
        lightsOutMix += (targetLights - lightsOutMix) * 0.0012f
        if (lightsOutMix > 0.01f) {
            lightsOutLpL += (busL - lightsOutLpL) * 0.036f
            lightsOutLpR += (busR - lightsOutLpR) * 0.036f
            busL = busL * (1f - lightsOutMix) + lightsOutLpL * lightsOutMix * 1.15f
            busR = busR * (1f - lightsOutMix) + lightsOutLpR * lightsOutMix * 1.15f
        }

        // 8. Performance FX: WALKIE (radio bandpass)
        if (fxWalkie) {
            walkieHpL += (busL - walkieHpL) * 0.095f
            walkieHpR += (busR - walkieHpR) * 0.095f
            val hL = busL - walkieHpL
            val hR = busR - walkieHpR
            walkieLpL += (hL - walkieLpL) * 0.28f
            walkieLpR += (hR - walkieLpR) * 0.28f
            busL = tanh((walkieLpL * 2.1f).toDouble()).toFloat() * 0.85f
            busR = tanh((walkieLpR * 2.1f).toDouble()).toFloat() * 0.85f
        }

        // 9. Performance FX: GATED (rhythmic 80s tempo-synced chopper)
        if (fxGated) {
            val gateHz = (bpm.coerceIn(55, 165) / 60.0) * 4.0 // 16th-note pulse
            gatedPhase += gateHz / sampleRate
            if (gatedPhase >= 1.0) gatedPhase -= 1.0
            val gateGain = if (gatedPhase < 0.56) 1f else 0.08f
            busL *= gateGain
            busR *= gateGain
        }

        // 18Hz subsonic HPF to protect headroom from DC/rumble buildup
        val subOutL = subHpfR * (subPrevOutL + busL - subPrevInL)
        subPrevInL = busL
        subPrevOutL = if (subOutL.isFinite()) subOutL else 0f
        val subOutR = subHpfR * (subPrevOutR + busR - subPrevInR)
        subPrevInR = busR
        subPrevOutR = if (subOutR.isFinite()) subOutR else 0f

        // DC blocker + warm safety limiter
        dcPrevOutL = subPrevOutL - dcPrevInL + 0.995f * dcPrevOutL
        dcPrevInL = subPrevOutL
        dcPrevOutR = subPrevOutR - dcPrevInR + 0.995f * dcPrevOutR
        dcPrevInR = subPrevOutR

        outPair[0] = softLimit(dcPrevOutL)
        outPair[1] = softLimit(dcPrevOutR)
    }

    private fun wrapPos(pos: Float, size: Int): Float {
        var p = pos
        while (p < 0f) p += size
        if (p >= size) p %= size
        return p
    }

    private fun readLinear(buf: FloatArray, pos: Float): Float {
        val i0 = pos.toInt() % buf.size
        val i1 = (i0 + 1) % buf.size
        val frac = pos - pos.toInt()
        return buf[i0] + (buf[i1] - buf[i0]) * frac
    }

    private fun softLimit(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = abs(x)
        return if (ax < 0.72f) x else fastTanh(x)
    }

    private class CombFilter(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(16))
        private var idx = 0
        private var filterStore = 0f

        fun reset() {
            buffer.fill(0f)
            idx = 0
            filterStore = 0f
        }

        fun process(input: Float, feedback: Float, damp: Float): Float {
            val output = buffer[idx]
            filterStore = output * (1f - damp) + filterStore * damp
            buffer[idx] = (input + filterStore * feedback).coerceIn(-2f, 2f)
            idx++
            if (idx >= buffer.size) idx = 0
            return output
        }
    }

    private class AllpassFilter(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(8))
        private var idx = 0

        fun reset() {
            buffer.fill(0f)
            idx = 0
        }

        fun process(input: Float): Float {
            val bufOut = buffer[idx]
            val output = -input + bufOut
            buffer[idx] = (input + bufOut * 0.5f).coerceIn(-2f, 2f)
            idx++
            if (idx >= buffer.size) idx = 0
            return output
        }
    }
}

fun clampFinite(v: Float, min: Float = -2f, max: Float = 2f): Float {
    return if (v.isFinite()) v.coerceIn(min, max) else 0f
}

/**
 * Fast Padé rational tanh approximation — ~10x faster than Math.tanh on weak ARM CPUs
 * with smooth analog soft-clipping behavior and zero NaN risk.
 */
fun fastTanh(x: Float): Float {
    if (!x.isFinite()) return 0f
    if (x < -3f) return -1f
    if (x > 3f) return 1f
    val x2 = x * x
    return x * (27f + x2) / (27f + 9f * x2)
}

/**
 * Fast parabolic sine approximation on phase in [0, 1) — ideal for LFOs, flutter, and vibrato.
 */
fun fastSinUnit(phase01: Double): Float {
    var x = (phase01 - 0.5).toFloat() * 2f // -1..+1
    x = if (x > 0f) 4f * x * (1f - x) else 4f * x * (1f + x)
    return 0.225f * (x * abs(x) - x) + x
}
