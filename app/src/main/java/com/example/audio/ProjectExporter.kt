package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.core.content.FileProvider
import com.example.model.StudioProject
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(
    val titleAr: String,
    val titleEn: String,
    val extension: String,
    val mimeType: String,
    val subtitleAr: String
) {
    WAV("صوت WAV غير مضغوط", "WAV 16-bit / 44.1kHz", "wav", "audio/wav", "جودة استوديو كاملة للاستخدام الاحترافي"),
    M4A_AAC("صوت مضغوط عالي الجودة", "M4A / AAC-LC 192kbps", "m4a", "audio/mp4", "بديل Android الأصلي عالي الكفاءة للـ MP3"),
    MIDI("ملف نوتات MIDI قياسي", "Standard MIDI (.mid)", "mid", "audio/midi", "يفتح مباشرة في FL Studio و Ableton Live"),
    STEMS_ZIP("حزمة Stems + MIDI", "WAV Stems + MIDI (.zip)", "zip", "application/zip", "كل قناة صوتية في ملف WAV منفصل + MIDI"),
    DAW_BRIDGE("مشروع Blossom / FL Bridge", "Project Bundle (.json)", "json", "application/json", "ملف مشروع كامل للنسخ الاحتياطي وتبادل الإعدادات")
}

data class ExportResult(
    val file: File,
    val format: ExportFormat,
    val sizeBytes: Long
)

/**
 * Exports real playable WAV, AAC/M4A (via MediaCodec), Standard MIDI Format 1,
 * per-track Stems ZIP, and structured DAW project JSON bundles via FileProvider.
 */
