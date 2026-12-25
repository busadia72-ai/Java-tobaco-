package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.ScarsAudioEngine
import com.example.model.PadColorKey
import com.example.model.midiToNoteName
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CrimsonScar
import com.example.ui.theme.EbonyKeyBottom
import com.example.ui.theme.EbonyKeyPressed
import com.example.ui.theme.EbonyKeyTop
import com.example.ui.theme.IvoryKeyBottom
import com.example.ui.theme.IvoryKeyPressed
import com.example.ui.theme.IvoryKeyTop
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MistCyan
import com.example.ui.theme.PadAmber
import com.example.ui.theme.PadCrimson
import com.example.ui.theme.PadCyan
import com.example.ui.theme.PadSage
import com.example.ui.theme.PadSand
import com.example.ui.theme.PadViolet
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateText
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioBezelBright
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import com.example.ui.theme.StudioWell
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

fun padColor(key: PadColorKey): Color = when (key) {
    PadColorKey.AMBER -> PadAmber
    PadColorKey.CYAN -> PadCyan
    PadColorKey.CRIMSON -> PadCrimson
    PadColorKey.SAND -> PadSand
    PadColorKey.SAGE -> PadSage
    PadColorKey.VIOLET -> PadViolet
}

@Composable
fun RotaryKnob(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Float = 0.5f,
    accentColor: Color = ScarAmber,
    knobSize: Dp = 54.dp,
    valueFormatter: (Float) -> String = { "${(it * 100f).roundToInt()}%" },
    testTag: String = "knob_${label.lowercase().replace(' ', '_')}"
) {
    val currentVal by rememberUpdatedState(value)
    val onChange by rememberUpdatedState(onValueChange)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = "$label knob ${valueFormatter(value)}" }
            .pointerInput(defaultValue) {
                detectTapGestures(onDoubleTap = { onChange(defaultValue) })
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val delta = -dragAmount.y / 190f
                    onChange((currentVal + delta).coerceIn(0f, 1f))
                }
            }
            .padding(vertical = 4.dp, horizontal = 2.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = SlateText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Canvas(modifier = Modifier.size(knobSize)) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            val arcPadding = 5.dp.toPx()
            val arcRadius = radius - arcPadding
            val startAngle = 135f
            val sweepMax = 270f
            val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            // Recessed background arc
            drawArc(
                color = StudioBezel,
                startAngle = startAngle,
                sweepAngle = sweepMax,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Active glowing phosphor arc
            val activeSweep = sweepMax * value.coerceIn(0f, 1f)
            if (activeSweep > 1f) {
                drawArc(
                    color = accentColor.copy(alpha = 0.25f),
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = accentColor,
                    startAngle = startAngle,
                    sweepAngle = activeSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Brushed aluminum inner cap
            val capRadius = radius * 0.64f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF343A47), Color(0xFF191D24), Color(0xFF0E1015)),
                    center = Offset(center.x - capRadius * 0.25f, center.y - capRadius * 0.25f),
                    radius = capRadius * 1.6f
                ),
                radius = capRadius,
                center = center
            )
            drawCircle(
                color = StudioBezelBright.copy(alpha = 0.6f),
                radius = capRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Indicator line
            val angleDeg = startAngle + activeSweep
            val rad = angleDeg * (PI / 180.0)
            val pInner = Offset(
                center.x + (capRadius * 0.25f) * cos(rad).toFloat(),
                center.y + (capRadius * 0.25f) * sin(rad).toFloat()
            )
            val pOuter = Offset(
                center.x + (capRadius * 0.85f) * cos(rad).toFloat(),
                center.y + (capRadius * 0.85f) * sin(rad).toFloat()
            )
            drawLine(
                color = accentColor,
                start = pInner,
                end = pOuter,
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = valueFormatter(value),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp
            ),
            color = BoneWhite,
            maxLines = 1
        )
    }
}

