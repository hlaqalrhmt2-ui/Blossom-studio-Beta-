package com.example.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.audio.Sf2SoundFont.Companion.isSf2Magic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class SoundPackDescriptor(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val sizeLabel: String,
    val licenseLabel: String,
    val descriptionAr: String,
    val fileName: String,
    val downloadUrl: String
)

data class InstalledSoundPack(
    val id: String,
    val name: String,
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val isImported: Boolean
)

sealed interface PackDownloadState {
    data object Idle : PackDownloadState
    data class Downloading(
        val packId: String,
        val bytesRead: Long,
        val totalBytes: Long
    ) : PackDownloadState {
        val percent: Int
            get() = if (totalBytes > 0L) ((bytesRead * 100L) / totalBytes).toInt().coerceIn(0, 100) else -1
    }
    data class Error(val packId: String, val messageAr: String) : PackDownloadState
    data class Completed(val packId: String, val name: String) : PackDownloadState
}

/**
 * Manages downloadable open-license SoundFont 2 (`.sf2`) banks and zero-permission user-imported
 * `.sf2` files inside app-private `filesDir/soundpacks/` (zero broad storage permissions needed).
 */
class SoundPackManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("blossom_soundpacks", Context.MODE_PRIVATE)
    private val packsDir: File = File(context.filesDir, "soundpacks").apply { mkdirs() }

    private val httpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activeCall: Call? = null

    private val _installedPacks = MutableStateFlow<List<InstalledSoundPack>>(emptyList())
    val installedPacks: StateFlow<List<InstalledSoundPack>> = _installedPacks.asStateFlow()

    private val _activePackFile = MutableStateFlow<String?>(null)
    val activePackFile: StateFlow<String?> = _activePackFile.asStateFlow()

    private val _downloadState = MutableStateFlow<PackDownloadState>(PackDownloadState.Idle)
    val downloadState: StateFlow<PackDownloadState> = _downloadState.asStateFlow()

    private val _usedStorageMb = MutableStateFlow(0f)
    val usedStorageMb: StateFlow<Float> = _usedStorageMb.asStateFlow()

    init {
        refreshInstalled()
        _activePackFile.value = prefs.getString(KEY_ACTIVE_FILE, null)
            ?.takeIf { File(packsDir, it).exists() }
    }

    fun refreshInstalled() {
        val files = packsDir.listFiles { f -> f.isFile && f.extension.equals("sf2", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        val list = files.map { file ->
            val known = catalog.firstOrNull { it.fileName.equals(file.name, ignoreCase = true) }
            InstalledSoundPack(
                id = known?.id ?: "local_${file.name}",
                name = known?.titleEn ?: file.nameWithoutExtension,
                fileName = file.name,
                filePath = file.absolutePath,
                sizeBytes = file.length(),
                isImported = known == null
            )
        }
        _installedPacks.value = list
        _usedStorageMb.value = list.sumOf { it.sizeBytes } / (1024f * 1024f)
    }

    fun getActiveFile(): File? {
        val fn = _activePackFile.value ?: return null
        val f = File(packsDir, fn)
        return f.takeIf { it.exists() && Sf2SoundFont.isValidSf2File(it) }
    }

    fun markActiveFile(fileName: String?) {
        _activePackFile.value = fileName
        prefs.edit().apply {
            if (fileName == null) remove(KEY_ACTIVE_FILE) else putString(KEY_ACTIVE_FILE, fileName)
        }.apply()
    }

    fun cancelDownload() {
        runCatching { activeCall?.cancel() }
        activeCall = null
        _downloadState.value = PackDownloadState.Idle
    }

    fun deletePack(fileName: String): Boolean {
        val target = File(packsDir, fileName)
        val ok = if (target.exists()) target.delete() else false
        if (_activePackFile.value == fileName) markActiveFile(null)
        refreshInstalled()
        return ok
    }

    suspend fun downloadPack(pack: SoundPackDescriptor): Result<File> = withContext(Dispatchers.IO) {
        val destFile = File(packsDir, pack.fileName)
        val partFile = File(packsDir, "${pack.fileName}.part")
        _downloadState.value = PackDownloadState.Downloading(pack.id, 0L, -1L)

        try {
            val req = Request.Builder()
                .url(pack.downloadUrl)
                .header("User-Agent", "BlossomStudio-Android/1.0")
                .build()
            val call = httpClient.newCall(req)
            activeCall = call

            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = "فشل التحميل (HTTP ${resp.code}). تحقق من الاتصال أو جرّب حزمة أخرى."
                    _downloadState.value = PackDownloadState.Error(pack.id, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val body = resp.body ?: run {
                    val msg = "الاستجابة فارغة من الخادم."
                    _downloadState.value = PackDownloadState.Error(pack.id, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val total = body.contentLength()
                var bytesRead = 0L
                var lastEmitMs = 0L
                val buf = ByteArray(32 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { out ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            if (bytesRead == 0L && n >= 12 && !buf.isSf2Magic()) {
                                partFile.delete()
                                val msg = "الملف الذي تم تنزيله ليس مكتبة SF2 صالحة."
                                _downloadState.value = PackDownloadState.Error(pack.id, msg)
                                return@withContext Result.failure(IllegalArgumentException(msg))
                            }
                            out.write(buf, 0, n)
                            bytesRead += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 120L || bytesRead == total) {
                                lastEmitMs = now
                                _downloadState.value = PackDownloadState.Downloading(pack.id, bytesRead, total)
                            }
                        }
                        out.flush()
                    }
                }
            }

            if (!Sf2SoundFont.isValidSf2File(partFile)) {
                partFile.delete()
                val msg = "تعذر التحقق من سلامة ملف SF2 بعد التحميل."
                _downloadState.value = PackDownloadState.Error(pack.id, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }

            refreshInstalled()
            _downloadState.value = PackDownloadState.Completed(pack.id, pack.titleEn)
            Result.success(destFile)
        } catch (ce: CancellationException) {
            partFile.delete()
            _downloadState.value = PackDownloadState.Idle
            throw ce
        } catch (e: Exception) {
            partFile.delete()
            val msg = if (activeCall == null) {
                "تم إلغاء التحميل."
            } else {
                "خطأ في الشبكة: ${e.localizedMessage ?: "تعذر الوصول للخادم"}"
            }
            _downloadState.value = PackDownloadState.Error(pack.id, msg)
            Result.failure(e)
        } finally {
            activeCall = null
        }
    }

    /**
     * Streams any user-selected `.sf2` file (even multi-hundred-MB or multi-GB banks) from Android's
     * zero-permission `OpenDocument` picker into app-private storage.
     */
    suspend fun importLocalSf2(uri: Uri): Result<InstalledSoundPack> = withContext(Dispatchers.IO) {
        try {
            val rawName = queryDisplayName(uri) ?: "imported_bank_${System.currentTimeMillis()}.sf2"
            val sanitized = rawName
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .let { if (it.endsWith(".sf2", ignoreCase = true)) it else "$it.sf2" }

            val dest = File(packsDir, sanitized)
            val part = File(packsDir, "$sanitized.part")

            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(12)
                val readHdr = input.read(header)
                if (readHdr < 12 || !header.isSf2Magic()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("الملف المختار ليس SoundFont 2 (.sf2) صالحاً.")
                    )
                }
                FileOutputStream(part).use { out ->
                    out.write(header, 0, readHdr)
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            } ?: return@withContext Result.failure(IllegalStateException("تعذر فتح الملف المختار."))

            if (!Sf2SoundFont.isValidSf2File(part)) {
                part.delete()
                return@withContext Result.failure(IllegalArgumentException("ملف SF2 تالف أو غير مكتمل."))
            }

            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }

            refreshInstalled()
            val installed = _installedPacks.value.firstOrNull { it.fileName == dest.name }
                ?: InstalledSoundPack("local_${dest.name}", dest.nameWithoutExtension, dest.name, dest.absolutePath, dest.length(), true)
            Result.success(installed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        private const val KEY_ACTIVE_FILE = "active_sf2_file"

        /**
         * Verified open-license SoundFont 2 banks hosted over HTTPS.
         */
        val catalog: List<SoundPackDescriptor> = listOf(
            SoundPackDescriptor(
                id = "timgm6mb",
                titleAr = "مكتبة TimGM6mb السريعة",
                titleEn = "TimGM6mb Essentials",
                sizeLabel = "~6 MB",
                licenseLabel = "GPL v2",
                descriptionAr = "مكتبة خفيفة وسريعة التحميل تضم 128 آلة GM أساسية (بيانو، جيتار، أوتار، طبول) للتجربة الفورية.",
                fileName = "TimGM6mb.sf2",
                downloadUrl = "https://raw.githubusercontent.com/craffel/pretty-midi/main/pretty_midi/TimGM6mb.sf2"
            ),
            SoundPackDescriptor(
                id = "generaluser_gs",
                titleAr = "مكتبة GeneralUser GS الاحترافية",
                titleEn = "GeneralUser GS v1.471",
                sizeLabel = "~30 MB",
                licenseLabel = "Free / Open",
                descriptionAr = "مكتبة متوازنة وشهيرة جداً بأصوات بيانو حقيقية، براس، أوتار، وطبول قوية ومتنوعة.",
                fileName = "GeneralUser-GS.sf2",
                downloadUrl = "https://github.com/mrbumpy409/GeneralUser-GS/raw/main/GeneralUser-GS.sf2"
            ),
            SoundPackDescriptor(
                id = "fluidr3_gm",
                titleAr = "مكتبة FluidR3 GM الاستوديو الكاملة",
                titleEn = "FluidR3 GM Studio",
                sizeLabel = "~141 MB",
                licenseLabel = "MIT License",
                descriptionAr = "واحدة من أشهر مكتبات الصوت الواقعية عالمياً — أصوات متعددة العينات لكل الآلات الموسيقية والأوركسترا.",
                fileName = "FluidR3_GM.sf2",
                downloadUrl = "https://raw.githubusercontent.com/urish/cinto/master/media/FluidR3%20GM.sf2"
            ),
            SoundPackDescriptor(
                id = "fluidr3_gm_gs",
                titleAr = "مكتبة FluidR3 GM+GS الموسّعة",
                titleEn = "FluidR3 GM+GS Extended",
                sizeLabel = "~148 MB",
                licenseLabel = "MIT License",
                descriptionAr = "نسخة موسعة تجمع أصوات GM و GS الكاملة مع طبول ومؤثرات إضافية.",
                fileName = "FluidR3_GM_GS.sf2",
                downloadUrl = "https://musical-artifacts.com/artifacts/1229/FluidR3_GM_GS.sf2"
            )
        )
    }
}
