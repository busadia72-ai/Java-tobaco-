package com.example.model

import kotlin.math.pow

enum class StudioTab(val label: String) {
    KEYS("Keys"),
    SYNTH("Synth"),
    PADS("Pads"),
    SEQ("Seq")
}

enum class PlaySurfaceMode(val label: String) {
    SCALE_PADS_24("MPE Grid 4×6"),
    MPE_GRID("MPE Grid 4×4"),
    PIANO_KEYS("Piano")
}

enum class SoundEngineMode(val label: String) {
    SYNTH("SYNTH"),
    SF2("SF2"),
    LAYER("LAYER")
}

data class Sf2State(
    val bankName: String = "",
    val fileSizeMb: Int = 0,
    val cacheUsageMb: Float = 0f,
    val presets: List<com.example.audio.Sf2PresetInfo> = emptyList(),
    val activePresetIndex: Int = 0,
    val isLoading: Boolean = false,
    val loadProgress: Float = 0f,
    val statusText: String = "No SF2 loaded · Supports 1GB+ streaming"
) {
    val isLoaded: Boolean get() = presets.isNotEmpty()
    val activePresetName: String
        get() = presets.getOrNull(activePresetIndex)?.name ?: "—"
}

enum class ChordMode(val label: String, val intervals: List<Int>) {
    OFF("Single", listOf(0)),
    MIN9("m9 Pad", listOf(0, 3, 7, 10, 14)),
    SUS2("Sus2", listOf(0, 2, 7, 12)),
    MAJ7("Maj7", listOf(0, 4, 7, 11)),
    OCTAVE("Oct+5", listOf(0, 7, 12))
}

/**
 * Live performance FX inspired by the FM-1 Stranger Synth, Six Machines, Problem 6, and Offworld.
 */
enum class PerformanceFx(val label: String, val subtitle: String, val isLatchable: Boolean) {
    TAPE_STOP("TAPE STOP", "Pitch brake", false),
    VHS("VHS WARP", "Flutter + lo-fi", true),
    FREEZE("FREEZE", "Infinite tail", true),
    LIGHTS_OUT("LIGHTS OUT", "Dark LP kill", true),
    WALKIE("WALKIE", "Radio band", true),
    ECHO_THROW("ECHO THROW", "Dub surge", false),
    RAIN("RAIN BED", "Studio rain", true),
    GATED("GATED", "80s chop", true)
}

enum class ModSource(val label: String) {
    OFF("OFF"),
    VELOCITY("VEL"),
    KEY_TRACK("KEY"),
    MPE_SLIDE("SLIDE"),
    MPE_PRESS("PRESS"),
    LFO_1("LFO 1"),
    LFO_2("LFO 2"),
    STEP_LFO("STEP"),
    GATE("GATE")
}

enum class ModTarget(val label: String) {
    OFF("OFF"),
    CUTOFF("CUTOFF"),
    RESO("RESO"),
    SCAR("SCAR"),
    DETUNE("DETUNE"),
    REVERB("REVERB"),
    DELAY("DELAY"),
    PITCH("PITCH")
}

data class ModSlot(
    val id: Int,
    val source: ModSource,
    val target: ModTarget,
    val amount: Float = 0f, // -1f..+1f
    val beta: Float = 0.85f
)

fun defaultModSlots(): List<ModSlot> = listOf(
    ModSlot(id = 0, source = ModSource.VELOCITY, target = ModTarget.CUTOFF, amount = 0.45f, beta = 1.1f),
    ModSlot(id = 1, source = ModSource.KEY_TRACK, target = ModTarget.CUTOFF, amount = 0.25f, beta = 0.7f),
    ModSlot(id = 2, source = ModSource.LFO_1, target = ModTarget.DETUNE, amount = 0.18f, beta = 0.85f),
    ModSlot(id = 3, source = ModSource.MPE_SLIDE, target = ModTarget.REVERB, amount = 0.30f, beta = 0.9f)
)

