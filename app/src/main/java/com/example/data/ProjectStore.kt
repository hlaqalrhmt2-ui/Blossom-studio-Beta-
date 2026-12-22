package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.AudioRecordingClip
import com.example.model.BackupSnapshot
import com.example.model.DefaultProjectFactory
import com.example.model.FxSlot
import com.example.model.FxType
import com.example.model.MixerChannel
import com.example.model.LoopTemplate
import com.example.model.MpcPad
import com.example.model.PatternData
import com.example.model.PianoNote
import com.example.model.PlaylistClip
import com.example.model.ProjectTask
import com.example.model.ScaleType
import com.example.model.StepCell
import com.example.model.StudioProject
import com.example.model.StudioTrack
import com.example.model.TaskStage
import com.example.model.TimeLogEntry
import com.example.model.defaultFxRack
import com.example.model.defaultMixerChannels
import com.example.model.defaultMpcPads
import com.example.model.defaultPatterns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local durable project storage with automatic versioned JSON backup snapshots
 * and instant restore. Ready to mirror directly to Firestore once cloud auth is active.
 */
class ProjectStore(private val context: Context) {
    private val projectsDir: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    private val backupsDir: File
        get() = File(context.filesDir, "backups").apply { mkdirs() }

    fun loadAllProjects(): List<StudioProject> {
        val files = projectsDir.listFiles { f -> f.extension == "json" }.orEmpty()
        val parsed = files.mapNotNull { file ->
            try {
                fromJson(file.readText(Charsets.UTF_8))
            } catch (e: Exception) {
                Log.w("ProjectStore", "Skipped unreadable project ${file.name}", e)
                null
            }
        }.sortedByDescending { it.updatedAtMs }

        if (parsed.isEmpty()) {
            val starter = DefaultProjectFactory.createStarterProject()
            saveProject(starter)
            createBackup(starter, "نسخة البداية التلقائية")
            return listOf(starter)
        }
        return parsed
    }

    fun saveProject(project: StudioProject) {
        val updated = project.copy(updatedAtMs = System.currentTimeMillis())
        val file = File(projectsDir, "${updated.id}.json")
        file.writeText(toJson(updated), Charsets.UTF_8)
    }

    fun deleteProject(projectId: String) {
        File(projectsDir, "$projectId.json").delete()
    }

