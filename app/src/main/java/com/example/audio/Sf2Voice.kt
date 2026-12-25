package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lock-free, click-free MPE polyphonic SoundFont 2 voice rendered inside the unified ScarsAudioEngine.
 * Features linear resampling, seamless SF2 loop modes (0/1/3), per-voice SF2 volEnv ADSR,
 * 6ms anti-click steal crossfade, and full MPE X (bend) / Y (CC74 resonant LPF) / Z (pressure vibrato).
 */
class Sf2Voice(private val sampleRate: Int) {
    private enum class Stage { IDLE, ATTACK, DECAY, SUSTAIN, RELEASE }

    var isActive = false
    var voiceKey = -1
    var startedAt = 0L
    var releaseUntilNanos = 0L
    var lastAmp = 0f
        private set

    val isReleasing: Boolean
        get() = stage == Stage.RELEASE

    val isInStealFade: Boolean
        get() = stealFadeLeft > 0

    private var stage = Stage.IDLE
    private var pcm: ShortArray? = null
    private var pos = 0.0
    private var loopStart = 0
    private var loopEnd = 0
    private var loopMode = 0 // 0=one-shot, 1=continuous, 3=until release
    private var baseStep = 1.0
    private var zoneGain = 1f
    private var pan = 0f
    private var zoneCutoffHz = 14000f
    private var zoneRes = 0.1f

    private var atkSec = 0.008f
    private var decSec = 0.35f
    private var susLevel = 0.7f
    private var relSec = 0.45f
    private var fastPanicRel = false

    private var env = 0f
    private var velocity = 0.85f
    private var mpeBendRangeSt = 12f
    private var targetBendNorm = 0f
    private var smoothBendNorm = 0f
    private var targetSlide = 0.5f
    private var smoothSlide = 0.5f
    private var targetPressure = 0.3f
    private var smoothPressure = 0.3f
    private var phaseVib = 0.0
    private var ctrlCountdown = 0
    private var cachedStep = 1.0
    private var cachedF = 0.3f
    private var cachedQ = 0.8f
    private var cachedRelCoef = 0.999f

    // Resonant SVF filter state
    private var lp = 0f
    private var bp = 0f

    // 6ms anti-click steal crossfade
    private val stealFadeLen = (sampleRate * 0.006f).toInt().coerceAtLeast(64)
    private var stealFadeLeft = 0
    private var stealHoldL = 0f
    private var stealHoldR = 0f
    private var prevOutL = 0f
    private var prevOutR = 0f

    fun trigger(
        voiceKey: Int,
        pcmData: ShortArray,
        zone: Sf2Zone,
        playedFreqHz: Float,
        velocity: Float,
        slideNorm: Float,
        pressureNorm: Float,
        bendRangeSt: Float,
        useFibonacci: Boolean,
        age: Long,
        stealFade: Boolean,
        nowNanos: Long
    ) {
        if (stealFade) {
            stealHoldL = prevOutL
            stealHoldR = prevOutR
            stealFadeLeft = stealFadeLen
        } else {
            stealFadeLeft = 0
        }

        this.pcm = pcmData
        this.voiceKey = voiceKey
        this.velocity = velocity
        this.startedAt = age
        this.mpeBendRangeSt = bendRangeSt
        this.fastPanicRel = false

        val sh = zone.sampleHeader
        val maxIdx = (pcmData.size - 1).coerceAtLeast(1)
        val rawStart = zone.startOffset.toInt().coerceIn(0, maxIdx - 1)
        this.pos = rawStart.toDouble()

        val lStart = ((sh.startLoop - sh.start) + zone.startLoopOffset).toInt().coerceIn(0, maxIdx - 1)
        val lEnd = ((sh.endLoop - sh.start) + zone.endLoopOffset).toInt().coerceIn(lStart + 1, maxIdx)
        this.loopStart = lStart
        this.loopEnd = lEnd
        this.loopMode = if (lEnd > lStart + 8) zone.sampleMode else 0

        // Exact microtonal pitch ratio using played Maqam frequency vs SF2 rootKey
        val rootFreq = 440f * 2f.pow((zone.rootKey - 69) / 12f)
        val zoneTuneCents = (zone.coarseTune * 100f) + zone.fineTune
        val pitchScale = (playedFreqHz / rootFreq) * 2f.pow(zoneTuneCents / 1200f)
        val srRatio = sh.sampleRate.toDouble() / sampleRate.toDouble()
        this.baseStep = (pitchScale * srRatio).coerceIn(0.05, 8.0)

        this.zoneGain = zone.attenuationGain.coerceIn(0.02f, 1.4f)
        this.pan = zone.pan.coerceIn(-0.9f, 0.9f)
        this.zoneCutoffHz = zone.filterCutoffHz
        this.zoneRes = zone.filterResNorm

        this.atkSec = if (useFibonacci) FibonacciTiming.snapSeconds(zone.attackSec) else zone.attackSec
        this.decSec = if (useFibonacci) FibonacciTiming.snapSeconds(zone.decaySec) else zone.decaySec
        this.susLevel = zone.sustainLevel
        this.relSec = if (useFibonacci) FibonacciTiming.snapSeconds(zone.releaseSec) else zone.releaseSec
        this.releaseUntilNanos = nowNanos + ((atkSec + decSec + relSec) * 1_000_000_000f).toLong()

        this.targetBendNorm = 0f
        this.smoothBendNorm = 0f
        this.targetSlide = slideNorm
        this.smoothSlide = slideNorm
        this.targetPressure = pressureNorm
        this.smoothPressure = pressureNorm
        this.env = 0f
        this.stage = Stage.ATTACK
        this.isActive = pcmData.size > 4
        this.lp = 0f
        this.bp = 0f
        this.ctrlCountdown = 0
        this.cachedStep = this.baseStep
        this.cachedQ = (1f - this.zoneRes * 0.82f).coerceIn(0.18f, 1f)
        this.cachedRelCoef = exp((-1f / sampleRate * 4.6f) / this.relSec.coerceAtLeast(0.01f))
    }

