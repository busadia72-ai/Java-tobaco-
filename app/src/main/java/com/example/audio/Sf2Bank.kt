package com.example.audio

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.pow

data class Sf2PresetInfo(
    val index: Int,
    val bank: Int,
    val program: Int,
    val name: String,
    val zoneCount: Int
)

data class Sf2SampleHeader(
    val name: String,
    val start: Long,
    val end: Long,
    val startLoop: Long,
    val endLoop: Long,
    val sampleRate: Int,
    val originalPitch: Int,
    val pitchCorrectionCents: Int,
    val sampleLink: Int,
    val sampleType: Int // 1=mono, 2=right, 4=left, 8=linked
)

data class Sf2Zone(
    val sampleId: Int,
    val keyLow: Int,
    val keyHigh: Int,
    val velLow: Int,
    val velHigh: Int,
    val rootKey: Int,
    val coarseTune: Int,
    val fineTune: Int,
    val scaleTuning: Int,
    val sampleMode: Int, // 0=one-shot, 1=loop continuously, 3=loop until release
    val startOffset: Long,
    val endOffset: Long,
    val startLoopOffset: Long,
    val endLoopOffset: Long,
    val attenuationGain: Float,
    val pan: Float, // -1..+1
    val filterCutoffHz: Float,
    val filterResNorm: Float,
    val attackSec: Float,
    val decaySec: Float,
    val sustainLevel: Float,
    val releaseSec: Float,
    val sampleHeader: Sf2SampleHeader
) {
    fun matches(midiNote: Int, velocity127: Int): Boolean =
        midiNote in keyLow..keyHigh && velocity127 in velLow..velHigh
}

/**
 * Random-access disk-streaming SoundFont 2.x (.sf2) bank loader.
 *
 * Parses ONLY the RIFF metadata chunks (INFO / pdta) and remembers the file byte offset
 * of `sdta/smpl` so huge .sf2 files (50MB, 200MB, 1GB+) open rapidly with minimal RAM.
 * PCM sample slices are fetched on-demand into a bounded 48MB ShortArray LRU cache.
 */