    fun createBackup(project: StudioProject, label: String): BackupSnapshot {
        val id = "bk_${System.currentTimeMillis()}"
        val snapshot = BackupSnapshot(
            id = id,
            projectId = project.id,
            projectTitle = project.title,
            createdAtMs = System.currentTimeMillis(),
            label = label
        )
        val wrapper = JSONObject().apply {
            put("meta", JSONObject().apply {
                put("id", snapshot.id)
                put("projectId", snapshot.projectId)
                put("projectTitle", snapshot.projectTitle)
                put("createdAtMs", snapshot.createdAtMs)
                put("label", snapshot.label)
            })
            put("project", JSONObject(toJson(project)))
        }
        File(backupsDir, "$id.json").writeText(wrapper.toString(), Charsets.UTF_8)

        // Keep newest 24 backups to keep storage tight
        backupsDir.listFiles { f -> f.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(24)
            ?.forEach { it.delete() }

        return snapshot
    }

    fun listBackups(): List<BackupSnapshot> {
        return backupsDir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { file ->
                try {
                    val meta = JSONObject(file.readText(Charsets.UTF_8)).getJSONObject("meta")
                    BackupSnapshot(
                        id = meta.getString("id"),
                        projectId = meta.getString("projectId"),
                        projectTitle = meta.getString("projectTitle"),
                        createdAtMs = meta.getLong("createdAtMs"),
                        label = meta.optString("label", "نسخة احتياطية")
                    )
                } catch (_: Exception) {
                    null
                }
            }
            .sortedByDescending { it.createdAtMs }
    }

    fun restoreBackup(backupId: String): StudioProject? {
        val file = File(backupsDir, "$backupId.json")
        if (!file.exists()) return null
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8)).getJSONObject("project")
            fromJson(obj.toString())?.also { saveProject(it) }
        } catch (e: Exception) {
            Log.e("ProjectStore", "Backup restore failed", e)
            null
        }
    }

    private fun toJson(p: StudioProject): String {
        val o = JSONObject()
        o.put("id", p.id)
        o.put("title", p.title)
        o.put("genre", p.genre)
        o.put("bpm", p.bpm)
        o.put("swing", p.swing.toDouble())
        o.put("scaleRoot", p.scaleRoot)
        o.put("scaleType", p.scaleType.name)
        o.put("stepCount", p.stepCount)
        o.put("activePatternId", p.activePatternId)
        o.put("deadlineAtMs", p.deadlineAtMs ?: JSONObject.NULL)
        o.put("totalTrackedSeconds", p.totalTrackedSeconds)
        o.put("updatedAtMs", p.updatedAtMs)

        o.put("tracks", JSONArray().apply {
            p.tracks.forEach { t ->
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
                    if (t.samplePath != null) put("samplePath", t.samplePath)
                    put("steps", JSONArray().apply {
                        t.steps.forEach { st ->
                            put(JSONObject().apply {
                                put("a", st.active)
                                put("v", st.velocity.toDouble())
                                put("p", st.probability.toDouble())
                            })
                        }
                    })
                    put("notes", JSONArray().apply {
                        t.notes.forEach { n ->
                            put(JSONObject().apply {
                                put("id", n.id)
                                put("m", n.midiNote)
                                put("s", n.startStep)
                                put("l", n.lengthSteps)
                                put("v", n.velocity.toDouble())
                            })
                        }
                    })
                })
            }
        })

        o.put("mixer", JSONArray().apply {
            p.mixerChannels.forEach { ch ->
                put(JSONObject().apply {
                    put("idx", ch.index)
                    put("label", ch.label)
                    put("vol", ch.volume.toDouble())
                    put("pan", ch.pan.toDouble())
                    put("muted", ch.muted)
                    put("solo", ch.solo)
                    put("low", ch.eqLow.toDouble())
                    put("mid", ch.eqMid.toDouble())
                    put("high", ch.eqHigh.toDouble())
                    put("fx", JSONArray().apply {
                        ch.fxSlots.forEach { fx ->
                            put(JSONObject().apply {
                                put("id", fx.id)
                                put("t", fx.type.name)
                                put("en", fx.enabled)
                                put("w", fx.wetMix.toDouble())
                                put("a", fx.paramA.toDouble())
                                put("b", fx.paramB.toDouble())
                            })
                        }
                    })
                })
            }
        })

        o.put("clips", JSONArray().apply {
            p.playlistClips.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("row", c.trackRow)
                    put("start", c.startBar)
                    put("len", c.lengthBars)
                    put("pid", c.patternId)
                    put("label", c.label)
                    put("color", c.colorIndex)
                    if (c.audioClipPath != null) put("audio", c.audioClipPath)
                })
            }
        })

        o.put("audioClips", JSONArray().apply {
            p.audioClips.forEach { ac ->
                put(JSONObject().apply {
                    put("id", ac.id)
                    put("name", ac.name)
                    put("path", ac.filePath)
                    put("dur", ac.durationMs)
                    put("at", ac.createdAtMs)
                    put("peaks", JSONArray(ac.waveformPeaks.map { it.toDouble() }))
                })
            }
        })

        o.put("tasks", JSONArray().apply {
            p.tasks.forEach { task ->
                put(JSONObject().apply {
                    put("id", task.id)
                    put("title", task.title)
                    put("stage", task.stage.name)
                    put("done", task.completed)
                    put("hi", task.priorityHigh)
                    if (task.dueAtMs != null) put("due", task.dueAtMs)
                })
            }
        })

        o.put("timeLogs", JSONArray().apply {
            p.timeLogs.forEach { log ->
                put(JSONObject().apply {
                    put("id", log.id)
                    put("sec", log.durationSeconds)
                    put("note", log.note)
                    put("at", log.timestampMs)
                })
            }
        })

        o.put("mpcPads", JSONArray().apply {
            p.mpcPads.forEach { pad ->
                put(JSONObject().apply {
                    put("i", pad.index)
                    put("b", pad.bank)
                    put("n", pad.name)
                    put("pid", pad.presetId)
                    put("c", pad.colorIndex)
                    put("m", pad.midiNote)
                    put("ps", pad.pitchSemitones.toDouble())
                    put("g", pad.gain.toDouble())
                    put("pan", pad.pan.toDouble())
                    put("ch", pad.chokeGroup)
                    put("mx", pad.mixerChannel)
                    if (pad.samplePath != null) put("sp", pad.samplePath)
                    if (pad.sampleName != null) put("sn", pad.sampleName)
                })
            }
        })

        return o.toString()
    }

    private fun fromJson(raw: String): StudioProject? {
        val o = JSONObject(raw)
        val tracks = mutableListOf<StudioTrack>()
        val tArr = o.optJSONArray("tracks")
        if (tArr != null) {
            for (i in 0 until tArr.length()) {
                val t = tArr.getJSONObject(i)
                val stArr = t.optJSONArray("steps")
                val steps = if (stArr != null) {
                    List(32) { s ->
                        if (s < stArr.length()) {
                            val so = stArr.getJSONObject(s)
                            StepCell(so.optBoolean("a"), so.optDouble("v", 0.85).toFloat(), so.optDouble("p", 1.0).toFloat())
                        } else StepCell()
                    }
                } else List(32) { StepCell() }
                val nArr = t.optJSONArray("notes")
                val notes = mutableListOf<PianoNote>()
                if (nArr != null) {
                    for (j in 0 until nArr.length()) {
                        val no = nArr.getJSONObject(j)
                        notes.add(PianoNote(no.getString("id"), no.getInt("m"), no.getInt("s"), no.optInt("l", 2), no.optDouble("v", 0.85).toFloat()))
                    }
                }
                tracks.add(
                    StudioTrack(
                        id = t.getString("id"),
                        name = t.getString("name"),
                        presetId = t.getString("presetId"),
                        colorIndex = t.optInt("colorIndex", i),
                        mixerChannel = t.optInt("mixerChannel", (i + 1).coerceIn(1, 16)),
                        volume = t.optDouble("volume", 0.85).toFloat(),
                        pan = t.optDouble("pan", 0.0).toFloat(),
                        muted = t.optBoolean("muted", false),
                        solo = t.optBoolean("solo", false),
                        steps = steps,
                        notes = notes,
                        samplePath = if (t.has("samplePath")) t.optString("samplePath") else null
                    )
                )
            }
        }

        val mArr = o.optJSONArray("mixer")
        val mixer = if (mArr != null && mArr.length() == 17) {
            List(17) { idx ->
                val mo = mArr.getJSONObject(idx)
                val fxArr = mo.optJSONArray("fx")
                val fxList = if (fxArr != null && fxArr.length() > 0) {
                    List(fxArr.length()) { fIdx ->
                        val fo = fxArr.getJSONObject(fIdx)
                        val type = FxType.entries.firstOrNull { it.name == fo.optString("t") } ?: FxType.EQ_3BAND
                        FxSlot(fo.optString("id", "fx_$fIdx"), type, fo.optBoolean("en"), fo.optDouble("w", 0.3).toFloat(), fo.optDouble("a", 0.5).toFloat(), fo.optDouble("b", 0.5).toFloat())
                    }
                } else defaultFxRack()
                MixerChannel(
                    index = mo.optInt("idx", idx),
                    label = mo.optString("label", if (idx == 0) "MASTER" else "CH %02d".format(idx)),
                    volume = mo.optDouble("vol", 0.8).toFloat(),
                    pan = mo.optDouble("pan", 0.0).toFloat(),
                    muted = mo.optBoolean("muted", false),
                    solo = mo.optBoolean("solo", false),
                    eqLow = mo.optDouble("low", 0.0).toFloat(),
                    eqMid = mo.optDouble("mid", 0.0).toFloat(),
                    eqHigh = mo.optDouble("high", 0.0).toFloat(),
                    fxSlots = fxList
                )
            }
        } else defaultMixerChannels()

        val clips = mutableListOf<PlaylistClip>()
        o.optJSONArray("clips")?.let { arr ->
            for (i in 0 until arr.length()) {
                val co = arr.getJSONObject(i)
                clips.add(PlaylistClip(co.getString("id"), co.getInt("row"), co.getInt("start"), co.getInt("len"), co.getInt("pid"), co.getString("label"), co.optInt("color", 0), if (co.has("audio")) co.getString("audio") else null))
            }
        }

        val audioClips = mutableListOf<AudioRecordingClip>()
        o.optJSONArray("audioClips")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ao = arr.getJSONObject(i)
                val peaks = ao.optJSONArray("peaks")?.let { pa -> List(pa.length()) { idx -> pa.optDouble(idx, 0.1).toFloat() } } ?: List(48) { 0.1f }
                audioClips.add(AudioRecordingClip(ao.getString("id"), ao.getString("name"), ao.getString("path"), ao.optLong("dur"), peaks, ao.optLong("at")))
            }
        }

        val tasks = mutableListOf<ProjectTask>()
        o.optJSONArray("tasks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val to = arr.getJSONObject(i)
                val stage = TaskStage.entries.firstOrNull { it.name == to.optString("stage") } ?: TaskStage.COMPOSITION
                tasks.add(ProjectTask(to.getString("id"), to.getString("title"), stage, to.optBoolean("done"), to.optBoolean("hi"), if (to.has("due")) to.getLong("due") else null))
            }
        }

        val logs = mutableListOf<TimeLogEntry>()
        o.optJSONArray("timeLogs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val lo = arr.getJSONObject(i)
                logs.add(TimeLogEntry(lo.getString("id"), lo.optLong("sec"), lo.optString("note"), lo.optLong("at")))
            }
        }

        val mpcPads = mutableListOf<MpcPad>()
        val pArr = o.optJSONArray("mpcPads")
        if (pArr != null && pArr.length() > 0) {
            for (i in 0 until pArr.length()) {
                val po = pArr.getJSONObject(i)
                mpcPads.add(
                    MpcPad(
                        index = po.optInt("i", i % 16),
                        bank = po.optInt("b", i / 16),
                        name = po.optString("n", "Pad ${i + 1}"),
                        presetId = po.optString("pid", "drum_1"),
                        colorIndex = po.optInt("c", i % 8),
                        midiNote = po.optInt("m", 60),
                        pitchSemitones = po.optDouble("ps", 0.0).toFloat(),
                        gain = po.optDouble("g", 0.9).toFloat(),
                        pan = po.optDouble("pan", 0.0).toFloat(),
                        chokeGroup = po.optInt("ch", 0),
                        mixerChannel = po.optInt("mx", 1),
                        samplePath = if (po.has("sp")) po.optString("sp") else null,
                        sampleName = if (po.has("sn")) po.optString("sn") else null
                    )
                )
            }
        }
        val finalPads = if (mpcPads.size == 64) mpcPads else defaultMpcPads()

        val scaleType = ScaleType.entries.firstOrNull { it.name == o.optString("scaleType") } ?: ScaleType.MAJOR
        return StudioProject(
            id = o.getString("id"),
            title = o.getString("title"),
            genre = o.optString("genre", "Custom"),
            bpm = o.optInt("bpm", 120),
            swing = o.optDouble("swing", 0.0).toFloat(),
            scaleRoot = o.optInt("scaleRoot", 0),
            scaleType = scaleType,
            stepCount = o.optInt("stepCount", 16),
            activePatternId = o.optInt("activePatternId", 1),
            deadlineAtMs = if (o.isNull("deadlineAtMs")) null else o.optLong("deadlineAtMs"),
            totalTrackedSeconds = o.optLong("totalTrackedSeconds", 0L),
            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
            tracks = tracks,
            mixerChannels = mixer,
            patterns = defaultPatterns(),
            playlistClips = clips,
            audioClips = audioClips,
            tasks = tasks,
            timeLogs = logs,
            mpcPads = finalPads
        )
    }
}