class ProjectExporter(
    private val context: Context,
    private val audioEngine: AudioEngine
) {
    private val exportDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    fun exportProject(project: StudioProject, format: ExportFormat, bars: Int = 4): ExportResult {
        val safeName = project.title
            .replace(Regex("[^\\p{L}\\p{N}_\\- ]"), "")
            .trim()
            .replace(" ", "_")
            .ifBlank { "blossom_project" }

        val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.${format.extension}")
        when (format) {
            ExportFormat.WAV -> {
                val pcm = audioEngine.renderOfflinePcm(project, bars)
                writeStereoWav(outFile, pcm, STUDIO_SAMPLE_RATE)
            }
            ExportFormat.M4A_AAC -> {
                val pcm = audioEngine.renderOfflinePcm(project, bars)
                if (!encodeAacM4a(outFile, pcm, STUDIO_SAMPLE_RATE)) {
                    // Fallback transparently to WAV header with honest exception
                    throw IllegalStateException("ترميز AAC غير مدعوم على هذا الجهاز؛ اختر WAV.")
                }
            }
            ExportFormat.MIDI -> {
                outFile.writeBytes(buildStandardMidi(project, bars))
            }
            ExportFormat.STEMS_ZIP -> {
                ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                    // Master MIDI
                    zip.putNextEntry(ZipEntry("${safeName}_arrangement.mid"))
                    zip.write(buildStandardMidi(project, bars))
                    zip.closeEntry()

                    // Project manifest for FL Studio / Ableton Live bridge
                    zip.putNextEntry(ZipEntry("${safeName}_blossom_project.json"))
                    zip.write(buildProjectJson(project).toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    // Individual WAV stems
                    for (track in project.tracks.take(8)) {
                        val stemPcm = audioEngine.renderOfflinePcm(project, bars, onlyTrackId = track.id)
                        val tmp = File(exportDir, "tmp_${track.id}.wav")
                        writeStereoWav(tmp, stemPcm, STUDIO_SAMPLE_RATE)
                        val cleanTrack = track.name.replace(Regex("[^\\p{L}\\p{N}_\\-]"), "_").ifBlank { track.id }
                        zip.putNextEntry(ZipEntry("stems/${cleanTrack}.wav"))
                        zip.write(tmp.readBytes())
                        zip.closeEntry()
                        tmp.delete()
                    }
                }
            }
            ExportFormat.DAW_BRIDGE -> {
                outFile.writeText(buildProjectJson(project), Charsets.UTF_8)
            }
        }
        return ExportResult(outFile, format, outFile.length())
    }

    fun buildShareIntent(result: ExportResult): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            result.file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = result.format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Blossom Studio Export: ${result.file.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun writeStereoWav(file: File, pcm: ShortArray, sampleRate: Int) {
        val pcmByteSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(pcmByteSize + 36)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(2) // Stereo
            putInt(sampleRate)
            putInt(sampleRate * 4)
            putShort(4) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray())
            putInt(pcmByteSize)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            val buf = ByteBuffer.allocate(pcmByteSize).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcm) buf.putShort(s)
            out.write(buf.array())
        }
    }

    private fun encodeAacM4a(outputFile: File, pcm: ShortArray, sampleRate: Int): Boolean {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false

        val pcmBytes = ByteArray(pcm.size * 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm)
        val totalBytes = pcmBytes.size
        var offset = 0
        var totalFramesWritten = 0L
        var sawInputEos = false
        var sawOutputEos = false
        val bufferInfo = MediaCodec.BufferInfo()

        try {
            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        inBuf.clear()
                        val remaining = totalBytes - offset
                        if (remaining <= 0) {
                            val pts = (totalFramesWritten * 1_000_000L) / sampleRate
                            codec.queueInputBuffer(inIdx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            val toCopy = minOf(remaining, inBuf.remaining())
                            inBuf.put(pcmBytes, offset, toCopy)
                            val pts = (totalFramesWritten * 1_000_000L) / sampleRate
                            codec.queueInputBuffer(inIdx, 0, toCopy, pts, 0)
                            offset += toCopy
                            totalFramesWritten += toCopy / 4
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }
            }
            return muxerStarted && outputFile.exists() && outputFile.length() > 0L
        } finally {
            codec.stop()
            codec.release()
            if (muxerStarted) {
                try { muxer.stop() } catch (_: Exception) { }
            }
            muxer.release()
        }
    }

    /**
     * Generates a valid Standard MIDI File (SMF Format 1) importable directly into
     * FL Studio, Ableton Live, Logic Pro, and Cubase.
     */
    private fun buildStandardMidi(project: StudioProject, bars: Int): ByteArray {
        val tpq = 480
        val ticksPerStep = tpq / 4 // 16th note
        val stepCount = project.stepCount.coerceIn(8, 32)
        val totalSteps = bars * 16
        val tracksOut = mutableListOf<ByteArray>()

        // Track 0: Tempo track
        val tempoTrack = ByteArrayOutputStream()
        val usPerQuarter = 60_000_000 / project.bpm.coerceIn(40, 240)
        tempoTrack.write(byteArrayOf(0x00, 0xFF.toByte(), 0x51, 0x03))
        tempoTrack.write((usPerQuarter shr 16) and 0xFF)
        tempoTrack.write((usPerQuarter shr 8) and 0xFF)
        tempoTrack.write(usPerQuarter and 0xFF)
        tempoTrack.write(byteArrayOf(0x00, 0xFF.toByte(), 0x2F, 0x00))
        tracksOut.add(wrapMidiTrack(tempoTrack.toByteArray()))

        // One track per studio channel
        for ((idx, track) in project.tracks.withIndex()) {
            val ch = if (track.effectiveParams().isPercussive) 9 else (idx % 15).let { if (it >= 9) it + 1 else it }
            data class Ev(val tick: Int, val on: Boolean, val note: Int, val vel: Int)
            val events = mutableListOf<Ev>()
            val baseNote = track.effectiveParams().baseMidiNote.coerceIn(24, 108)

            for (s in 0 until totalSteps) {
                val patternStep = s % stepCount
                val cell = track.steps.getOrNull(patternStep)
                if (cell?.active == true) {
                    val tick = s * ticksPerStep
                    val vel = (cell.velocity * 127).toInt().coerceIn(1, 127)
                    events.add(Ev(tick, true, baseNote, vel))
                    events.add(Ev(tick + ticksPerStep - 10, false, baseNote, 0))
                }
                for (n in track.notes) {
                    if (n.startStep == patternStep) {
                        val tick = s * ticksPerStep
                        val vel = (n.velocity * 127).toInt().coerceIn(1, 127)
                        events.add(Ev(tick, true, n.midiNote.coerceIn(12, 120), vel))
                        events.add(Ev(tick + n.lengthSteps * ticksPerStep - 10, false, n.midiNote.coerceIn(12, 120), 0))
                    }
                }
            }
            events.sortWith(compareBy({ it.tick }, { if (it.on) 1 else 0 }))

            val trk = ByteArrayOutputStream()
            val nameBytes = track.name.take(30).toByteArray(Charsets.US_ASCII)
            trk.write(0x00)
            trk.write(0xFF)
            trk.write(0x03)
            trk.write(vlq(nameBytes.size))
            trk.write(nameBytes)

            var lastTick = 0
            for (ev in events) {
                val delta = (ev.tick - lastTick).coerceAtLeast(0)
                lastTick = ev.tick
                trk.write(vlq(delta))
                val status = (if (ev.on) 0x90 else 0x80) or ch
                trk.write(status)
                trk.write(ev.note)
                trk.write(ev.vel)
            }
            trk.write(byteArrayOf(0x00, 0xFF.toByte(), 0x2F, 0x00))
            tracksOut.add(wrapMidiTrack(trk.toByteArray()))
        }

        val fileOut = ByteArrayOutputStream()
        fileOut.write("MThd".toByteArray())
        fileOut.write(ByteBuffer.allocate(4).putInt(6).array())
        fileOut.write(ByteBuffer.allocate(2).putShort(1).array()) // Format 1
        fileOut.write(ByteBuffer.allocate(2).putShort(tracksOut.size.toShort()).array())
        fileOut.write(ByteBuffer.allocate(2).putShort(tpq.toShort()).array())
        tracksOut.forEach { fileOut.write(it) }
        return fileOut.toByteArray()
    }

    private fun wrapMidiTrack(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("MTrk".toByteArray())
        out.write(ByteBuffer.allocate(4).putInt(data.size).array())
        out.write(data)
        return out.toByteArray()
    }

    private fun vlq(value: Int): ByteArray {
        var v = value
        val bytes = mutableListOf<Byte>((v and 0x7F).toByte())
        v = v ushr 7
        while (v > 0) {
            bytes.add(0, ((v and 0x7F) or 0x80).toByte())
            v = v ushr 7
        }
        return bytes.toByteArray()
    }

    fun buildProjectJson(project: StudioProject): String {
        val root = JSONObject().apply {
            put("format", "blossom_studio_v1")
            put("compatibleWith", JSONArray(listOf("FL Studio (via MIDI + WAV Stems)", "Ableton Live (via MIDI + WAV Stems)")))
            put("id", project.id)
            put("title", project.title)
            put("genre", project.genre)
            put("bpm", project.bpm)
            put("swing", project.swing.toDouble())
            put("scaleRoot", project.scaleRoot)
            put("scaleType", project.scaleType.name)
            put("stepCount", project.stepCount)
            put("totalTrackedSeconds", project.totalTrackedSeconds)
            put("deadlineAtMs", project.deadlineAtMs ?: JSONObject.NULL)
            put("updatedAtMs", project.updatedAtMs)
            put("tracks", JSONArray().apply {
                project.tracks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("name", t.name)
                        put("presetId", t.presetId)
                        put("colorIndex", t.colorIndex)
                        put("mixerChannel", t.mixerChannel)
                        put("volume", t.volume.toDouble())
                        put("pan", t.pan.toDouble())
                        put("muted", t.muted)
                        put("solo", t.solo)
                        put("steps", JSONArray().apply {
                            t.steps.forEach { st ->
                                put(JSONObject().apply {
                                    put("active", st.active)
                                    put("velocity", st.velocity.toDouble())
                                })
                            }
                        })
                        put("notes", JSONArray().apply {
                            t.notes.forEach { n ->
                                put(JSONObject().apply {
                                    put("id", n.id)
                                    put("midiNote", n.midiNote)
                                    put("startStep", n.startStep)
                                    put("lengthSteps", n.lengthSteps)
                                    put("velocity", n.velocity.toDouble())
                                })
                            }
                        })
                    })
                }
            })
            put("mixerChannels", JSONArray().apply {
                project.mixerChannels.forEach { ch ->
                    put(JSONObject().apply {
                        put("index", ch.index)
                        put("label", ch.label)
                        put("volume", ch.volume.toDouble())
                        put("pan", ch.pan.toDouble())
                        put("muted", ch.muted)
                        put("solo", ch.solo)
                        put("eqLow", ch.eqLow.toDouble())
                        put("eqMid", ch.eqMid.toDouble())
                        put("eqHigh", ch.eqHigh.toDouble())
                    })
                }
            })
            put("tasks", JSONArray().apply {
                project.tasks.forEach { task ->
                    put(JSONObject().apply {
                        put("id", task.id)
                        put("title", task.title)
                        put("stage", task.stage.name)
                        put("completed", task.completed)
                        put("priorityHigh", task.priorityHigh)
                    })
                }
            })
        }
        return root.toString(2)
    }
}
