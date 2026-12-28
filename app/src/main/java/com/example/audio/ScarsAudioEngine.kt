package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import com.example.model.FactoryPatches
import com.example.model.ModSlot
import com.example.model.ModSource
import com.example.model.ModTarget
import com.example.model.PerformanceFx
import com.example.model.SamplerPadState
import com.example.model.SoundEngineMode
import com.example.model.SynthPatch
import com.example.model.defaultModSlots
import com.example.model.midiToFreq
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Low-latency MPE-ready hybrid polyphonic synthesizer + 8-channel MPE sampler AudioTrack DSP engine.
 * Hardened in Turn 3 with:
 * - 12-voice tail-safe pool with per-voice patch snapshot & 6ms anti-click micro-crossfade on steal
 * - Polyphony gain scaling (1 / sqrt(active * 0.6)) to prevent chord clipping
 * - Control-rate (~86Hz) 4-slot Modulation Matrix smoothed with OneEuroFilter (zero allocation)
 * - Optional Fibonacci golden-ratio timing (PHI) for ADSR & LFO/flutter rates
 * - Real-time DSP load meter & adaptive underrun guard + instant click-free PANIC reset
 */
class ScarsAudioEngine {

    companion object {
        const val SAMPLE_RATE = 44100
        private const val BUFFER_FRAMES = 256 // ~5.8ms ultra-responsive block for MPE pads
        private const val MAX_SYNTH_VOICES = 12
        private const val GUARD_SYNTH_VOICES = 8
        private const val MAX_SF2_VOICES = 12
        private const val MAX_SAMPLER_VOICES = 8
        private const val SCOPE_SIZE = 128
        private const val MOD_SLOT_COUNT = 4
        private val BLOCK_BUDGET_NANOS = (BUFFER_FRAMES * 1_000_000_000L) / SAMPLE_RATE
    }