data class SynthPatch(
    val id: String,
    val name: String,
    val tagline: String,
    val isFactory: Boolean = true,
    // Oscillators & Badlab Scars Piano Pad layering
    val pianoLevel: Float = 0.78f,
    val padLevel: Float = 0.72f,
    val subLevel: Float = 0.32f,
    val hammerClick: Float = 0.48f,
    val detune: Float = 0.38f,
    val flutter: Float = 0.34f,
    // Problem 6 / Offworld fusion parameters
    val hpfCutoff: Float = 0.12f,
    val vintageDrift: Float = 0.28f,
    val voiceSpread: Float = 0.56f,
    val polyMod: Float = 0.22f,
    val chorusMix: Float = 0.38f,
    val rainLevel: Float = 0.0f,
    val glide: Float = 0.12f,
    val mpeBendSemitones: Float = 4f, // ±1..±12 semitones for MPE X-slide
    // Scar grit & filter
    val scarDrive: Float = 0.30f,
    val tapeNoise: Float = 0.14f,
    val filterCutoff: Float = 0.56f, // normalized 0..1 mapped logarithmically 140Hz..12.8kHz
    val filterRes: Float = 0.24f,
    val filterEnvAmount: Float = 0.35f,
    // Amplitude ADSR (normalized 0..1, mapped to expressive seconds)
    val attack: Float = 0.08f,
    val decay: Float = 0.48f,
    val sustain: Float = 0.62f,
    val release: Float = 0.74f,
    // Master space FX
    val reverbMix: Float = 0.56f,
    val reverbSize: Float = 0.78f,
    val delayMix: Float = 0.26f,
    val delayTime: Float = 0.42f, // mapped 0.09s..0.75s
    val delayFeedback: Float = 0.44f,
    val masterGain: Float = 0.80f
) {
    fun cutoffHz(): Float = 140f * (92f.pow(filterCutoff.coerceIn(0f, 1f)))
    fun hpfHz(): Float = 24f * (32f.pow(hpfCutoff.coerceIn(0f, 1f)))
    fun attackSeconds(): Float = 0.004f + attack.coerceIn(0f, 1f).pow(2.1f) * 2.2f
    fun decaySeconds(): Float = 0.04f + decay.coerceIn(0f, 1f).pow(1.8f) * 2.6f
    fun releaseSeconds(): Float = 0.06f + release.coerceIn(0f, 1f).pow(1.7f) * 4.4f
    fun delaySeconds(): Float = 0.09f + delayTime.coerceIn(0f, 1f) * 0.66f
    fun glideSeconds(): Float = 0.002f + glide.coerceIn(0f, 1f).pow(2f) * 0.42f
}

object FactoryPatches {
    val badlabScars = SynthPatch(
        id = "factory_badlab_scars",
        name = "Java Tabac",
        tagline = "Felt piano pad · Problem 6 warmth",
        isFactory = true,
        pianoLevel = 0.80f,
        padLevel = 0.76f,
        subLevel = 0.36f,
        hammerClick = 0.46f,
        detune = 0.42f,
        flutter = 0.36f,
        hpfCutoff = 0.14f,
        vintageDrift = 0.32f,
        voiceSpread = 0.62f,
        polyMod = 0.20f,
        chorusMix = 0.42f,
        rainLevel = 0.0f,
        glide = 0.08f,
        mpeBendSemitones = 4f,
        scarDrive = 0.34f,
        tapeNoise = 0.16f,
        filterCutoff = 0.56f,
        filterRes = 0.22f,
        filterEnvAmount = 0.38f,
        attack = 0.11f,
        decay = 0.54f,
        sustain = 0.66f,
        release = 0.78f,
        reverbMix = 0.62f,
        reverbSize = 0.82f,
        delayMix = 0.28f,
        delayTime = 0.46f,
        delayFeedback = 0.46f,
        masterGain = 0.82f
    )

    val strangerWall = SynthPatch(
        id = "factory_stranger_wall",
        name = "Stranger Wall",
        tagline = "80s detuned saws · BBD chorus",
        isFactory = true,
        pianoLevel = 0.24f,
        padLevel = 0.96f,
        subLevel = 0.56f,
        hammerClick = 0.10f,
        detune = 0.74f,
        flutter = 0.42f,
        hpfCutoff = 0.18f,
        vintageDrift = 0.46f,
        voiceSpread = 0.84f,
        polyMod = 0.34f,
        chorusMix = 0.66f,
        rainLevel = 0.08f,
        glide = 0.24f,
        mpeBendSemitones = 5f,
        scarDrive = 0.40f,
        tapeNoise = 0.20f,
        filterCutoff = 0.48f,
        filterRes = 0.38f,
        filterEnvAmount = 0.54f,
        attack = 0.24f,
        decay = 0.58f,
        sustain = 0.82f,
        release = 0.76f,
        reverbMix = 0.68f,
        reverbSize = 0.86f,
        delayMix = 0.36f,
        delayTime = 0.44f,
        delayFeedback = 0.52f,
        masterGain = 0.78f
    )

