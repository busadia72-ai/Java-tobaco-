package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.example.audio.ScarsAudioEngine
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioWell
import kotlinx.coroutines.delay

@Composable
fun SampleWaveformDisplay(
    waveform: List<Float>,
    trimStart: Float,
    trimEnd: Float,
    accentColor: Color,
    audioEngine: ScarsAudioEngine,
    padIndex: Int,
    modifier: Modifier = Modifier
) {
    var playhead by remember(padIndex) { mutableFloatStateOf(-1f) }
    LaunchedEffect(padIndex, audioEngine) {
        while (true) {
            playhead = audioEngine.getPadPlayhead(padIndex)
            delay(28L)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioWell)
            .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Dimmed out-of-trim regions
            val xStart = trimStart.coerceIn(0f, 1f) * w
            val xEnd = trimEnd.coerceIn(trimStart, 1f) * w

            if (xStart > 1f) {
                drawRect(
                    color = Color.Black.copy(alpha = 0.52f),
                    topLeft = Offset.Zero,
                    size = Size(xStart, h)
                )
            }
            if (xEnd < w - 1f) {
                drawRect(
                    color = Color.Black.copy(alpha = 0.52f),
                    topLeft = Offset(xEnd, 0f),
                    size = Size(w - xEnd, h)
                )
            }

            // Center line
            drawLine(
                color = StudioBezel.copy(alpha = 0.5f),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.dp.toPx()
            )

            // Waveform bars
            if (waveform.isNotEmpty()) {
                val barStep = w / waveform.size
                val barW = (barStep * 0.58f).coerceAtLeast(1.5.dp.toPx())
                for (i in waveform.indices) {
                    val x = i * barStep + barStep / 2f
                    val norm = i.toFloat() / waveform.size
                    val inside = norm in trimStart..trimEnd
                    val amp = waveform[i].coerceIn(0.05f, 1f) * (h * 0.42f)
                    drawLine(
                        color = if (inside) accentColor else accentColor.copy(alpha = 0.25f),
                        start = Offset(x, midY - amp),
                        end = Offset(x, midY + amp),
                        strokeWidth = barW,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Trim markers
            drawLine(BoneWhite.copy(alpha = 0.85f), Offset(xStart, 0f), Offset(xStart, h), 2.dp.toPx())
            drawLine(BoneWhite.copy(alpha = 0.85f), Offset(xEnd, 0f), Offset(xEnd, h), 2.dp.toPx())

            // Live playhead line
            if (playhead in 0f..1f) {
                val px = playhead * w
                drawLine(BoneWhite, Offset(px, 0f), Offset(px, h), 2.2.dp.toPx())
            }
        }
    }
}
