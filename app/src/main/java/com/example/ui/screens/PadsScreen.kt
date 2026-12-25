package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.runtime.rememberUpdatedState
import com.example.R
import com.example.StudioViewModel
import com.example.model.SamplerPadState
import com.example.model.StudioUiState
import com.example.ui.components.SampleWaveformDisplay
import com.example.ui.components.padColor
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CrimsonScar
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateText
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioBezelBright
import com.example.ui.theme.StudioChassis
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import com.example.ui.theme.StudioWell
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun PadsScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedPad = state.pads.getOrNull(state.selectedPadIndex) ?: state.pads.firstOrNull()

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAudioToSelectedPad(uri)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startRecordingSelectedPad()
        } else {
            viewModel.onMicPermissionDenied()
        }
    }

    // Visual flash clock for tactile pad hit illumination
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(50L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 4x2 MPC MPE Performance Pad Grid
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "MPE PADS · DRAG X: PITCH BEND  ·  DRAG Y: FILTER TIMBRE",
                style = MaterialTheme.typography.labelSmall,
                color = MistCyan.copy(alpha = 0.85f),
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            for (row in 0 until 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (col in 0 until 4) {
                        val idx = row * 4 + col
                        val pad = state.pads.getOrNull(idx)
                        if (pad != null) {
                            PerformancePadTile(
                                pad = pad,
                                isSelected = idx == state.selectedPadIndex,
                                isLit = (nowMs - pad.lastTriggeredAt) < 210L,
                                onTrigger = { timbre -> viewModel.triggerPad(idx, timbreNorm = timbre) },
                                onMpeDrag = { bendSt, timbre -> viewModel.updatePadMpe(idx, bendSt, timbre) },
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(0.95f)
                            )
                        }
                    }
                }
            }
        }

        // Selected Pad Editor & Sample Recorder / Importer
        if (selectedPad != null) {
            val accent = padColor(selectedPad.colorKey)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioDeck,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PAD ${selectedPad.index + 1} · ${selectedPad.name}",
                                style = MaterialTheme.typography.titleMedium,
                                color = BoneWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${selectedPad.subtitle} · ${selectedPad.durationMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateText
                            )
                        }
                        IconButton(
                            onClick = viewModel::resetSelectedPadToFactory,
                            modifier = Modifier.testTag("pad_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Restore default sample",
                                tint = SlateText
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    SampleWaveformDisplay(
                        waveform = selectedPad.waveformPreview,
                        trimStart = selectedPad.trimStart,
                        trimEnd = selectedPad.trimEnd,
                        accentColor = accent,
                        audioEngine = viewModel.audioEngine,
                        padIndex = selectedPad.index,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                    )

                    if (state.isRecordingPad) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "RECORDING LIVE MIC...",
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonScar
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { state.recordingLevel },
                            color = CrimsonScar,
                            trackColor = StudioWell,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Record & Zero-Permission File Import Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (state.isRecordingPad) {
                                    viewModel.stopRecordingPad()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.startRecordingSelectedPad()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isRecordingPad) CrimsonScar else StudioDeckElevated,
                                contentColor = if (state.isRecordingPad) BoneWhite else CrimsonScar
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    1.dp,
                                    CrimsonScar.copy(alpha = if (state.isRecordingPad) 1f else 0.55f),
                                    RoundedCornerShape(10.dp)
                                )
                                .testTag("pad_record_button")
                        ) {
                            Icon(
                                imageVector = if (state.isRecordingPad) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = stringResource(
                                    if (state.isRecordingPad) R.string.cd_stop_record else R.string.cd_record_sample
                                ),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isRecordingPad) "STOP" else "REC MIC",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        Button(
                            onClick = { audioPicker.launch(arrayOf("audio/*")) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioDeckElevated,
                                contentColor = MistCyan
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, MistCyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .testTag("pad_import_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = stringResource(R.string.cd_import_sample),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("IMPORT", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Reverse & Loop Toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedPad.reverse,
                            onClick = {
                                viewModel.updateSelectedPad { it.copy(reverse = !it.reverse) }
                            },
                            label = { Text("REVERSE", style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = stringResource(R.string.cd_reverse_sample),
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioWell,
                                selectedContainerColor = ScarAmber,
                                labelColor = SlateText,
                                selectedLabelColor = StudioChassis,
                                iconColor = SlateText,
                                selectedLeadingIconColor = StudioChassis
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pad_reverse_toggle")
                        )
                        FilterChip(
                            selected = selectedPad.loop,
                            onClick = {
                                viewModel.updateSelectedPad { it.copy(loop = !it.loop) }
                            },
                            label = { Text("LOOP", style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Loop,
                                    contentDescription = stringResource(R.string.cd_loop_sample),
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioWell,
                                selectedContainerColor = MistCyan,
                                labelColor = SlateText,
                                selectedLabelColor = StudioChassis,
                                iconColor = SlateText,
                                selectedLeadingIconColor = StudioChassis
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pad_loop_toggle")
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Trim Range Slider
                    Text(
                        text = "TRIM  ${(selectedPad.trimStart * 100).roundToInt()}% – ${(selectedPad.trimEnd * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateText
                    )
                    RangeSlider(
                        value = selectedPad.trimStart..selectedPad.trimEnd,
                        onValueChange = { range ->
                            val s = range.start.coerceIn(0f, 0.94f)
                            val e = range.endInclusive.coerceIn(s + 0.04f, 1f)
                            viewModel.updateSelectedPad { it.copy(trimStart = s, trimEnd = e) }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = BoneWhite,
                            activeTrackColor = accent,
                            inactiveTrackColor = StudioWell
                        )
                    )

                    // Pitch & Volume Sliders
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val st = selectedPad.pitchSemitones.roundToInt()
                            Text(
                                text = "PITCH  ${if (st > 0) "+$st" else "$st"} st",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateText
                            )
                            Slider(
                                value = selectedPad.pitchSemitones,
                                onValueChange = { v ->
                                    viewModel.updateSelectedPad { it.copy(pitchSemitones = v) }
                                },
                                valueRange = -12f..12f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ScarAmber,
                                    activeTrackColor = ScarAmber,
                                    inactiveTrackColor = StudioWell
                                )
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GAIN  ${(selectedPad.volume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateText
                            )
                            Slider(
                                value = selectedPad.volume,
                                onValueChange = { v ->
                                    viewModel.updateSelectedPad { it.copy(volume = v) }
                                },
                                valueRange = 0f..1.2f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MistCyan,
                                    activeTrackColor = MistCyan,
                                    inactiveTrackColor = StudioWell
                                )
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun PerformancePadTile(
    pad: SamplerPadState,
    isSelected: Boolean,
    isLit: Boolean,
    onTrigger: (timbreNorm: Float) -> Unit,
    onMpeDrag: (bendSt: Float, timbreNorm: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val curTrigger by rememberUpdatedState(onTrigger)
    val curDrag by rememberUpdatedState(onMpeDrag)
    val accent = padColor(pad.colorKey)
    val bgColor by animateColorAsState(
        targetValue = when {
            isLit -> accent.copy(alpha = 0.48f)
            isSelected -> StudioDeckElevated
            else -> StudioDeck
        },
        animationSpec = tween(durationMillis = if (isLit) 40 else 160),
        label = "pad_glow"
    )
    val borderColor = when {
        isLit -> accent
        isSelected -> accent.copy(alpha = 0.85f)
        else -> StudioBezel
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (isSelected || isLit) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .pointerInput(pad.index) {
                awaitPointerEventScope {
                    var activePid: Long? = null
                    var anchorX = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        for (ch in event.changes) {
                            val pid = ch.id.value
                            val timbre = (1f - (ch.position.y / h)).coerceIn(0.10f, 1f)
                            if (ch.pressed) {
                                if (activePid == null) {
                                    activePid = pid
                                    anchorX = ch.position.x
                                    curTrigger(timbre)
                                    ch.consume()
                                } else if (activePid == pid) {
                                    val bendSt = ((ch.position.x - anchorX) / w) * 7f
                                    curDrag(bendSt.coerceIn(-7f, 7f), timbre)
                                    ch.consume()
                                }
                            } else if (activePid == pid) {
                                activePid = null
                            }
                        }
                        if (activePid != null && event.changes.none { it.id.value == activePid && it.pressed }) {
                            activePid = null
                        }
                    }
                }
            }
            .testTag("sampler_pad_${pad.index + 1}")
            .padding(8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "0${pad.index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLit) BoneWhite else accent
                )
                if (pad.isCustomAudio) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(CrimsonScar)
                    )
                }
            }

            // Mini waveform silhouette inside pad
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                val wf = pad.waveformPreview
                if (wf.isNotEmpty()) {
                    val step = wf.size / 18f
                    val barGap = size.width / 18f
                    for (i in 0 until 18) {
                        val sIdx = (i * step).toInt().coerceIn(0, wf.lastIndex)
                        val amp = wf[sIdx] * (size.height * 0.45f)
                        val x = i * barGap + barGap / 2f
                        drawLine(
                            color = if (isLit) BoneWhite else accent.copy(alpha = 0.6f),
                            start = Offset(x, size.height / 2f - amp),
                            end = Offset(x, size.height / 2f + amp),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            Column {
                Text(
                    text = pad.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = BoneWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = pad.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLit) BoneWhite.copy(alpha = 0.85f) else SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
