package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.PerformanceFx
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CrimsonScar
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated

/**
 * 4x2 FM-1 inspired Live Performance FX Deck (STRANGER SYNTH / SIX MACHINES / OFFWORLD).
 * Latchable FX toggle cleanly; momentary FX (TAPE STOP, ECHO THROW) engage while held!
 */
@Composable
fun PerformanceFxDeck(
    activeFx: Set<PerformanceFx>,
    onToggleFx: (PerformanceFx) -> Unit,
    onSetMomentaryFx: (PerformanceFx, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val all = PerformanceFx.entries
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (row in 0 until 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (col in 0 until 4) {
                    val fx = all[row * 4 + col]
                    val isActive = fx in activeFx
                    val accent = when (fx) {
                        PerformanceFx.TAPE_STOP, PerformanceFx.VHS -> CrimsonScar
                        PerformanceFx.FREEZE, PerformanceFx.RAIN, PerformanceFx.ECHO_THROW -> MistCyan
                        else -> ScarAmber
                    }

                    val bg by animateColorAsState(
                        targetValue = if (isActive) accent.copy(alpha = 0.28f) else StudioDeckElevated,
                        animationSpec = tween(90),
                        label = "fx_bg"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .border(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) accent else StudioBezel,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .testTag("fx_pad_${fx.name.lowercase()}")
                            .pointerInput(fx) {
                                detectTapGestures(
                                    onPress = {
                                        if (fx.isLatchable) {
                                            onToggleFx(fx)
                                        } else {
                                            onSetMomentaryFx(fx, true)
                                            tryAwaitRelease()
                                            onSetMomentaryFx(fx, false)
                                        }
                                    }
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isActive) accent else StudioBezel)
                                )
                                Text(
                                    text = if (fx.isLatchable) "LATCH" else "HOLD",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive) accent else SlateMuted
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = fx.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isActive) BoneWhite else BoneWhite.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = fx.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) accent else SlateMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
