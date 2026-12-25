package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.OneEuroFilter
import com.example.model.MaqamScale
import com.example.model.MpeVoiceState
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import com.example.ui.theme.StudioWell
import java.util.Locale
import kotlin.math.abs

private data class ActiveFingerTrack(
    val pointerId: Long,
    val voiceKey: Int,
    val degreeIndex: Int,
    val anchorX: Float,
    val anchorY: Float,
    val curX: Float,
    val curY: Float,
    val bendNorm: Float,
    val slideNorm: Float,
    val pressureNorm: Float
)

private class FingerFilterBank {
    val bend = OneEuroFilter(beta = 1.15f, minCutoff = 1.4f)
    val slide = OneEuroFilter(beta = 0.85f, minCutoff = 1.2f)
    val pressure = OneEuroFilter(beta = 0.65f, minCutoff = 1.0f)

    fun reset() {
        bend.reset()
        slide.reset()
        pressure.reset()
    }
}

/**
 * Tactile 4x4 isomorphic MPE Playing Grid (مربعات العزف بنظام MPE) tuned to any Arabic/Maghrebi Maqam.
 * Every finger has its own OneEuroFilter trio to kill micro-jitter while preserving ultra-fast slide response:
 * - X horizontal slide -> continuous microtonal Pitch Bend (±2 / ±12 / ±24 / ±48 st)
 * - Y vertical position -> per-voice Filter Cutoff / CC74 Timbre
 * - Touch pressure (or vertical gesture energy) -> Polyphonic Aftertouch vibrato & pad bloom
 */