    val offworldRain = SynthPatch(
        id = "factory_offworld_rain",
        name = "Offworld Rain",
        tagline = "Colossal brass swell & neon rain",
        isFactory = true,
        pianoLevel = 0.38f,
        padLevel = 0.94f,
        subLevel = 0.60f,
        hammerClick = 0.12f,
        detune = 0.64f,
        flutter = 0.38f,
        hpfCutoff = 0.08f,
        vintageDrift = 0.52f,
        voiceSpread = 0.90f,
        polyMod = 0.28f,
        chorusMix = 0.58f,
        rainLevel = 0.32f,
        glide = 0.30f,
        mpeBendSemitones = 7f,
        scarDrive = 0.26f,
        tapeNoise = 0.12f,
        filterCutoff = 0.42f,
        filterRes = 0.32f,
        filterEnvAmount = 0.62f,
        attack = 0.48f,
        decay = 0.68f,
        sustain = 0.86f,
        release = 0.92f,
        reverbMix = 0.82f,
        reverbSize = 0.92f,
        delayMix = 0.30f,
        delayTime = 0.62f,
        delayFeedback = 0.54f,
        masterGain = 0.78f
    )

    val orientalKeys = SynthPatch(
        id = "factory_maqam_felt",
        name = "Maqam Felt",
        tagline = "Expressive MPE microtonal keys",
        isFactory = true,
        pianoLevel = 0.96f,
        padLevel = 0.40f,
        subLevel = 0.22f,
        hammerClick = 0.78f,
        detune = 0.18f,
        flutter = 0.24f,
        hpfCutoff = 0.20f,
        vintageDrift = 0.20f,
        voiceSpread = 0.44f,
        polyMod = 0.14f,
        chorusMix = 0.26f,
        rainLevel = 0.0f,
        glide = 0.18f,
        mpeBendSemitones = 3f,
        scarDrive = 0.32f,
        tapeNoise = 0.10f,
        filterCutoff = 0.72f,
        filterRes = 0.20f,
        filterEnvAmount = 0.48f,
        attack = 0.02f,
        decay = 0.46f,
        sustain = 0.38f,
        release = 0.60f,
        reverbMix = 0.50f,
        reverbSize = 0.72f,
        delayMix = 0.26f,
        delayTime = 0.32f,
        delayFeedback = 0.42f,
        masterGain = 0.84f
    )

    val tapeDrift = SynthPatch(
        id = "factory_tape_drift",
        name = "Tape Drift",
        tagline = "Warped cassette wow & tape grit",
        isFactory = true,
        pianoLevel = 0.72f,
        padLevel = 0.58f,
        subLevel = 0.26f,
        hammerClick = 0.34f,
        detune = 0.52f,
        flutter = 0.78f,
        hpfCutoff = 0.24f,
        vintageDrift = 0.68f,
        voiceSpread = 0.50f,
        polyMod = 0.26f,
        chorusMix = 0.52f,
        rainLevel = 0.0f,
        glide = 0.16f,
        mpeBendSemitones = 4f,
        scarDrive = 0.50f,
        tapeNoise = 0.34f,
        filterCutoff = 0.40f,
        filterRes = 0.28f,
        filterEnvAmount = 0.22f,
        attack = 0.16f,
        decay = 0.50f,
        sustain = 0.58f,
        release = 0.68f,
        reverbMix = 0.54f,
        reverbSize = 0.72f,
        delayMix = 0.40f,
        delayTime = 0.36f,
        delayFeedback = 0.56f,
        masterGain = 0.80f
    )

