package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.InstalledSoundPack
import com.example.audio.PackDownloadState
import com.example.audio.SoundPackDescriptor
import com.example.audio.SoundPackManager
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle

@Composable
fun SoundFontLibraryPanel(
    activeSoundFontName: String?,
    activePackFile: String?,
    installedPacks: List<InstalledSoundPack>,
    downloadState: PackDownloadState,
    usedStorageMb: Float,
    sf2Importing: Boolean,
    onDownloadPack: (SoundPackDescriptor) -> Unit,
    onCancelDownload: () -> Unit,
    onActivatePack: (String) -> Unit,
    onDeactivateSoundFont: () -> Unit,
    onDeletePack: (String) -> Unit,
    onImportLocalSf2: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val sf2Picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportLocalSf2(uri)
    }

    val customImported = installedPacks.filter { it.isImported }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        // Active Engine Status Banner
        item(key = "engine_status") {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.panel)
                    .border(
                        1.dp,
                        if (activeSoundFontName != null) palette.ledGreen else palette.accent,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (activeSoundFontName != null) palette.ledGreen else palette.accent)
                        )
                        Column {
                            Text(
                                text = if (activeSoundFontName != null) {
                                    "المكتبة المفعّلة: $activeSoundFontName"
                                } else {
                                    "محرك التوليف الاحترافي الداخلي (18 محركاً فيزيائياً)"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "متاح دائماً أوفلاين + يدعم تحميل واستيراد بنوك SoundFont 2 (.sf2) متعددة العينات",
                                style = StudioMonoStyle.copy(fontSize = 9.5.sp),
                                color = palette.textMuted
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.Storage,
                            contentDescription = "المساحة المستخدمة",
                            tint = palette.ledCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "%.1f MB".format(usedStorageMb),
                            style = StudioMonoStyle.copy(fontSize = 11.sp),
                            color = palette.ledCyan
                        )
                    }
                }

                Text(
                    text = "ملاحظة: لا يمكن حزم 3 جيجابايت داخل ملف التثبيت (APK)، لذلك يمكنك تنزيل مكتبات SF2 المفتوحة مباشرة من هنا أو استيراد أي ملف .sf2 كبير (حتى عدة جيجابايت) من جهازك دون أي أذونات تخزين.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { sf2Picker.launch(arrayOf("*/*")) },
                        enabled = !sf2Importing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_local_sf2_button")
                    ) {
                        if (sf2Importing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.onAccent
                            )
                        } else {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("استيراد ملف .sf2 من الجهاز", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (activeSoundFontName != null) {
                        OutlinedButton(
                            onClick = onDeactivateSoundFont,
                            modifier = Modifier.testTag("deactivate_sf2_button")
                        ) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.ledAmber)
                            Spacer(Modifier.width(4.dp))
                            Text("المحرك الداخلي", color = palette.ledAmber, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Downloadable Verified Open-License Catalog
        item(key = "catalog_header") {
            Text(
                text = "مكتبات SoundFont 2 المجانية الجاهزة للتحميل (${SoundPackManager.catalog.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(SoundPackManager.catalog, key = { it.id }) { pack ->
            val installed = installedPacks.firstOrNull { it.fileName.equals(pack.fileName, ignoreCase = true) }
            val isActive = installed != null && activePackFile.equals(installed.fileName, ignoreCase = true)
            val isDownloading = downloadState is PackDownloadState.Downloading && downloadState.packId == pack.id
            val errorMsg = (downloadState as? PackDownloadState.Error)?.takeIf { it.packId == pack.id }?.messageAr

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.panel)
                    .border(
                        0.9.dp,
                        when {
                            isActive -> palette.ledGreen
                            isDownloading -> palette.ledCyan
                            else -> palette.border
                        },
                        RoundedCornerShape(8.dp)
                    )
                    .padding(12.dp)
                    .testTag("soundpack_card_${pack.id}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = pack.titleAr,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isActive) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "مفعّلة",
                                    tint = palette.ledGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = "${pack.titleEn} • ${pack.sizeLabel} • ${pack.licenseLabel}",
                            style = StudioMonoStyle.copy(fontSize = 10.sp),
                            color = palette.accentBright
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = pack.descriptionAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted
                        )
                    }
                }

                if (isDownloading) {
                    val dl = downloadState
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (dl.percent >= 0) {
                            LinearProgressIndicator(
                                progress = { dl.percent / 100f },
                                color = palette.ledCyan,
                                trackColor = palette.recessed,
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = palette.ledCyan,
                                trackColor = palette.recessed,
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                        }
                        val readMb = dl.bytesRead / (1024f * 1024f)
                        val totalText = if (dl.totalBytes > 0L) " / %.1f MB (%d%%)".format(dl.totalBytes / (1024f * 1024f), dl.percent) else ""
                        Text(
                            text = "جارٍ التحميل: %.1f MB%s".format(readMb, totalText),
                            style = StudioMonoStyle.copy(fontSize = 10.sp),
                            color = palette.ledCyan
                        )
                    }
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.ledRed
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isDownloading -> {
                            OutlinedButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.testTag("cancel_pack_${pack.id}")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "إلغاء", modifier = Modifier.size(16.dp), tint = palette.ledRed)
                                Spacer(Modifier.width(4.dp))
                                Text("إلغاء", color = palette.ledRed)
                            }
                        }
                        installed != null -> {
                            Button(
                                onClick = { if (!isActive) onActivatePack(installed.fileName) },
                                enabled = !isActive,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isActive) palette.ledGreen.copy(alpha = 0.2f) else palette.ledGreen,
                                    contentColor = if (isActive) palette.ledGreen else Color.Black,
                                    disabledContainerColor = palette.ledGreen.copy(alpha = 0.18f),
                                    disabledContentColor = palette.ledGreen
                                ),
                                modifier = Modifier.testTag("activate_pack_${pack.id}")
                            ) {
                                Icon(
                                    if (isActive) Icons.Filled.CheckCircle else Icons.Filled.PlayCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(if (isActive) "مفعّلة الآن" else "تفعيل المكتبة")
                            }
                            Text(
                                text = "%.1f MB".format(installed.sizeBytes / (1024f * 1024f)),
                                style = StudioMonoStyle.copy(fontSize = 10.sp),
                                color = palette.textMuted
                            )
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                onClick = { onDeletePack(installed.fileName) },
                                modifier = Modifier.testTag("delete_pack_${pack.id}")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف المكتبة", tint = palette.ledRed)
                            }
                        }
                        else -> {
                            Button(
                                onClick = { onDownloadPack(pack) },
                                enabled = downloadState !is PackDownloadState.Downloading,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.ledCyan,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.testTag("download_pack_${pack.id}")
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("تحميل (${pack.sizeLabel})")
                            }
                        }
                    }
                }
            }
        }

        // User-imported custom `.sf2` banks
        if (customImported.isNotEmpty()) {
            item(key = "custom_header") {
                Text(
                    text = "ملفات .sf2 المستوردة من جهازك (${customImported.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(customImported, key = { it.filePath }) { localPack ->
                val isActive = activePackFile.equals(localPack.fileName, ignoreCase = true)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.panel)
                        .border(0.75.dp, if (isActive) palette.ledGreen else palette.border, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localPack.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "%.1f MB • مستورد محلياً".format(localPack.sizeBytes / (1024f * 1024f)),
                            style = StudioMonoStyle.copy(fontSize = 10.sp),
                            color = palette.textMuted
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { onActivatePack(localPack.fileName) },
                            enabled = !isActive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.ledGreen,
                                contentColor = Color.Black,
                                disabledContainerColor = palette.ledGreen.copy(alpha = 0.2f),
                                disabledContentColor = palette.ledGreen
                            )
                        ) {
                            Text(if (isActive) "مفعّلة" else "تفعيل")
                        }
                        IconButton(onClick = { onDeletePack(localPack.fileName) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف", tint = palette.ledRed)
                        }
                    }
                }
            }
        }
    }
}
