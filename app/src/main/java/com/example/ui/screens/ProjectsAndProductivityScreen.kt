package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BackupSnapshot
import com.example.model.ProjectTask
import com.example.model.StudioProject
import com.example.model.TaskStage
import com.example.ui.components.HardwarePillToggle
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsAndProductivityScreen(
    activeProject: StudioProject,
    projects: List<StudioProject>,
    backups: List<BackupSnapshot>,
    timerRunning: Boolean,
    sessionSeconds: Long,
    onCreateProject: (String, String, Int) -> Unit,
    onOpenProject: (StudioProject) -> Unit,
    onAddTask: (String, TaskStage, Boolean) -> Unit,
    onToggleTask: (String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onToggleTimer: () -> Unit,
    onScheduleDeadline: (Int) -> Unit,
    onSaveBackup: () -> Unit,
    onRestoreBackup: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    var newTaskTitle by remember { mutableStateOf("") }
    var newTaskStage by remember { mutableStateOf(TaskStage.COMPOSITION) }
    var newProjectTitle by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    val completedTasks = activeProject.tasks.count { it.completed }
    val progress = if (activeProject.tasks.isEmpty()) 0f else completedTasks.toFloat() / activeProject.tasks.size

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Time tracker & Deadline reminder card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.panel)
                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("TIME & DEADLINE", style = StudioModuleHeaderStyle, color = palette.accent)
                        Text(activeProject.title, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    }
                    FilledTonalButton(
                        onClick = onToggleTimer,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (timerRunning) palette.ledGreen.copy(alpha = 0.2f) else palette.panelAlt,
                            contentColor = if (timerRunning) palette.ledGreen else palette.textPrimary
                        )
                    ) {
                        Icon(if (timerRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(formatDuration(activeProject.totalTrackedSeconds), style = StudioMonoStyle)
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    color = palette.accent,
                    trackColor = palette.recessed,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                )
                Text(
                    text = "إنجاز المهام: $completedTasks / ${activeProject.tasks.size} • الجلسة الحالية: ${formatDuration(sessionSeconds)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    Icon(Icons.Filled.Alarm, contentDescription = null, tint = palette.ledAmber, modifier = Modifier.align(Alignment.CenterVertically).size(18.dp))
                    HardwarePillToggle(label = "تذكير +24س", active = false, activeColor = palette.ledAmber, onClick = { onScheduleDeadline(24) })
                    HardwarePillToggle(label = "تذكير +72س", active = false, activeColor = palette.ledAmber, onClick = { onScheduleDeadline(72) })
                    HardwarePillToggle(label = "تذكير +7 أيام", active = false, activeColor = palette.ledAmber, onClick = { onScheduleDeadline(168) })
                }
            }
        }

        // Tasks management card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.panel)
                    .border(0.75.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("PRODUCTION TASKS • إدارة المهام", style = StudioModuleHeaderStyle, color = palette.accent)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = newTaskTitle,
                        onValueChange = { newTaskTitle = it },
                        placeholder = { Text("أضف مهمة إنتاج جديدة...") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.border,
                            focusedContainerColor = palette.recessed,
                            unfocusedContainerColor = palette.recessed
                        ),
                        modifier = Modifier.weight(1f).testTag("new_task_input")
                    )
                    Button(
                        onClick = {
                            if (newTaskTitle.isNotBlank()) {
                                onAddTask(newTaskTitle, newTaskStage, false)
                                newTaskTitle = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        modifier = Modifier.testTag("add_task_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add task")
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    TaskStage.entries.forEach { st ->
                        HardwarePillToggle(
                            label = st.labelAr,
                            active = newTaskStage == st,
                            activeColor = palette.ledBlue,
                            onClick = { newTaskStage = st }
                        )
                    }
                }

                activeProject.tasks.forEach { task ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.recessed)
                            .border(0.5.dp, palette.border, RoundedCornerShape(6.dp))
                            .clickable { onToggleTask(task.id) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            if (task.completed) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = "Toggle task",
                            tint = if (task.completed) palette.ledGreen else palette.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = if (task.completed) palette.textMuted else palette.textPrimary
                            )
                            Text(task.stage.labelAr, style = MaterialTheme.typography.labelSmall, color = palette.ledBlue)
                        }
                        IconButton(onClick = { onDeleteTask(task.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete task", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Projects Switcher + Create
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.panel)
                    .border(0.75.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("PROJECTS • المشاريع المحفوظة", style = StudioModuleHeaderStyle, color = palette.accent)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = newProjectTitle,
                        onValueChange = { newProjectTitle = it },
                        placeholder = { Text("اسم المشروع الجديد...") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.border,
                            focusedContainerColor = palette.recessed,
                            unfocusedContainerColor = palette.recessed
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newProjectTitle.isNotBlank()) {
                                onCreateProject(newProjectTitle, "Oriental / Beat", 124)
                                newProjectTitle = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
                    ) {
                        Text("إنشاء")
                    }
                }

                projects.forEach { proj ->
                    val current = proj.id == activeProject.id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (current) palette.accentDim else palette.recessed)
                            .border(1.dp, if (current) palette.accent else palette.border, RoundedCornerShape(6.dp))
                            .clickable { onOpenProject(proj) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = if (current) palette.accentBright else palette.textMuted)
                            Column {
                                Text(proj.title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                Text("${proj.bpm} BPM • ${proj.tracks.size} Tracks", style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textMuted)
                            }
                        }
                        Text(if (current) "نشط" else "فتح", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = palette.accentBright)
                    }
                }
            }
        }

        // Auto-Backup History & Restore
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.panel)
                    .border(0.75.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AUTO-BACKUP • النسخ الاحتياطي", style = StudioModuleHeaderStyle, color = palette.accent)
                    FilledTonalButton(onClick = onSaveBackup) {
                        Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("نسخ الآن")
                    }
                }
                backups.take(6).forEach { bk ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.recessed)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${bk.projectTitle} • ${bk.label}", style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
                            Text(dateFmt.format(Date(bk.createdAtMs)), style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textMuted)
                        }
                        IconButton(onClick = { onRestoreBackup(bk.id) }) {
                            Icon(Icons.Filled.Restore, contentDescription = "Restore backup", tint = palette.ledGreen)
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