@Composable
fun PhosphorOscilloscope(
    audioEngine: ScarsAudioEngine,
    modifier: Modifier = Modifier,
    traceColor: Color = MistCyan,
    peakColor: Color = ScarAmber,
    contentDesc: String = "Live audio waveform oscilloscope"
) {
    val samples = remember { FloatArray(128) }
    val wavePath = remember { Path() }
    var tick by remember { mutableIntStateOf(0) }
    var peak by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(audioEngine) {
        while (true) {
            audioEngine.readScopeSnapshot(samples)
            peak = audioEngine.currentPeak()
            tick++
            delay(50L) // Smooth 20fps header scope — saves GPU/battery on low-end phones
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioWell)
            .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
            .semantics { contentDescription = contentDesc }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Tick reference forces redraw from audio ring buffer snapshot
            val _frame = tick
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Subtle studio graticule
            drawLine(
                color = StudioBezel.copy(alpha = 0.55f),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.dp.toPx()
            )
            for (g in 1..3) {
                val gx = w * (g / 4f)
                drawLine(
                    color = StudioBezel.copy(alpha = 0.28f),
                    start = Offset(gx, 0f),
                    end = Offset(gx, h),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Build oscilloscope path without allocating
            wavePath.reset()
            val stepX = w / (samples.size - 1).coerceAtLeast(1)
            for (i in samples.indices) {
                val x = i * stepX
                val y = (midY - samples[i] * (h * 0.44f)).coerceIn(2f, h - 2f)
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }

            // Outer phosphor glow
            drawPath(
                path = wavePath,
                color = traceColor.copy(alpha = 0.28f),
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // Crisp trace line
            drawPath(
                path = wavePath,
                color = traceColor,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Peak VU bar along right edge
            val barW = 4.dp.toPx()
            val barH = (h - 8.dp.toPx()) * peak.coerceIn(0f, 1f)
            drawRoundRect(
                color = if (peak > 0.85f) CrimsonScar else peakColor,
                topLeft = Offset(w - barW - 4.dp.toPx(), h - 4.dp.toPx() - barH),
                size = Size(barW, barH.coerceAtLeast(2f)),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }
    }
}

@Composable
fun AdsrCurveVisualizer(
    attack: Float,
    decay: Float,
    sustain: Float,
    release: Float,
    modifier: Modifier = Modifier,
    color: Color = ScarAmber
) {
    val fillPath = remember { Path() }
    val linePath = remember { Path() }
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioWell)
            .border(1.dp, StudioBezel, RoundedCornerShape(10.dp))
    ) {
        val pad = 12.dp.toPx()
        val w = size.width - pad * 2f
        val h = size.height - pad * 2f
        val baseY = pad + h

        val aW = (0.04f + attack * 0.24f) * w
        val dW = (0.05f + decay * 0.24f) * w
        val sW = 0.22f * w
        val rW = (0.06f + release * 0.30f) * w
        val total = (aW + dW + sW + rW).coerceAtLeast(1f)
        val scale = w / total

        val p0x = pad
        val p1x = pad + aW * scale
        val p1y = pad
        val sY = pad + (1f - sustain.coerceIn(0f, 1f)) * h
        val p2x = p1x + dW * scale
        val p3x = p2x + sW * scale
        val p4x = pad + w

        fillPath.reset()
        fillPath.moveTo(p0x, baseY)
        fillPath.lineTo(p1x, p1y)
        fillPath.lineTo(p2x, sY)
        fillPath.lineTo(p3x, sY)
        fillPath.lineTo(p4x, baseY)
        fillPath.close()
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.02f)),
                startY = pad,
                endY = baseY
            )
        )

        linePath.reset()
        linePath.moveTo(p0x, baseY)
        linePath.lineTo(p1x, p1y)
        linePath.lineTo(p2x, sY)
        linePath.lineTo(p3x, sY)
        linePath.lineTo(p4x, baseY)
        drawPath(
            path = linePath,
            color = color,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val outerR = 4.5.dp.toPx()
        val innerR = 3.dp.toPx()
        val c1 = Offset(p1x, p1y)
        val c2 = Offset(p2x, sY)
        val c3 = Offset(p3x, sY)
        drawCircle(color = StudioWell, radius = outerR, center = c1)
        drawCircle(color = color, radius = innerR, center = c1)
        drawCircle(color = StudioWell, radius = outerR, center = c2)
        drawCircle(color = color, radius = innerR, center = c2)
        drawCircle(color = StudioWell, radius = outerR, center = c3)
        drawCircle(color = color, radius = innerR, center = c3)
    }
}

