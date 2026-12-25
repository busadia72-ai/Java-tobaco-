package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.StudioViewModel
import com.example.model.StudioUiState
import com.example.ui.components.AdsrCurveVisualizer
import com.example.ui.components.ModMatrixCard
import com.example.ui.components.PerformanceFxDeck
import com.example.ui.components.RotaryKnob
import com.example.ui.components.Sf2RackCard
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CrimsonScar
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateText
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioChassis
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import kotlinx.coroutines.delay
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun SynthScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val p = state.currentPatch
    val activeOrigin = state.patches.firstOrNull { it.id == state.activePatchId }
    val isCustom = activeOrigin?.isFactory == false

    // Zero-permission SAF picker for huge .sf2 SoundFont files
    val sf2Picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadSf2Uri(uri)
        }
    }

    // Sample live control-rate Mod Matrix activity LEDs at ~10Hz only when values meaningfully move
    val modLevelsState = remember { mutableStateOf(FloatArray(4)) }
    LaunchedEffect(viewModel) {
        val scratch = FloatArray(4)
        var last = FloatArray(4)
        while (true) {
            viewModel.audioEngine.readModSlotLevels(scratch)
            var changed = false
            for (i in 0 until 4) {
                if (kotlin.math.abs(scratch[i] - last[i]) > 0.015f) {
                    changed = true
                    break
                }
            }
            if (changed) {
                last = scratch.copyOf()
                modLevelsState.value = last
            }
            delay(100L)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Patch Header Actions + A/B Compare + Undo/Redo + Fibonacci φ
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = StudioDeck,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, StudioBezel, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = BoneWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "12-voice tail-safe DSP · Slot ${state.activeAbSlot}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateText
                            )
                        }
                        IconButton(
                            onClick = viewModel::resetCurrentPatch,
                            modifier = Modifier.testTag("synth_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.cd_reset_patch),
                                tint = SlateText
                            )
                        }
                        if (isCustom) {
                            IconButton(
                                onClick = viewModel::deleteActiveCustomPatch,
                                modifier = Modifier.testTag("synth_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_patch),
                                    tint = CrimsonScar
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = viewModel::openSaveDialog,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ScarAmber,
                                contentColor = StudioChassis
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("synth_save_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = stringResource(R.string.cd_save_patch),
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text("SAVE", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // A / B compare slots
                        listOf('A', 'B').forEach { slot ->
                            val active = state.activeAbSlot == slot
                            FilterChip(
                                selected = active,
                                onClick = { viewModel.selectAbSlot(slot) },
                                label = {
                                    Text(
                                        text = "$slot",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = StudioDeckElevated,
                                    selectedContainerColor = MistCyan.copy(alpha = 0.24f),
                                    labelColor = SlateText,
                                    selectedLabelColor = MistCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = active,
                                    borderColor = StudioBezel,
                                    selectedBorderColor = MistCyan
                                ),
                                modifier = Modifier.testTag("ab_slot_${slot.lowercase()}_button")
                            )
                        }
                        IconButton(
                            onClick = viewModel::copyCurrentToOtherAbSlot,
                            modifier = Modifier.testTag("ab_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy current patch to other A/B slot",
                                tint = SlateText
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        // Undo / Redo
                        IconButton(
                            onClick = viewModel::undoPatch,
                            enabled = state.canUndo,
                            modifier = Modifier.testTag("undo_patch_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo patch edit",
                                tint = if (state.canUndo) BoneWhite else SlateMuted.copy(alpha = 0.45f)
                            )
                        }
                        IconButton(
                            onClick = viewModel::redoPatch,
                            enabled = state.canRedo,
                            modifier = Modifier.testTag("redo_patch_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo patch edit",
                                tint = if (state.canRedo) BoneWhite else SlateMuted.copy(alpha = 0.45f)
                            )
                        }
                        // Fibonacci golden-ratio timing toggle
                        FilterChip(
                            selected = state.fibonacciTiming,
                            onClick = viewModel::toggleFibonacciTiming,
                            label = {
                                Text(
                                    text = "FIB φ",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioDeckElevated,
                                selectedContainerColor = ScarAmber,
                                labelColor = SlateText,
                                selectedLabelColor = StudioChassis
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.fibonacciTiming,
                                borderColor = StudioBezel,
                                selectedBorderColor = ScarAmber
                            ),
                            modifier = Modifier.testTag("fibonacci_timing_chip")
                        )
                    }
                }
            }
        }

        // Huge-File Disk-Streaming SF2 SoundFont Engine
        item {
            Sf2RackCard(
                sf2State = state.sf2State,
                engineMode = state.engineMode,
                sf2Mix = state.sf2Mix,
                onPickSf2 = { sf2Picker.launch(arrayOf("*/*")) },
                onUnloadSf2 = viewModel::unloadSf2Bank,
                onSelectEngineMode = viewModel::setEngineMode,
                onSelectPreset = viewModel::selectSf2Preset,
                onChangeSf2Mix = viewModel::setSf2Mix
            )
        }

        // FM-1 Inspired Performance FX Pads (Stranger / Six Machines / Offworld)
        item {
            RackModule(title = "PERFORMANCE FX DECK (FM-1 FUSION)", accent = CrimsonScar) {
                PerformanceFxDeck(
                    activeFx = state.activeFx,
                    onToggleFx = viewModel::toggleFx,
                    onSetMomentaryFx = viewModel::setMomentaryFx
                )
            }
        }

        // Control-Rate 4-Slot Modulation Matrix (One-Euro Smoothed)
        item {
            ModMatrixCard(
                slots = state.modSlots,
                liveLevels = modLevelsState.value,
                onCycleSource = viewModel::cycleModSource,
                onCycleTarget = viewModel::cycleModTarget,
                onChangeAmount = viewModel::updateModAmount
            )
        }

        // Section: Problem 6 / Offworld Analogue Character & MPE Config
        item {
            RackModule(title = "ANALOG CHARACTER & MPE", accent = MistCyan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Vintage",
                        value = p.vintageDrift,
                        defaultValue = 0.32f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(vintageDrift = v) } }
                    )
                    RotaryKnob(
                        label = "Spread",
                        value = p.voiceSpread,
                        defaultValue = 0.62f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(voiceSpread = v) } }
                    )
                    RotaryKnob(
                        label = "Poly Mod",
                        value = p.polyMod,
                        defaultValue = 0.20f,
                        accentColor = CrimsonScar,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(polyMod = v) } }
                    )
                    RotaryKnob(
                        label = "Glide",
                        value = p.glide,
                        defaultValue = 0.08f,
                        accentColor = MistCyan,
                        valueFormatter = { "${((0.002f + it.pow(2f) * 0.42f) * 1000).roundToInt()}ms" },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(glide = v) } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "HPF Cut",
                        value = p.hpfCutoff,
                        defaultValue = 0.14f,
                        accentColor = MistCyan,
                        valueFormatter = { "${(24f * 32f.pow(it)).roundToInt()}Hz" },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(hpfCutoff = v) } }
                    )
                    RotaryKnob(
                        label = "Chorus",
                        value = p.chorusMix,
                        defaultValue = 0.42f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(chorusMix = v) } }
                    )
                    RotaryKnob(
                        label = "Rain",
                        value = p.rainLevel,
                        defaultValue = 0.0f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(rainLevel = v) } }
                    )
                    RotaryKnob(
                        label = "MPE Bend",
                        value = ((p.mpeBendSemitones - 1f) / 47f).coerceIn(0f, 1f),
                        defaultValue = 11f / 47f,
                        accentColor = CrimsonScar,
                        valueFormatter = { "±${(1f + it * 47f).roundToInt()}st" },
                        onValueChange = { v ->
                            viewModel.updatePatchParam { it.copy(mpeBendSemitones = (1f + v * 47f).roundToInt().toFloat()) }
                        }
                    )
                }
            }
        }

        // Section: Felt Piano & Unison Pad Layers
        item {
            RackModule(title = "PIANO & PAD LAYERS", accent = ScarAmber) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Piano",
                        value = p.pianoLevel,
                        defaultValue = 0.80f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(pianoLevel = v) } }
                    )
                    RotaryKnob(
                        label = "Pad Bed",
                        value = p.padLevel,
                        defaultValue = 0.76f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(padLevel = v) } }
                    )
                    RotaryKnob(
                        label = "Sub",
                        value = p.subLevel,
                        defaultValue = 0.36f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(subLevel = v) } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Hammer",
                        value = p.hammerClick,
                        defaultValue = 0.46f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(hammerClick = v) } }
                    )
                    RotaryKnob(
                        label = "Detune",
                        value = p.detune,
                        defaultValue = 0.42f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(detune = v) } }
                    )
                    RotaryKnob(
                        label = "Flutter",
                        value = p.flutter,
                        defaultValue = 0.36f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(flutter = v) } }
                    )
                }
            }
        }

        // Section: Scar Grit & Resonant Filter
        item {
            RackModule(title = "SCAR TEXTURE & FILTER", accent = CrimsonScar) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Scar",
                        value = p.scarDrive,
                        defaultValue = 0.34f,
                        accentColor = CrimsonScar,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(scarDrive = v) } }
                    )
                    RotaryKnob(
                        label = "Tape Hiss",
                        value = p.tapeNoise,
                        defaultValue = 0.16f,
                        accentColor = CrimsonScar,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(tapeNoise = v) } }
                    )
                    RotaryKnob(
                        label = "Cutoff",
                        value = p.filterCutoff,
                        defaultValue = 0.56f,
                        accentColor = MistCyan,
                        valueFormatter = {
                            val hz = (140f * 92f.pow(it)).roundToInt()
                            if (hz >= 1000) "${(hz / 100) / 10f}k" else "${hz}Hz"
                        },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(filterCutoff = v) } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Reso",
                        value = p.filterRes,
                        defaultValue = 0.22f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(filterRes = v) } }
                    )
                    RotaryKnob(
                        label = "Env Amt",
                        value = p.filterEnvAmount,
                        defaultValue = 0.38f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(filterEnvAmount = v) } }
                    )
                    RotaryKnob(
                        label = "Master",
                        value = p.masterGain,
                        defaultValue = 0.82f,
                        accentColor = BoneWhite,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(masterGain = v) } }
                    )
                }
            }
        }

        // Section: Amplitude ADSR Envelope with live visualizer
        item {
            RackModule(title = "AMPLITUDE ENVELOPE", accent = ScarAmber) {
                AdsrCurveVisualizer(
                    attack = p.attack,
                    decay = p.decay,
                    sustain = p.sustain,
                    release = p.release,
                    color = ScarAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Attack",
                        value = p.attack,
                        defaultValue = 0.11f,
                        accentColor = ScarAmber,
                        valueFormatter = { fmtSec(0.004f + it.pow(2.1f) * 2.2f) },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(attack = v) } }
                    )
                    RotaryKnob(
                        label = "Decay",
                        value = p.decay,
                        defaultValue = 0.54f,
                        accentColor = ScarAmber,
                        valueFormatter = { fmtSec(0.04f + it.pow(1.8f) * 2.6f) },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(decay = v) } }
                    )
                    RotaryKnob(
                        label = "Sustain",
                        value = p.sustain,
                        defaultValue = 0.66f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(sustain = v) } }
                    )
                    RotaryKnob(
                        label = "Release",
                        value = p.release,
                        defaultValue = 0.78f,
                        accentColor = ScarAmber,
                        valueFormatter = { fmtSec(0.06f + it.pow(1.7f) * 4.4f) },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(release = v) } }
                    )
                }
            }
        }

        // Section: Space FX (Reverb + Tape Delay)
        item {
            RackModule(title = "SPACE & TAPE ECHO", accent = MistCyan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Reverb",
                        value = p.reverbMix,
                        defaultValue = 0.62f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(reverbMix = v) } }
                    )
                    RotaryKnob(
                        label = "Size",
                        value = p.reverbSize,
                        defaultValue = 0.82f,
                        accentColor = MistCyan,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(reverbSize = v) } }
                    )
                    RotaryKnob(
                        label = "Delay",
                        value = p.delayMix,
                        defaultValue = 0.28f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(delayMix = v) } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "Time",
                        value = p.delayTime,
                        defaultValue = 0.46f,
                        accentColor = ScarAmber,
                        valueFormatter = { "${((0.09f + it * 0.66f) * 1000).roundToInt()}ms" },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(delayTime = v) } }
                    )
                    RotaryKnob(
                        label = "Feedback",
                        value = p.delayFeedback,
                        defaultValue = 0.46f,
                        accentColor = ScarAmber,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(delayFeedback = v) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun RackModule(
    title: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioDeck,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(
                    modifier = Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .background(accent, RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = BoneWhite
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

private fun fmtSec(sec: Float): String {
    return if (sec < 1f) "${(sec * 1000).roundToInt()}ms" else "${(sec * 10).roundToInt() / 10f}s"
}
