package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.StudioViewModel
import com.example.model.ChordMode
import com.example.model.MaqamLibrary
import com.example.model.PlaySurfaceMode
import com.example.model.SoundEngineMode
import com.example.model.StudioUiState
import com.example.ui.components.MpeGridPad
import com.example.ui.components.PlayablePianoKeyboard
import com.example.ui.components.RotaryKnob
import com.example.ui.components.XyMacroPad
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.ScarAmberDim
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateText
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioChassis
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import com.example.ui.theme.StudioWell
import kotlin.math.roundToInt

@Composable
fun KeysScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val patch = state.currentPatch
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_scars_piano_hero_1798113331479)
    } else null
    val rootMidi = (state.baseOctave + 1) * 12 + state.maqamRootOffset
    val rootLabel = MaqamLibrary.rootNoteLabels.getOrNull(state.maqamRootOffset)?.second ?: "C"
    val sf2Picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.loadSf2Uri(uri)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Compact Hero Card with Surface Mode Toggle (MPE Grid vs Piano Keys)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, StudioBezel, RoundedCornerShape(14.dp))
        ) {
            AsyncImage(
                model = R.drawable.img_scars_piano_hero_1798113331479,
                contentDescription = stringResource(R.string.cd_app_hero),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                StudioChassis.copy(alpha = 0.92f),
                                StudioChassis.copy(alpha = 0.58f),
                                StudioChassis.copy(alpha = 0.80f)
                            )
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(ScarAmber)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${state.activeMaqam.nameEn.uppercase()} · ${state.activeMaqam.nameAr} · $rootLabel${state.baseOctave}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ScarAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = patch.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = BoneWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = patch.tagline,
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Quick Surface Switcher: 4×6 Smart Scale Pads / 4×4 MPE / Classic Piano
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioWell.copy(alpha = 0.86f))
                        .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
                ) {
                    IconButton(
                        onClick = { viewModel.setPlaySurfaceMode(PlaySurfaceMode.SCALE_PADS_24) },
                        modifier = Modifier.testTag("mode_scale_pads_24_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = "4 by 6 smart scale playing pads",
                            tint = if (state.playSurfaceMode == PlaySurfaceMode.SCALE_PADS_24) ScarAmber else SlateMuted
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setPlaySurfaceMode(PlaySurfaceMode.MPE_GRID) },
                        modifier = Modifier.testTag("mode_mpe_grid_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = "4 by 4 MPE playing grid",
                            tint = if (state.playSurfaceMode == PlaySurfaceMode.MPE_GRID) ScarAmber else SlateMuted
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setPlaySurfaceMode(PlaySurfaceMode.PIANO_KEYS) },
                        modifier = Modifier.testTag("mode_piano_keys_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Piano,
                            contentDescription = "Classic piano keyboard",
                            tint = if (state.playSurfaceMode == PlaySurfaceMode.PIANO_KEYS) MistCyan else SlateMuted
                        )
                    }
                }
                IconButton(
                    onClick = viewModel::openSaveDialog,
                    modifier = Modifier.testTag("keys_save_patch_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = stringResource(R.string.cd_save_patch),
                        tint = BoneWhite
                    )
                }
            }
        }

        // Scrollable Patch + Quick SF2 Engine Selector Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Quick SF2 load / active mode chip
            Surface(
                onClick = {
                    if (!state.sf2State.isLoaded) {
                        sf2Picker.launch(arrayOf("*/*"))
                    } else {
                        val next = when (state.engineMode) {
                            SoundEngineMode.SYNTH -> SoundEngineMode.SF2
                            SoundEngineMode.SF2 -> SoundEngineMode.LAYER
                            SoundEngineMode.LAYER -> SoundEngineMode.SYNTH
                        }
                        viewModel.setEngineMode(next)
                    }
                },
                shape = RoundedCornerShape(9.dp),
                color = if (state.engineMode != SoundEngineMode.SYNTH) MistCyan.copy(alpha = 0.24f) else StudioDeckElevated,
                modifier = Modifier
                    .border(
                        width = 1.dp,
                        color = if (state.engineMode != SoundEngineMode.SYNTH) MistCyan else ScarAmber.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(9.dp)
                    )
                    .testTag("keys_sf2_chip")
            ) {
                Text(
                    text = when {
                        state.sf2State.isLoading -> "SF2 ${(state.sf2State.loadProgress * 100).roundToInt()}%"
                        state.sf2State.isLoaded -> "${state.engineMode.label}: ${state.sf2State.activePresetName.take(12)}"
                        else -> "+ SF2"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (state.engineMode != SoundEngineMode.SYNTH) MistCyan else ScarAmber,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
            state.patches.forEach { item ->
                val selected = item.id == state.activePatchId
                Surface(
                    onClick = { viewModel.selectPatch(item) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) ScarAmberDim.copy(alpha = 0.58f) else StudioDeckElevated,
                    modifier = Modifier
                        .border(
                            width = 1.dp,
                            color = if (selected) ScarAmber else StudioBezel,
                            shape = RoundedCornerShape(9.dp)
                        )
                        .testTag("patch_chip_${item.name.lowercase().replace(' ', '_')}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = ScarAmber,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) BoneWhite else SlateText,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Scrollable Maqam / Taboo' (الطبوع والمقامات) Microtonal Scale Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Root key stepper chip
            Surface(
                onClick = { viewModel.cycleMaqamRoot(1) },
                shape = RoundedCornerShape(8.dp),
                color = MistCyan.copy(alpha = 0.16f),
                modifier = Modifier
                    .border(1.dp, MistCyan.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .testTag("maqam_root_chip")
            ) {
                Text(
                    text = "KEY $rootLabel",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MistCyan,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                )
            }
            // Maqam Fingerprint Detect chip (24-bin quarter-tone analyzer)
            Surface(
                onClick = viewModel::analyzeAndApplyMaqam,
                shape = RoundedCornerShape(8.dp),
                color = if (state.recordedNoteCount >= 4) ScarAmber.copy(alpha = 0.18f) else StudioDeckElevated,
                modifier = Modifier
                    .border(
                        1.dp,
                        if (state.recordedNoteCount >= 4) ScarAmber.copy(alpha = 0.7f) else StudioBezel,
                        RoundedCornerShape(8.dp)
                    )
                    .testTag("maqam_detect_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = "Detect Maqam from played notes",
                        tint = if (state.recordedNoteCount >= 4) ScarAmber else SlateMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (state.recordedNoteCount > 0) "DETECT (${state.recordedNoteCount})" else "DETECT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (state.recordedNoteCount >= 4) ScarAmber else SlateText
                    )
                }
            }
            if (state.recordedNoteCount > 0) {
                IconButton(
                    onClick = viewModel::resetFingerprint,
                    modifier = Modifier.testTag("maqam_reset_fingerprint_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset Maqam note fingerprint",
                        tint = SlateText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            MaqamLibrary.all.forEach { maqam ->
                val selected = state.activeMaqam.id == maqam.id
                Surface(
                    onClick = { viewModel.selectMaqam(maqam) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) ScarAmber else StudioDeck,
                    modifier = Modifier
                        .border(
                            width = 1.dp,
                            color = if (selected) ScarAmber else StudioBezel,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .testTag("maqam_chip_${maqam.id}")
                ) {
                    Text(
                        text = "${maqam.nameEn} ${maqam.nameAr}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) StudioChassis else BoneWhite.copy(alpha = 0.88f),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Macro Performance Knobs Row (tucked away on 4x6 pads so all 24 pads stay large & playable)
        if (state.playSurfaceMode != PlaySurfaceMode.SCALE_PADS_24) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = StudioDeck,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, StudioBezel, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RotaryKnob(
                        label = "Scar",
                        value = patch.scarDrive,
                        defaultValue = 0.34f,
                        accentColor = ScarAmber,
                        knobSize = 42.dp,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(scarDrive = v) } }
                    )
                    RotaryKnob(
                        label = "Space",
                        value = patch.reverbMix,
                        defaultValue = 0.62f,
                        accentColor = MistCyan,
                        knobSize = 42.dp,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(reverbMix = v) } }
                    )
                    RotaryKnob(
                        label = "Drift",
                        value = patch.vintageDrift,
                        defaultValue = 0.32f,
                        accentColor = ScarAmber,
                        knobSize = 42.dp,
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(vintageDrift = v) } }
                    )
                    RotaryKnob(
                        label = "Tone",
                        value = patch.filterCutoff,
                        defaultValue = 0.56f,
                        accentColor = MistCyan,
                        knobSize = 42.dp,
                        valueFormatter = {
                            val hz = (140f * Math.pow(92.0, it.toDouble())).roundToInt()
                            if (hz >= 1000) "${(hz / 100) / 10f}k" else "$hz"
                        },
                        onValueChange = { v -> viewModel.updatePatchParam { it.copy(filterCutoff = v) } }
                    )
                }
            }
        }

        // Control Strip: Octave, Hold Latch, and Live MPE Telemetry (or Chord Voicing)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioDeckElevated)
                    .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
            ) {
                IconButton(
                    onClick = { viewModel.shiftOctave(-1) },
                    modifier = Modifier.testTag("octave_down_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_octave_down),
                        tint = BoneWhite
                    )
                }
                Text(
                    text = "C${state.baseOctave}",
                    style = MaterialTheme.typography.labelLarge,
                    color = ScarAmber
                )
                IconButton(
                    onClick = { viewModel.shiftOctave(1) },
                    modifier = Modifier.testTag("octave_up_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_octave_up),
                        tint = BoneWhite
                    )
                }
            }

            FilterChip(
                selected = state.holdEnabled,
                onClick = viewModel::toggleHold,
                label = { Text("HOLD", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Icon(
                        imageVector = if (state.holdEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = stringResource(R.string.cd_hold_toggle),
                        modifier = Modifier.size(15.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = StudioDeckElevated,
                    selectedContainerColor = ScarAmber,
                    labelColor = SlateText,
                    selectedLabelColor = StudioChassis,
                    iconColor = SlateText,
                    selectedLeadingIconColor = StudioChassis
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = state.holdEnabled,
                    borderColor = StudioBezel,
                    selectedBorderColor = ScarAmber
                ),
                modifier = Modifier.testTag("hold_latch_button")
            )

            if (state.playSurfaceMode != PlaySurfaceMode.PIANO_KEYS) {
                val lead = state.activeMpeVoices.firstOrNull()
                Surface(
                    onClick = viewModel::cycleMpeBendRange,
                    shape = RoundedCornerShape(10.dp),
                    color = StudioWell,
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, if (lead != null) MistCyan else StudioBezel, RoundedCornerShape(10.dp))
                        .testTag("mpe_bend_range_chip")
                ) {
                    Text(
                        text = if (lead != null) {
                            val bendSt = lead.pitchBendNorm * patch.mpeBendSemitones
                            "X:${String.format("%+.1f", bendSt)}st  Y:${(lead.slideNorm * 100).roundToInt()}  Z:${(lead.pressureNorm * 100).roundToInt()}"
                        } else {
                            "MPE ±${patch.mpeBendSemitones.roundToInt()}st · TAP"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (lead != null) MistCyan else SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    ChordMode.entries.forEach { mode ->
                        val selected = state.chordMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setChordMode(mode) },
                            label = {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioDeckElevated,
                                selectedContainerColor = MistCyan.copy(alpha = 0.25f),
                                labelColor = SlateText,
                                selectedLabelColor = MistCyan
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = StudioBezel,
                                selectedBorderColor = MistCyan
                            ),
                            modifier = Modifier.testTag("chord_chip_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Main Playable Expressive Instrument Surface
        when (state.playSurfaceMode) {
            PlaySurfaceMode.SCALE_PADS_24 -> {
                MpeGridPad(
                    maqam = state.activeMaqam,
                    rootMidi = rootMidi,
                    mpeBendSemitones = patch.mpeBendSemitones,
                    onMpeNoteOn = viewModel::onMpeNoteOn,
                    onMpeExpression = viewModel::onMpeExpression,
                    onMpeNoteOff = viewModel::onMpeNoteOff,
                    onActiveVoicesChanged = viewModel::onActiveMpeVoicesChanged,
                    cols = 4,
                    rows = 6,
                    rowStep = 4,
                    classicNoteStyle = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 6.dp)
                )
            }
            PlaySurfaceMode.MPE_GRID -> {
                MpeGridPad(
                    maqam = state.activeMaqam,
                    rootMidi = rootMidi,
                    mpeBendSemitones = patch.mpeBendSemitones,
                    onMpeNoteOn = viewModel::onMpeNoteOn,
                    onMpeExpression = viewModel::onMpeExpression,
                    onMpeNoteOff = viewModel::onMpeNoteOff,
                    onActiveVoicesChanged = viewModel::onActiveMpeVoicesChanged,
                    cols = 4,
                    rows = 4,
                    rowStep = 3,
                    classicNoteStyle = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 6.dp)
                )
            }
            PlaySurfaceMode.PIANO_KEYS -> {
                XyMacroPad(
                    xValue = state.xyX,
                    yValue = state.xyY,
                    onValueChange = viewModel::onXyPadDrag,
                    contentDesc = stringResource(R.string.cd_xy_pad),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.55f)
                )
                PlayablePianoKeyboard(
                    baseOctave = state.baseOctave,
                    activeMidiNotes = state.activeMidiNotes,
                    onNoteOn = viewModel::notePressed,
                    onNoteOff = viewModel::noteReleased,
                    onMpeSlide = viewModel::onPianoMpeSlide,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.95f)
                        .padding(bottom = 6.dp)
                )
            }
        }
    }
}
