package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.StudioViewModel
import com.example.model.StudioUiState
import com.example.ui.components.padColor
import com.example.ui.theme.BoneWhite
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

@Composable
fun SequencerScreen(
    state: StudioUiState,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Transport & Tempo Control Bar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudioDeck,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = viewModel::toggleSequencerPlayback,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isPlayingSeq) MistCyan else ScarAmber,
                        contentColor = StudioChassis
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("seq_play_button")
                ) {
                    Icon(
                        imageVector = if (state.isPlayingSeq) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_seq),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (state.isPlayingSeq) "STOP" else "PLAY",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(Modifier.weight(1f))

                // BPM Stepper
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioWell)
                        .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
                ) {
                    IconButton(
                        onClick = { viewModel.adjustBpm(-2) },
                        modifier = Modifier.testTag("bpm_down_button")
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease BPM", tint = BoneWhite)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${state.bpm}",
                            style = MaterialTheme.typography.titleMedium,
                            color = ScarAmber
                        )
                        Text(
                            text = "BPM",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateMuted
                        )
                    }
                    IconButton(
                        onClick = { viewModel.adjustBpm(2) },
                        modifier = Modifier.testTag("bpm_up_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase BPM", tint = BoneWhite)
                    }
                }
            }
        }

        // Pattern Tools Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = viewModel::randomizeSequencer,
                shape = RoundedCornerShape(12.dp),
                color = StudioDeckElevated,
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, StudioBezel, RoundedCornerShape(12.dp))
                    .testTag("seq_randomize_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = stringResource(R.string.cd_randomize_seq),
                        tint = MistCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("AUTO GROOVE", style = MaterialTheme.typography.labelLarge, color = BoneWhite)
                }
            }
            Surface(
                onClick = viewModel::clearSequencer,
                shape = RoundedCornerShape(12.dp),
                color = StudioDeckElevated,
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, StudioBezel, RoundedCornerShape(12.dp))
                    .testTag("seq_clear_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.cd_clear_seq),
                        tint = SlateText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("CLEAR", style = MaterialTheme.typography.labelLarge, color = SlateText)
                }
            }
        }

        // 16-Step Sequencer Grid
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StudioDeck,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "16-STEP GROOVE MATRIX · SCROLL →",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateText
                )
                Spacer(Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    // Track label column (fixed)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.width(86.dp)
                    ) {
                        Spacer(Modifier.height(20.dp))
                        state.tracks.forEach { track ->
                            val color = padColor(track.colorKey)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .height(48.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StudioWell)
                                    .clickable {
                                        if (!track.isSynthChord && track.padIndex in 0..7) {
                                            viewModel.triggerPad(track.padIndex, selectIt = false)
                                        }
                                    }
                                    .padding(horizontal = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(22.dp)
                                        .background(color, RoundedCornerShape(2.dp))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = track.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = BoneWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    // Scrollable 16 steps matrix
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(hScroll),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Beat number ruler
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (s in 0 until 16) {
                                val isBeat = s % 4 == 0
                                val isPlayhead = state.currentStep == s
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(40.dp)
                                        .height(20.dp)
                                ) {
                                    Text(
                                        text = if (isBeat) "${s / 4 + 1}" else "·",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            isPlayhead -> ScarAmber
                                            isBeat -> BoneWhite
                                            else -> SlateMuted
                                        }
                                    )
                                }
                            }
                        }

                        // Tracks
                        state.tracks.forEach { track ->
                            val color = padColor(track.colorKey)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                track.steps.forEachIndexed { stepIdx, isOn ->
                                    val isPlayhead = state.currentStep == stepIdx
                                    val isBeatGroupA = (stepIdx / 4) % 2 == 0
                                    val bg = when {
                                        isOn && isPlayhead -> BoneWhite
                                        isOn -> color
                                        isPlayhead -> StudioBezelBright
                                        isBeatGroupA -> StudioDeckElevated
                                        else -> StudioWell
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .width(40.dp)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bg)
                                            .border(
                                                width = if (isPlayhead) 1.5.dp else 1.dp,
                                                color = when {
                                                    isPlayhead -> ScarAmber
                                                    isOn -> color
                                                    else -> StudioBezel
                                                },
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                viewModel.toggleSequencerStep(track.id, stepIdx)
                                            }
                                            .testTag("seq_step_${track.id}_$stepIdx")
                                    ) {
                                        if (isOn && !isPlayhead) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(StudioChassis.copy(alpha = 0.35f))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Info note explaining chord progression track
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = StudioWell,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, StudioBezel, RoundedCornerShape(12.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(ScarAmber)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Java Tabac Pad sequences live triads in ${state.activeMaqam.nameEn} (${state.activeMaqam.nameAr}) using your active Synth patch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateText
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