    val oudScars = SynthPatch(
        id = "factory_oud_scars",
        name = "Oud Tabac",
        tagline = "Warm plucked body · Maqam slide",
        isFactory = true,
        pianoLevel = 0.94f,
        padLevel = 0.26f,
        subLevel = 0.38f,
        hammerClick = 0.84f,
        detune = 0.16f,
        flutter = 0.18f,
        hpfCutoff = 0.18f,
        vintageDrift = 0.24f,
        voiceSpread = 0.38f,
        polyMod = 0.28f,
        chorusMix = 0.18f,
        rainLevel = 0.0f,
        glide = 0.14f,
        mpeBendSemitones = 12f,
        scarDrive = 0.36f,
        tapeNoise = 0.08f,
        filterCutoff = 0.64f,
        filterRes = 0.28f,
        filterEnvAmount = 0.56f,
        attack = 0.01f,
        decay = 0.42f,
        sustain = 0.16f,
        release = 0.52f,
        reverbMix = 0.48f,
        reverbSize = 0.66f,
        delayMix = 0.22f,
        delayTime = 0.28f,
        delayFeedback = 0.36f,
        masterGain = 0.86f
    )

    val nayBreath = SynthPatch(
        id = "factory_nay_breath",
        name = "Nay Breath",
        tagline = "Airy reed swell · MPE vibrato",
        isFactory = true,
        pianoLevel = 0.34f,
        padLevel = 0.86f,
        subLevel = 0.14f,
        hammerClick = 0.26f,
        detune = 0.22f,
        flutter = 0.46f,
        hpfCutoff = 0.30f,
        vintageDrift = 0.34f,
        voiceSpread = 0.52f,
        polyMod = 0.16f,
        chorusMix = 0.34f,
        rainLevel = 0.06f,
        glide = 0.34f,
        mpeBendSemitones = 12f,
        scarDrive = 0.22f,
        tapeNoise = 0.30f,
        filterCutoff = 0.52f,
        filterRes = 0.44f,
        filterEnvAmount = 0.30f,
        attack = 0.36f,
        decay = 0.44f,
        sustain = 0.78f,
        release = 0.64f,
        reverbMix = 0.72f,
        reverbSize = 0.84f,
        delayMix = 0.34f,
        delayTime = 0.48f,
        delayFeedback = 0.48f,
        masterGain = 0.82f
    )

    val qanunCrystal = SynthPatch(
        id = "factory_qanun_crystal",
        name = "Qanun Crystal",
        tagline = "Shimmering metallic strings · Bright",
        isFactory = true,
        pianoLevel = 0.98f,
        padLevel = 0.54f,
        subLevel = 0.10f,
        hammerClick = 0.92f,
        detune = 0.48f,
        flutter = 0.12f,
        hpfCutoff = 0.34f,
        vintageDrift = 0.16f,
        voiceSpread = 0.86f,
        polyMod = 0.22f,
        chorusMix = 0.52f,
        rainLevel = 0.0f,
        glide = 0.04f,
        mpeBendSemitones = 2f,
        scarDrive = 0.18f,
        tapeNoise = 0.05f,
        filterCutoff = 0.88f,
        filterRes = 0.26f,
        filterEnvAmount = 0.44f,
        attack = 0.004f,
        decay = 0.56f,
        sustain = 0.24f,
        release = 0.70f,
        reverbMix = 0.62f,
        reverbSize = 0.80f,
        delayMix = 0.32f,
        delayTime = 0.34f,
        delayFeedback = 0.44f,
        masterGain = 0.80f
    )

    val all = listOf(
        badlabScars, orientalKeys, oudScars, nayBreath, qanunCrystal,
        strangerWall, offworldRain, tapeDrift
    )
}

enum class PadColorKey {
    AMBER, CYAN, CRIMSON, SAND, SAGE, VIOLET
}

data class SamplerPadState(
    val index: Int,
    val name: String,
    val subtitle: String,
    val colorKey: PadColorKey,
    val volume: Float = 0.85f,
    val pitchSemitones: Float = 0f,
    val trimStart: Float = 0f,
    val trimEnd: Float = 1f,
    val reverse: Boolean = false,
    val loop: Boolean = false,
    val isCustomAudio: Boolean = false,
    val durationMs: Int = 0,
    val waveformPreview: List<Float> = emptyList(),
    val lastTriggeredAt: Long = 0L
)

data class SequencerTrack(
    val id: Int,
    val label: String,
    val isSynthChord: Boolean,
    val padIndex: Int = -1,
    val midiNote: Int = 57,
    val colorKey: PadColorKey,
    val steps: List<Boolean> = List(16) { false }
)