    fun updateExpression(bendNorm: Float, slide: Float, pressure: Float, bendRangeSt: Float) {
        targetBendNorm = bendNorm
        targetSlide = slide
        targetPressure = pressure
        mpeBendRangeSt = bendRangeSt
    }

    fun release(nowNanos: Long) {
        if (stage != Stage.IDLE) {
            stage = Stage.RELEASE
            releaseUntilNanos = nowNanos + (relSec * 1_000_000_000f).toLong()
        }
    }

    fun panicRelease() {
        if (isActive) {
            fastPanicRel = true
            stage = Stage.RELEASE
            releaseUntilNanos = System.nanoTime() + 12_000_000L
        }
    }

    fun renderSample(
        cutoffOffsetNorm: Float,
        modPitchSemis: Float,
        outPair: FloatArray
    ) {
        val data = pcm
        if (!isActive || data == null || data.size < 4) {
            isActive = false
            lastAmp = 0f
            outPair[0] = 0f
            outPair[1] = 0f
            return
        }

        val dt = 1f / sampleRate
        val effRel = if (fastPanicRel) 0.012f else relSec

        when (stage) {
            Stage.ATTACK -> {
                env += dt / atkSec.coerceAtLeast(0.003f)
                if (env >= 1f) {
                    env = 1f
                    stage = Stage.DECAY
                }
            }
            Stage.DECAY -> {
                val coef = dt / decSec.coerceAtLeast(0.02f)
                env += (susLevel - env) * coef * 3.8f
                if (abs(env - susLevel) < 0.003f) {
                    env = susLevel
                    stage = Stage.SUSTAIN
                }
            }
            Stage.SUSTAIN -> env += (susLevel - env) * 0.002f
            Stage.RELEASE -> {
                val coef = if (fastPanicRel) exp((-dt * 4.6f) / 0.012f) else cachedRelCoef
                env *= coef
                if (env < 0.0007f) {
                    stopClean(outPair)
                    return
                }
            }
            Stage.IDLE -> {
                stopClean(outPair)
                return
            }
        }

        smoothBendNorm += (targetBendNorm - smoothBendNorm) * 0.01f
        smoothSlide += (targetSlide - smoothSlide) * 0.008f
        smoothPressure += (targetPressure - smoothPressure) * 0.006f

        // Update transcendental math only every 16 samples (~2.75kHz) — zipper-free & 16x faster!
        if (ctrlCountdown <= 0) {
            ctrlCountdown = 16
            phaseVib = (phaseVib + 5.3 * 16.0 / sampleRate) % 1.0
            val vibDepth = smoothPressure * smoothPressure * 0.012f
            val vibMul = 1.0 + vibDepth * fastSinUnit(phaseVib)
            val bendSemis = smoothBendNorm * mpeBendRangeSt + modPitchSemis
            cachedStep = baseStep * 2.0.pow(bendSemis / 12.0) * vibMul

            val slideOffset = (smoothSlide - 0.5f) * 0.65f + cutoffOffsetNorm
            val cutoffHz = (zoneCutoffHz * 2f.pow(slideOffset * 3.5f)).coerceIn(140f, 16500f)
            cachedF = (2f * sin(PI * cutoffHz / sampleRate).toFloat()).coerceIn(0.01f, 0.88f)
        } else {
            ctrlCountdown--
        }

        val i0 = pos.toInt()
        if (i0 >= data.size - 1) {
            stopClean(outPair)
            return
        }
        val i1 = (i0 + 1).coerceAtMost(data.size - 1)
        val frac = (pos - i0).toFloat()
        val s0 = data[i0] * (1f / 32768f)
        val s1 = data[i1] * (1f / 32768f)
        val raw = s0 + (s1 - s0) * frac

        pos += cachedStep
        if (loopMode == 1 || (loopMode == 3 && stage != Stage.RELEASE)) {
            if (pos >= loopEnd) {
                val loopLen = (loopEnd - loopStart).coerceAtLeast(1)
                pos = loopStart + ((pos - loopStart) % loopLen)
            }
        } else if (pos >= data.size - 1) {
            stopClean(outPair)
            return
        }

        val hp = raw - lp - cachedQ * bp
        bp = clampFinite(bp + cachedF * hp, -3f, 3f)
        lp = clampFinite(lp + cachedF * bp, -3f, 3f)

        val amp = env * velocity * zoneGain * (0.88f + smoothPressure * 0.22f)
        val gL = (1f - pan).coerceIn(0.2f, 1.3f) * 0.78f
        val gR = (1f + pan).coerceIn(0.2f, 1.3f) * 0.78f

        var outL = lp * amp * gL
        var outR = lp * amp * gR

        if (stealFadeLeft > 0) {
            val t = stealFadeLeft.toFloat() / stealFadeLen.toFloat()
            outL = outL * (1f - t) + stealHoldL * t
            outR = outR * (1f - t) + stealHoldR * t
            stealFadeLeft--
        }

        prevOutL = outL
        prevOutR = outR
        lastAmp = maxOf(abs(outL), abs(outR))
        outPair[0] = outL
        outPair[1] = outR
    }

    private fun stopClean(outPair: FloatArray) {
        env = 0f
        lastAmp = 0f
        prevOutL = 0f
        prevOutR = 0f
        stealFadeLeft = 0
        stage = Stage.IDLE
        isActive = false
        outPair[0] = 0f
        outPair[1] = 0f
    }
}
