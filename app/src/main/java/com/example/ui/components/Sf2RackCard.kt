package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Sf2State
import com.example.model.SoundEngineMode
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CrimsonScar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateText
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioChassis
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import com.example.ui.theme.StudioWell
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Hardware SF2 SoundFont 2 Streaming Engine Card.
 * Supports huge .sf2 files (50MB, 200MB, 1GB+) via random-access FileChannel + 48MB LRU cache.
 */
@Composable
fun Sf2RackCard(
    sf2State: Sf2State,
    engineMode: SoundEngineMode,
    sf2Mix: Float,
    onPickSf2: () -> Unit,
    onUnloadSf2: () -> Unit,
    onSelectEngineMode: (SoundEngineMode) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onChangeSf2Mix: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioDeck)
            .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("sf2_rack_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header + Load / Unload
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = ScarAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (sf2State.isLoaded) sf2State.bankName else "SF2 STREAMING ENGINE",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = BoneWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (sf2State.isLoaded) {
                        "${sf2State.fileSizeMb}MB disk · ${String.format(Locale.US, "%.1f", sf2State.cacheUsageMb)}/48MB RAM · ${sf2State.presets.size} presets"
                    } else {
                        sf2State.statusText
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp
                    ),
                    color = if (sf2State.isLoaded) MistCyan else SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (sf2State.isLoaded) {
                IconButton(
                    onClick = onUnloadSf2,
                    modifier = Modifier.testTag("sf2_unload_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Unload SF2 bank",
                        tint = CrimsonScar
                    )
                }
            }
            Button(
                onClick = onPickSf2,
                enabled = !sf2State.isLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScarAmber,
                    contentColor = StudioChassis
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("sf2_load_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = "Load SoundFont 2 file",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (sf2State.isLoaded) "SWAP" else "LOAD SF2",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        // Streaming progress bar
        if (sf2State.isLoading) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = sf2State.statusText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = ScarAmber
                    )
                )
                LinearProgressIndicator(
                    progress = { sf2State.loadProgress.coerceIn(0.05f, 1f) },
                    color = ScarAmber,
                    trackColor = StudioWell,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }

        // Unified Engine Mode selector (SYNTH / SF2 / LAYER)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SoundEngineMode.entries.forEach { mode ->
                val selected = engineMode == mode
                val enabled = mode == SoundEngineMode.SYNTH || sf2State.isLoaded
                FilterChip(
                    selected = selected,
                    onClick = { onSelectEngineMode(mode) },
                    enabled = enabled,
                    label = {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = StudioWell,
                        selectedContainerColor = when (mode) {
                            SoundEngineMode.SYNTH -> ScarAmber
                            SoundEngineMode.SF2 -> MistCyan
                            SoundEngineMode.LAYER -> CrimsonScar
                        },
                        labelColor = SlateText,
                        selectedLabelColor = StudioChassis,
                        disabledLabelColor = SlateMuted.copy(alpha = 0.4f)
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = enabled,
                        selected = selected,
                        borderColor = StudioBezel,
                        selectedBorderColor = BoneWhite.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("engine_mode_${mode.name.lowercase()}")
                )
            }
        }

        // Active Preset Selector & SF2 Mix Slider
        if (sf2State.isLoaded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioWell)
                    .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        val prev = (sf2State.activePresetIndex - 1 + sf2State.presets.size) % sf2State.presets.size
                        onSelectPreset(prev)
                    },
                    modifier = Modifier.testTag("sf2_prev_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous SF2 preset",
                        tint = BoneWhite
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val cur = sf2State.presets.getOrNull(sf2State.activePresetIndex)
                    Text(
                        text = cur?.name ?: "—",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = ScarAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (cur != null) {
                        Text(
                            text = "B${cur.bank.toString().padStart(3, '0')} · P${cur.program.toString().padStart(3, '0')} · ${cur.zoneCount} zones",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp
                            ),
                            color = SlateMuted
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val next = (sf2State.activePresetIndex + 1) % sf2State.presets.size
                        onSelectPreset(next)
                    },
                    modifier = Modifier.testTag("sf2_next_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowRight,
                        contentDescription = "Next SF2 preset",
                        tint = BoneWhite
                    )
                }
            }

            // Horizontal quick preset strip (first 40 presets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sf2State.presets.take(40).forEach { p ->
                    val selected = p.index == sf2State.activePresetIndex
                    Surface(
                        onClick = { onSelectPreset(p.index) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MistCyan.copy(alpha = 0.22f) else StudioDeckElevated,
                        modifier = Modifier.border(
                            1.dp,
                            if (selected) MistCyan else StudioBezel,
                            RoundedCornerShape(8.dp)
                        )
                    ) {
                        Text(
                            text = "${p.program}:${p.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MistCyan else SlateText,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "SF2 MIX",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = SlateText
                    )
                )
                Slider(
                    value = sf2Mix,
                    onValueChange = onChangeSf2Mix,
                    valueRange = 0f..1.2f,
                    colors = SliderDefaults.colors(
                        thumbColor = MistCyan,
                        activeTrackColor = MistCyan,
                        inactiveTrackColor = StudioWell
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sf2_mix_slider")
                )
                Text(
                    text = "${(sf2Mix * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = BoneWhite
                    ),
                    modifier = Modifier.width(38.dp)
                )
            }
        }
    }
}
