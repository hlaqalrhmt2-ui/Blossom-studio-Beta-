package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.example.model.AudioRecordingClip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/**
 * Captures live microphone audio via Android AudioRecord into 44.1kHz 16-bit mono WAV files,
 * streaming live input level meter and extracting waveform peaks for the Playlist.
 */
class LiveAudioRecorder(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordJob: Job? = null
    @Volatile private var recording = false
    private var startedAtMs = 0L

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _inputLevel = MutableStateFlow(0f)
    val inputLevel: StateFlow<Float> = _inputLevel.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startRecording(onError: (String) -> Unit): Boolean {
        if (recording) return false
        val minBuf = AudioRecord.getMinBufferSize(
            STUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("الميكروفون غير متاح حالياً على هذا الجهاز.")
            return false
        }

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                STUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            Log.e("LiveRecorder", "Failed to create AudioRecord", e)
            onError("تعذر تهيئة التسجيل: ${e.localizedMessage ?: "خطأ غير معروف"}")
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("تحقق من منح إذن الميكروفون ثم أعد المحاولة.")
            return false
        }

        recording = true
        startedAtMs = System.currentTimeMillis()
        _isRecording.value = true
        _elapsedMs.value = 0L
        pcmAccumulator = ByteArrayOutputStream()
        peakBuckets.clear()

        recordJob = scope.launch {
            val buffer = ShortArray(minBuf)
            val byteBuf = ByteBuffer.allocate(minBuf * 2).order(ByteOrder.LITTLE_ENDIAN)
            try {
                recorder.startRecording()
                while (isActive && recording) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var peak = 0
                        byteBuf.clear()
                        for (i in 0 until read) {
                            val s = buffer[i]
                            byteBuf.putShort(s)
                            val a = abs(s.toInt())
                            if (a > peak) peak = a
                        }
                        pcmAccumulator?.write(byteBuf.array(), 0, read * 2)
                        val normPeak = (peak / 32768f).coerceIn(0f, 1f)
                        _inputLevel.value = max(normPeak, _inputLevel.value * 0.65f)
                        if (peakBuckets.size < 4000) peakBuckets.add(normPeak)
                        _elapsedMs.value = System.currentTimeMillis() - startedAtMs
                    }
                }
            } catch (e: Exception) {
                Log.e("LiveRecorder", "Recording loop error", e)
            } finally {
                try {
                    recorder.stop()
                } catch (_: Exception) { }
                recorder.release()
                _inputLevel.value = 0f
            }
        }
        return true
    }

    private var pcmAccumulator: ByteArrayOutputStream? = null
    private val peakBuckets = mutableListOf<Float>()

    suspend fun stopRecordingAndSave(clipName: String): AudioRecordingClip? {
        if (!recording) return null
        recording = false
        _isRecording.value = false
        recordJob?.join()
        recordJob = null

        val rawBytes = pcmAccumulator?.toByteArray() ?: return null
        pcmAccumulator = null
        if (rawBytes.isEmpty()) return null

        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val fileId = "rec_${System.currentTimeMillis()}"
        val wavFile = File(dir, "$fileId.wav")

        writeMonoWav(wavFile, rawBytes, STUDIO_SAMPLE_RATE)
        val durationMs = ((rawBytes.size / 2).toLong() * 1000L) / STUDIO_SAMPLE_RATE

        // Downsample peaks to 48 bars for crisp UI waveform rendering
        val bars = 48
        val peaks = if (peakBuckets.isEmpty()) {
            List(bars) { 0.1f }
        } else {
            List(bars) { b ->
                val start = (b * peakBuckets.size) / bars
                val end = (((b + 1) * peakBuckets.size) / bars).coerceAtLeast(start + 1).coerceAtMost(peakBuckets.size)
                peakBuckets.subList(start, end).maxOrNull() ?: 0.05f
            }
        }

        return AudioRecordingClip(
            id = fileId,
            name = clipName,
            filePath = wavFile.absolutePath,
            durationMs = durationMs,
            waveformPeaks = peaks,
            createdAtMs = System.currentTimeMillis()
        )
    }

    private fun writeMonoWav(file: File, pcmBytes: ByteArray, sampleRate: Int) {
        val totalDataLen = pcmBytes.size + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2) // block align
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(pcmBytes.size)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcmBytes)
        }
    }
}