@Composable
fun XyMacroPad(
    xValue: Float,
    yValue: Float,
    onValueChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    contentDesc: String = "XY Modulation Pad"
) {
    val onChange by rememberUpdatedState(onValueChange)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1E222B), StudioWell)
                )
            )
            .border(1.dp, StudioBezelBright, RoundedCornerShape(14.dp))
            .testTag("xy_macro_pad")
            .semantics { contentDescription = contentDesc }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val nx = (offset.x / size.width).coerceIn(0f, 1f)
                    val ny = (1f - offset.y / size.height).coerceIn(0f, 1f)
                    onChange(nx, ny)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                    val ny = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                    onChange(nx, ny)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Grid lines
            for (i in 1..3) {
                val gx = w * i / 4f
                val gy = h * i / 4f
                drawLine(StudioBezel.copy(alpha = 0.45f), Offset(gx, 0f), Offset(gx, h), 1.dp.toPx())
                drawLine(StudioBezel.copy(alpha = 0.45f), Offset(0f, gy), Offset(w, gy), 1.dp.toPx())
            }

            val cx = xValue.coerceIn(0f, 1f) * w
            val cy = (1f - yValue.coerceIn(0f, 1f)) * h

            // Crosshair glow
            drawLine(
                color = MistCyan.copy(alpha = 0.35f),
                start = Offset(cx, 0f),
                end = Offset(cx, h),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = ScarAmber.copy(alpha = 0.35f),
                start = Offset(0f, cy),
                end = Offset(w, cy),
                strokeWidth = 1.dp.toPx()
            )

            // Ambient bloom around puck
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ScarAmber.copy(alpha = 0.48f), MistCyan.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = 38.dp.toPx()
                ),
                radius = 38.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = BoneWhite,
                radius = 8.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = ScarAmber,
                radius = 5.dp.toPx(),
                center = Offset(cx, cy)
            )
        }

        // Corner hardware legends
        Text(
            text = "SCAR + SPACE",
            style = MaterialTheme.typography.labelSmall,
            color = ScarAmber.copy(alpha = 0.8f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        Text(
            text = "TONE →",
            style = MaterialTheme.typography.labelSmall,
            color = MistCyan.copy(alpha = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        Text(
            text = "T:${(xValue * 100).roundToInt()}  S:${(yValue * 100).roundToInt()}",
            style = MaterialTheme.typography.labelSmall,
            color = SlateMuted,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

/**
 * Multi-touch glissando piano keyboard (1 full octave + top C = 8 white keys, 5 black keys).
 * Tracks each pointer independently so users can play polyphonic chords and slide seamlessly.
 */
@Composable
fun PlayablePianoKeyboard(
    baseOctave: Int,
    activeMidiNotes: Set<Int>,
    onNoteOn: (Int) -> Unit,
    onNoteOff: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onMpeSlide: ((midiNote: Int, slideNorm: Float) -> Unit)? = null
) {
    val startMidi = (baseOctave + 1) * 12 // C3 when baseOctave=3 -> 48
    val whiteOffsets = remember { intArrayOf(0, 2, 4, 5, 7, 9, 11, 12) }
    // Black key index sits between white key i and i+1
    val blackSpecs = remember {
        listOf(
            0 to 1,  // C#
            1 to 3,  // D#
            3 to 6,  // F#
            4 to 8,  // G#
            5 to 10  // A#
        )
    }

    val currentStart by rememberUpdatedState(startMidi)
    val currentOnNoteOn by rememberUpdatedState(onNoteOn)
    val currentOnNoteOff by rememberUpdatedState(onNoteOff)
    val currentOnSlide by rememberUpdatedState(onMpeSlide)

    var pressedMap by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioWell)
            .border(1.dp, StudioBezel, RoundedCornerShape(14.dp))
            .padding(4.dp)
            .testTag("piano_keyboard")
    ) {
        val totalW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val totalH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val whiteW = totalW / whiteOffsets.size
        val blackW = whiteW * 0.62f
        val blackH = totalH * 0.60f

        fun hitTestKey(x: Float, y: Float): Int {
            // Check black keys first since they sit above white keys
            if (y <= blackH) {
                for ((afterWhiteIdx, semitone) in blackSpecs) {
                    val centerX = (afterWhiteIdx + 1) * whiteW
                    if (x >= centerX - blackW / 2f && x <= centerX + blackW / 2f) {
                        return currentStart + semitone
                    }
                }
            }
            val whiteIdx = (x / whiteW).toInt().coerceIn(0, whiteOffsets.lastIndex)
            return currentStart + whiteOffsets[whiteIdx]
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val nextMap = pressedMap.toMutableMap()
                            val seenIds = mutableSetOf<Long>()

                            for (change in event.changes) {
                                val id = change.id.value
                                seenIds.add(id)
                                if (change.pressed) {
                                    val midi = hitTestKey(change.position.x, change.position.y)
                                    val slide = (1f - (change.position.y / totalH)).coerceIn(0f, 1f)
                                    val prev = nextMap[id]
                                    if (prev != midi) {
                                        if (prev != null) currentOnNoteOff(prev)
                                        nextMap[id] = midi
                                        currentOnNoteOn(midi)
                                    }
                                    currentOnSlide?.invoke(midi, slide)
                                    change.consume()
                                } else {
                                    val prev = nextMap.remove(id)
                                    if (prev != null) currentOnNoteOff(prev)
                                }
                            }
                            // Clean up cancelled pointers
                            val removed = nextMap.keys.filter { it !in seenIds }
                            for (rid in removed) {
                                val prev = nextMap.remove(rid)
                                if (prev != null) currentOnNoteOff(prev)
                            }
                            pressedMap = nextMap
                        }
                    }
                }
        ) {
            val wW = size.width / whiteOffsets.size
            val gap = 3.dp.toPx()

            // Draw white keys
            for (i in whiteOffsets.indices) {
                val midi = currentStart + whiteOffsets[i]
                val isDown = midi in activeMidiNotes
                val left = i * wW + gap / 2f
                val keyW = wW - gap
                drawRoundRect(
                    brush = if (isDown) {
                        Brush.verticalGradient(listOf(IvoryKeyPressed, ScarAmber))
                    } else {
                        Brush.verticalGradient(listOf(IvoryKeyTop, IvoryKeyBottom))
                    },
                    topLeft = Offset(left, 0f),
                    size = Size(keyW, size.height),
                    cornerRadius = CornerRadius(7.dp.toPx())
                )
                if (isDown) {
                    drawRoundRect(
                        color = BoneWhite.copy(alpha = 0.45f),
                        topLeft = Offset(left, 0f),
                        size = Size(keyW, size.height),
                        cornerRadius = CornerRadius(7.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            // Draw black keys
            val bW = wW * 0.62f
            val bH = size.height * 0.59f
            for ((afterWhiteIdx, semitone) in blackSpecs) {
                val midi = currentStart + semitone
                val isDown = midi in activeMidiNotes
                val centerX = (afterWhiteIdx + 1) * wW
                val left = centerX - bW / 2f
                // Subtle drop shadow
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.52f),
                    topLeft = Offset(left + 2.dp.toPx(), 4.dp.toPx()),
                    size = Size(bW, bH),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
                drawRoundRect(
                    brush = if (isDown) {
                        Brush.verticalGradient(listOf(ScarAmber, EbonyKeyPressed))
                    } else {
                        Brush.verticalGradient(listOf(EbonyKeyTop, EbonyKeyBottom))
                    },
                    topLeft = Offset(left, 0f),
                    size = Size(bW, bH),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
                // Inner bevel highlight
                drawRoundRect(
                    color = if (isDown) BoneWhite.copy(alpha = 0.5f) else StudioBezelBright.copy(alpha = 0.5f),
                    topLeft = Offset(left, 0f),
                    size = Size(bW, bH),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        // Crisp note labels along bottom edge of white keys
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            whiteOffsets.forEach { off ->
                val midi = currentStart + off
                val label = midiToNoteName(midi)
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (midi in activeMidiNotes) Color(0xFF1A120B) else Color(0xFF4F4C46),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
