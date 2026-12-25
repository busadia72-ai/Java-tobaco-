package com.example

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SampleLibrary
import com.example.audio.ScarsAudioEngine
import com.example.audio.Sf2Bank
import com.example.data.StudioDatabase
import com.example.data.SynthPatchEntity
import com.example.model.ChordMode
import com.example.model.FactoryPatches
import com.example.model.MaqamFingerprint
import com.example.model.MaqamLibrary
import com.example.model.MaqamScale
import com.example.model.ModSource
import com.example.model.ModTarget
import com.example.model.MpeVoiceState
import com.example.model.PerformanceFx
import com.example.model.PlaySurfaceMode
import com.example.model.Sf2State
import com.example.model.SoundEngineMode
import com.example.model.StudioTab
import com.example.model.StudioUiState
import com.example.model.SynthPatch
import com.example.model.defaultSequencerTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.ln
import kotlin.random.Random

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    val audioEngine = ScarsAudioEngine()
    private val patchDao = StudioDatabase.getInstance(application).patchDao()

    private val _uiState = MutableStateFlow(
        StudioUiState(
            pads = audioEngine.initialPads
        )
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var sequencerJob: Job? = null
    private var recordingPollJob: Job? = null
    private var bannerJob: Job? = null
    private var telemetryJob: Job? = null
    private var sf2LoadJob: Job? = null
    private var activeSf2Bank: Sf2Bank? = null

    private val maqamFingerprint = MaqamFingerprint()
    private var abSlotA: SynthPatch = FactoryPatches.badlabScars
    private var abSlotB: SynthPatch = FactoryPatches.oudScars
    private val undoStack = ArrayDeque<SynthPatch>()
    private val redoStack = ArrayDeque<SynthPatch>()
    private var lastUndoPushMs = 0L

    init {
        audioEngine.start()
        audioEngine.updatePatch(_uiState.value.currentPatch)
        audioEngine.updatePerformanceFx(_uiState.value.activeFx, _uiState.value.bpm)
        audioEngine.updateModMatrix(_uiState.value.modSlots)

        viewModelScope.launch {
            patchDao.observeAll().collect { entities ->
                val custom = entities.map { it.toDomain() }
                val merged = FactoryPatches.all + custom
                _uiState.update { it.copy(patches = merged) }
            }
        }

        // Poll real DSP engine load & adaptive underrun guard (~4Hz, ultra-lightweight)
        telemetryJob = viewModelScope.launch {
            while (true) {
                delay(240L)
                val load = audioEngine.dspLoadPercent
                val guard = audioEngine.guardActive
                val cur = _uiState.value
                if (cur.dspLoadPercent != load || cur.dspGuardActive != guard) {
                    _uiState.update { it.copy(dspLoadPercent = load, dspGuardActive = guard) }
                }
            }
        }
    }

    override fun onCleared() {
        sequencerJob?.cancel()
        recordingPollJob?.cancel()
        bannerJob?.cancel()
        telemetryJob?.cancel()
        sf2LoadJob?.cancel()
        audioEngine.setSf2Bank(null)
        runCatching { activeSf2Bank?.close() }
        activeSf2Bank = null
        audioEngine.stop()
        super.onCleared()
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setPlaySurfaceMode(mode: PlaySurfaceMode) {
        audioEngine.allNotesOff()
        _uiState.update {
            it.copy(
                playSurfaceMode = mode,
                activeMidiNotes = emptySet(),
                heldMidiNotes = emptySet(),
                activeMpeVoices = emptyList()
            )
        }
    }

    fun selectMaqam(maqam: MaqamScale) {
        _uiState.update { it.copy(activeMaqam = maqam) }
        showBanner("${maqam.nameEn} · ${maqam.nameAr}" + if (maqam.hasQuarterTones) " (Quarter-tone)" else "")
    }

    fun cycleMaqamRoot(delta: Int = 1) {
        _uiState.update { state ->
            val next = ((state.maqamRootOffset + delta) % 12 + 12) % 12
            state.copy(maqamRootOffset = next)
        }
    }

    fun selectMaqamRoot(offset: Int) {
        val safe = ((offset % 12) + 12) % 12
        _uiState.update { it.copy(maqamRootOffset = safe) }
    }

    // ---- Performance FX Controls (FM-1 Inspired) ----

    fun toggleFx(fx: PerformanceFx) {
        _uiState.update { state ->
            val next = state.activeFx.toMutableSet()
            if (fx in next) next.remove(fx) else next.add(fx)
            audioEngine.updatePerformanceFx(next, state.bpm)
            state.copy(activeFx = next)
        }
    }

    fun setMomentaryFx(fx: PerformanceFx, enabled: Boolean) {
        _uiState.update { state ->
            val next = state.activeFx.toMutableSet()
            if (enabled) next.add(fx) else next.remove(fx)
            audioEngine.updatePerformanceFx(next, state.bpm)
            state.copy(activeFx = next)
        }
    }

    fun selectPatch(patch: SynthPatch) {
        pushUndoSnapshot(_uiState.value.currentPatch, force = true)
        saveToActiveAbSlot(patch)
        audioEngine.updatePatch(patch)
        _uiState.update {
            it.copy(
                currentPatch = patch,
                activePatchId = patch.id,
                xyX = patch.filterCutoff,
                xyY = patch.scarDrive,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        showBanner("Loaded ${patch.name}")
    }

    fun updatePatchParam(transform: (SynthPatch) -> SynthPatch) {
        _uiState.update { state ->
            pushUndoSnapshot(state.currentPatch, force = false)
            val updated = transform(state.currentPatch)
            saveToActiveAbSlot(updated)
            audioEngine.updatePatch(updated)
            state.copy(
                currentPatch = updated,
                xyX = updated.filterCutoff,
                xyY = updated.scarDrive,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    fun resetCurrentPatch() {
        val origin = _uiState.value.patches.firstOrNull { it.id == _uiState.value.activePatchId }
            ?: FactoryPatches.badlabScars
        pushUndoSnapshot(_uiState.value.currentPatch, force = true)
        saveToActiveAbSlot(origin)
        audioEngine.updatePatch(origin)
        _uiState.update {
            it.copy(
                currentPatch = origin,
                xyX = origin.filterCutoff,
                xyY = origin.scarDrive,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        showBanner("Reset ${origin.name}")
    }

    // ---- A/B Patch Compare + Undo / Redo ----

    fun selectAbSlot(slot: Char) {
        val normalized = if (slot == 'B') 'B' else 'A'
        if (_uiState.value.activeAbSlot == normalized) return
        saveToActiveAbSlot(_uiState.value.currentPatch)
        val target = if (normalized == 'A') abSlotA else abSlotB
        audioEngine.updatePatch(target)
        _uiState.update {
            it.copy(
                activeAbSlot = normalized,
                currentPatch = target,
                activePatchId = target.id,
                xyX = target.filterCutoff,
                xyY = target.scarDrive
            )
        }
        showBanner("Switched to Slot $normalized (${target.name})")
    }

    fun copyCurrentToOtherAbSlot() {
        val cur = _uiState.value
        val other = if (cur.activeAbSlot == 'A') 'B' else 'A'
        if (other == 'A') abSlotA = cur.currentPatch else abSlotB = cur.currentPatch
        showBanner("Copied Slot ${cur.activeAbSlot} → $other")
    }

    fun undoPatch() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeLast()
        redoStack.addLast(_uiState.value.currentPatch)
        if (redoStack.size > 20) redoStack.removeFirst()
        saveToActiveAbSlot(prev)
        audioEngine.updatePatch(prev)
        _uiState.update {
            it.copy(
                currentPatch = prev,
                activePatchId = prev.id,
                xyX = prev.filterCutoff,
                xyY = prev.scarDrive,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    fun redoPatch() {
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(_uiState.value.currentPatch)
        if (undoStack.size > 20) undoStack.removeFirst()
        saveToActiveAbSlot(next)
        audioEngine.updatePatch(next)
        _uiState.update {
            it.copy(
                currentPatch = next,
                activePatchId = next.id,
                xyX = next.filterCutoff,
                xyY = next.scarDrive,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    private fun saveToActiveAbSlot(patch: SynthPatch) {
        if (_uiState.value.activeAbSlot == 'A') abSlotA = patch else abSlotB = patch
    }

    private fun pushUndoSnapshot(patch: SynthPatch, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastUndoPushMs) < 420L) return
        lastUndoPushMs = now
        undoStack.addLast(patch)
        if (undoStack.size > 20) undoStack.removeFirst()
        redoStack.clear()
    }

    // ---- 4-Slot Modulation Matrix & Fibonacci Timing ----

    fun cycleModSource(slotId: Int) {
        val sources = ModSource.entries
        _uiState.update { state ->
            val updated = state.modSlots.map { slot ->
                if (slot.id == slotId) {
                    val nextIdx = (sources.indexOf(slot.source) + 1) % sources.size
                    slot.copy(source = sources[nextIdx])
                } else slot
            }
            audioEngine.updateModMatrix(updated)
            state.copy(modSlots = updated)
        }
    }

    fun cycleModTarget(slotId: Int) {
        val targets = ModTarget.entries
        _uiState.update { state ->
            val updated = state.modSlots.map { slot ->
                if (slot.id == slotId) {
                    val nextIdx = (targets.indexOf(slot.target) + 1) % targets.size
                    slot.copy(target = targets[nextIdx])
                } else slot
            }
            audioEngine.updateModMatrix(updated)
            state.copy(modSlots = updated)
        }
    }

    fun updateModAmount(slotId: Int, amount: Float) {
        _uiState.update { state ->
            val updated = state.modSlots.map { slot ->
                if (slot.id == slotId) slot.copy(amount = amount.coerceIn(-1f, 1f)) else slot
            }
            audioEngine.updateModMatrix(updated)
            state.copy(modSlots = updated)
        }
    }

    fun toggleFibonacciTiming() {
        val next = !_uiState.value.fibonacciTiming
        audioEngine.setFibonacciTiming(next)
        _uiState.update { it.copy(fibonacciTiming = next) }
        showBanner(if (next) "Fibonacci φ Timing ON (A/D/R + LFO)" else "Linear Timing Mode")
    }

    // ---- Maqam Fingerprint Detection ----

    fun analyzeAndApplyMaqam() {
        val result = maqamFingerprint.analyze()
        if (result == null) {
            showBanner("Play at least 4 notes to detect Maqam")
            return
        }
        val rootName = MaqamLibrary.rootNoteLabels.getOrNull(result.rootOffset)?.second ?: "C"
        _uiState.update {
            it.copy(
                activeMaqam = result.scale,
                maqamRootOffset = result.rootOffset,
                detectedMaqam = result
            )
        }
        showBanner("Detected: ${result.scale.nameEn} ${result.scale.nameAr} on $rootName (${result.confidencePercent}%)")
    }

    fun resetFingerprint() {
        maqamFingerprint.reset()
        _uiState.update { it.copy(detectedMaqam = null, recordedNoteCount = 0) }
        showBanner("Maqam fingerprint cleared")
    }

    fun cycleMpeBendRange() {
        val steps = listOf(2f, 12f, 24f, 48f)
        val cur = _uiState.value.currentPatch.mpeBendSemitones
        val next = steps.firstOrNull { it > cur + 0.5f } ?: steps.first()
        updatePatchParam { it.copy(mpeBendSemitones = next) }
        showBanner("MPE Bend Range: ±${next.toInt()} semitones")
    }

    // ---- Huge-File Streaming SF2 SoundFont Engine ----

    fun loadSf2Uri(uri: Uri) {
        val app = getApplication<Application>()
        sf2LoadJob?.cancel()
        _uiState.update {
            it.copy(
                sf2State = it.sf2State.copy(
                    isLoading = true,
                    loadProgress = 0.05f,
                    statusText = "Opening SF2..."
                )
            )
        }
        sf2LoadJob = viewModelScope.launch {
            try {
                val bank = withContext(Dispatchers.IO) {
                    Sf2Bank.open(app, uri) { progress, text ->
                        _uiState.update { state ->
                            state.copy(
                                sf2State = state.sf2State.copy(
                                    isLoading = true,
                                    loadProgress = progress,
                                    statusText = text
                                )
                            )
                        }
                    }.also { opened ->
                        opened.selectPreset(0)
                        opened.preloadPresetSamples(0)
                    }
                }
                val old = activeSf2Bank
                activeSf2Bank = bank
                audioEngine.setSf2Bank(bank)
                runCatching { old?.close() }

                val nextMode = if (_uiState.value.engineMode == SoundEngineMode.SYNTH) {
                    SoundEngineMode.SF2
                } else {
                    _uiState.value.engineMode
                }
                audioEngine.setEngineMode(nextMode)
                val sizeMb = (bank.fileSizeBytes / (1024L * 1024L)).toInt().coerceAtLeast(1)
                _uiState.update {
                    it.copy(
                        engineMode = nextMode,
                        sf2State = Sf2State(
                            bankName = bank.name,
                            fileSizeMb = sizeMb,
                            cacheUsageMb = bank.cacheUsageMb(),
                            presets = bank.presets,
                            activePresetIndex = 0,
                            isLoading = false,
                            loadProgress = 1f,
                            statusText = "Loaded ${bank.presets.size} presets"
                        )
                    )
                }
                showBanner("SF2 Ready: ${bank.name} (${sizeMb}MB, ${bank.presets.size} presets)")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        sf2State = it.sf2State.copy(
                            isLoading = false,
                            loadProgress = 0f,
                            statusText = e.message?.take(60) ?: "Failed to load SF2"
                        )
                    )
                }
                showBanner("SF2 load failed: ${e.message?.take(42) ?: "Invalid file"}")
            }
        }
    }

    fun selectSf2Preset(presetIndex: Int) {
        val bank = activeSf2Bank ?: return
        val safeIdx = presetIndex.coerceIn(0, (bank.presets.size - 1).coerceAtLeast(0))
        bank.selectPreset(safeIdx)
        val presetName = bank.presets.getOrNull(safeIdx)?.name ?: "Preset"
        _uiState.update {
            it.copy(
                sf2State = it.sf2State.copy(activePresetIndex = safeIdx)
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            bank.preloadPresetSamples(safeIdx)
            _uiState.update {
                it.copy(sf2State = it.sf2State.copy(cacheUsageMb = bank.cacheUsageMb()))
            }
        }
        showBanner("SF2: $presetName")
    }

    fun setEngineMode(mode: SoundEngineMode) {
        if (mode != SoundEngineMode.SYNTH && activeSf2Bank == null) {
            showBanner("Load an .sf2 SoundFont first")
            return
        }
        audioEngine.setEngineMode(mode)
        _uiState.update { it.copy(engineMode = mode) }
        showBanner("Engine: ${mode.label}")
    }

    fun setSf2Mix(mix: Float) {
        val m = mix.coerceIn(0f, 1.2f)
        audioEngine.setSf2Mix(m)
        _uiState.update { it.copy(sf2Mix = m) }
    }

    fun unloadSf2Bank() {
        sf2LoadJob?.cancel()
        audioEngine.setSf2Bank(null)
        audioEngine.setEngineMode(SoundEngineMode.SYNTH)
        runCatching { activeSf2Bank?.close() }
        activeSf2Bank = null
        _uiState.update {
            it.copy(
                engineMode = SoundEngineMode.SYNTH,
                sf2State = Sf2State()
            )
        }
        showBanner("SF2 unloaded · Switched to Synth")
    }

    // ---- Emergency PANIC Mute/Reset ----

    fun panicAll() {
        if (_uiState.value.isPlayingSeq) {
            stopSequencer()
        }
        audioEngine.panic()
        _uiState.update {
            it.copy(
                activeMidiNotes = emptySet(),
                heldMidiNotes = emptySet(),
                activeMpeVoices = emptyList(),
                holdEnabled = false,
                activeFx = emptySet()
            )
        }
        audioEngine.updatePerformanceFx(emptySet(), _uiState.value.bpm)
        showBanner("PANIC: All voices & FX tails cleared")
    }

    fun openSaveDialog() {
        _uiState.update {
            it.copy(
                showSaveDialog = true,
                patchNameInput = "${it.currentPatch.name} Mod"
            )
        }
    }

    fun dismissSaveDialog() {
        _uiState.update { it.copy(showSaveDialog = false) }
    }

    fun updatePatchNameInput(name: String) {
        _uiState.update { it.copy(patchNameInput = name.take(24)) }
    }

    fun saveCustomPatch() {
        val rawName = _uiState.value.patchNameInput.trim()
        if (rawName.isEmpty()) return
        val newPatch = _uiState.value.currentPatch.copy(
            id = "user_${UUID.randomUUID().toString().take(8)}",
            name = rawName,
            tagline = "Custom MPE scarred patch",
            isFactory = false
        )
        viewModelScope.launch {
            patchDao.upsert(SynthPatchEntity.fromDomain(newPatch))
            audioEngine.updatePatch(newPatch)
            _uiState.update {
                it.copy(
                    currentPatch = newPatch,
                    activePatchId = newPatch.id,
                    showSaveDialog = false
                )
            }
            showBanner("Saved $rawName")
        }
    }

    fun deleteActiveCustomPatch() {
        val active = _uiState.value.patches.firstOrNull { it.id == _uiState.value.activePatchId }
        if (active == null || active.isFactory) return
        viewModelScope.launch {
            patchDao.deleteById(active.id)
            selectPatch(FactoryPatches.badlabScars)
            showBanner("Deleted ${active.name}")
        }
    }

    fun shiftOctave(delta: Int) {
        _uiState.update { state ->
            val next = (state.baseOctave + delta).coerceIn(2, 5)
            state.copy(baseOctave = next)
        }
    }

    fun setChordMode(mode: ChordMode) {
        if (_uiState.value.holdEnabled) {
            audioEngine.allNotesOff()
        }
        _uiState.update {
            it.copy(chordMode = mode, heldMidiNotes = emptySet(), activeMidiNotes = emptySet())
        }
    }

    fun toggleHold() {
        val currentlyHeld = _uiState.value.holdEnabled
        if (currentlyHeld) {
            _uiState.value.heldMidiNotes.forEach { audioEngine.noteOff(it) }
            audioEngine.allNotesOff()
            _uiState.update {
                it.copy(holdEnabled = false, heldMidiNotes = emptySet(), activeMidiNotes = emptySet())
            }
        } else {
            _uiState.update {
                it.copy(
                    holdEnabled = true,
                    heldMidiNotes = it.activeMidiNotes
                )
            }
        }
    }

    // ---- True MPE Grid Callbacks ----

    fun onMpeNoteOn(
        voiceKey: Int,
        freqHz: Float,
        velocity: Float,
        slideNorm: Float,
        pressureNorm: Float
    ) {
        audioEngine.noteOnFreq(voiceKey, freqHz, velocity, slideNorm, pressureNorm)
        if (freqHz > 20f) {
            val floatMidi = 69f + 12f * (ln((freqHz / 440f).toDouble()).toFloat() / ln(2.0).toFloat())
            maqamFingerprint.recordFrequency(floatMidi)
            _uiState.update { it.copy(recordedNoteCount = maqamFingerprint.totalNotes) }
        }
    }

    fun onMpeExpression(
        voiceKey: Int,
        bendNorm: Float,
        slideNorm: Float,
        pressureNorm: Float
    ) {
        audioEngine.updateMpeVoice(voiceKey, bendNorm, slideNorm, pressureNorm)
    }

    fun onMpeNoteOff(voiceKey: Int) {
        if (!_uiState.value.holdEnabled) {
            audioEngine.noteOffKey(voiceKey)
        }
    }

    fun onActiveMpeVoicesChanged(voices: List<MpeVoiceState>) {
        _uiState.update { it.copy(activeMpeVoices = voices) }
    }

    // ---- Piano Keyboard + MPE Y-Slide ----

    fun notePressed(rootMidi: Int) {
        val mode = _uiState.value.chordMode
        val notes = mode.intervals.map { (rootMidi + it).coerceIn(24, 96) }
        notes.forEach { maqamFingerprint.recordFrequency(it.toFloat()) }
        if (_uiState.value.holdEnabled) {
            val old = _uiState.value.heldMidiNotes
            old.forEach { if (it !in notes) audioEngine.noteOff(it) }
            notes.forEach { audioEngine.noteOn(it, 0.85f) }
            _uiState.update {
                it.copy(
                    heldMidiNotes = notes.toSet(),
                    activeMidiNotes = notes.toSet(),
                    recordedNoteCount = maqamFingerprint.totalNotes
                )
            }
        } else {
            notes.forEach { audioEngine.noteOn(it, 0.88f) }
            _uiState.update {
                it.copy(
                    activeMidiNotes = it.activeMidiNotes + notes,
                    recordedNoteCount = maqamFingerprint.totalNotes
                )
            }
        }
    }

    fun onPianoMpeSlide(rootMidi: Int, slideNorm: Float) {
        val mode = _uiState.value.chordMode
        mode.intervals.forEach { off ->
            val midi = (rootMidi + off).coerceIn(24, 96)
            audioEngine.updateMpeVoice(midi, 0f, slideNorm, 0.25f + slideNorm * 0.45f)
        }
    }

    fun noteReleased(rootMidi: Int) {
        if (_uiState.value.holdEnabled) return
        val mode = _uiState.value.chordMode
        val notes = mode.intervals.map { (rootMidi + it).coerceIn(24, 96) }
        notes.forEach { audioEngine.noteOff(it) }
        _uiState.update {
            it.copy(activeMidiNotes = it.activeMidiNotes - notes.toSet())
        }
    }

    fun onXyPadDrag(x: Float, y: Float) {
        val cx = x.coerceIn(0f, 1f)
        val cy = y.coerceIn(0f, 1f)
        val reverbBoost = (0.35f + cy * 0.58f).coerceIn(0f, 1f)
        updatePatchParam {
            it.copy(filterCutoff = cx, scarDrive = cy, reverbMix = reverbBoost)
        }
        _uiState.update { it.copy(xyX = cx, xyY = cy) }
    }

    // ---- MPE Sampler Controls ----

    fun triggerPad(padIndex: Int, selectIt: Boolean = true, pitchOffsetSt: Float = 0f, timbreNorm: Float = 0.82f) {
        val pad = _uiState.value.pads.getOrNull(padIndex) ?: return
        audioEngine.triggerPad(pad, pitchOffsetSt, timbreNorm)
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            state.copy(
                selectedPadIndex = if (selectIt) padIndex else state.selectedPadIndex,
                pads = state.pads.map {
                    if (it.index == padIndex) it.copy(lastTriggeredAt = now) else it
                }
            )
        }
    }

    fun updatePadMpe(padIndex: Int, bendSt: Float, timbreNorm: Float) {
        val pad = _uiState.value.pads.getOrNull(padIndex) ?: return
        audioEngine.updatePadMpe(padIndex, pad.pitchSemitones, bendSt, timbreNorm)
    }

    fun selectPad(padIndex: Int) {
        _uiState.update { it.copy(selectedPadIndex = padIndex.coerceIn(0, 7)) }
    }

    fun updateSelectedPad(transform: (com.example.model.SamplerPadState) -> com.example.model.SamplerPadState) {
        _uiState.update { state ->
            val idx = state.selectedPadIndex
            state.copy(
                pads = state.pads.map { if (it.index == idx) transform(it) else it }
            )
        }
    }

    fun startRecordingSelectedPad() {
        val targetIdx = _uiState.value.selectedPadIndex
        _uiState.update { it.copy(isRecordingPad = true, micPermissionDenied = false) }
        recordingPollJob?.cancel()
        recordingPollJob = viewModelScope.launch {
            while (_uiState.value.isRecordingPad) {
                _uiState.update { it.copy(recordingLevel = audioEngine.liveRecordLevel) }
                delay(40L)
            }
        }
        audioEngine.startMicRecording(targetIdx) { buffer, preview ->
            recordingPollJob?.cancel()
            viewModelScope.launch {
                if (buffer != null) {
                    _uiState.update { state ->
                        state.copy(
                            isRecordingPad = false,
                            recordingLevel = 0f,
                            pads = state.pads.map {
                                if (it.index == targetIdx) {
                                    it.copy(
                                        name = "Mic ${targetIdx + 1}",
                                        subtitle = "Live Recording",
                                        isCustomAudio = true,
                                        durationMs = buffer.durationMs,
                                        trimStart = 0f,
                                        trimEnd = 1f,
                                        waveformPreview = preview
                                    )
                                } else it
                            }
                        )
                    }
                    showBanner("Recorded ${(buffer.durationMs / 100f).toInt() / 10f}s to Pad ${targetIdx + 1}")
                } else {
                    _uiState.update { it.copy(isRecordingPad = false, recordingLevel = 0f) }
                    showBanner("Mic recording failed or too short")
                }
            }
        }
    }

    fun stopRecordingPad() {
        audioEngine.stopMicRecording()
    }

    fun onMicPermissionDenied() {
        _uiState.update { it.copy(micPermissionDenied = true) }
        showBanner("Microphone permission needed to record pads")
    }

    fun importAudioToSelectedPad(uri: Uri) {
        val targetIdx = _uiState.value.selectedPadIndex
        val app = getApplication<Application>()
        showBanner("Decoding audio file...")
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val decoded = SampleLibrary.decodeUriToSample(app, uri)
                if (decoded != null) {
                    val preview = SampleLibrary.buildWaveformPreview(decoded.samples)
                    val displayName = resolveDisplayName(app, uri).take(14)
                    Triple(decoded, preview, displayName)
                } else null
            }
            if (result != null) {
                val (buf, preview, name) = result
                audioEngine.setPadBuffer(targetIdx, buf)
                _uiState.update { state ->
                    state.copy(
                        pads = state.pads.map {
                            if (it.index == targetIdx) {
                                it.copy(
                                    name = name.ifBlank { "Import ${targetIdx + 1}" },
                                    subtitle = "Imported Audio",
                                    isCustomAudio = true,
                                    durationMs = buf.durationMs,
                                    trimStart = 0f,
                                    trimEnd = 1f,
                                    waveformPreview = preview
                                )
                            } else it
                        }
                    )
                }
                showBanner("Loaded sample into Pad ${targetIdx + 1}")
            } else {
                showBanner("Unsupported audio file format")
            }
        }
    }

    fun resetSelectedPadToFactory() {
        val idx = _uiState.value.selectedPadIndex
        val (buffers, states) = SampleLibrary.createFactoryPads()
        audioEngine.setPadBuffer(idx, buffers[idx])
        _uiState.update { state ->
            state.copy(
                pads = state.pads.map { if (it.index == idx) states[idx] else it }
            )
        }
        showBanner("Restored ${states[idx].name}")
    }

    // ---- Sequencer Controls ----

    fun toggleSequencerPlayback() {
        if (_uiState.value.isPlayingSeq) {
            stopSequencer()
        } else {
            startSequencer()
        }
    }

    private fun startSequencer() {
        sequencerJob?.cancel()
        _uiState.update { it.copy(isPlayingSeq = true, currentStep = -1) }
        sequencerJob = viewModelScope.launch {
            var step = 0
            while (true) {
                val state = _uiState.value
                if (!state.isPlayingSeq) break
                val stepMs = (60_000L / state.bpm.coerceIn(50, 180) / 4L).coerceAtLeast(60L)
                _uiState.update { it.copy(currentStep = step) }

                for (track in state.tracks) {
                    if (track.steps.getOrNull(step) == true) {
                        if (track.isSynthChord) {
                            // Plays chords quantized to the active Maqam/Taboo' progression!
                            val maqam = state.activeMaqam
                            val rootMidi = (state.baseOctave + 1) * 12 + state.maqamRootOffset
                            val barDeg = when (step / 4) {
                                0 -> 0
                                1 -> 3
                                2 -> 5
                                else -> 4
                            }
                            val degs = listOf(barDeg, barDeg + 2, barDeg + 4)
                            val keys = degs.map { 2000 + it }
                            degs.forEachIndexed { idx, deg ->
                                val f = maqam.frequencyForDegree(rootMidi, deg)
                                audioEngine.noteOnFreq(keys[idx], f, 0.56f, 0.52f, 0.3f)
                            }
                            viewModelScope.launch {
                                delay(stepMs * 3L)
                                keys.forEach { audioEngine.noteOffKey(it) }
                            }
                        } else if (track.padIndex in 0..7) {
                            triggerPad(track.padIndex, selectIt = false)
                        }
                    }
                }
                step = (step + 1) % 16
                delay(stepMs)
            }
        }
    }

    private fun stopSequencer() {
        sequencerJob?.cancel()
        sequencerJob = null
        audioEngine.allNotesOff()
        _uiState.update { it.copy(isPlayingSeq = false, currentStep = -1) }
    }

    fun toggleSequencerStep(trackId: Int, stepIdx: Int) {
        _uiState.update { state ->
            state.copy(
                tracks = state.tracks.map { track ->
                    if (track.id == trackId) {
                        val next = track.steps.toMutableList()
                        if (stepIdx in next.indices) next[stepIdx] = !next[stepIdx]
                        track.copy(steps = next)
                    } else track
                }
            )
        }
    }

    fun adjustBpm(delta: Int) {
        _uiState.update { state ->
            val nextBpm = (state.bpm + delta).coerceIn(55, 165)
            audioEngine.updatePerformanceFx(state.activeFx, nextBpm)
            state.copy(bpm = nextBpm)
        }
    }

    fun clearSequencer() {
        _uiState.update { state ->
            state.copy(
                tracks = state.tracks.map { it.copy(steps = List(16) { false }) }
            )
        }
        showBanner("Pattern cleared")
    }

    fun randomizeSequencer() {
        val rng = Random(System.currentTimeMillis())
        _uiState.update { state ->
            val nextTracks = state.tracks.map { track ->
                val density = when {
                    track.isSynthChord -> 0.19f
                    track.padIndex == 4 -> 0.22f
                    track.padIndex == 5 -> 0.16f
                    track.padIndex == 6 -> 0.35f
                    else -> 0.14f
                }
                val steps = List(16) { i ->
                    if (track.isSynthChord && i == 0) true
                    else if (track.padIndex == 5 && (i == 4 || i == 12)) true
                    else rng.nextFloat() < density
                }
                track.copy(steps = steps)
            }
            state.copy(tracks = nextTracks)
        }
        showBanner("Generated Maqam groove")
    }

    private fun resolveDisplayName(app: Application, uri: Uri): String {
        return try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.substringBeforeLast('.') ?: "Sample"
                    } else "Sample"
                } ?: "Sample"
        } catch (_: Exception) {
            "Sample"
        }
    }

    private fun showBanner(message: String) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { if (it.statusBanner == message) it.copy(statusBanner = null) else it }
        }
    }
}