data class StudioUiState(
    val activeTab: StudioTab = StudioTab.KEYS,
    val playSurfaceMode: PlaySurfaceMode = PlaySurfaceMode.SCALE_PADS_24,
    val activeMaqam: MaqamScale = MaqamLibrary.rast,
    val maqamRootOffset: Int = 0, // 0 = C, 2 = D, 9 = A, etc.
    val patches: List<SynthPatch> = FactoryPatches.all,
    val currentPatch: SynthPatch = FactoryPatches.badlabScars,
    val activePatchId: String = FactoryPatches.badlabScars.id,
    val baseOctave: Int = 3,
    val holdEnabled: Boolean = false,
    val chordMode: ChordMode = ChordMode.OFF,
    val activeMidiNotes: Set<Int> = emptySet(),
    val heldMidiNotes: Set<Int> = emptySet(),
    val activeMpeVoices: List<MpeVoiceState> = emptyList(),
    val activeFx: Set<PerformanceFx> = emptySet(),
    val xyX: Float = 0.56f,
    val xyY: Float = 0.34f,
    val pads: List<SamplerPadState> = emptyList(),
    val selectedPadIndex: Int = 0,
    val isRecordingPad: Boolean = false,
    val recordingLevel: Float = 0f,
    val statusBanner: String? = null,
    val bpm: Int = 86,
    val isPlayingSeq: Boolean = false,
    val currentStep: Int = -1,
    val tracks: List<SequencerTrack> = defaultSequencerTracks(),
    val showSaveDialog: Boolean = false,
    val patchNameInput: String = "",
    val micPermissionDenied: Boolean = false,
    // Turn 3 additions: Mod Matrix, Fibonacci φ, Maqam detection, DSP guard, A/B & Undo/Redo
    val modSlots: List<ModSlot> = defaultModSlots(),
    val fibonacciTiming: Boolean = false,
    val detectedMaqam: MaqamDetectionResult? = null,
    val recordedNoteCount: Int = 0,
    val dspLoadPercent: Int = 0,
    val dspGuardActive: Boolean = false,
    val activeAbSlot: Char = 'A',
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    // SF2 huge-file streaming engine state
    val engineMode: SoundEngineMode = SoundEngineMode.SYNTH,
    val sf2State: Sf2State = Sf2State(),
    val sf2Mix: Float = 0.85f
)

fun defaultSequencerTracks(): List<SequencerTrack> = listOf(
    SequencerTrack(
        id = 0,
        label = "Java Tabac Pad",
        isSynthChord = true,
        midiNote = 57,
        colorKey = PadColorKey.AMBER,
        steps = listOf(
            true, false, false, false, false, false, false, false,
            true, false, false, false, false, false, true, false
        )
    ),
    SequencerTrack(
        id = 1,
        label = "Tape Thump",
        isSynthChord = false,
        padIndex = 4,
        colorKey = PadColorKey.CRIMSON,
        steps = listOf(
            true, false, false, false, false, false, false, false,
            false, false, true, false, false, false, false, false
        )
    ),
    SequencerTrack(
        id = 2,
        label = "Felt Snap",
        isSynthChord = false,
        padIndex = 5,
        colorKey = PadColorKey.SAND,
        steps = listOf(
            false, false, false, false, true, false, false, false,
            false, false, false, false, true, false, false, false
        )
    ),
    SequencerTrack(
        id = 3,
        label = "Rain Static",
        isSynthChord = false,
        padIndex = 6,
        colorKey = PadColorKey.CYAN,
        steps = listOf(
            false, false, true, false, false, false, true, false,
            false, false, true, false, false, false, true, true
        )
    ),
    SequencerTrack(
        id = 4,
        label = "Ghost Bell",
        isSynthChord = false,
        padIndex = 7,
        colorKey = PadColorKey.VIOLET,
        steps = listOf(
            false, false, false, false, false, false, true, false,
            false, false, false, false, false, false, false, false
        )
    )
)

fun midiToNoteName(midi: Int): String {
    val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val note = ((midi % 12) + 12) % 12
    val octave = (midi / 12) - 1
    return "${names[note]}$octave"
}

fun midiToFreq(midi: Int): Float = 440f * 2f.pow((midi - 69) / 12f)
