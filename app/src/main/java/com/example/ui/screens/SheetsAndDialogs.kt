package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.ExportFormat
import com.example.audio.ExportResult
import com.example.data.keyCodeToDisplayLabel
import com.example.model.ShortcutAction
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioThemeVariant
import com.example.viewmodel.ExportUiState

@Composable
fun ExportProjectDialog(
    exportState: ExportUiState,
    onExport: (ExportFormat) -> Unit,
    onShare: (ExportResult) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalStudioPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.panel,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.FileDownload, contentDescription = null, tint = palette.accent)
                Text("تصدير ومشاركة المشروع", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (exportState) {
                    is ExportUiState.Exporting -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(12.dp)) {
                            CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("جارٍ معالجة الصوت وتصدير ${exportState.format.extension.uppercase()}...", color = palette.textPrimary)
                        }
                    }
                    is ExportUiState.Ready -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.recessed)
                                .border(1.dp, palette.ledGreen, RoundedCornerShape(8.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("تم التصدير بنجاح!", style = MaterialTheme.typography.titleSmall, color = palette.ledGreen)
                            Text(exportState.result.file.name, style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textPrimary)
                            Text("${exportState.result.sizeBytes / 1024} KB • ${exportState.result.format.titleEn}", style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textMuted)
                            Button(
                                onClick = { onShare(exportState.result) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                modifier = Modifier.fillMaxWidth().testTag("share_export_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("مشاركة الملف مع الفنانين")
                            }
                        }
                    }
                    is ExportUiState.Error -> {
                        Text(exportState.message, color = palette.ledRed, style = MaterialTheme.typography.bodySmall)
                    }
                    ExportUiState.Idle -> {}
                }

                ExportFormat.entries.forEach { format ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.recessed)
                            .border(0.75.dp, palette.border, RoundedCornerShape(6.dp))
                            .clickable { onExport(format) }
                            .padding(10.dp)
                            .testTag("export_format_${format.name}")
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(format.titleAr, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(".${format.extension.uppercase()}", style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = palette.accent)
                        }
                        Text(format.subtitleAr, style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    }
                }
                Text(
                    text = "ملاحظة: يصدّر التطبيق ملفات WAV و AAC/M4A (بديل Android الأصلي لـ MP3) و MIDI قياسي يفتح مباشرة في FL Studio و Ableton Live.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق", color = palette.accent) }
        }
    )
}

@Composable
fun KeyboardShortcutsDialog(
    shortcuts: Map<ShortcutAction, Int>,
    onBindShortcut: (ShortcutAction, Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalStudioPalette.current
    var capturing by remember { mutableStateOf<ShortcutAction?>(null) }
    val focusRequester = remember { FocusRequester() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.panel,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Keyboard, contentDescription = null, tint = palette.accent)
                Text("اختصارات لوحة المفاتيح", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .focusRequester(focusRequester)
                    .onKeyEvent { ev ->
                        val target = capturing
                        if (target != null && ev.type == KeyEventType.KeyDown) {
                            onBindShortcut(target, ev.nativeKeyEvent.keyCode)
                            capturing = null
                            true
                        } else false
                    }
            ) {
                if (capturing != null) {
                    Text(
                        "اضغط أي مفتاح على لوحة المفاتيح لتعيينه لـ: ${capturing!!.labelAr}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accentBright,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                LazyColumn(modifier = Modifier.height(290.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(ShortcutAction.entries) { action ->
                        val keyCode = shortcuts[action] ?: 0
                        val active = capturing == action
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (active) palette.accentDim else palette.recessed)
                                .border(0.75.dp, if (active) palette.accent else palette.border, RoundedCornerShape(5.dp))
                                .clickable {
                                    capturing = action
                                    runCatching { focusRequester.requestFocus() }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Column {
                                Text(action.labelAr, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
                                Text(action.labelEn, style = StudioMonoStyle.copy(fontSize = 9.sp), color = palette.textMuted)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.panelAlt)
                                    .border(1.dp, if (active) palette.accent else palette.borderLight, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    if (active) "..." else keyCodeToDisplayLabel(keyCode),
                                    style = StudioMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = palette.accentBright
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onReset) { Text("استعادة الافتراضي", color = palette.textSecondary) }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("تم", color = palette.accent) }
        }
    )
}

@Composable
fun ThemeSelectorDialog(
    current: StudioThemeVariant,
    userLabel: String? = null,
    isSignedIn: Boolean = true,
    onSelect: (StudioThemeVariant) -> Unit,
    onSignOut: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = LocalStudioPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.panel,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = palette.accent)
                Text("مظهر وإعدادات الاستوديو", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioThemeVariant.entries.forEach { variant ->
                    val selected = variant == current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) palette.accentDim else palette.recessed)
                            .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(6.dp))
                            .clickable { onSelect(variant) }
                            .padding(12.dp)
                    ) {
                        Column {
                            Text(variant.labelAr, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(variant.labelEn, style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textMuted)
                        }
                        if (selected) {
                            Text("نشط", style = MaterialTheme.typography.labelMedium, color = palette.accentBright)
                        }
                    }
                }
                if (onSignOut != null) {
                    Spacer(Modifier.height(4.dp))
                    if (!userLabel.isNullOrBlank()) {
                        Text(
                            text = if (isSignedIn) "الحساب النشط: $userLabel" else "الوضع الحالي: $userLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    val actionColor = if (isSignedIn) palette.ledRed else palette.accent
                    Button(
                        onClick = {
                            onDismiss()
                            onSignOut()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSignedIn) palette.recessed else palette.accentDim,
                            contentColor = actionColor
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, actionColor, RoundedCornerShape(6.dp))
                            .testTag(if (isSignedIn) "sign_out_button" else "guest_sign_in_button")
                    ) {
                        Icon(
                            if (isSignedIn) Icons.AutoMirrored.Filled.Logout else Icons.Filled.Palette,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isSignedIn) "تسجيل الخروج" else "تسجيل الدخول عبر Google")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق", color = palette.accent) }
        }
    )
}