    private val running = AtomicBoolean(false)
    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    private val patchRef = AtomicReference(FactoryPatches.badlabScars)
    private val activeFxRef = AtomicReference<Set<PerformanceFx>>(emptySet())
    private val modSlotsRef = AtomicReference(defaultModSlots())
    private val sf2BankRef = AtomicReference<Sf2Bank?>(null)
    private val sf2Loader = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Sf2DiskStream").apply { isDaemon = true }
    }

    @Volatile
    private var engineMode: SoundEngineMode = SoundEngineMode.SYNTH

    @Volatile
    private var sf2Mix: Float = 0.85f

    @Volatile
    private var currentBpm = 86

    @Volatile
    private var fibonacciTiming = false

    @Volatile
    private var panicRequested = false

    private val spaceProcessor = StereoSpaceProcessor(SAMPLE_RATE)

    // Deterministic voice index enables authentic Problem 6 VINTAGE drift + stereo SPREAD
    private val synthVoices = Array(MAX_SYNTH_VOICES) { idx -> BadlabScarsVoice(SAMPLE_RATE, idx) }
    private val sf2Voices = Array(MAX_SF2_VOICES) { Sf2Voice(SAMPLE_RATE) }
    private val samplerVoices = Array(MAX_SAMPLER_VOICES) { SamplerVoice() }
    private val sampleBuffers: Array<SampleBuffer>
    val initialPads: List<SamplerPadState>

    private val voiceLock = Any()

    // Lock-free telemetry for UI oscilloscope, VU meter, mod LEDs, and DSP guard
    private val scopeRing = FloatArray(SCOPE_SIZE)
    @Volatile
    private var scopeWriteIdx = 0
    @Volatile
    private var peakLevel = 0f
    @Volatile
    var dspLoadPercent: Int = 0
        private set
    @Volatile
    var guardActive: Boolean = false
        private set

    private val padPlayheads = FloatArray(8) { -1f }
    private val modSlotLevels = FloatArray(MOD_SLOT_COUNT)

    // Control-rate modulation matrix state (zero allocations in audio thread)
    private val modFilters = Array(MOD_SLOT_COUNT) { OneEuroFilter(beta = 0.85f, minCutoff = 1.6f) }
    private var lfo1Phase = 0.0
    private var lfo2Phase = 0.0
    private var stepLfoPhase = 0.0
    private var smoothPolyGain = 1f
    private var smoothDspLoad = 0f
    private var highLoadBlocks = 0
    private var lowLoadBlocks = 0
    private var blockTimeSec = 0.0

    // Mic recording state
    private val isRecording = AtomicBoolean(false)
    private var recordThread: Thread? = null
    @Volatile
    var liveRecordLevel: Float = 0f
        private set

    private var smoothCutoff = FactoryPatches.badlabScars.filterCutoff
    private var smoothGain = FactoryPatches.badlabScars.masterGain
    private val panicFadeTotalSamples = (SAMPLE_RATE * 0.045f).toInt().coerceAtLeast(128)
    @Volatile
    private var panicFadeRemaining = 0
    private val noiseRng = Random(1337)
    private var tapeNoiseLp = 0f
    private var voiceAgeCounter = 0L

    init {
        val (buffers, states) = SampleLibrary.createFactoryPads()
        sampleBuffers = buffers
        initialPads = states
    }

    fun updatePatch(patch: SynthPatch) {
        patchRef.set(patch)
    }

    fun updatePerformanceFx(fx: Set<PerformanceFx>, bpm: Int) {
        activeFxRef.set(fx)
        currentBpm = bpm
    }

    fun updateModMatrix(slots: List<ModSlot>) {
        modSlotsRef.set(slots.take(MOD_SLOT_COUNT))
    }

    fun setFibonacciTiming(enabled: Boolean) {
        fibonacciTiming = enabled
    }

    fun setEngineMode(mode: SoundEngineMode) {
        engineMode = mode
    }

    fun setSf2Mix(mix: Float) {
        sf2Mix = mix.coerceIn(0f, 1.2f)
    }

    fun setSf2Bank(bank: Sf2Bank?) {
        synchronized(voiceLock) {
            for (sv in sf2Voices) sv.panicRelease()
        }
        sf2BankRef.set(bank)
    }

    fun readModSlotLevels(out: FloatArray) {
        val count = out.size.coerceAtMost(MOD_SLOT_COUNT)
        for (i in 0 until count) {
            out[i] = modSlotLevels[i]
        }
    }

    fun panic() {
        panicRequested = true
    }

    fun start() {
        if (running.getAndSet(true)) return

        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(BUFFER_FRAMES * 4)

        val track = try {
            val builder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                // Tight minimum safe buffer for instant tactile pad response
                .setBufferSizeInBytes(minBufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            builder.build()
        } catch (_: Exception) {
            running.set(false)
            return
        }

        audioTrack = track
        try {
            track.play()
        } catch (_: Exception) {
            running.set(false)
            return
        }

        audioThread = Thread({
            val pcmShort = ShortArray(BUFFER_FRAMES * 2)
            val fxOut = FloatArray(2)
            val voiceOut = FloatArray(2)
            var scopeDecim = 0
            val blockSec = BUFFER_FRAMES.toDouble() / SAMPLE_RATE

            while (running.get()) {
                val blockStartNanos = System.nanoTime()

                if (panicRequested) {
                    panicRequested = false
                    panicFadeRemaining = panicFadeTotalSamples
                    synchronized(voiceLock) {
                        for (v in synthVoices) v.panicRelease()
                        for (sf in sf2Voices) sf.panicRelease()
                    }
                }

                val patch = patchRef.get()
                val fx = activeFxRef.get()
                val modSlots = modSlotsRef.get()
                val bpm = currentBpm
                val useFib = fibonacciTiming
                val isGuarded = guardActive

                val delaySec = patch.delaySeconds()
                var blockPeak = 0f

                // Advance control-rate LFOs (~86Hz)
                blockTimeSec += blockSec
                val rateMul = if (useFib) FibonacciTiming.PHI.toDouble() else 1.0
                lfo1Phase = (lfo1Phase + blockSec * 0.55 * rateMul) % 1.0
                lfo2Phase = (lfo2Phase + blockSec * 1.72 * rateMul) % 1.0
                val stepHz = (bpm.coerceIn(55, 165) / 60.0) * 2.0 // 8th-note step LFO
                stepLfoPhase = (stepLfoPhase + blockSec * stepHz) % 1.0

                val lfo1Val = sin(2.0 * PI * lfo1Phase).toFloat()
                val lfo2Val = (1.0 - 4.0 * abs(lfo2Phase - 0.5)).toFloat()
                val stepIdx = (stepLfoPhase * 4.0).toInt().coerceIn(0, 3)
                val stepVal = when (stepIdx) {
                    0 -> 1f
                    1 -> -0.35f
                    2 -> 0.55f
                    else -> -0.9f
                }

                // Sample live voice telemetry for Mod Matrix sources
                var maxVel = 0f
                var avgKeyTrack = 0f
                var avgSlide = 0f
                var avgPress = 0f
                var heldCount = 0
                synchronized(voiceLock) {
                    for (v in synthVoices) {
                        if (v.isActive) {
                            if (v.currentVelocity > maxVel) maxVel = v.currentVelocity
                            avgKeyTrack += v.keyTrackNorm
                            avgSlide += v.currentSlide
                            avgPress += v.currentPressure
                            heldCount++
                        }
                    }
                }
                val invHeld = if (heldCount > 0) 1f / heldCount else 0f
                val gateVal = if (heldCount > 0) 1f else 0f
                val keyTrackVal = if (heldCount > 0) avgKeyTrack * invHeld else 0f
                val slideVal = if (heldCount > 0) (avgSlide * invHeld - 0.5f) * 2f else 0f
                val pressVal = if (heldCount > 0) avgPress * invHeld else 0f

                // Evaluate 4-slot Modulation Matrix at control rate (zero allocations)
                var modCut = 0f
                var modRes = 0f
                var modScar = 0f
                var modDetune = 0f
                var modRev = 0f
                var modDelay = 0f
                var modPitch = 0f

                for (i in 0 until MOD_SLOT_COUNT) {
                    if (i >= modSlots.size) {
                        modSlotLevels[i] = 0f
                        continue
                    }
                    val slot = modSlots[i]
                    if (slot.source == ModSource.OFF || slot.target == ModTarget.OFF || abs(slot.amount) < 0.01f) {
                        modSlotLevels[i] = 0f
                        continue
                    }
                    val raw = when (slot.source) {
                        ModSource.OFF -> 0f
                        ModSource.VELOCITY -> maxVel * gateVal
                        ModSource.KEY_TRACK -> keyTrackVal
                        ModSource.MPE_SLIDE -> slideVal
                        ModSource.MPE_PRESS -> pressVal
                        ModSource.LFO_1 -> lfo1Val
                        ModSource.LFO_2 -> lfo2Val
                        ModSource.STEP_LFO -> stepVal
                        ModSource.GATE -> gateVal
                    }
                    val f = modFilters[i]
                    f.beta = slot.beta.coerceIn(0.15f, 3.0f)
                    val smoothed = f.filter(raw * slot.amount, blockTimeSec)
                    modSlotLevels[i] = abs(smoothed).coerceIn(0f, 1f)
                    when (slot.target) {
                        ModTarget.OFF -> Unit
                        ModTarget.CUTOFF -> modCut += smoothed * 0.42f
                        ModTarget.RESO -> modRes += smoothed * 0.36f
                        ModTarget.SCAR -> modScar += smoothed * 0.48f
                        ModTarget.DETUNE -> modDetune += smoothed * 0.45f
                        ModTarget.REVERB -> modRev += smoothed * 0.38f
                        ModTarget.DELAY -> modDelay += smoothed * 0.36f
                        ModTarget.PITCH -> modPitch += smoothed * 2.0f // up to ±2 st
                    }
                }

                val fxTapeStop = PerformanceFx.TAPE_STOP in fx
                val fxVhs = PerformanceFx.VHS in fx
                val fxFreeze = PerformanceFx.FREEZE in fx
                val fxLightsOut = PerformanceFx.LIGHTS_OUT in fx
                val fxWalkie = PerformanceFx.WALKIE in fx
                val fxEchoThrow = PerformanceFx.ECHO_THROW in fx
                val fxRain = PerformanceFx.RAIN in fx
                val fxGated = PerformanceFx.GATED in fx

                val effScar = (patch.scarDrive + modScar).coerceIn(0f, 1.1f)
                val effChorus = if (isGuarded && !fxVhs) patch.chorusMix * 0.45f else patch.chorusMix
                val effRain = if (isGuarded && !fxRain) 0f else patch.rainLevel
                val effReverb = (patch.reverbMix + modRev).coerceIn(0f, 1f)
                val effDelay = (patch.delayMix + modDelay).coerceIn(0f, 1f)
                val maxVoicesToRender = if (isGuarded) GUARD_SYNTH_VOICES else MAX_SYNTH_VOICES
                val flutterRateMul = if (useFib) FibonacciTiming.PHI else 1f
                val subBlockSize = 64

                // Process in 64-frame sub-blocks: ~4x fewer mutex locks while keeping <1.4ms trigger responsiveness
                var blockOffset = 0
                while (blockOffset < BUFFER_FRAMES) {
                    val subEnd = (blockOffset + subBlockSize).coerceAtMost(BUFFER_FRAMES)
                    synchronized(voiceLock) {
                        for (frame in blockOffset until subEnd) {
                            smoothCutoff += ((patch.filterCutoff + modCut).coerceIn(0.02f, 0.99f) - smoothCutoff) * 0.002f
                            smoothGain += (patch.masterGain - smoothGain) * 0.0025f

                            var mixL = 0f
                            var mixR = 0f
                            var renderedSynth = 0

                            for (i in 0 until MAX_SYNTH_VOICES) {
                                val v = synthVoices[i]
                                if (v.isActive) {
                                    if (renderedSynth < maxVoicesToRender || v.isInStealFade) {
                                        v.renderSample(
                                            cutoffNorm = smoothCutoff,
                                            modResOffset = modRes,
                                            modDetuneOffset = modDetune,
                                            modPitchSemis = modPitch,
                                            flutterRateMul = flutterRateMul,
                                            outPair = voiceOut
                                        )
                                        mixL += voiceOut[0]
                                        mixR += voiceOut[1]
                                        renderedSynth++
                                    }
                                }
                            }
                            val sfGain = sf2Mix
                            val maxSf2 = if (isGuarded) 8 else MAX_SF2_VOICES
                            var renderedSf2 = 0
                            for (i in 0 until MAX_SF2_VOICES) {
                                val sf = sf2Voices[i]
                                if (sf.isActive && (renderedSf2 < maxSf2 || sf.isInStealFade)) {
                                    sf.renderSample(
                                        cutoffOffsetNorm = modCut,
                                        modPitchSemis = modPitch,
                                        outPair = voiceOut
                                    )
                                    mixL += voiceOut[0] * sfGain
                                    mixR += voiceOut[1] * sfGain
                                    renderedSynth++
                                    renderedSf2++
                                }
                            }
                            if (frame == subEnd - 1) {
                                for (p in 0 until 8) padPlayheads[p] = -1f
                            }
                            for (sv in samplerVoices) {
                                if (sv.isActive) {
                                    val s = sv.renderSample()
                                    mixL += s
                                    mixR += s
                                    if (frame == subEnd - 1 && sv.padIndex in 0..7) {
                                        padPlayheads[sv.padIndex] = sv.normalizedPosition()
                                    }
                                }
                            }

                            // Polyphony gain scaling (1 / sqrt(active * 0.6)) keeps chords clean
                            val targetPolyGain = 1f / sqrt(max(1f, renderedSynth * 0.6f))
                            smoothPolyGain += (targetPolyGain - smoothPolyGain) * 0.004f
                            mixL *= smoothPolyGain
                            mixR *= smoothPolyGain

                            // Atmospheric cassette vinyl floor only when audio is sounding & CPU healthy
                            if (patch.tapeNoise > 0.02f && !isGuarded && (abs(mixL) + abs(mixR)) > 0.001f) {
                                val rawN = noiseRng.nextFloat() * 2f - 1f
                                tapeNoiseLp += (rawN - tapeNoiseLp) * 0.16f
                                val crackle = if (noiseRng.nextInt(1400) == 0) (rawN * 0.28f) else 0f
                                val hiss = (tapeNoiseLp * 0.016f + crackle) * patch.tapeNoise
                                mixL += hiss
                                mixR += hiss
                            }

                            spaceProcessor.processFrame(
                                inL = mixL * 0.62f,
                                inR = mixR * 0.62f,
                                scarDrive = effScar,
                                chorusMix = effChorus,
                                rainLevel = effRain,
                                reverbMix = effReverb,
                                reverbSize = patch.reverbSize,
                                delayMix = effDelay,
                                delayTimeSec = delaySec,
                                delayFeedback = patch.delayFeedback,
                                fxTapeStop = fxTapeStop,
                                fxVhs = fxVhs,
                                fxFreeze = fxFreeze,
                                fxLightsOut = fxLightsOut,
                                fxWalkie = fxWalkie,
                                fxEchoThrow = fxEchoThrow,
                                fxRain = fxRain,
                                fxGated = fxGated,
                                bpm = bpm,
                                lowCpu = isGuarded,
                                outPair = fxOut
                            )

                            var panicMul = 1f
                            if (panicFadeRemaining > 0) {
                                panicFadeRemaining--
                                panicMul = panicFadeRemaining.toFloat() / panicFadeTotalSamples.toFloat()
                                if (panicFadeRemaining == 0) {
                                    spaceProcessor.reset()
                                    tapeNoiseLp = 0f
                                    smoothGain = 0f
                                    for (sv in samplerVoices) sv.stop()
                                }
                            }
                            val outL = clampFinite(fxOut[0] * smoothGain * panicMul, -1f, 1f)
                            val outR = clampFinite(fxOut[1] * smoothGain * panicMul, -1f, 1f)

                            pcmShort[frame * 2] = (outL * 32767f).toInt().toShort()
                            pcmShort[frame * 2 + 1] = (outR * 32767f).toInt().toShort()

                            val mono = (outL + outR) * 0.5f
                            val a = abs(mono)
                            if (a > blockPeak) blockPeak = a

                            scopeDecim++
                            if (scopeDecim >= 4) {
                                scopeDecim = 0
                                scopeRing[scopeWriteIdx] = mono
                                scopeWriteIdx = (scopeWriteIdx + 1) % SCOPE_SIZE
                            }
                        }
                    }
                    blockOffset = subEnd
                }

                // Measure real DSP render duration against buffer budget
                val renderNanos = System.nanoTime() - blockStartNanos
                val loadPct = ((renderNanos.toFloat() / BLOCK_BUDGET_NANOS.toFloat()) * 100f).coerceIn(0f, 150f)
                smoothDspLoad += (loadPct - smoothDspLoad) * 0.14f
                dspLoadPercent = smoothDspLoad.toInt().coerceIn(0, 100)

                if (smoothDspLoad > 85f) {
                    highLoadBlocks++
                    lowLoadBlocks = 0
                    if (highLoadBlocks >= 6) guardActive = true
                } else if (smoothDspLoad < 60f) {
                    lowLoadBlocks++
                    highLoadBlocks = 0
                    if (lowLoadBlocks >= 16) guardActive = false
                }

                peakLevel = blockPeak.coerceIn(0f, 1f)
                try {
                    track.write(pcmShort, 0, pcmShort.size)
                } catch (_: Exception) {
                    break
                }
            }
        }, "ScarsAudioDSP").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running.set(false)
        stopMicRecording()
        try {
            audioThread?.join(500)
        } catch (_: Exception) {}
        audioThread = null
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {}
        audioTrack = null
        runCatching { sf2Loader.shutdownNow() }
    }

    // ---- Classic MIDI Note Triggering ----

    fun noteOn(midiNote: Int, velocity: Float = 0.85f) {
        noteOnFreq(
            voiceKey = midiNote,
            baseFreqHz = midiToFreq(midiNote),
            velocity = velocity,
            slideNorm = 0.5f,
            pressureNorm = velocity * 0.4f
        )
    }

    fun noteOff(midiNote: Int) {
        noteOffKey(midiNote)
    }

    // ---- True Per-Voice MPE Triggering & Modulation ----

    fun noteOnFreq(
        voiceKey: Int,
        baseFreqHz: Float,
        velocity: Float = 0.85f,
        slideNorm: Float = 0.5f,
        pressureNorm: Float = 0.35f
    ) {
        val currentPatch = patchRef.get()
        val useFib = fibonacciTiming
        val mode = engineMode
        val bank = sf2BankRef.get()
        val nowNanos = System.nanoTime()
        val playSynth = (mode == SoundEngineMode.SYNTH || mode == SoundEngineMode.LAYER || bank == null)
        val playSf2 = (mode == SoundEngineMode.SF2 || mode == SoundEngineMode.LAYER) && bank != null

        if (playSynth) {
            synchronized(voiceLock) {
                val chosen = synthVoices.firstOrNull { it.isActive && it.voiceKey == voiceKey }
                    ?: synthVoices.firstOrNull { !it.isActive }
                    ?: synthVoices.filter { it.isReleasing }.minByOrNull { it.releaseUntilNanos }
                    ?: synthVoices.minByOrNull { it.startedAt }!!

                val needsFade = chosen.isActive && chosen.lastAmp > 0.01f
                chosen.trigger(
                    voiceKey = voiceKey,
                    baseFreq = baseFreqHz.coerceIn(32f, 4200f),
                    velocity = velocity.coerceIn(0.1f, 1f),
                    slideNorm = slideNorm.coerceIn(0f, 1f),
                    pressureNorm = pressureNorm.coerceIn(0f, 1f),
                    age = ++voiceAgeCounter,
                    patchSnapshot = currentPatch,
                    useFibonacci = useFib,
                    stealFade = needsFade,
                    nowNanos = nowNanos
                )
            }
        }

        if (playSf2 && bank != null) {
            val estMidi = (69f + 12f * (ln((baseFreqHz.coerceAtLeast(24f) / 440f).toDouble()).toFloat() / ln(2.0).toFloat()))
                .toInt().coerceIn(0, 127)
            val zone = bank.findBestZone(bank.activePresetIndex, estMidi, velocity)
            if (zone != null) {
                val cached = bank.getCachedPcm(zone.sampleId)
                if (cached != null) {
                    triggerSf2VoiceLocked(
                        voiceKey = voiceKey,
                        pcm = cached,
                        zone = zone,
                        playedFreqHz = baseFreqHz,
                        velocity = velocity,
                        slideNorm = slideNorm,
                        pressureNorm = pressureNorm,
                        bendRangeSt = currentPatch.mpeBendSemitones,
                        useFib = useFib,
                        nowNanos = nowNanos
                    )
                } else {
                    // Background disk stream fetch (never stalls the real-time audio thread!)
                    sf2Loader.execute {
                        val loaded = bank.getSamplePcm(zone.sampleId) ?: return@execute
                        triggerSf2VoiceLocked(
                            voiceKey = voiceKey,
                            pcm = loaded,
                            zone = zone,
                            playedFreqHz = baseFreqHz,
                            velocity = velocity,
                            slideNorm = slideNorm,
                            pressureNorm = pressureNorm,
                            bendRangeSt = currentPatch.mpeBendSemitones,
                            useFib = useFib,
                            nowNanos = System.nanoTime()
                        )
                    }
                }
            }
        }
    }

    private fun triggerSf2VoiceLocked(
        voiceKey: Int,
        pcm: ShortArray,
        zone: Sf2Zone,
        playedFreqHz: Float,
        velocity: Float,
        slideNorm: Float,
        pressureNorm: Float,
        bendRangeSt: Float,
        useFib: Boolean,
        nowNanos: Long
    ) {
        synchronized(voiceLock) {
            val chosen = sf2Voices.firstOrNull { it.isActive && it.voiceKey == voiceKey }
                ?: sf2Voices.firstOrNull { !it.isActive }
                ?: sf2Voices.filter { it.isReleasing }.minByOrNull { it.releaseUntilNanos }
                ?: sf2Voices.minByOrNull { it.startedAt }!!
            val needsFade = chosen.isActive && chosen.lastAmp > 0.01f
            chosen.trigger(
                voiceKey = voiceKey,
                pcmData = pcm,
                zone = zone,
                playedFreqHz = playedFreqHz.coerceIn(28f, 4800f),
                velocity = velocity.coerceIn(0.1f, 1f),
                slideNorm = slideNorm.coerceIn(0f, 1f),
                pressureNorm = pressureNorm.coerceIn(0f, 1f),
                bendRangeSt = bendRangeSt,
                useFibonacci = useFib,
                age = ++voiceAgeCounter,
                stealFade = needsFade,
                nowNanos = nowNanos
            )
        }
    }

    fun updateMpeVoice(
        voiceKey: Int,
        pitchBendNorm: Float, // -1..+1 scaled by snapshot.mpeBendSemitones
        slideNorm: Float,     // 0..1 (CC74 timbre/filter)
        pressureNorm: Float   // 0..1 (Poly aftertouch)
    ) {
        val bendRange = patchRef.get().mpeBendSemitones
        val bend = pitchBendNorm.coerceIn(-1f, 1f)
        val slide = slideNorm.coerceIn(0f, 1f)
        val press = pressureNorm.coerceIn(0f, 1f)
        synchronized(voiceLock) {
            for (v in synthVoices) {
                if (v.isActive && !v.isReleasing && v.voiceKey == voiceKey) {
                    v.updateExpression(bend, slide, press)
                }
            }
            for (sf in sf2Voices) {
                if (sf.isActive && !sf.isReleasing && sf.voiceKey == voiceKey) {
                    sf.updateExpression(bend, slide, press, bendRange)
                }
            }
        }
    }

    fun noteOffKey(voiceKey: Int) {
        val nowNanos = System.nanoTime()
        synchronized(voiceLock) {
            for (v in synthVoices) {
                if (v.isActive && !v.isReleasing && v.voiceKey == voiceKey) {
                    v.release(nowNanos)
                }
            }
            for (sf in sf2Voices) {
                if (sf.isActive && !sf.isReleasing && sf.voiceKey == voiceKey) {
                    sf.release(nowNanos)
                }
            }
        }
    }

    fun allNotesOff() {
        val nowNanos = System.nanoTime()
        synchronized(voiceLock) {
            for (v in synthVoices) {
                if (v.isActive && !v.isReleasing) v.release(nowNanos)
            }
            for (sf in sf2Voices) {
                if (sf.isActive && !sf.isReleasing) sf.release(nowNanos)
            }
        }
    }

    // ---- MPE Sampler Playback ----

    fun triggerPad(pad: SamplerPadState, pitchOffsetSt: Float = 0f, timbreNorm: Float = 0.72f) {
        val idx = pad.index.coerceIn(0, 7)
        val buffer = synchronized(voiceLock) { sampleBuffers[idx] }
        synchronized(voiceLock) {
            val slot = samplerVoices.firstOrNull { it.isActive && it.padIndex == idx }
                ?: samplerVoices.firstOrNull { !it.isActive }
                ?: samplerVoices.minByOrNull { it.startedAt }!!
            slot.trigger(
                padIndex = idx,
                buffer = buffer,
                volume = pad.volume,
                pitchRatio = 2f.pow((pad.pitchSemitones + pitchOffsetSt) / 12f),
                timbreNorm = timbreNorm.coerceIn(0.08f, 1f),
                trimStart = pad.trimStart,
                trimEnd = pad.trimEnd,
                reverse = pad.reverse,
                loop = pad.loop,
                startedAt = ++voiceAgeCounter
            )
        }
    }

    fun updatePadMpe(padIndex: Int, basePitchSt: Float, bendSt: Float, timbreNorm: Float) {
        synchronized(voiceLock) {
            for (sv in samplerVoices) {
                if (sv.isActive && sv.padIndex == padIndex) {
                    sv.updateMpe(
                        pitchRatio = 2f.pow((basePitchSt + bendSt) / 12f),
                        timbreNorm = timbreNorm.coerceIn(0.08f, 1f)
                    )
                }
            }
        }
    }

    fun stopPad(padIndex: Int) {
        synchronized(voiceLock) {
            for (sv in samplerVoices) {
                if (sv.padIndex == padIndex) sv.stop()
            }
        }
    }

    fun setPadBuffer(padIndex: Int, buffer: SampleBuffer) {
        val idx = padIndex.coerceIn(0, 7)
        synchronized(voiceLock) {
            for (sv in samplerVoices) {
                if (sv.padIndex == idx) sv.stop()
            }
            sampleBuffers[idx] = buffer
        }
    }

    fun readScopeSnapshot(out: FloatArray) {
        val start = scopeWriteIdx
        for (i in out.indices) {
            out[i] = scopeRing[(start + i) % SCOPE_SIZE]
        }
    }

    fun currentPeak(): Float = peakLevel

    fun getPadPlayhead(padIndex: Int): Float =
        if (padIndex in 0..7) padPlayheads[padIndex] else -1f

    @SuppressLint("MissingPermission")
    fun startMicRecording(
        padIndex: Int,
        maxDurationSec: Float = 6f,
        onComplete: (SampleBuffer?, List<Float>) -> Unit
    ) {
        if (isRecording.getAndSet(true)) return
        liveRecordLevel = 0f

        recordThread = Thread({
            val minRecBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            var recorder: AudioRecord? = null
            val maxSamples = (SAMPLE_RATE * maxDurationSec).toInt()
            val captured = ArrayList<Float>(SAMPLE_RATE * 2)

            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minRecBytes * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    isRecording.set(false)
                    onComplete(null, emptyList())
                    return@Thread
                }
                recorder.startRecording()
                val readBuf = ShortArray(1024)
                while (isRecording.get() && captured.size < maxSamples) {
                    val read = recorder.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        var peak = 0f
                        for (i in 0 until read) {
                            val s = readBuf[i] / 32768f
                            if (abs(s) > peak) peak = abs(s)
                            if (captured.size < maxSamples) captured.add(s)
                        }
                        liveRecordLevel = peak.coerceIn(0f, 1f)
                    }
                }
            } catch (_: Exception) {
                isRecording.set(false)
                liveRecordLevel = 0f
                onComplete(null, emptyList())
                return@Thread
            } finally {
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                isRecording.set(false)
                liveRecordLevel = 0f
            }

            if (captured.size < 256) {
                onComplete(null, emptyList())
            } else {
                var maxAmp = 0.001f
                for (s in captured) {
                    val a = abs(s)
                    if (a > maxAmp) maxAmp = a
                }
                val normGain = (0.88f / maxAmp).coerceAtMost(6f)
                val normalized = FloatArray(captured.size) { i ->
                    fastTanh(captured[i] * normGain)
                }
                val sb = SampleBuffer(normalized, SAMPLE_RATE)
                setPadBuffer(padIndex, sb)
                onComplete(sb, SampleLibrary.buildWaveformPreview(normalized))
            }
        }, "ScarsMicRecord").apply { start() }
    }

    fun stopMicRecording() {
        isRecording.set(false)
    }

    private class SamplerVoice {
        var isActive = false
        var padIndex = -1
        var startedAt = 0L

        private var buffer: SampleBuffer? = null
        private var pos = 0.0
        private var startSample = 0
        private var endSample = 0
        private var step = 1.0
        private var targetStep = 1.0
        private var volume = 0.85f
        private var reverse = false
        private var loop = false
        private var timbre = 0.72f
        private var lpState = 0f
        private var fadeIn = 0f

        fun trigger(
            padIndex: Int,
            buffer: SampleBuffer,
            volume: Float,
            pitchRatio: Float,
            timbreNorm: Float,
            trimStart: Float,
            trimEnd: Float,
            reverse: Boolean,
            loop: Boolean,
            startedAt: Long
        ) {
            this.padIndex = padIndex
            this.buffer = buffer
            this.volume = volume.coerceIn(0f, 1.2f)
            this.reverse = reverse
            this.loop = loop
            this.timbre = timbreNorm
            this.startedAt = startedAt

            val maxIdx = (buffer.samples.size - 1).coerceAtLeast(1)
            val s0 = (trimStart.coerceIn(0f, 0.96f) * maxIdx).toInt()
            val s1 = (trimEnd.coerceIn(trimStart + 0.02f, 1f) * maxIdx).toInt()
            startSample = s0
            endSample = s1.coerceAtLeast(s0 + 8).coerceAtMost(maxIdx)
            pos = if (reverse) endSample.toDouble() else startSample.toDouble()
            val signedStep = pitchRatio.toDouble() * (if (reverse) -1.0 else 1.0)
            step = signedStep
            targetStep = signedStep
            fadeIn = 0f
            isActive = buffer.samples.size > 16
        }

        fun updateMpe(pitchRatio: Float, timbreNorm: Float) {
            targetStep = pitchRatio.toDouble() * (if (reverse) -1.0 else 1.0)
            timbre = timbreNorm
        }

        fun stop() {
            isActive = false
        }

        fun normalizedPosition(): Float {
            val b = buffer ?: return -1f
            if (b.samples.isEmpty()) return -1f
            return (pos.toFloat() / b.samples.size).coerceIn(0f, 1f)
        }

        fun renderSample(): Float {
            val b = buffer ?: return 0f
            if (!isActive) return 0f
            step += (targetStep - step) * 0.008
            val arr = b.samples
            val i0 = pos.toInt().coerceIn(0, arr.size - 1)
            val i1 = (i0 + 1).coerceIn(0, arr.size - 1)
            val frac = (pos - i0).toFloat()
            val raw = arr[i0] + (arr[i1] - arr[i0]) * frac

            // 1.5ms anti-click trigger fade-in
            if (fadeIn < 1f) fadeIn = (fadeIn + 0.015f).coerceAtMost(1f)

            // Real-time MPE Y-axis lowpass timbre sculpting
            val lpAlpha = (0.04f + timbre * 0.94f).coerceIn(0.04f, 0.99f)
            lpState += (raw - lpState) * lpAlpha

            pos += step
            if (reverse) {
                if (pos <= startSample) {
                    if (loop) pos = endSample.toDouble() else isActive = false
                }
            } else {
                if (pos >= endSample) {
                    if (loop) pos = startSample.toDouble() else isActive = false
                }
            }
            return lpState * volume * fadeIn * 0.92f
        }
    }

    /**
     * Tail-safe Hybrid MPE Polyphonic Voice:
     * - Stores immutable SynthPatch snapshot on trigger (patch switches never click ringing tails)
     * - Anti-click 6ms crossfade on voice steal / retrigger
     * - Badlab Scars felt piano harmonics + hammer click + Problem 6 VINTAGE drift + stereo SPREAD
     * - Cascaded 1-pole HPF -> Resonant SVF LPF with per-voice MPE X/Y/Z + Mod Matrix offsets
     */
    private class BadlabScarsVoice(
        private val sampleRate: Int,
        private val slotIndex: Int
    ) {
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

        val currentVelocity: Float
            get() = velocity

        val currentSlide: Float
            get() = smoothSlide

        val currentPressure: Float
            get() = smoothPressure

        var keyTrackNorm: Float = 0f
            private set

        // Per-voice snapshot protects ringing tails when user changes presets
        private var snap: SynthPatch = FactoryPatches.badlabScars
        private var snapAtkSec = snap.attackSeconds()
        private var snapDecSec = snap.decaySeconds()
        private var snapRelSec = snap.releaseSeconds()
        private var snapGlideSec = snap.glideSeconds()
        private var fastPanicRel = false

        // 6ms anti-click steal crossfade
        private val stealFadeLen = (sampleRate * 0.006f).toInt().coerceAtLeast(64)
        private var stealFadeLeft = 0
        private var stealHoldL = 0f
        private var stealHoldR = 0f
        private var prevOutL = 0f
        private var prevOutR = 0f

        // Fixed deterministic analog tolerance offsets (Problem 6 VINTAGE character)
        private val rng = Random(1009L + slotIndex * 7919L)
        private val vintagePitchMul = (rng.nextFloat() * 2f - 1f) * 0.0065f
        private val vintageCutoffOff = (rng.nextFloat() * 2f - 1f) * 0.07f
        private val voicePanSign = if (slotIndex % 2 == 0) -1f else 1f
        private val voicePanAmount = 0.25f + (slotIndex / 12f) * 0.65f

        private var stage = Stage.IDLE
        private var env = 0f
        private var filterEnv = 0f
        private var hammerTimer = 0f
        private var velocity = 0.85f
        private var baseFreq = 261.63f
        private var glideFreq = 261.63f

        // Per-voice MPE real-time state (smoothed zipper-free)
        private var targetBendNorm = 0f
        private var smoothBendNorm = 0f
        private var targetSlide = 0.5f
        private var smoothSlide = 0.5f
        private var targetPressure = 0.3f
        private var smoothPressure = 0.3f

        private var phasePiano = 0.0
        private var phasePad1 = 0.0
        private var phasePad2 = 0.0
        private var phasePad3 = 0.0
        private var phaseSub = 0.0
        private var phaseFlutter = 0.0
        private var phaseVib = 0.0

        // HPF + Resonant LPF states
        private var hpfPrevInL = 0f
        private var hpfPrevOutL = 0f
        private var hpfPrevInR = 0f
        private var hpfPrevOutR = 0f
        private var lpL = 0f
        private var bpL = 0f
        private var lpR = 0f
        private var bpR = 0f
        private var hammerLp = 0f

        // Precomputed & 16-sample control-rate cached DSP coefficients (low-end ARM optimization)
        private val invSr = 1f / sampleRate
        private var ctrlCountdown = 0
        private var cachedRelCoef = 0.999f
        private var cachedFilterDecay = 0.999f
        private var cachedGlideAlpha = 0.05f
        private var cachedHpfR = 0.98f
        private var cachedPanL = 0.78f
        private var cachedPanR = 0.78f
        private var cachedBendRatio = 1f
        private var cachedF = 0.3f
        private var cachedQ = 0.8f
        private var cachedPianoDecay = 1f

        fun trigger(
            voiceKey: Int,
            baseFreq: Float,
            velocity: Float,
            slideNorm: Float,
            pressureNorm: Float,
            age: Long,
            patchSnapshot: SynthPatch,
            useFibonacci: Boolean,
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

            this.snap = patchSnapshot
            this.snapAtkSec = if (useFibonacci) FibonacciTiming.snapSeconds(patchSnapshot.attackSeconds()) else patchSnapshot.attackSeconds()
            this.snapDecSec = if (useFibonacci) FibonacciTiming.snapSeconds(patchSnapshot.decaySeconds()) else patchSnapshot.decaySeconds()
            this.snapRelSec = if (useFibonacci) FibonacciTiming.snapSeconds(patchSnapshot.releaseSeconds()) else patchSnapshot.releaseSeconds()
            this.snapGlideSec = patchSnapshot.glideSeconds()
            this.fastPanicRel = false

            this.voiceKey = voiceKey
            this.baseFreq = baseFreq
            val estMidi = 69f + 12f * (ln((baseFreq / 440f).toDouble()).toFloat() / ln(2.0).toFloat())
            this.keyTrackNorm = ((estMidi - 36f) / 48f).coerceIn(-1f, 1f)

            if (!isActive || env < 0.05f) {
                this.glideFreq = baseFreq
                phasePad1 = rng.nextDouble()
                phasePad2 = rng.nextDouble()
                phasePad3 = rng.nextDouble()
            }
            this.velocity = velocity
            this.startedAt = age
            this.releaseUntilNanos = nowNanos + ((snapAtkSec + snapDecSec + snapRelSec) * 1_000_000_000f).toLong()
            this.targetBendNorm = 0f
            this.smoothBendNorm = 0f
            this.targetSlide = slideNorm
            this.smoothSlide = slideNorm
            this.targetPressure = pressureNorm
            this.smoothPressure = pressureNorm
            this.stage = Stage.ATTACK
            this.env = if (stealFade) 0f else env.coerceIn(0f, 0.05f)
            this.isActive = true
            this.hammerTimer = 0f
            this.filterEnv = 1f

            // Precompute per-note invariant coefficients once at trigger time
            val relSec = snapRelSec.coerceAtLeast(0.01f)
            cachedRelCoef = exp((-invSr * 4.5f) / relSec)
            cachedFilterDecay = exp(-invSr * (1.8f + (1f - snapDecSec / 2.6f) * 3.0f))
            cachedGlideAlpha = (invSr / snapGlideSec.coerceAtLeast(0.002f)).coerceIn(0.0008f, 1f)
            cachedHpfR = (1f - (2f * PI.toFloat() * patchSnapshot.hpfHz() * invSr)).coerceIn(0.82f, 0.996f)
            val pan = (voicePanSign * voicePanAmount * patchSnapshot.voiceSpread).coerceIn(-0.85f, 0.85f)
            cachedPanL = (1f - pan).coerceIn(0.25f, 1.35f) * 0.78f
            cachedPanR = (1f + pan).coerceIn(0.25f, 1.35f) * 0.78f
            cachedBendRatio = 1f
            cachedPianoDecay = 1f
            ctrlCountdown = 0
        }

        fun updateExpression(bendNorm: Float, slide: Float, pressure: Float) {
            targetBendNorm = bendNorm
            targetSlide = slide
            targetPressure = pressure
        }

        fun release(nowNanos: Long) {
            if (stage != Stage.IDLE) {
                stage = Stage.RELEASE
                releaseUntilNanos = nowNanos + (snapRelSec * 1_000_000_000f).toLong()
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
            cutoffNorm: Float,
            modResOffset: Float,
            modDetuneOffset: Float,
            modPitchSemis: Float,
            flutterRateMul: Float,
            outPair: FloatArray
        ) {
            val dt = invSr
            val p = snap

            // Amplitude ADSR
            when (stage) {
                Stage.ATTACK -> {
                    env += dt / snapAtkSec.coerceAtLeast(0.004f)
                    if (env >= 1f) {
                        env = 1f
                        stage = Stage.DECAY
                    }
                }
                Stage.DECAY -> {
                    val coef = dt / snapDecSec.coerceAtLeast(0.04f)
                    env += (p.sustain - env) * coef * 3.8f
                    if (abs(env - p.sustain) < 0.004f) {
                        env = p.sustain
                        stage = Stage.SUSTAIN
                    }
                }
                Stage.SUSTAIN -> env += (p.sustain - env) * 0.002f
                Stage.RELEASE -> {
                    val coef = if (fastPanicRel) 0.991f else cachedRelCoef
                    env *= coef
                    if (env < 0.0008f) {
                        env = 0f
                        lastAmp = 0f
                        prevOutL = 0f
                        prevOutR = 0f
                        stealFadeLeft = 0
                        stage = Stage.IDLE
                        isActive = false
                        outPair[0] = 0f
                        outPair[1] = 0f
                        return
                    }
                }
                Stage.IDLE -> {
                    isActive = false
                    lastAmp = 0f
                    outPair[0] = 0f
                    outPair[1] = 0f
                    return
                }
            }

            // Smooth MPE expression & portamento
            smoothBendNorm += (targetBendNorm - smoothBendNorm) * 0.009f
            smoothSlide += (targetSlide - smoothSlide) * 0.008f
            smoothPressure += (targetPressure - smoothPressure) * 0.006f
            glideFreq += (baseFreq - glideFreq) * cachedGlideAlpha
            filterEnv *= cachedFilterDecay

            // Update expensive transcendentals (pow/sin/exp) at control rate (every 16 samples ≈ 2.75 kHz)
            if (ctrlCountdown <= 0) {
                ctrlCountdown = 15
                val mpeBendSemis = smoothBendNorm * p.mpeBendSemitones + modPitchSemis
                cachedBendRatio = 2f.pow(mpeBendSemis / 12f)
                cachedPianoDecay = exp(-hammerTimer * (0.9f + (baseFreq * 0.00133f))).coerceIn(0.15f, 1f)

                val mpeFilterOffset = (smoothSlide - 0.5f) * 0.52f
                val modCutoff = (
                    cutoffNorm + mpeFilterOffset +
                        filterEnv * p.filterEnvAmount * 0.42f +
                        p.vintageDrift * vintageCutoffOff
                    ).coerceIn(0.03f, 0.98f)
                val cutoffHz = (140f * 92f.pow(modCutoff)).coerceIn(120f, 13500f)
                cachedF = (2f * fastSinUnit(cutoffHz * invSr * 0.5)).coerceIn(0.01f, 0.85f)
                val effRes = (p.filterRes + modResOffset).coerceIn(0f, 0.88f)
                cachedQ = (1f - effRes * 0.86f).coerceIn(0.16f, 1f)
            } else {
                ctrlCountdown--
            }

            // Pressure-driven MPE vibrato + Tape wow/flutter + POLY MOD pitch envelope
            phaseFlutter += (1.45 * flutterRateMul) * invSr
            phaseVib += 5.4 * invSr
            if (phaseFlutter >= 1.0) phaseFlutter -= 1.0
            if (phaseVib >= 1.0) phaseVib -= 1.0

            val flutterMod = p.flutter * 0.009f * fastSinUnit(phaseFlutter)
            val vibDepth = smoothPressure * smoothPressure * 0.014f
            val vibMod = vibDepth * fastSinUnit(phaseVib)
            val polyPitchMod = filterEnv * p.polyMod * 0.024f
            val vintageOffset = p.vintageDrift * vintagePitchMul

            val freq = (glideFreq * cachedBendRatio * (1f + flutterMod + vibMod + polyPitchMod + vintageOffset))
                .coerceIn(24f, 11000f)

            // 1. Felt Piano Harmonic Core (fastSinUnit removes 4x libm sin() per sample)
            val freqInc = freq * invSr.toDouble()
            phasePiano += freqInc
            if (phasePiano >= 1.0) phasePiano -= 1.0
            val pianoDecay = cachedPianoDecay
            val pd2 = pianoDecay * pianoDecay
            val brightBoost = 0.65f + smoothSlide * 0.85f
            val pianoTone = (
                fastSinUnit(phasePiano) * 0.62f +
                    fastSinUnit(phasePiano * 2.0012) * 0.28f * pianoDecay * brightBoost +
                    fastSinUnit(phasePiano * 3.0035) * 0.14f * pd2 * brightBoost +
                    fastSinUnit(phasePiano * 4.008) * 0.06f * pd2 * pianoDecay * brightBoost
                )

            hammerTimer += dt
            var hammer = 0f
            if (hammerTimer < 0.055f && p.hammerClick > 0.02f) {
                val rawH = (rng.nextFloat() * 2f - 1f) * exp(-hammerTimer * 95f)
                hammerLp += (rawH - hammerLp) * 0.24f
                hammer = hammerLp * p.hammerClick * (0.4f + velocity * 0.35f)
            }

            // 2. Detuned Stereo Unison Pad Bed
            val effDetune = (p.detune + modDetuneOffset).coerceIn(0f, 1f)
            val spread = 0.0015f + effDetune * 0.015f
            phasePad1 += freqInc * (1.0 - spread)
            phasePad2 += freqInc * (1.0 + spread)
            phasePad3 += freqInc * 1.0006
            if (phasePad1 >= 1.0) phasePad1 -= 1.0
            if (phasePad2 >= 1.0) phasePad2 -= 1.0
            if (phasePad3 >= 1.0) phasePad3 -= 1.0

            val saw1 = softSaw(phasePad1)
            val saw2 = softSaw(phasePad2)
            val tri3 = (1.0 - 4.0 * abs(phasePad3 - 0.5)).toFloat()

            val padL = saw1 * 0.44f + tri3 * 0.34f + saw2 * 0.18f
            val padR = saw2 * 0.44f + tri3 * 0.34f + saw1 * 0.18f

            // 3. Warm analog Sub oscillator
            phaseSub += freqInc * 0.5
            if (phaseSub >= 1.0) phaseSub -= 1.0
            val sub = fastSinUnit(phaseSub) * p.subLevel * 0.45f

            val mpePadBloom = 0.72f + smoothPressure * 0.45f
            val pianoMix = (pianoTone * pianoDecay + hammer) * p.pianoLevel * 0.65f
            val padGain = p.padLevel * 0.58f * mpePadBloom
            val rawL = pianoMix + padL * padGain + sub
            val rawR = pianoMix + padR * padGain + sub

            // 4. Cascaded 1-pole HPF (cleans mud like Problem 6)
            val cleanL = cachedHpfR * (hpfPrevOutL + rawL - hpfPrevInL)
            hpfPrevInL = rawL
            hpfPrevOutL = if (cleanL.isFinite()) cleanL else 0f
            val cleanR = cachedHpfR * (hpfPrevOutR + rawR - hpfPrevInR)
            hpfPrevInR = rawR
            hpfPrevOutR = if (cleanR.isFinite()) cleanR else 0f

            // 5. Resonant SVF Low-Pass Filter with cached coefficients
            val hpL = hpfPrevOutL - lpL - cachedQ * bpL
            bpL = clampFinite(bpL + cachedF * hpL, -3f, 3f)
            lpL = clampFinite(lpL + cachedF * bpL, -3f, 3f)

            val hpR = hpfPrevOutR - lpR - cachedQ * bpR
            bpR = clampFinite(bpR + cachedF * hpR, -3f, 3f)
            lpR = clampFinite(lpR + cachedF * bpR, -3f, 3f)

            // 6. Problem 6 Voice Spread stereo panning + MPE pressure gain bloom
            val amp = env * velocity * (0.42f + smoothPressure * 0.14f)
            var outL = lpL * amp * cachedPanL
            var outR = lpR * amp * cachedPanR

            // Blend previous tail cleanly during 6ms anti-click steal/retrigger crossfade
            if (stealFadeLeft > 0) {
                val t = stealFadeLeft.toFloat() / stealFadeLen.toFloat()
                outL = outL * (1f - t) + stealHoldL * t
                outR = outR * (1f - t) + stealHoldR * t
                stealFadeLeft--
            }

            prevOutL = outL
            prevOutR = outR
            lastAmp = max(abs(outL), abs(outR))
            outPair[0] = outL
            outPair[1] = outR
        }

        private fun softSaw(p: Double): Float {
            val saw = (p * 2.0 - 1.0).toFloat()
            val sine = fastSinUnit(p)
            return saw * 0.60f + sine * 0.40f
        }
    }
}