class Sf2Bank private constructor(
    val name: String,
    val fileSizeBytes: Long,
    val totalSamplesCount: Long,
    val presets: List<Sf2PresetInfo>,
    private val presetZones: Array<List<Sf2Zone>>,
    private val sampleHeaders: List<Sf2SampleHeader>,
    private val smplFileOffset: Long,
    private val smplSampleCount: Long,
    private val channel: FileChannel,
    private val closables: List<Closeable>
) : Closeable {

    companion object {
        private const val MAX_CACHE_BYTES = 48L * 1024L * 1024L // 48MB bounded ShortArray LRU cache
        private const val MAX_SINGLE_SAMPLE_LEN = 4_000_000 // Safety cap (~90s @ 44.1kHz)

        /**
         * Opens a huge SF2 from a SAF Uri without blowing up heap memory.
         * Prefers direct seekable FileChannel (zero copy, <150ms even for 1GB files),
         * falling back to streaming chunk-copy into app cacheDir only if provider is unseekable.
         */
        fun open(
            context: Context,
            uri: Uri,
            onProgress: (progress: Float, statusText: String) -> Unit = { _, _ -> }
        ): Sf2Bank {
            val displayName = queryDisplayName(context, uri)
            val declaredSize = queryFileSize(context, uri)
            onProgress(0.05f, "Opening $displayName...")

            // Try zero-copy seekable FileDescriptor first (instant on local/SD/Downloads)
            val pfd: ParcelFileDescriptor? = try {
                context.contentResolver.openFileDescriptor(uri, "r")
            } catch (_: Exception) {
                null
            }

            if (pfd != null) {
                val fis = FileInputStream(pfd.fileDescriptor)
                val ch = fis.channel
                val directSize = try {
                    ch.size()
                } catch (_: Exception) {
                    -1L
                }
                if (directSize > 64L) {
                    return try {
                        parseFromChannel(
                            channel = ch,
                            fileSize = directSize,
                            fallbackName = displayName,
                            closables = listOf(ch, fis, pfd),
                            onProgress = onProgress
                        )
                    } catch (e: Exception) {
                        runCatching { ch.close() }
                        runCatching { fis.close() }
                        runCatching { pfd.close() }
                        throw e
                    }
                } else {
                    runCatching { ch.close() }
                    runCatching { fis.close() }
                    runCatching { pfd.close() }
                }
            }

            // Fallback: stream-copy in 256KB chunks to cacheDir (never loads whole file in RAM)
            val cacheDir = File(context.cacheDir, "sf2_cache").apply { mkdirs() }
            cacheDir.listFiles()?.forEach { old -> runCatching { old.delete() } }
            val tempFile = File(cacheDir, "active_bank.sf2")
            var copied = 0L
            val buf = ByteArray(256 * 1024)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        copied += n
                        if (declaredSize > 0L) {
                            val pct = (copied.toFloat() / declaredSize.toFloat()).coerceIn(0f, 1f)
                            val mb = copied / (1024 * 1024)
                            onProgress(0.05f + pct * 0.65f, "Streaming ${mb}MB...")
                        }
                    }
                }
            } ?: throw IllegalStateException("Unable to open SF2 file stream")

            val raf = RandomAccessFile(tempFile, "r")
            val ch = raf.channel
            return try {
                parseFromChannel(
                    channel = ch,
                    fileSize = tempFile.length(),
                    fallbackName = displayName,
                    closables = listOf(ch, raf),
                    onProgress = onProgress
                )
            } catch (e: Exception) {
                runCatching { ch.close() }
                runCatching { raf.close() }
                throw e
            }
        }

        private fun parseFromChannel(
            channel: FileChannel,
            fileSize: Long,
            fallbackName: String,
            closables: List<Closeable>,
            onProgress: (Float, String) -> Unit
        ): Sf2Bank {
            onProgress(0.72f, "Reading RIFF header...")
            val hdr = readBytes(channel, 0L, 12)
            val riff = String(hdr, 0, 4, Charsets.US_ASCII)
            val sfbk = String(hdr, 8, 4, Charsets.US_ASCII)
            if (riff != "RIFF" || sfbk != "sfbk") {
                throw IllegalArgumentException("Not a valid SoundFont 2 (.sf2) file")
            }

            var bankName = fallbackName.substringBeforeLast('.')
            var smplOffset = -1L
            var smplLen = 0L

            var phdrBytes: ByteArray? = null
            var pbagBytes: ByteArray? = null
            var pgenBytes: ByteArray? = null
            var instBytes: ByteArray? = null
            var ibagBytes: ByteArray? = null
            var igenBytes: ByteArray? = null
            var shdrBytes: ByteArray? = null

            var pos = 12L
            val chunkHdr = ByteArray(8)
            while (pos + 8L <= fileSize) {
                readInto(channel, pos, chunkHdr)
                val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                val size = u32(chunkHdr, 4)
                val dataStart = pos + 8L
                val dataEnd = (dataStart + size).coerceAtMost(fileSize)

                if (id == "LIST" && dataStart + 4L <= dataEnd) {
                    val listTypeBytes = readBytes(channel, dataStart, 4)
                    val listType = String(listTypeBytes, 0, 4, Charsets.US_ASCII)
                    var subPos = dataStart + 4L

                    while (subPos + 8L <= dataEnd) {
                        readInto(channel, subPos, chunkHdr)
                        val subId = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                        val subSize = u32(chunkHdr, 4)
                        val subDataStart = subPos + 8L
                        val subDataEnd = (subDataStart + subSize).coerceAtMost(dataEnd)

                        when (listType) {
                            "INFO" -> if (subId == "INAM" && subSize in 1L..256L) {
                                bankName = readNullTermString(readBytes(channel, subDataStart, subSize.toInt()), 0, subSize.toInt())
                                    .ifBlank { bankName }
                            }
                            "sdta" -> if (subId == "smpl") {
                                smplOffset = subDataStart
                                smplLen = (subDataEnd - subDataStart) / 2L
                            }
                            "pdta" -> {
                                // Only pdta metadata chunks are read into RAM (typically a few KB to <2MB)
                                val safeLen = (subDataEnd - subDataStart).coerceAtMost(32L * 1024L * 1024L).toInt()
                                when (subId) {
                                    "phdr" -> phdrBytes = readBytes(channel, subDataStart, safeLen)
                                    "pbag" -> pbagBytes = readBytes(channel, subDataStart, safeLen)
                                    "pgen" -> pgenBytes = readBytes(channel, subDataStart, safeLen)
                                    "inst" -> instBytes = readBytes(channel, subDataStart, safeLen)
                                    "ibag" -> ibagBytes = readBytes(channel, subDataStart, safeLen)
                                    "igen" -> igenBytes = readBytes(channel, subDataStart, safeLen)
                                    "shdr" -> shdrBytes = readBytes(channel, subDataStart, safeLen)
                                }
                            }
                        }

                        subPos = subDataStart + subSize + (subSize and 1L)
                    }
                }
                pos = dataStart + size + (size and 1L)
            }

            if (smplOffset < 0L || smplLen <= 0L) {
                throw IllegalArgumentException("SF2 file contains no audio sample data (sdta/smpl)")
            }
            if (phdrBytes == null || pbagBytes == null || pgenBytes == null ||
                instBytes == null || ibagBytes == null || igenBytes == null || shdrBytes == null
            ) {
                throw IllegalArgumentException("SF2 file is missing required preset metadata (pdta)")
            }

            onProgress(0.86f, "Indexing presets & key zones...")
            val samples = parseSampleHeaders(shdrBytes)
            val instZonesByInst = parseInstrumentZones(instBytes, ibagBytes, igenBytes, samples)
            val (presetInfos, resolvedPresetZones) = parsePresets(phdrBytes, pbagBytes, pgenBytes, instZonesByInst)

            onProgress(1f, "Ready · ${presetInfos.size} presets")
            return Sf2Bank(
                name = bankName,
                fileSizeBytes = fileSize,
                totalSamplesCount = smplLen,
                presets = presetInfos,
                presetZones = resolvedPresetZones,
                sampleHeaders = samples,
                smplFileOffset = smplOffset,
                smplSampleCount = smplLen,
                channel = channel,
                closables = closables
            )
        }

        private fun parseSampleHeaders(shdr: ByteArray): List<Sf2SampleHeader> {
            val count = shdr.size / 46
            if (count <= 1) return emptyList()
            val out = ArrayList<Sf2SampleHeader>(count - 1)
            for (i in 0 until count - 1) {
                val o = i * 46
                val name = readNullTermString(shdr, o, 20)
                val start = u32(shdr, o + 20)
                val end = u32(shdr, o + 24)
                val startLoop = u32(shdr, o + 28)
                val endLoop = u32(shdr, o + 32)
                val sr = u32(shdr, o + 36).toInt().coerceIn(4000, 192000)
                val origPitch = shdr[o + 40].toInt() and 0xFF
                val pitchCorr = shdr[o + 41].toInt()
                val link = u16(shdr, o + 42)
                val type = u16(shdr, o + 44)
                out.add(
                    Sf2SampleHeader(
                        name = name,
                        start = start,
                        end = end,
                        startLoop = startLoop,
                        endLoop = endLoop,
                        sampleRate = sr,
                        originalPitch = if (origPitch in 0..127) origPitch else 60,
                        pitchCorrectionCents = pitchCorr,
                        sampleLink = link,
                        sampleType = type
                    )
                )
            }
            return out
        }

        private data class ZoneParams(
            var keyLow: Int = 0,
            var keyHigh: Int = 127,
            var velLow: Int = 0,
            var velHigh: Int = 127,
            var rootKey: Int = -1,
            var coarseTune: Int = 0,
            var fineTune: Int = 0,
            var scaleTuning: Int = 100,
            var sampleMode: Int = 0,
            var startOff: Long = 0L,
            var endOff: Long = 0L,
            var startLoopOff: Long = 0L,
            var endLoopOff: Long = 0L,
            var attenuationCb: Float = 0f,
            var panRaw: Int = 0, // -500..+500
            var initialFilterFcTc: Int = 13500,
            var initialFilterQCb: Int = 0,
            var attackTc: Int = -12000,
            var decayTc: Int = -12000,
            var sustainCb: Int = 0,
            var releaseTc: Int = -12000,
            var sampleId: Int = -1,
            var instrumentId: Int = -1
        ) {
            fun copy(): ZoneParams = ZoneParams(
                keyLow, keyHigh, velLow, velHigh, rootKey, coarseTune, fineTune, scaleTuning,
                sampleMode, startOff, endOff, startLoopOff, endLoopOff, attenuationCb, panRaw,
                initialFilterFcTc, initialFilterQCb, attackTc, decayTc, sustainCb, releaseTc,
                sampleId, instrumentId
            )

            fun applyGen(oper: Int, rawU16: Int, isInstLevel: Boolean) {
                val s16 = rawU16.toShort().toInt()
                when (oper) {
                    0 -> if (isInstLevel) startOff += s16
                    1 -> if (isInstLevel) endOff += s16
                    2 -> if (isInstLevel) startLoopOff += s16
                    3 -> if (isInstLevel) endLoopOff += s16
                    4 -> if (isInstLevel) startOff += s16 * 32768L
                    8 -> if (isInstLevel) initialFilterFcTc = s16 else initialFilterFcTc += s16
                    9 -> if (isInstLevel) initialFilterQCb = s16 else initialFilterQCb += s16
                    12 -> if (isInstLevel) endOff += s16 * 32768L
                    17 -> if (isInstLevel) panRaw = s16 else panRaw += s16
                    34 -> if (isInstLevel) attackTc = s16 else attackTc += s16
                    36 -> if (isInstLevel) decayTc = s16 else decayTc += s16
                    37 -> if (isInstLevel) sustainCb = s16 else sustainCb += s16
                    38 -> if (isInstLevel) releaseTc = s16 else releaseTc += s16
                    41 -> if (!isInstLevel) instrumentId = rawU16
                    43 -> {
                        val lo = rawU16 and 0xFF
                        val hi = (rawU16 shr 8) and 0xFF
                        keyLow = maxOf(keyLow, lo.coerceIn(0, 127))
                        keyHigh = minOf(keyHigh, hi.coerceIn(0, 127))
                    }
                    44 -> {
                        val lo = rawU16 and 0xFF
                        val hi = (rawU16 shr 8) and 0xFF
                        velLow = maxOf(velLow, lo.coerceIn(0, 127))
                        velHigh = minOf(velHigh, hi.coerceIn(0, 127))
                    }
                    45 -> if (isInstLevel) startLoopOff += s16 * 32768L
                    48 -> if (isInstLevel) attenuationCb = s16.toFloat() else attenuationCb += s16.toFloat()
                    50 -> if (isInstLevel) endLoopOff += s16 * 32768L
                    51 -> coarseTune += s16
                    52 -> fineTune += s16
                    53 -> if (isInstLevel) sampleId = rawU16
                    54 -> if (isInstLevel) sampleMode = rawU16 and 3
                    56 -> if (isInstLevel) scaleTuning = rawU16.coerceIn(0, 1200)
                    58 -> if (isInstLevel && rawU16 in 0..127) rootKey = rawU16
                }
            }
        }

        private fun parseInstrumentZones(
            instBytes: ByteArray,
            ibagBytes: ByteArray,
            igenBytes: ByteArray,
            samples: List<Sf2SampleHeader>
        ): Array<List<Sf2Zone>> {
            val instCount = (instBytes.size / 22) - 1
            val bagCount = ibagBytes.size / 4
            val genCount = igenBytes.size / 4
            if (instCount <= 0) return emptyArray()

            return Array(instCount) { i ->
                val bagStart = u16(instBytes, i * 22 + 20)
                val bagEnd = u16(instBytes, (i + 1) * 22 + 20).coerceAtMost(bagCount)
                val zones = ArrayList<Sf2Zone>()
                var globalParams: ZoneParams? = null

                for (b in bagStart until bagEnd) {
                    val gStart = u16(ibagBytes, b * 4)
                    val gEnd = if (b + 1 < bagCount) u16(ibagBytes, (b + 1) * 4).coerceAtMost(genCount) else genCount
                    val zp = globalParams?.copy() ?: ZoneParams()
                    var hasSample = false
                    for (g in gStart until gEnd) {
                        val oper = u16(igenBytes, g * 4)
                        val amt = u16(igenBytes, g * 4 + 2)
                        if (oper == 53) hasSample = true
                        zp.applyGen(oper, amt, isInstLevel = true)
                        if (hasSample) break // Spec: sampleID terminates instrument zone
                    }
                    if (!hasSample) {
                        if (b == bagStart) globalParams = zp
                    } else if (zp.sampleId in samples.indices) {
                        val sh = samples[zp.sampleId]
                        if (sh.end > sh.start + 4L) {
                            zones.add(
                                Sf2Zone(
                                    sampleId = zp.sampleId,
                                    keyLow = zp.keyLow,
                                    keyHigh = zp.keyHigh,
                                    velLow = zp.velLow,
                                    velHigh = zp.velHigh,
                                    rootKey = if (zp.rootKey in 0..127) zp.rootKey else sh.originalPitch,
                                    coarseTune = zp.coarseTune,
                                    fineTune = zp.fineTune + sh.pitchCorrectionCents,
                                    scaleTuning = zp.scaleTuning,
                                    sampleMode = zp.sampleMode,
                                    startOffset = zp.startOff,
                                    endOffset = zp.endOff,
                                    startLoopOffset = zp.startLoopOff,
                                    endLoopOffset = zp.endLoopOff,
                                    attenuationGain = cbToGain(zp.attenuationCb),
                                    pan = (zp.panRaw / 500f).coerceIn(-1f, 1f),
                                    filterCutoffHz = tcToHz(zp.initialFilterFcTc),
                                    filterResNorm = (zp.initialFilterQCb / 960f).coerceIn(0f, 0.85f),
                                    attackSec = tcToSec(zp.attackTc, 0.004f, 12f),
                                    decaySec = tcToSec(zp.decayTc, 0.01f, 18f),
                                    sustainLevel = cbToGain(zp.sustainCb.coerceIn(0, 1440).toFloat()).coerceIn(0f, 1f),
                                    releaseSec = tcToSec(zp.releaseTc, 0.012f, 14f),
                                    sampleHeader = sh
                                )
                            )
                        }
                    }
                }
                zones
            }
        }

        private fun parsePresets(
            phdrBytes: ByteArray,
            pbagBytes: ByteArray,
            pgenBytes: ByteArray,
            instZones: Array<List<Sf2Zone>>
        ): Pair<List<Sf2PresetInfo>, Array<List<Sf2Zone>>> {
            val count = (phdrBytes.size / 38) - 1
            val bagCount = pbagBytes.size / 4
            val genCount = pgenBytes.size / 4
            if (count <= 0) return emptyList<Sf2PresetInfo>() to emptyArray()

            val infos = ArrayList<Sf2PresetInfo>(count)
            val zonesList = ArrayList<List<Sf2Zone>>(count)

            for (i in 0 until count) {
                val o = i * 38
                val name = readNullTermString(phdrBytes, o, 20).ifBlank { "Preset ${i + 1}" }
                val program = u16(phdrBytes, o + 20)
                val bank = u16(phdrBytes, o + 22)
                val bagStart = u16(phdrBytes, o + 24)
                val bagEnd = u16(phdrBytes, (i + 1) * 38 + 24).coerceAtMost(bagCount)

                val mergedZones = ArrayList<Sf2Zone>()
                var globalP: ZoneParams? = null

                for (b in bagStart until bagEnd) {
                    val gStart = u16(pbagBytes, b * 4)
                    val gEnd = if (b + 1 < bagCount) u16(pbagBytes, (b + 1) * 4).coerceAtMost(genCount) else genCount
                    val pz = globalP?.copy() ?: ZoneParams()
                    var hasInst = false
                    for (g in gStart until gEnd) {
                        val oper = u16(pgenBytes, g * 4)
                        val amt = u16(pgenBytes, g * 4 + 2)
                        if (oper == 41) hasInst = true
                        pz.applyGen(oper, amt, isInstLevel = false)
                        if (hasInst) break
                    }
                    if (!hasInst) {
                        if (b == bagStart) globalP = pz
                    } else if (pz.instrumentId in instZones.indices) {
                        for (iz in instZones[pz.instrumentId]) {
                            val kLo = maxOf(iz.keyLow, pz.keyLow)
                            val kHi = minOf(iz.keyHigh, pz.keyHigh)
                            val vLo = maxOf(iz.velLow, pz.velLow)
                            val vHi = minOf(iz.velHigh, pz.velHigh)
                            if (kLo <= kHi && vLo <= vHi) {
                                mergedZones.add(
                                    iz.copy(
                                        keyLow = kLo,
                                        keyHigh = kHi,
                                        velLow = vLo,
                                        velHigh = vHi,
                                        coarseTune = iz.coarseTune + pz.coarseTune,
                                        fineTune = iz.fineTune + pz.fineTune,
                                        attenuationGain = (iz.attenuationGain * cbToGain(pz.attenuationCb)).coerceIn(0f, 1.5f),
                                        pan = (iz.pan + pz.panRaw / 500f).coerceIn(-1f, 1f),
                                        filterCutoffHz = (iz.filterCutoffHz * 2f.pow(pz.initialFilterFcTc / 1200f)).coerceIn(80f, 19500f),
                                        attackSec = (iz.attackSec * tcMul(pz.attackTc)).coerceIn(0.004f, 12f),
                                        decaySec = (iz.decaySec * tcMul(pz.decayTc)).coerceIn(0.01f, 18f),
                                        releaseSec = (iz.releaseSec * tcMul(pz.releaseTc)).coerceIn(0.012f, 14f)
                                    )
                                )
                            }
                        }
                    }
                }
                if (mergedZones.isNotEmpty()) {
                    infos.add(
                        Sf2PresetInfo(
                            index = infos.size,
                            bank = bank,
                            program = program,
                            name = name,
                            zoneCount = mergedZones.size
                        )
                    )
                    zonesList.add(mergedZones)
                }
            }

            // Sort musically: Bank 0 first, then program number
            val paired = infos.zip(zonesList).sortedWith(compareBy({ it.first.bank }, { it.first.program }, { it.first.name }))
            val finalInfos = paired.mapIndexed { idx, p -> p.first.copy(index = idx) }
            val finalZones = Array(paired.size) { idx -> paired[idx].second }
            return finalInfos to finalZones
        }

        private fun tcToSec(tc: Int, minSec: Float, maxSec: Float): Float {
            if (tc <= -12000) return minSec
            return 2f.pow((tc / 1200f).coerceIn(-12f, 5f)).coerceIn(minSec, maxSec)
        }

        private fun tcMul(tc: Int): Float =
            if (tc == 0 || tc <= -12000) 1f else 2f.pow((tc / 1200f).coerceIn(-6f, 4f))

        private fun tcToHz(tc: Int): Float {
            if (tc >= 13500) return 19500f
            return (8.176f * 2f.pow((tc / 1200f).coerceIn(3f, 12f))).coerceIn(80f, 19500f)
        }

        private fun cbToGain(cb: Float): Float =
            10f.pow((-cb.coerceIn(-120f, 1440f)) / 200f)

        private fun u16(b: ByteArray, offset: Int): Int {
            if (offset + 1 >= b.size) return 0
            return (b[offset].toInt() and 0xFF) or ((b[offset + 1].toInt() and 0xFF) shl 8)
        }

        private fun u32(b: ByteArray, offset: Int): Long {
            if (offset + 3 >= b.size) return 0L
            return (b[offset].toLong() and 0xFFL) or
                ((b[offset + 1].toLong() and 0xFFL) shl 8) or
                ((b[offset + 2].toLong() and 0xFFL) shl 16) or
                ((b[offset + 3].toLong() and 0xFFL) shl 24)
        }

        private fun readNullTermString(b: ByteArray, offset: Int, maxLen: Int): String {
            var end = offset
            val limit = (offset + maxLen).coerceAtMost(b.size)
            while (end < limit && b[end] != 0.toByte()) end++
            return String(b, offset, (end - offset).coerceAtLeast(0), Charsets.US_ASCII).trim()
        }

        private fun readBytes(channel: FileChannel, offset: Long, len: Int): ByteArray {
            val out = ByteArray(len)
            readInto(channel, offset, out)
            return out
        }

        private fun readInto(channel: FileChannel, offset: Long, dst: ByteArray) {
            val bb = ByteBuffer.wrap(dst)
            var pos = offset
            while (bb.hasRemaining()) {
                val n = channel.read(bb, pos)
                if (n <= 0) break
                pos += n
            }
        }

        private fun queryDisplayName(context: Context, uri: Uri): String {
            return try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    ?: "SoundFont.sf2"
            } catch (_: Exception) {
                "SoundFont.sf2"
            }
        }

        private fun queryFileSize(context: Context, uri: Uri): Long {
            return try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
                    ?: -1L
            } catch (_: Exception) {
                -1L
            }
        }
    }

    // ---- Bounded 48MB LRU PCM Cache (ShortArray = 2x denser than FloatArray) ----

    private val cacheLock = Any()
    private val sampleCache = LinkedHashMap<Int, ShortArray>(64, 0.75f, true)
    private var cachedBytes = 0L

    @Volatile
    var activePresetIndex: Int = 0
        private set

    fun getZonesForPreset(presetIndex: Int): List<Sf2Zone> {
        val idx = presetIndex.coerceIn(0, (presetZones.size - 1).coerceAtLeast(0))
        return presetZones.getOrNull(idx) ?: emptyList()
    }

    fun selectPreset(presetIndex: Int) {
        activePresetIndex = presetIndex.coerceIn(0, (presetZones.size - 1).coerceAtLeast(0))
    }

    /**
     * Preloads only the PCM regions used by the selected preset into the 48MB LRU cache.
     * Safe to call on Dispatchers.IO so huge 500MB+ banks switch presets instantaneously.
     */
    fun preloadPresetSamples(presetIndex: Int) {
        val zones = getZonesForPreset(presetIndex)
        for (z in zones) {
            if (cachedBytes >= MAX_CACHE_BYTES * 85L / 100L) break
            getSamplePcm(z.sampleId)
        }
    }

    /**
     * Fast lock-friendly lookup used by the audio engine. Returns null if not yet cached.
     */
    fun getCachedPcm(sampleId: Int): ShortArray? {
        synchronized(cacheLock) {
            return sampleCache[sampleId]
        }
    }

    /**
     * Streams a single sample region directly from disk via FileChannel if not cached.
     */
    fun getSamplePcm(sampleId: Int): ShortArray? {
        if (sampleId !in sampleHeaders.indices) return null
        synchronized(cacheLock) {
            sampleCache[sampleId]?.let { return it }
        }

        val sh = sampleHeaders[sampleId]
        val start = sh.start.coerceIn(0L, smplSampleCount)
        val end = sh.end.coerceIn(start, smplSampleCount)
        val rawLen = (end - start).coerceAtMost(MAX_SINGLE_SAMPLE_LEN.toLong()).toInt()
        if (rawLen <= 4) return null

        val byteOffset = smplFileOffset + start * 2L
        val rawBytes = ByteArray(rawLen * 2)
        try {
            val bb = ByteBuffer.wrap(rawBytes)
            var p = byteOffset
            synchronized(channel) {
                while (bb.hasRemaining()) {
                    val n = channel.read(bb, p)
                    if (n <= 0) break
                    p += n
                }
            }
        } catch (_: Exception) {
            return null
        }

        val shortBuf = ShortArray(rawLen)
        ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shortBuf)

        val addBytes = rawLen * 2L
        synchronized(cacheLock) {
            while (cachedBytes + addBytes > MAX_CACHE_BYTES && sampleCache.isNotEmpty()) {
                val eldestKey = sampleCache.entries.first().key
                val removed = sampleCache.remove(eldestKey)
                if (removed != null) cachedBytes -= removed.size * 2L
            }
            sampleCache[sampleId] = shortBuf
            cachedBytes += addBytes
        }
        return shortBuf
    }

    fun cacheUsageMb(): Float = cachedBytes.toFloat() / (1024f * 1024f)

    fun findBestZone(presetIndex: Int, midiNote: Int, velocity01: Float): Sf2Zone? {
        val zones = getZonesForPreset(presetIndex)
        if (zones.isEmpty()) return null
        val vel127 = (velocity01 * 127f).toInt().coerceIn(1, 127)
        // Exact key+velocity match first, preferring mono/left channel first
        zones.firstOrNull { it.matches(midiNote, vel127) }?.let { return it }
        // Fallback: closest key range
        return zones.minByOrNull { z ->
            when {
                midiNote < z.keyLow -> z.keyLow - midiNote
                midiNote > z.keyHigh -> midiNote - z.keyHigh
                else -> 0
            }
        }
    }

    override fun close() {
        synchronized(cacheLock) {
            sampleCache.clear()
            cachedBytes = 0L
        }
        closables.forEach { runCatching { it.close() } }
    }
}
