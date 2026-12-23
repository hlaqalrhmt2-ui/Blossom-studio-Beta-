package com.example.audio

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Resolved multi-sampled SoundFont 2 zone ready for zero-allocation playback inside [SynthVoice].
 */
data class Sf2ResolvedZone(
    val pcm: FloatArray,
    val pitchSemitones: Float,
    val loopStart: Int,
    val loopEnd: Int,
    val sampleRate: Int,
    val releaseSec: Float,
    val sampleName: String
)

private data class Sf2PresetHeader(
    val name: String,
    val preset: Int,
    val bank: Int,
    val bagIndex: Int
)

private data class Sf2InstHeader(
    val name: String,
    val bagIndex: Int
)

private data class Sf2Bag(
    val genIndex: Int
)

private data class Sf2Gen(
    val oper: Int,
    val rawAmount: Int // unsigned 16-bit
) {
    val signedAmount: Int get() = rawAmount.toShort().toInt()
    val loByte: Int get() = rawAmount and 0xFF
    val hiByte: Int get() = (rawAmount ushr 8) and 0xFF
}

private data class Sf2SampleHeader(
    val name: String,
    val start: Long,
    val end: Long,
    val startLoop: Long,
    val endLoop: Long,
    val sampleRate: Int,
    val originalPitch: Int,
    val pitchCorrection: Int,
    val sampleType: Int
)

private data class ZoneMatch(
    val sample: Sf2SampleHeader,
    val sampleStart: Long,
    val sampleEnd: Long,
    val loopStart: Long,
    val loopEnd: Long,
    val looping: Boolean,
    val rootKey: Int,
    val coarseTune: Int,
    val fineTune: Int,
    val releaseSec: Float
)

/**
 * Pure-Kotlin memory-safe SoundFont 2 (`.sf2`) RIFF/`sfbk` parser & on-demand PCM zone loader.
 *
 * Only metadata (`pdta`) is kept in RAM; the multi-hundred-MB/multi-GB `sdta/smpl` waveform pool
 * is read strictly slice-by-slice via [RandomAccessFile] or an in-memory backing array and cached
 * in a bounded 24 MB LRU-like pool so the real-time audio render thread never performs disk I/O.
 */
