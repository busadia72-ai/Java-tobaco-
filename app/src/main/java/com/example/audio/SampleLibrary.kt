package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.model.PadColorKey
import com.example.model.SamplerPadState
import com.example.model.midiToFreq
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

class SampleBuffer(
    val samples: FloatArray,
    val sampleRate: Int = 44100
) {
    val durationMs: Int
        get() = ((samples.size.toFloat() / sampleRate) * 1000f).toInt()
}

object SampleLibrary {

    const val SAMPLE_RATE = 44100

    fun buildWaveformPreview(samples: FloatArray, buckets: Int = 64): List<Float> {
        if (samples.isEmpty()) return List(buckets) { 0f }
        val step = (samples.size.toFloat() / buckets).coerceAtLeast(1f)
        val out = ArrayList<Float>(buckets)
        var maxPeak = 0.001f
        val raw = FloatArray(buckets)
        for (i in 0 until buckets) {
            val start = (i * step).toInt().coerceIn(0, samples.size - 1)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, samples.size)
            var peak = 0f
            val stride = ((end - start) / 48).coerceAtLeast(1)
            var idx = start
            while (idx < end) {
                val a = abs(samples[idx])
                if (a > peak) peak = a
                idx += stride
            }
            raw[i] = peak
            if (peak > maxPeak) maxPeak = peak
        }
        for (p in raw) {
            out.add((p / maxPeak).coerceIn(0.04f, 1f))
        }
        return out
    }

    fun createFactoryPads(): Pair<Array<SampleBuffer>, List<SamplerPadState>> {
        val b0 = generateScarsChordPad()
        val b1 = generateScarredPianoHit()
        val b2 = generateReverseSwell()
        val b3 = generateSubDrop()
        val b4 = generateTapeThump()
        val b5 = generateFeltSnap()
        val b6 = generateRainStatic()
        val b7 = generateGhostBell()

        val buffers = arrayOf(b0, b1, b2, b3, b4, b5, b6, b7)
        val states = listOf(
            SamplerPadState(
                index = 0, name = "Scars Am9", subtitle = "Piano Pad Hit",
                colorKey = PadColorKey.AMBER, durationMs = b0.durationMs,
                waveformPreview = buildWaveformPreview(b0.samples)
            ),
            SamplerPadState(
                index = 1, name = "Felt C3", subtitle = "Scarred Upright",
                colorKey = PadColorKey.AMBER, durationMs = b1.durationMs,
                waveformPreview = buildWaveformPreview(b1.samples)
            ),
            SamplerPadState(
                index = 2, name = "Rev Swell", subtitle = "Backward Pad",
                colorKey = PadColorKey.CYAN, durationMs = b2.durationMs,
                waveformPreview = buildWaveformPreview(b2.samples)
            ),
            SamplerPadState(
                index = 3, name = "Sub Drop", subtitle = "Cinematic Low",
                colorKey = PadColorKey.CRIMSON, durationMs = b3.durationMs,
                waveformPreview = buildWaveformPreview(b3.samples)
            ),
            SamplerPadState(
                index = 4, name = "Tape Thump", subtitle = "Lo-Fi Kick",
                colorKey = PadColorKey.CRIMSON, durationMs = b4.durationMs,
                waveformPreview = buildWaveformPreview(b4.samples)
            ),
            SamplerPadState(
                index = 5, name = "Felt Snap", subtitle = "Muted Snare",
                colorKey = PadColorKey.SAND, durationMs = b5.durationMs,
                waveformPreview = buildWaveformPreview(b5.samples)
            ),
            SamplerPadState(
                index = 6, name = "Rain Static", subtitle = "Cassette Hat",
                colorKey = PadColorKey.CYAN, durationMs = b6.durationMs,
                waveformPreview = buildWaveformPreview(b6.samples)
            ),
            SamplerPadState(
                index = 7, name = "Ghost Bell", subtitle = "Detuned Chime",
                colorKey = PadColorKey.VIOLET, durationMs = b7.durationMs,
                waveformPreview = buildWaveformPreview(b7.samples)
            )
        )
        return buffers to states
    }

    private fun generateScarsChordPad(): SampleBuffer {
        val dur = 2.6f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        val notes = intArrayOf(45, 52, 57, 60, 64, 71) // A2 E3 A3 C4 E4 B4 (lush Am9)
        val rng = Random(42)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = (1f - exp(-t * 14f)) * exp(-t * 1.15f)
            val flutter = 1f + 0.0045f * sin(2.0 * PI * 2.1 * t).toFloat() +
                0.002f * sin(2.0 * PI * 5.7 * t).toFloat()
            var sum = 0f
            for (k in notes.indices) {
                val f = midiToFreq(notes[k]) * flutter
                val detune = 1f + (k - 2.5f) * 0.0022f
                val w1 = sin(2.0 * PI * f * t).toFloat()
                val w2 = sin(2.0 * PI * f * 2.0015f * t).toFloat() * 0.28f
                val w3 = sin(2.0 * PI * f * detune * t + k * 0.7).toFloat() * 0.42f
                sum += (w1 + w2 + w3)
            }
            val grit = (rng.nextFloat() * 2f - 1f) * 0.018f * exp(-t * 2f)
            buf[i] = tanh(((sum / notes.size) * env * 1.15f + grit).toDouble()).toFloat() * 0.78f
        }
        return SampleBuffer(buf)
    }

    private fun generateScarredPianoHit(): SampleBuffer {
        val dur = 1.85f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        val f0 = midiToFreq(48) // C3
        val rng = Random(7)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = (1f - exp(-t * 110f)) * exp(-t * 1.85f)
            val body = sin(2.0 * PI * f0 * t).toFloat() +
                sin(2.0 * PI * f0 * 2.002f * t).toFloat() * 0.42f * exp(-t * 1.6f) +
                sin(2.0 * PI * f0 * 3.005f * t).toFloat() * 0.18f * exp(-t * 3.2f) +
                sin(2.0 * PI * f0 * 4.01f * t).toFloat() * 0.08f * exp(-t * 5.0f)
            val hammerRaw = (rng.nextFloat() * 2f - 1f) * exp(-t * 85f)
            lp += (hammerRaw - lp) * 0.28f
            val raw = body * 0.52f * env + lp * 0.35f
            buf[i] = tanh((raw * 1.4f).toDouble()).toFloat() * 0.85f
        }
        return SampleBuffer(buf)
    }

    private fun generateReverseSwell(): SampleBuffer {
        val base = generateScarsChordPad().samples
        val out = FloatArray(base.size)
        for (i in base.indices) {
            val rev = base[base.size - 1 - i]
            val t = i.toFloat() / base.size
            val tailCut = if (t > 0.94f) (1f - (t - 0.94f) / 0.06f) else 1f
            out[i] = rev * tailCut.coerceIn(0f, 1f)
        }
        return SampleBuffer(out)
    }

    private fun generateSubDrop(): SampleBuffer {
        val dur = 1.15f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val freq = 34f + 130f * exp(-t * 5.8f)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = (1f - exp(-t * 140f)) * exp(-t * 2.5f)
            val s = sin(phase).toFloat() * 1.25f + sin(phase * 2.0).toFloat() * 0.14f
            buf[i] = tanh((s * env).toDouble()).toFloat() * 0.92f
        }
        return SampleBuffer(buf)
    }

    private fun generateTapeThump(): SampleBuffer {
        val dur = 0.36f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        val rng = Random(19)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val freq = 46f + 128f * exp(-t * 24f)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = (1f - exp(-t * 320f)) * exp(-t * 10.5f)
            val click = (rng.nextFloat() * 2f - 1f) * exp(-t * 150f) * 0.25f
            buf[i] = tanh(((sin(phase).toFloat() * env * 1.4f) + click).toDouble()).toFloat() * 0.92f
        }
        return SampleBuffer(buf)
    }

    private fun generateFeltSnap(): SampleBuffer {
        val dur = 0.28f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        val rng = Random(31)
        var lp = 0f
        var bp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val noise = (rng.nextFloat() * 2f - 1f)
            lp += (noise - lp) * 0.34f
            bp += (lp - bp) * 0.08f
            val snap = (lp - bp) * exp(-t * 18f) * 1.4f
            val woodBody = sin(2.0 * PI * (185f - t * 220f) * t).toFloat() * exp(-t * 28f) * 0.65f
            buf[i] = tanh(((snap + woodBody) * 1.25f).toDouble()).toFloat() * 0.85f
        }
        return SampleBuffer(buf)
    }

    private fun generateRainStatic(): SampleBuffer {
        val dur = 0.22f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        val rng = Random(53)
        var prev = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val white = rng.nextFloat() * 2f - 1f
            val hp = white - prev
            prev = white * 0.82f
            val env = (1f - exp(-t * 220f)) * exp(-t * 22f)
            buf[i] = hp * env * 0.42f
        }
        return SampleBuffer(buf)
    }

    private fun generateGhostBell(): SampleBuffer {
        val dur = 1.6f
        val n = (SAMPLE_RATE * dur).toInt()
        val buf = FloatArray(n)
        val f = midiToFreq(76) // E5
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = (1f - exp(-t * 95f)) * exp(-t * 2.2f)
            val mod = sin(2.0 * PI * f * 2.756f * t).toFloat() * 1.8f * exp(-t * 3.4f)
            val carrier = sin(2.0 * PI * f * t + mod).toFloat()
            val sub = sin(2.0 * PI * (f * 0.501f) * t).toFloat() * 0.35f
            buf[i] = (carrier * 0.58f + sub * 0.4f) * env * 0.8f
        }
        return SampleBuffer(buf)
    }

    /**
     * Decodes a user-selected audio file URI (WAV, MP3, M4A, OGG, FLAC) into a mono 44.1kHz FloatArray
     * capped at 8 seconds for responsive sampler pad memory usage.
     */
    fun decodeUriToSample(context: Context, uri: Uri, maxDurationSec: Float = 8f): SampleBuffer? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, uri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null

            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else SAMPLE_RATE
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val maxSrcSamples = (srcRate * maxDurationSec).toInt()
            val collected = ArrayList<Float>(srcRate.coerceAtMost(maxSrcSamples))
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && collected.size < maxSrcSamples) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(
                                inIdx, 0, sampleSize, extractor.sampleTime, 0
                            )
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val outBuf: ByteBuffer? = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val frameCount = shortBuf.remaining() / channels.coerceAtLeast(1)
                        for (f in 0 until frameCount) {
                            if (collected.size >= maxSrcSamples) break
                            var sum = 0f
                            for (c in 0 until channels) {
                                sum += shortBuf.get() / 32768f
                            }
                            collected.add(sum / channels.coerceAtLeast(1))
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            if (collected.isEmpty()) return null
            // Linear resample to engine SAMPLE_RATE
            val resampled = if (srcRate == SAMPLE_RATE) {
                collected.toFloatArray()
            } else {
                val ratio = srcRate.toFloat() / SAMPLE_RATE.toFloat()
                val newLen = (collected.size / ratio).toInt().coerceAtLeast(64)
                FloatArray(newLen) { i ->
                    val srcPos = i * ratio
                    val i0 = srcPos.toInt().coerceIn(0, collected.size - 1)
                    val i1 = (i0 + 1).coerceIn(0, collected.size - 1)
                    val frac = srcPos - i0
                    collected[i0] + (collected[i1] - collected[i0]) * frac
                }
            }
            applyEdgeFadeInPlace(resampled, SAMPLE_RATE)
            SampleBuffer(resampled, SAMPLE_RATE)
        } catch (_: Exception) {
            null
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    /**
     * Applies a short half-cosine fade-in/out (default 2 ms) so loaded samples never pop or click.
     */
    fun applyEdgeFadeInPlace(samples: FloatArray, sampleRate: Int = SAMPLE_RATE, fadeMs: Float = 2f) {
        if (samples.size < 4) return
        val maxFade = samples.size / 4
        val fadeLen = ((sampleRate * fadeMs) / 1000f).toInt().coerceIn(1, maxFade)
        val invFade = (PI / fadeLen).toFloat()
        for (i in 0 until fadeLen) {
            val g = 0.5f * (1f - kotlin.math.cos(i * invFade))
            samples[i] *= g
            samples[samples.size - 1 - i] *= g
        }
    }

    /**
     * Finds the nearest ascending zero-crossing around [targetIndex] within [windowSamples]
     * (at most ~25 ms) for click-free sample slicing and looping.
     */
    fun findAscendingZeroCrossing(
        samples: FloatArray,
        targetIndex: Int,
        windowSamples: Int = (SAMPLE_RATE * 0.025f).toInt()
    ): Int {
        if (samples.size < 3) return targetIndex.coerceIn(0, samples.lastIndex.coerceAtLeast(0))
        val clamped = targetIndex.coerceIn(1, samples.size - 2)
        val maxSearch = windowSamples.coerceIn(1, samples.size / 2)
        for (d in 0..maxSearch) {
            val r = clamped + d
            if (r in 1 until samples.size && samples[r - 1] <= 0f && samples[r] > 0f) return r
            val l = clamped - d
            if (l in 1 until samples.size && samples[l - 1] <= 0f && samples[l] > 0f) return l
        }
        return clamped
    }
}