@Composable
fun MpeGridPad(
    maqam: MaqamScale,
    rootMidi: Int,
    mpeBendSemitones: Float,
    onMpeNoteOn: (voiceKey: Int, freqHz: Float, velocity: Float, slideNorm: Float, pressureNorm: Float) -> Unit,
    onMpeExpression: (voiceKey: Int, bendNorm: Float, slideNorm: Float, pressureNorm: Float) -> Unit,
    onMpeNoteOff: (voiceKey: Int) -> Unit,
    onActiveVoicesChanged: (List<MpeVoiceState>) -> Unit,
    modifier: Modifier = Modifier,
    cols: Int = 4,
    rows: Int = 4,
    rowStep: Int = 3,
    classicNoteStyle: Boolean = false
) {

    val curMaqam by rememberUpdatedState(maqam)
    val curRoot by rememberUpdatedState(rootMidi)
    val curBendRange by rememberUpdatedState(mpeBendSemitones)
    val curOnNoteOn by rememberUpdatedState(onMpeNoteOn)
    val curOnExpr by rememberUpdatedState(onMpeExpression)
    val curOnNoteOff by rememberUpdatedState(onMpeNoteOff)
    val curOnVoices by rememberUpdatedState(onActiveVoicesChanged)

    var fingers by remember { mutableStateOf<Map<Long, ActiveFingerTrack>>(emptyMap()) }
    val filterBanks = remember { mutableMapOf<Long, FingerFilterBank>() }
    val textMeasurer = rememberTextMeasurer()
    val lastEmitMsRef = remember { longArrayOf(0L) }

    val badgeStyle = remember {
        TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = BoneWhite
        )
    }
    val subStyle = remember {
        TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 9.sp,
            color = SlateMuted
        )
    }
    val bendReadoutStyle = remember {
        TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            color = BoneWhite
        )
    }

    // Pre-measure static cell labels per maqam/root/mode so fast slides cause zero font-layout overhead
    val noteNames12 = remember { arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B") }
    val cachedLabels = remember(maqam.id, rootMidi, cols, rows, rowStep, classicNoteStyle) {
        val len = maqam.centsOffsets.size.coerceAtLeast(1)
        Array(rows) { r ->
            Array(cols) { c ->
                val deg = ((rows - 1) - r) * rowStep + c
                val isTonic = maqam.isTonic(deg)
                val isAnchor = maqam.isFifthOrFourth(deg)
                val badgeRaw = maqam.badgeForDegree(deg)
                val hasQuarter = badgeRaw.contains("½")

                val floatMidi = maqam.floatMidiForDegree(rootMidi, deg)
                val nearestMidi = kotlin.math.round(floatMidi).toInt()
                val pc = ((nearestMidi % 12) + 12) % 12
                val octNum = (nearestMidi / 12) - 1
                val centsDiff = (floatMidi - nearestMidi) * 100f
                val microSuffix = when {
                    centsDiff > 25f -> "½♯"
                    centsDiff < -25f -> "½♭"
                    else -> ""
                }
                val noteLabel = "${noteNames12[pc]}$microSuffix$octNum"

                val mainTxt = if (classicNoteStyle) noteLabel else badgeRaw
                val octTxt = if (classicNoteStyle) {
                    if (isTonic) "ROOT" else ""
                } else {
                    "O${(deg / len) + 1}"
                }
                val subTxt = when {
                    classicNoteStyle && microSuffix.isNotEmpty() -> "¼ تون"
                    classicNoteStyle -> ""
                    hasQuarter -> "¼ تون"
                    isTonic -> "ROOT"
                    isAnchor -> "ANCH"
                    else -> "${deg + 1}"
                }

                val mainColor = when {
                    classicNoteStyle && isTonic -> StudioWell
                    isTonic -> ScarAmber
                    hasQuarter || microSuffix.isNotEmpty() -> ScarAmber.copy(alpha = 0.94f)
                    classicNoteStyle -> BoneWhite.copy(alpha = 0.92f)
                    isAnchor -> MistCyan
                    else -> BoneWhite.copy(alpha = 0.90f)
                }

                Triple(
                    textMeasurer.measure(
                        octTxt,
                        style = subStyle.copy(
                            color = if (classicNoteStyle && isTonic) StudioWell.copy(alpha = 0.72f)
                            else if (isTonic) ScarAmber.copy(alpha = 0.85f)
                            else SlateMuted.copy(alpha = 0.72f)
                        )
                    ),
                    textMeasurer.measure(
                        mainTxt,
                        style = badgeStyle.copy(
                            fontSize = if (classicNoteStyle) 15.sp else 13.sp,
                            fontWeight = if (classicNoteStyle) FontWeight.Bold else FontWeight.SemiBold,
                            color = mainColor
                        )
                    ),
                    textMeasurer.measure(
                        subTxt,
                        style = subStyle.copy(
                            color = when {
                                classicNoteStyle && isTonic -> StudioWell.copy(alpha = 0.78f)
                                hasQuarter || microSuffix.isNotEmpty() -> ScarAmber.copy(alpha = 0.88f)
                                isTonic -> ScarAmber
                                isAnchor -> MistCyan.copy(alpha = 0.82f)
                                else -> SlateMuted
                            }
                        )
                    )
                )
            }
        }
    }

    fun emitVoices(map: Map<Long, ActiveFingerTrack>) {
        curOnVoices(
            map.values.map { f ->
                MpeVoiceState(
                    pointerId = f.pointerId,
                    voiceKey = f.voiceKey,
                    label = curMaqam.badgeForDegree(f.degreeIndex),
                    pitchBendNorm = f.bendNorm,
                    slideNorm = f.slideNorm,
                    pressureNorm = f.pressureNorm,
                    screenX = f.curX,
                    screenY = f.curY
                )
            }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioWell)
            .border(1.dp, StudioBezel, RoundedCornerShape(16.dp))
            .padding(6.dp)
            .testTag("mpe_grid_pad")
            .semantics {
                contentDescription = "MPE $cols by $rows playing squares tuned to ${maqam.nameEn} maqam with per-finger smoothed pitch bend, timbre slide, and pressure"
            }
    ) {
        val totalW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val totalH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val cellW = totalW / cols
        val cellH = totalH / rows

        fun degreeAt(col: Int, visualRow: Int): Int {
            val musicalRow = (rows - 1) - visualRow
            return musicalRow * rowStep + col
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val nowSec = System.nanoTime() / 1_000_000_000.0
                                val next = fingers.toMutableMap()
                                val seen = mutableSetOf<Long>()
                                var changed = false

                                for (change in event.changes) {
                                    val pid = change.id.value
                                    seen.add(pid)

                                    if (change.pressed) {
                                        val px = change.position.x.coerceIn(0f, totalW)
                                        val py = change.position.y.coerceIn(0f, totalH)
                                        val rawPressure = change.pressure.coerceIn(0f, 1f)
                                        val rawSlide = (1f - (py / totalH)).coerceIn(0f, 1f)

                                        val existing = next[pid]
                                        if (existing == null) {
                                            val c = (px / cellW).toInt().coerceIn(0, cols - 1)
                                            val r = (py / cellH).toInt().coerceIn(0, rows - 1)
                                            val deg = degreeAt(c, r)
                                            val freq = curMaqam.frequencyForDegree(curRoot, deg)
                                            val vKey = 1000 + ((pid and 0x7FFF).toInt())
                                            val cellRelY = 1f - ((py - r * cellH) / cellH).coerceIn(0f, 1f)
                                            val vel = (0.45f + rawPressure * 0.45f + cellRelY * 0.1f).coerceIn(0.3f, 1f)
                                            val effPress = (rawPressure * 0.7f + 0.25f).coerceIn(0.15f, 1f)

                                            val bank = filterBanks.getOrPut(pid) { FingerFilterBank() }
                                            bank.reset()
                                            bank.bend.filter(0f, nowSec)
                                            bank.slide.filter(rawSlide, nowSec)
                                            bank.pressure.filter(effPress, nowSec)

                                            curOnNoteOn(vKey, freq, vel, rawSlide, effPress)
                                            next[pid] = ActiveFingerTrack(
                                                pointerId = pid,
                                                voiceKey = vKey,
                                                degreeIndex = deg,
                                                anchorX = px,
                                                anchorY = py,
                                                curX = px / totalW,
                                                curY = py / totalH,
                                                bendNorm = 0f,
                                                slideNorm = rawSlide,
                                                pressureNorm = effPress
                                            )
                                            changed = true
                                        } else {
                                            val bank = filterBanks.getOrPut(pid) { FingerFilterBank() }
                                            val rawBend = ((px - existing.anchorX) / (cellW * 1.9f)).coerceIn(-1f, 1f)
                                            val motionEnergy = (abs(py - existing.anchorY) / (cellH * 1.4f)).coerceIn(0f, 0.55f)
                                            val rawEffPress = (rawPressure * 0.65f + 0.2f + motionEnergy).coerceIn(0.15f, 1f)

                                            val bend = bank.bend.filter(rawBend, nowSec).coerceIn(-1f, 1f)
                                            val slide = bank.slide.filter(rawSlide, nowSec).coerceIn(0f, 1f)
                                            val effPress = bank.pressure.filter(rawEffPress, nowSec).coerceIn(0.15f, 1f)

                                            curOnExpr(existing.voiceKey, bend, slide, effPress)
                                            next[pid] = existing.copy(
                                                curX = px / totalW,
                                                curY = py / totalH,
                                                bendNorm = bend,
                                                slideNorm = slide,
                                                pressureNorm = effPress
                                            )
                                            changed = true
                                        }
                                        change.consume()
                                    } else {
                                        val removed = next.remove(pid)
                                        filterBanks.remove(pid)
                                        if (removed != null) {
                                            curOnNoteOff(removed.voiceKey)
                                            changed = true
                                        }
                                    }
                                }

                                val staleIds = next.keys.filter { it !in seen }
                                var structuralChange = false
                                for (sid in staleIds) {
                                    val removed = next.remove(sid)
                                    filterBanks.remove(sid)
                                    if (removed != null) {
                                        curOnNoteOff(removed.voiceKey)
                                        changed = true
                                        structuralChange = true
                                    }
                                }

                                if (changed) {
                                    val countChanged = next.size != fingers.size
                                    fingers = next
                                    val nowMs = System.currentTimeMillis()
                                    if (countChanged || structuralChange || nowMs - lastEmitMsRef[0] >= 55L) {
                                        lastEmitMsRef[0] = nowMs
                                        emitVoices(next)
                                    }
                                }
                            }
                        }
                    }
            ) {
                val cW = size.width / cols
                val cH = size.height / rows
                val gap = 5.dp.toPx()
                val activeDegs = fingers.values.map { it.degreeIndex }.toSet()
                val scaleLen = maqam.centsOffsets.size.coerceAtLeast(1)

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val deg = degreeAt(c, r)
                        val isTonic = maqam.isTonic(deg)
                        val isAnchor = maqam.isFifthOrFourth(deg)
                        val isActive = deg in activeDegs
                        val label = maqam.badgeForDegree(deg)
                        val hasQuarter = label.contains("½")
                        val octOffset = deg / scaleLen

                        val left = c * cW + gap / 2f
                        val top = r * cH + gap / 2f
                        val w = cW - gap
                        val h = cH - gap
                        val corner = CornerRadius(12.dp.toPx())

                        val baseColor = when {
                            isActive -> if (isTonic) ScarAmber else MistCyan.copy(alpha = 0.62f)
                            classicNoteStyle && isTonic -> BoneWhite.copy(alpha = 0.92f)
                            isTonic -> ScarAmber.copy(alpha = 0.20f)
                            isAnchor && !classicNoteStyle -> MistCyan.copy(alpha = 0.14f)
                            hasQuarter -> ScarAmber.copy(alpha = 0.11f)
                            classicNoteStyle -> StudioDeckElevated
                            else -> StudioDeck
                        }
                        val borderColor = when {
                            isActive -> BoneWhite
                            classicNoteStyle && isTonic -> ScarAmber
                            isTonic -> ScarAmber
                            hasQuarter -> ScarAmber.copy(alpha = 0.56f)
                            isAnchor && !classicNoteStyle -> MistCyan.copy(alpha = 0.68f)
                            else -> StudioBezel
                        }

                        drawRoundRect(
                            color = baseColor,
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            cornerRadius = corner,
                            style = Stroke(width = if (isTonic || isActive) 1.6.dp.toPx() else 1.dp.toPx())
                        )

                        val (octLayout, badgeLayout, subLayout) = cachedLabels[r][c]
                        if (octLayout.size.width > 0) {
                            drawText(
                                textLayoutResult = octLayout,
                                topLeft = Offset(left + 6.dp.toPx(), top + 4.dp.toPx())
                            )
                        }
                        drawText(
                            textLayoutResult = badgeLayout,
                            topLeft = Offset(
                                left + (w - badgeLayout.size.width) / 2f,
                                top + (h - badgeLayout.size.height) / 2f - if (subLayout.size.width > 0) 2.dp.toPx() else 0f
                            )
                        )
                        if (subLayout.size.width > 0) {
                            drawText(
                                textLayoutResult = subLayout,
                                topLeft = Offset(
                                    left + (w - subLayout.size.width) / 2f,
                                    top + h - subLayout.size.height - 5.dp.toPx()
                                )
                            )
                        }
                    }
                }

                // Glowing MPE vector halos + live semitone bend badge for each active finger
                fingers.values.forEach { f ->
                    val ax = f.anchorX.coerceIn(0f, size.width)
                    val ay = f.anchorY.coerceIn(0f, size.height)
                    val cx = f.curX * size.width
                    val cy = f.curY * size.height

                    if (abs(cx - ax) > 4f || abs(cy - ay) > 4f) {
                        drawLine(
                            color = ScarAmber.copy(alpha = 0.78f),
                            start = Offset(ax, ay),
                            end = Offset(cx, cy),
                            strokeWidth = 2.dp.toPx()
                        )
                        drawCircle(
                            color = StudioDeckElevated,
                            radius = 3.5.dp.toPx(),
                            center = Offset(ax, ay)
                        )
                    }

                    val haloR = (24.dp.toPx() + f.pressureNorm * 22.dp.toPx())
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ScarAmber.copy(alpha = 0.58f),
                                MistCyan.copy(alpha = 0.24f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = haloR
                        ),
                        radius = haloR,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = BoneWhite,
                        radius = 7.dp.toPx() + f.pressureNorm * 3.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx())
                    )

                    val semis = f.bendNorm * curBendRange
                    if (abs(semis) >= 0.1f) {
                        val txt = String.format(Locale.US, "%+.1fst", semis)
                        val tLayout = textMeasurer.measure(text = txt, style = bendReadoutStyle)
                        val tx = (cx - tLayout.size.width / 2f).coerceIn(4f, size.width - tLayout.size.width - 4f)
                        val ty = (cy - haloR * 0.85f - tLayout.size.height).coerceIn(2f, size.height - tLayout.size.height - 2f)
                        drawRoundRect(
                            color = StudioWell.copy(alpha = 0.88f),
                            topLeft = Offset(tx - 4.dp.toPx(), ty - 1.dp.toPx()),
                            size = Size(tLayout.size.width + 8.dp.toPx(), tLayout.size.height + 2.dp.toPx()),
                            cornerRadius = CornerRadius(4.dp.toPx())
                        )
                        drawText(textLayoutResult = tLayout, topLeft = Offset(tx, ty))
                    }
                }
            }
        }
    }
}
