package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ModSlot
import com.example.model.ModSource
import com.example.model.ModTarget
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioWell
import java.util.Locale
import kotlin.math.abs

/**
 * Compact 4-slot real-time Modulation Matrix card (control-rate ~86Hz, One-Euro smoothed).
 * Tap source or target chips to cycle routing; drag slider for bipolar depth (-100%..+100%).
 */
@Composable
fun ModMatrixCard(
    slots: List<ModSlot>,
    liveLevels: FloatArray,
    onCycleSource: (slotId: Int) -> Unit,
    onCycleTarget: (slotId: Int) -> Unit,
    onChangeAmount: (slotId: Int, amount: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioDeck)
            .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("mod_matrix_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MOD MATRIX · 1€ SMOOTH",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MistCyan,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = "4 SLOTS · 86Hz",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = SlateMuted,
                    fontSize = 10.sp
                )
            )
        }

        slots.forEachIndexed { idx, slot ->
            val level = liveLevels.getOrElse(idx) { 0f }.coerceIn(0f, 1f)
            val isActive = slot.source != ModSource.OFF &&
                slot.target != ModTarget.OFF &&
                abs(slot.amount) >= 0.01f

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioWell)
                    .border(
                        width = 1.dp,
                        color = if (isActive) StudioBezel else StudioBezel.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Live activity LED dot
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) {
                                ScarAmber.copy(alpha = (0.28f + level * 0.72f).coerceIn(0f, 1f))
                            } else {
                                StudioBezel
                            }
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))

                // Source chip (48dp touch height)
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .width(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onCycleSource(slot.id) }
                        .testTag("mod_slot_${slot.id}_source")
                        .semantics { contentDescription = "Slot ${slot.id + 1} source ${slot.source.label}, tap to cycle" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (slot.source == ModSource.OFF) StudioDeck else ScarAmber.copy(alpha = 0.16f))
                            .border(
                                1.dp,
                                if (slot.source == ModSource.OFF) StudioBezel else ScarAmber.copy(alpha = 0.65f),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = slot.source.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (slot.source == ModSource.OFF) SlateMuted else ScarAmber
                            )
                        )
                    }
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = SlateMuted,
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .size(14.dp)
                )

                // Target chip (48dp touch height)
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .width(62.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onCycleTarget(slot.id) }
                        .testTag("mod_slot_${slot.id}_target")
                        .semantics { contentDescription = "Slot ${slot.id + 1} target ${slot.target.label}, tap to cycle" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (slot.target == ModTarget.OFF) StudioDeck else MistCyan.copy(alpha = 0.15f))
                            .border(
                                1.dp,
                                if (slot.target == ModTarget.OFF) StudioBezel else MistCyan.copy(alpha = 0.65f),
                                RoundedCornerShape(6.dp)
                            )
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = slot.target.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (slot.target == ModTarget.OFF) SlateMuted else MistCyan
                            )
                        )
                    }
                }

                Slider(
                    value = slot.amount,
                    onValueChange = { onChangeAmount(slot.id, it) },
                    valueRange = -1f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = if (isActive) BoneWhite else SlateMuted,
                        activeTrackColor = if (slot.amount >= 0f) ScarAmber else MistCyan,
                        inactiveTrackColor = StudioBezel
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .testTag("mod_slot_${slot.id}_amount")
                )

                Text(
                    text = String.format(Locale.US, "%+.0f", slot.amount * 100f),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = if (isActive) BoneWhite else SlateMuted
                    ),
                    modifier = Modifier.width(30.dp)
                )
            }
        }
    }
}
