package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min

data class ImportedSample(
    val id: String,
    val name: String,
    val filePath: String,
    val sampleRate: Int,
    val pcm: FloatArray
)

sealed interface SampleImportResult {
    data class Success(val sample: ImportedSample) : SampleImportResult
    data class Error(val messageAr: String) : SampleImportResult
}

/**
 * Zero-permission audio importer supporting WAV (PCM 8/16/24/32-bit, float32) and
 * compressed formats (MP3, M4A, OGG, FLAC) via MediaExtractor + MediaCodec.
 * Copies into app-private filesDir/samples and resamples cleanly to the engine's native rate.
 */
object SampleImporter {
    private const val MAX_DURATION_SEC = 10.0

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        targetSampleRate: Int
    ): SampleImportResult = withContext(Dispatchers.IO) {
        try {
            val displayName = queryDisplayName(context, uri) ?: "sample_${System.currentTimeMillis()}"
            val cleanBase = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48)
            val ext = displayName.substringAfterLast('.', "wav").lowercase()
            val samplesDir = File(context.filesDir, "samples").apply { mkdirs() }
            val destFile = File(samplesDir, "${System.currentTimeMillis()}_$cleanBase")

            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext SampleImportResult.Error("تعذر قراءة الملف الصوتي المختار.")

            val decoded = if (ext == "wav") {
                decodeWavFile(destFile) ?: decodeWithMediaCodec(destFile)
            } else {
                decodeWithMediaCodec(destFile)
            } ?: return@withContext SampleImportResult.Error("صيغة الملف غير مدعومة أو الملف تالف ($ext).")

            val (monoPcm, srcRate) = decoded
            if (monoPcm.isEmpty()) {
                return@withContext SampleImportResult.Error("الملف الصوتي فارغ.")
            }

            val maxSamples = (srcRate * MAX_DURATION_SEC).toInt().coerceAtLeast(1024)
            val trimmed = if (monoPcm.size > maxSamples) monoPcm.copyOf(maxSamples) else monoPcm
            val resampled = resampleLinear(trimmed, srcRate, targetSampleRate)
            normalizeSoft(resampled)

            SampleImportResult.Success(
                ImportedSample(
                    id = "smp_${System.currentTimeMillis()}",
                    name = displayName.substringBeforeLast('.').take(18),
                    filePath = destFile.absolutePath,
                    sampleRate = targetSampleRate,
                    pcm = resampled
                )
            )
        } catch (e: Exception) {
            SampleImportResult.Error("فشل استيراد الصوت: ${e.localizedMessage ?: "خطأ غير متوقع"}")
        }
    }

    fun loadCachedFile(filePath: String, targetSampleRate: Int): FloatArray? {
        return try {
            val file = File(filePath)
            if (!file.exists()) return null
            val decoded = if (file.extension.lowercase() == "wav") {
                decodeWavFile(file) ?: decodeWithMediaCodec(file)
            } else {
                decodeWithMediaCodec(file)
            } ?: return null
            val (pcm, srcRate) = decoded
            val resampled = resampleLinear(pcm, srcRate, targetSampleRate)
            normalizeSoft(resampled)
            resampled
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun decodeWavBytes(bytes: ByteArray): Pair<FloatArray, Int>? {
        if (bytes.size < 44) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        var offset = 12
        var audioFormat = 1
        var numChannels = 1
        var sampleRate = 44100
        var bitsPerSample = 16
        var dataStart = -1
        var dataSize = 0

        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4)
            if (chunkSize < 0 || offset + 8 + chunkSize > bytes.size) break
            if (chunkId == "fmt " && chunkSize >= 16) {
                audioFormat = bb.getShort(offset + 8).toInt() and 0xFFFF
                numChannels = bb.getShort(offset + 10).toInt() and 0xFFFF
                sampleRate = bb.getInt(offset + 12)
                bitsPerSample = bb.getShort(offset + 22).toInt() and 0xFFFF
            } else if (chunkId == "data") {
                dataStart = offset + 8
                dataSize = chunkSize
                break
            }
            offset += 8 + chunkSize + (chunkSize and 1)
        }

        if (dataStart < 0 || numChannels <= 0 || sampleRate <= 0) return null
        val bytesPerSample = (bitsPerSample / 8).coerceAtLeast(1)
        val frameSize = bytesPerSample * numChannels
        val totalFrames = dataSize / frameSize
        val out = FloatArray(totalFrames)

        var pos = dataStart
        for (i in 0 until totalFrames) {
            var sum = 0f
            for (ch in 0 until numChannels) {
                if (pos + bytesPerSample > bytes.size) break
                val s = when {
                    audioFormat == 3 && bitsPerSample == 32 -> bb.getFloat(pos)
                    bitsPerSample == 8 -> ((bytes[pos].toInt() and 0xFF) - 128) / 128f
                    bitsPerSample == 16 -> bb.getShort(pos) / 32768f
                    bitsPerSample == 24 -> {
                        val b0 = bytes[pos].toInt() and 0xFF
                        val b1 = bytes[pos + 1].toInt() and 0xFF
                        val b2 = bytes[pos + 2].toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
                    }
                    bitsPerSample == 32 -> bb.getInt(pos) / 2147483648f
                    else -> 0f
                }
                sum += s
                pos += bytesPerSample
            }
            out[i] = (sum / numChannels).coerceIn(-1f, 1f)
        }
        return out to sampleRate
    }

    private fun decodeWavFile(file: File): Pair<FloatArray, Int>? = try {
        decodeWavBytes(file.readBytes())
    } catch (_: Exception) {
        null
    }

    private fun decodeWithMediaCodec(file: File): Pair<FloatArray, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = f
                    break
                }
            }
            if (audioTrack < 0 || format == null) return null
            extractor.selectTrack(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val pcmBytes = ByteArrayOutputStream()
            var inputDone = false
            var outputDone = false
            val maxBytes = (sampleRate * channels * 2 * MAX_DURATION_SEC).toInt()

            while (!outputDone && pcmBytes.size() < maxBytes) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        val chunk = ByteArray(info.size)
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        outBuf.get(chunk)
                        pcmBytes.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            val raw = pcmBytes.toByteArray()
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val totalFrames = raw.size / (2 * channels.coerceAtLeast(1))
            val out = FloatArray(totalFrames)
            for (i in 0 until totalFrames) {
                var sum = 0f
                for (ch in 0 until channels) {
                    val off = (i * channels + ch) * 2
                    if (off + 2 <= raw.size) {
                        sum += bb.getShort(off) / 32768f
                    }
                }
                out[i] = (sum / channels.coerceAtLeast(1)).coerceIn(-1f, 1f)
            }
            out to sampleRate
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun resampleLinear(src: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        if (src.isEmpty() || srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) return src
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstLen = (src.size / ratio).toInt().coerceAtLeast(1)
        val dst = FloatArray(dstLen)
        val last = src.size - 1
        for (i in 0 until dstLen) {
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, last)
            val next = min(idx + 1, last)
            val frac = (pos - idx).toFloat()
            dst[i] = src[idx] + (src[next] - src[idx]) * frac
        }
        return dst
    }

    private fun normalizeSoft(pcm: FloatArray) {
        var peak = 0f
        for (s in pcm) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        if (peak > 0.005f) {
            val scale = 0.92f / peak
            for (i in pcm.indices) {
                pcm[i] = (pcm[i] * scale).coerceIn(-1f, 1f)
            }
        }
    }
}