class Sf2SoundFont private constructor(
    val name: String,
    val sourceFile: File?,
    private val memoryBytes: ByteArray?,
    private val smplOffset: Long,
    private val smplSizeBytes: Long,
    private val presets: List<Sf2PresetHeader>,
    private val pBags: List<Sf2Bag>,
    private val pGens: List<Sf2Gen>,
    private val insts: List<Sf2InstHeader>,
    private val iBags: List<Sf2Bag>,
    private val iGens: List<Sf2Gen>,
    private val samples: List<Sf2SampleHeader>
) : Closeable {

    private var raf: RandomAccessFile? = sourceFile?.let { RandomAccessFile(it, "r") }
    private val fileLock = Any()

    // Lock-free lookup map for the real-time audio thread
    private val zoneCache = ConcurrentHashMap<Long, Sf2ResolvedZone>()
    private val cacheOrder = ConcurrentLinkedQueue<Pair<Long, Int>>()
    private val cachedFloats = AtomicInteger(0)

    // Index: (bank shl 16) or program -> preset index (skipping terminal EOP)
    private val presetMap: Map<Int, Int> = buildMap {
        for (i in 0 until (presets.size - 1).coerceAtLeast(0)) {
            val p = presets[i]
            val key = (p.bank shl 16) or p.preset
            putIfAbsent(key, i)
        }
    }

    val presetCount: Int get() = (presets.size - 1).coerceAtLeast(0)
    val sampleCount: Int get() = (samples.size - 1).coerceAtLeast(0)

    fun hasBank(bank: Int): Boolean = presetMap.keys.any { (it ushr 16) == bank }

    /**
     * Zero-I/O, lock-free cache lookup safe to call directly on the real-time audio thread.
     */
    fun lookupCachedZone(bank: Int, program: Int, midiNote: Int, velocity: Int): Sf2ResolvedZone? {
        val key = makeCacheKey(bank, program, midiNote.coerceIn(0, 127), velBucket(velocity))
        return zoneCache[key]
    }

    /**
     * Resolves a preset/note/velocity zone, reads only its 16-bit PCM slice from disk (capped
     * safely to avoid OOM on giant libraries), resamples to [targetSampleRate] if needed, and
     * caches it for lock-free render-thread playback.
     */
    fun resolveAndCacheZone(
        bank: Int,
        program: Int,
        midiNote: Int,
        velocity: Int,
        targetSampleRate: Int
    ): Sf2ResolvedZone? {
        val note = midiNote.coerceIn(0, 127)
        val vel = velocity.coerceIn(1, 127)
        val cacheKey = makeCacheKey(bank, program, note, velBucket(vel))
        zoneCache[cacheKey]?.let { return it }

        val match = findZoneMatch(bank, program, note, vel) ?: return null
        val loaded = loadZonePcm(match, note, targetSampleRate) ?: return null

        zoneCache[cacheKey] = loaded
        val sizeFloats = loaded.pcm.size
        cacheOrder.add(cacheKey to sizeFloats)
        var total = cachedFloats.addAndGet(sizeFloats)
        while (total > MAX_CACHED_FLOATS) {
            val evicted = cacheOrder.poll() ?: break
            if (zoneCache.remove(evicted.first) != null) {
                total = cachedFloats.addAndGet(-evicted.second)
            }
        }
        return loaded
    }

    fun clearCache() {
        zoneCache.clear()
        cacheOrder.clear()
        cachedFloats.set(0)
    }

    private fun findZoneMatch(bank: Int, program: Int, note: Int, vel: Int): ZoneMatch? {
        val presetIdx = presetMap[(bank shl 16) or program]
            ?: (if (bank == 128) presetMap[(128 shl 16) or 0] else presetMap[program])
            ?: return null

        val pBagStart = presets[presetIdx].bagIndex
        val pBagEnd = presets.getOrNull(presetIdx + 1)?.bagIndex ?: return null
        if (pBagStart >= pBagEnd || pBagEnd > pBags.size) return null

        // Check global preset zone if the first bag lacks an instrument generator (41)
        var globalPInstCoarse = 0
        var globalPInstFine = 0
        val firstPGens = gensSlice(pBags, pGens, pBagStart)
        val hasGlobalP = firstPGens.none { it.oper == 41 }
        if (hasGlobalP) {
            for (g in firstPGens) {
                when (g.oper) {
                    51 -> globalPInstCoarse = g.signedAmount
                    52 -> globalPInstFine = g.signedAmount
                }
            }
        }

        val pStartIdx = if (hasGlobalP && pBagStart + 1 < pBagEnd) pBagStart + 1 else pBagStart
        for (pb in pStartIdx until pBagEnd) {
            val pgens = gensSlice(pBags, pGens, pb)
            val instId = pgens.lastOrNull { it.oper == 41 }?.rawAmount ?: continue
            if (instId >= insts.size - 1) continue

            var pKeyLo = 0; var pKeyHi = 127
            var pVelLo = 0; var pVelHi = 127
            var pCoarse = globalPInstCoarse; var pFine = globalPInstFine
            var pReleaseAdd = 0f

            for (g in pgens) {
                when (g.oper) {
                    43 -> { pKeyLo = g.loByte; pKeyHi = g.hiByte }
                    44 -> { pVelLo = g.loByte; pVelHi = g.hiByte }
                    51 -> pCoarse += g.signedAmount
                    52 -> pFine += g.signedAmount
                    38 -> pReleaseAdd = timecentsToSec(g.signedAmount)
                }
            }
            if (note !in pKeyLo..pKeyHi || vel !in pVelLo..pVelHi) continue

            val instMatch = findInstZone(instId, note, vel, pCoarse, pFine, pReleaseAdd)
            if (instMatch != null) return instMatch
        }
        return null
    }

    private fun findInstZone(
        instId: Int,
        note: Int,
        vel: Int,
        pCoarse: Int,
        pFine: Int,
        pReleaseOverride: Float
    ): ZoneMatch? {
        val iBagStart = insts[instId].bagIndex
        val iBagEnd = insts.getOrNull(instId + 1)?.bagIndex ?: return null
        if (iBagStart >= iBagEnd || iBagEnd > iBags.size) return null

        var gStartAdd = 0L; var gEndAdd = 0L
        var gLoopStartAdd = 0L; var gLoopEndAdd = 0L
        var gCoarse = 0; var gFine = 0
        var gSampleModes = 0
        var gRootKey = -1
        var gReleaseTc = -12000

        val firstIGens = gensSlice(iBags, iGens, iBagStart)
        val hasGlobalI = firstIGens.none { it.oper == 53 }
        if (hasGlobalI) {
            for (g in firstIGens) {
                when (g.oper) {
                    0 -> gStartAdd += g.signedAmount
                    1 -> gEndAdd += g.signedAmount
                    2 -> gLoopStartAdd += g.signedAmount
                    3 -> gLoopEndAdd += g.signedAmount
                    4 -> gStartAdd += g.signedAmount.toLong() * 32768L
                    12 -> gEndAdd += g.signedAmount.toLong() * 32768L
                    45 -> gLoopStartAdd += g.signedAmount.toLong() * 32768L
                    50 -> gLoopEndAdd += g.signedAmount.toLong() * 32768L
                    51 -> gCoarse = g.signedAmount
                    52 -> gFine = g.signedAmount
                    54 -> gSampleModes = g.rawAmount
                    58 -> gRootKey = g.rawAmount
                    38 -> gReleaseTc = g.signedAmount
                }
            }
        }

        val iStartIdx = if (hasGlobalI && iBagStart + 1 < iBagEnd) iBagStart + 1 else iBagStart
        for (ib in iStartIdx until iBagEnd) {
            val igens = gensSlice(iBags, iGens, ib)
            val sampleId = igens.lastOrNull { it.oper == 53 }?.rawAmount ?: continue
            if (sampleId >= samples.size - 1) continue

            var keyLo = 0; var keyHi = 127
            var velLo = 0; var velHi = 127
            var startAdd = gStartAdd; var endAdd = gEndAdd
            var loopStartAdd = gLoopStartAdd; var loopEndAdd = gLoopEndAdd
            var coarse = gCoarse; var fine = gFine
            var sampleModes = gSampleModes
            var rootKey = gRootKey
            var releaseTc = gReleaseTc

            for (g in igens) {
                when (g.oper) {
                    43 -> { keyLo = g.loByte; keyHi = g.hiByte }
                    44 -> { velLo = g.loByte; velHi = g.hiByte }
                    0 -> startAdd += g.signedAmount
                    1 -> endAdd += g.signedAmount
                    2 -> loopStartAdd += g.signedAmount
                    3 -> loopEndAdd += g.signedAmount
                    4 -> startAdd += g.signedAmount.toLong() * 32768L
                    12 -> endAdd += g.signedAmount.toLong() * 32768L
                    45 -> loopStartAdd += g.signedAmount.toLong() * 32768L
                    50 -> loopEndAdd += g.signedAmount.toLong() * 32768L
                    51 -> coarse = g.signedAmount
                    52 -> fine = g.signedAmount
                    54 -> sampleModes = g.rawAmount
                    58 -> rootKey = g.rawAmount
                    38 -> releaseTc = g.signedAmount
                }
            }
            if (note !in keyLo..keyHi || vel !in velLo..velHi) continue

            val sh = samples[sampleId]
            val sStart = (sh.start + startAdd).coerceAtLeast(0L)
            val sEnd = (sh.end + endAdd).coerceAtLeast(sStart + 8L)
            val lStart = (sh.startLoop + loopStartAdd) - sStart
            val lEnd = (sh.endLoop + loopEndAdd) - sStart
            val resolvedRoot = if (rootKey in 0..127) rootKey else sh.originalPitch.coerceIn(0, 127)
            val relSec = if (pReleaseOverride > 0f) pReleaseOverride else timecentsToSec(releaseTc).coerceIn(0.03f, 2.2f)
            val looping = (sampleModes == 1 || sampleModes == 3) && lEnd > lStart + 16L

            return ZoneMatch(
                sample = sh,
                sampleStart = sStart,
                sampleEnd = sEnd,
                loopStart = lStart,
                loopEnd = lEnd,
                looping = looping,
                rootKey = resolvedRoot,
                coarseTune = coarse + pCoarse,
                fineTune = fine + pFine + sh.pitchCorrection,
                releaseSec = relSec
            )
        }
        return null
    }

    private fun loadZonePcm(match: ZoneMatch, midiNote: Int, targetSampleRate: Int): Sf2ResolvedZone? {
        val sh = match.sample
        val srcRate = sh.sampleRate.coerceIn(8000, 96000)
        val totalAvailableSamples = (smplSizeBytes / 2L).coerceAtLeast(0L)
        if (match.sampleStart >= totalAvailableSamples) return null

        val maxSliceSamples = (srcRate * MAX_SAMPLE_SECONDS).toLong()
        val endClamped = match.sampleEnd.coerceAtMost(totalAvailableSamples)
        val frameCount = (endClamped - match.sampleStart).coerceIn(0L, maxSliceSamples).toInt()
        if (frameCount < 8) return null

        val byteOffset = smplOffset + match.sampleStart * 2L
        val byteLen = frameCount * 2
        val raw = ByteArray(byteLen)

        if (memoryBytes != null) {
            if (byteOffset < 0 || byteOffset + byteLen > memoryBytes.size) return null
            System.arraycopy(memoryBytes, byteOffset.toInt(), raw, 0, byteLen)
        } else {
            val handle = raf ?: return null
            synchronized(fileLock) {
                handle.seek(byteOffset)
                handle.readFully(raw)
            }
        }

        val floatPcm = FloatArray(frameCount)
        var peak = 0f
        var i = 0
        while (i < frameCount) {
            val lo = raw[i * 2].toInt() and 0xFF
            val hi = raw[i * 2 + 1].toInt()
            val s = ((hi shl 8) or lo).toShort().toFloat() / 32768f
            floatPcm[i] = s
            val a = if (s < 0f) -s else s
            if (a > peak) peak = a
            i++
        }
        if (peak < 0.0005f) return null

        // Gently normalize quiet samples so SF2 banks match Blossom Studio synth loudness
        if (peak < 0.55f) {
            val gain = (0.82f / peak).coerceAtMost(3.2f)
            for (k in floatPcm.indices) floatPcm[k] *= gain
        }

        val ratio = targetSampleRate.toDouble() / srcRate.toDouble()
        val finalPcm: FloatArray
        val finalLoopStart: Int
        val finalLoopEnd: Int
        if (match.looping && match.loopEnd <= frameCount && match.loopStart >= 0) {
            if (kotlin.math.abs(ratio - 1.0) > 0.01) {
                finalPcm = SampleImporter.resampleLinear(floatPcm, srcRate, targetSampleRate)
                finalLoopStart = (match.loopStart * ratio).roundToInt().coerceIn(0, finalPcm.size - 16)
                finalLoopEnd = (match.loopEnd * ratio).roundToInt().coerceIn(finalLoopStart + 16, finalPcm.size - 1)
            } else {
                finalPcm = floatPcm
                finalLoopStart = match.loopStart.toInt().coerceIn(0, finalPcm.size - 16)
                finalLoopEnd = match.loopEnd.toInt().coerceIn(finalLoopStart + 16, finalPcm.size - 1)
            }
        } else {
            finalPcm = if (kotlin.math.abs(ratio - 1.0) > 0.01) {
                SampleImporter.resampleLinear(floatPcm, srcRate, targetSampleRate)
            } else {
                floatPcm
            }
            finalLoopStart = -1
            finalLoopEnd = -1
        }

        val semitones = (midiNote - match.rootKey) + match.coarseTune + (match.fineTune / 100f)
        return Sf2ResolvedZone(
            pcm = finalPcm,
            pitchSemitones = semitones.coerceIn(-36f, 36f),
            loopStart = finalLoopStart,
            loopEnd = finalLoopEnd,
            sampleRate = targetSampleRate,
            releaseSec = match.releaseSec,
            sampleName = sh.name
        )
    }

    private fun gensSlice(bags: List<Sf2Bag>, gens: List<Sf2Gen>, bagIdx: Int): List<Sf2Gen> {
        if (bagIdx < 0 || bagIdx >= bags.size - 1) return emptyList()
        val gStart = bags[bagIdx].genIndex.coerceIn(0, gens.size)
        val gEnd = bags[bagIdx + 1].genIndex.coerceIn(gStart, gens.size)
        return gens.subList(gStart, gEnd)
    }

    override fun close() {
        clearCache()
        synchronized(fileLock) {
            runCatching { raf?.close() }
            raf = null
        }
    }

    companion object {
        private const val MAX_SAMPLE_SECONDS = 10
        private const val MAX_CACHED_FLOATS = 6_000_000 // ~24 MB RAM cap

        private fun makeCacheKey(bank: Int, program: Int, note: Int, velBucket: Int): Long {
            return ((bank.toLong() and 0xFF) shl 24) or
                ((program.toLong() and 0xFF) shl 16) or
                ((note.toLong() and 0xFF) shl 8) or
                (velBucket.toLong() and 0xFF)
        }

        private fun velBucket(vel: Int): Int = (vel / 32).coerceIn(0, 3)

        private fun timecentsToSec(tc: Int): Float =
            if (tc <= -11999) 0.02f else 2.0.pow(tc / 1200.0).toFloat().coerceIn(0.01f, 3.5f)

        /**
         * Fast validation of RIFF/`sfbk` magic bytes without parsing the full bank.
         */
        fun isValidSf2File(file: File): Boolean {
            if (!file.exists() || file.length() < 64L) return false
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val hdr = ByteArray(12)
                    raf.readFully(hdr)
                    hdr.isSf2Magic()
                }
            }.getOrDefault(false)
        }

        fun ByteArray.isSf2Magic(): Boolean {
            if (size < 12) return false
            return this[0] == 'R'.code.toByte() && this[1] == 'I'.code.toByte() &&
                this[2] == 'F'.code.toByte() && this[3] == 'F'.code.toByte() &&
                this[8] == 's'.code.toByte() && this[9] == 'f'.code.toByte() &&
                this[10] == 'b'.code.toByte() && this[11] == 'k'.code.toByte()
        }

        fun open(file: File): Result<Sf2SoundFont> = runCatching {
            require(file.exists() && file.length() >= 64L) { "ملف SoundFont غير موجود أو تالف." }
            RandomAccessFile(file, "r").use { raf ->
                parseFromReader(
                    sourceFile = file,
                    memoryBytes = null,
                    totalLength = raf.length(),
                    readAt = { offset, len ->
                        val buf = ByteArray(len)
                        raf.seek(offset)
                        raf.readFully(buf)
                        buf
                    }
                )
            }
        }

        fun fromBytes(bytes: ByteArray): Result<Sf2SoundFont> = runCatching {
            require(bytes.size >= 64) { "Invalid SF2 byte buffer." }
            parseFromReader(
                sourceFile = null,
                memoryBytes = bytes,
                totalLength = bytes.size.toLong(),
                readAt = { offset, len ->
                    bytes.copyOfRange(offset.toInt(), (offset + len).toInt())
                }
            )
        }

        private fun parseFromReader(
            sourceFile: File?,
            memoryBytes: ByteArray?,
            totalLength: Long,
            readAt: (offset: Long, len: Int) -> ByteArray
        ): Sf2SoundFont {
            val riff = readAt(0L, 12)
            require(riff.isSf2Magic()) { "الملف ليس SoundFont 2 صالحاً (RIFF/sfbk مفقود)." }

            var bankName = sourceFile?.nameWithoutExtension ?: "SoundFont"
            var smplOffset = -1L
            var smplSize = 0L

            var phdrBytes = ByteArray(0)
            var pbagBytes = ByteArray(0)
            var pgenBytes = ByteArray(0)
            var instBytes = ByteArray(0)
            var ibagBytes = ByteArray(0)
            var igenBytes = ByteArray(0)
            var shdrBytes = ByteArray(0)

            var pos = 12L
            while (pos + 8L <= totalLength) {
                val hdr = readAt(pos, 8)
                val id = String(hdr, 0, 4, Charsets.US_ASCII)
                val size = u32LE(hdr, 4)
                val dataStart = pos + 8L
                val nextChunk = dataStart + size + (size and 1L)
                if (id == "LIST" && dataStart + 4L <= totalLength) {
                    val listType = String(readAt(dataStart, 4), Charsets.US_ASCII)
                    var subPos = dataStart + 4L
                    val listEnd = (dataStart + size).coerceAtMost(totalLength)
                    while (subPos + 8L <= listEnd) {
                        val sh = readAt(subPos, 8)
                        val subId = String(sh, 0, 4, Charsets.US_ASCII)
                        val subSize = u32LE(sh, 4)
                        val subDataStart = subPos + 8L
                        val subEnd = (subDataStart + subSize).coerceAtMost(listEnd)
                        val safeLen = (subEnd - subDataStart).coerceAtLeast(0L)

                        when (listType) {
                            "INFO" -> if (subId == "INAM" && safeLen in 1L..256L) {
                                bankName = cleanCString(readAt(subDataStart, safeLen.toInt()), 0, safeLen.toInt()).ifBlank { bankName }
                            }
                            "sdta" -> if (subId == "smpl") {
                                smplOffset = subDataStart
                                smplSize = safeLen
                            }
                            "pdta" -> if (safeLen <= 64_000_000L) {
                                val lenInt = safeLen.toInt()
                                when (subId) {
                                    "phdr" -> phdrBytes = readAt(subDataStart, lenInt)
                                    "pbag" -> pbagBytes = readAt(subDataStart, lenInt)
                                    "pgen" -> pgenBytes = readAt(subDataStart, lenInt)
                                    "inst" -> instBytes = readAt(subDataStart, lenInt)
                                    "ibag" -> ibagBytes = readAt(subDataStart, lenInt)
                                    "igen" -> igenBytes = readAt(subDataStart, lenInt)
                                    "shdr" -> shdrBytes = readAt(subDataStart, lenInt)
                                }
                            }
                        }
                        subPos = subDataStart + subSize + (subSize and 1L)
                    }
                }
                if (nextChunk <= pos) break
                pos = nextChunk
            }

            require(smplOffset >= 0L && smplSize > 0L) { "ملف SF2 لا يحتوي على عينات صوتية (sdta/smpl)." }
            require(phdrBytes.size >= 38 && shdrBytes.size >= 46) { "بنية SF2 غير مكتملة (pdta)." }

            return Sf2SoundFont(
                name = bankName,
                sourceFile = sourceFile,
                memoryBytes = memoryBytes,
                smplOffset = smplOffset,
                smplSizeBytes = smplSize,
                presets = parsePhdr(phdrBytes),
                pBags = parseBags(pbagBytes),
                pGens = parseGens(pgenBytes),
                insts = parseInst(instBytes),
                iBags = parseBags(ibagBytes),
                iGens = parseGens(igenBytes),
                samples = parseShdr(shdrBytes)
            )
        }

        private fun parsePhdr(b: ByteArray): List<Sf2PresetHeader> {
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val count = b.size / 38
            return List(count) { i ->
                val o = i * 38
                Sf2PresetHeader(
                    name = cleanCString(b, o, 20),
                    preset = bb.getShort(o + 20).toInt() and 0xFFFF,
                    bank = bb.getShort(o + 22).toInt() and 0xFFFF,
                    bagIndex = bb.getShort(o + 24).toInt() and 0xFFFF
                )
            }
        }

        private fun parseInst(b: ByteArray): List<Sf2InstHeader> {
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val count = b.size / 22
            return List(count) { i ->
                val o = i * 22
                Sf2InstHeader(
                    name = cleanCString(b, o, 20),
                    bagIndex = bb.getShort(o + 20).toInt() and 0xFFFF
                )
            }
        }

        private fun parseBags(b: ByteArray): List<Sf2Bag> {
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val count = b.size / 4
            return List(count) { i ->
                Sf2Bag(genIndex = bb.getShort(i * 4).toInt() and 0xFFFF)
            }
        }

        private fun parseGens(b: ByteArray): List<Sf2Gen> {
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val count = b.size / 4
            return List(count) { i ->
                val o = i * 4
                Sf2Gen(
                    oper = bb.getShort(o).toInt() and 0xFFFF,
                    rawAmount = bb.getShort(o + 2).toInt() and 0xFFFF
                )
            }
        }

        private fun parseShdr(b: ByteArray): List<Sf2SampleHeader> {
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val count = b.size / 46
            return List(count) { i ->
                val o = i * 46
                Sf2SampleHeader(
                    name = cleanCString(b, o, 20),
                    start = bb.getInt(o + 20).toLong() and 0xFFFFFFFFL,
                    end = bb.getInt(o + 24).toLong() and 0xFFFFFFFFL,
                    startLoop = bb.getInt(o + 28).toLong() and 0xFFFFFFFFL,
                    endLoop = bb.getInt(o + 32).toLong() and 0xFFFFFFFFL,
                    sampleRate = bb.getInt(o + 36),
                    originalPitch = b[o + 40].toInt() and 0xFF,
                    pitchCorrection = b[o + 41].toInt(),
                    sampleType = bb.getShort(o + 44).toInt() and 0xFFFF
                )
            }
        }

        private fun u32LE(b: ByteArray, offset: Int): Long {
            val b0 = b[offset].toLong() and 0xFFL
            val b1 = b[offset + 1].toLong() and 0xFFL
            val b2 = b[offset + 2].toLong() and 0xFFL
            val b3 = b[offset + 3].toLong() and 0xFFL
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        private fun cleanCString(b: ByteArray, start: Int, maxLen: Int): String {
            var end = start
            val limit = (start + maxLen).coerceAtMost(b.size)
            while (end < limit && b[end] != 0.toByte()) end++
            return String(b, start, end - start, Charsets.ISO_8859_1).trim()
        }
    }
}
