package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.firebase.ProducerAiMode
import com.example.firebase.StudioAiPlan
import com.example.model.PianoNote
import com.example.model.StudioProject
import com.example.ui.components.HardwarePillToggle
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import com.example.viewmodel.AiTurnState
import com.example.viewmodel.CloudListState
import com.example.viewmodel.CollabAndAiViewModel

@Composable
fun CollabAndAiScreen(
    activeProject: StudioProject,
    collabVm: CollabAndAiViewModel,
    isSignedIn: Boolean,
    onRequestSignIn: () -> Unit,
    onInsertAiMelody: (List<PianoNote>) -> Unit,
    onApplyAiPlan: (StudioAiPlan) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val context = LocalContext.current

    var subTab by remember { mutableIntStateOf(0) } // 0 = Gemini Controller, 1 = Artist Chat & Cloud
    var aiMode by remember { mutableStateOf(ProducerAiMode.CONTROL) }
    var aiPrompt by remember { mutableStateOf("") }
    var chatInput by remember { mutableStateOf("") }
    var barTag by remember { mutableStateOf("BAR 1") }

    val aiState by collabVm.aiState.collectAsStateWithLifecycle()
    val autoApply by collabVm.autoApplyControl.collectAsStateWithLifecycle()
    val geminiHistory by collabVm.geminiHistory.collectAsStateWithLifecycle()
    val cloudProjects by collabVm.cloudProjects.collectAsStateWithLifecycle()
    val chatMessages by collabVm.chatMessages.collectAsStateWithLifecycle()
    val activeCloudId by collabVm.activeCloudProjectId.collectAsStateWithLifecycle()

    val quickCommands = listOf(
        "اعمل بيت تراب شرقي 140 BPM مع عود و808",
        "خفف الصوت وضيف صدى صالة للعود",
        "غيّر المقام إلى حجاز وضيف لحن حزين",
        "اعمل إيقاع هاوس 124 BPM وشغّله"
    )

    Column(modifier = modifier.fillMaxSize().background(palette.bg)) {
        // Sub-header toggle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.panel)
                .border(0.75.dp, palette.border)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text("CLOUD & AI", style = StudioModuleHeaderStyle, color = palette.ledCyan)
            HardwarePillToggle(
                label = "تحكم Gemini AI",
                active = subTab == 0,
                activeColor = palette.accent,
                onClick = { subTab = 0 },
                modifier = Modifier.testTag("subtab_gemini_ai")
            )
            HardwarePillToggle(
                label = "دردشة الفنانين والسحابة",
                active = subTab == 1,
                activeColor = palette.ledBlue,
                onClick = { subTab = 1 },
                modifier = Modifier.testTag("subtab_artist_chat")
            )
        }

        if (subTab == 0) {
            // Mode chips + auto-apply toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.recessed)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                ProducerAiMode.entries.forEach { mode ->
                    HardwarePillToggle(
                        label = mode.labelAr,
                        active = aiMode == mode,
                        activeColor = if (mode == ProducerAiMode.CONTROL) palette.ledCyan else palette.accent,
                        onClick = { aiMode = mode }
                    )
                }
                if (aiMode == ProducerAiMode.CONTROL) {
                    HardwarePillToggle(
                        label = if (autoApply) "تطبيق تلقائي ✓" else "تأكيد يدوي",
                        active = autoApply,
                        activeColor = palette.ledGreen,
                        onClick = { collabVm.setAutoApplyControl(!autoApply) }
                    )
                }
            }

            // Quick studio control chips
            if (aiMode == ProducerAiMode.CONTROL) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.bg)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    quickCommands.forEach { q ->
                        HardwarePillToggle(
                            label = q,
                            active = false,
                            activeColor = palette.ledPurple,
                            onClick = {
                                collabVm.askGemini(ProducerAiMode.CONTROL, q, activeProject, onApplyAiPlan)
                            }
                        )
                    }
                }
            }

            // History + live streaming / executable studio plan card
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (val hist = geminiHistory) {
                    is CloudListState.Loading -> {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                    is CloudListState.Error -> {
                        item {
                            Text(hist.message, color = palette.ledRed, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is CloudListState.Success -> {
                        if (hist.data.isEmpty() && aiState is AiTurnState.Idle) {
                            item {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.panel)
                                        .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = palette.ledCyan)
                                    Text("Gemini يتحكم في الاستوديو بالكامل", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                    Text(
                                        "اطلب منه بناء بيت كامل، تغيير الـ BPM والمقام، إضافة آلات من الـ 1000 بلقن، تركيب أي مؤثر من الـ 600 FX، كتابة كلمات، أو ضبط الميكسر — وينفّذ الأوامر مباشرة على مشروعك!",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }
                        items(hist.data, key = { it.id }) { msg ->
                            val isUser = msg.role == "user"
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isUser) palette.accentDim else palette.panel)
                                    .border(0.75.dp, if (isUser) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (isUser) "أنت • ${msg.mode}" else "Gemini • ${msg.mode}",
                                        style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                        color = if (isUser) palette.accentBright else palette.ledCyan
                                    )
                                    if (!isUser) {
                                        Row {
                                            IconButton(onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Gemini", msg.text))
                                                onNotify("تم النسخ — يمكنك لصقه في تطبيق Gemini")
                                            }) {
                                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = palette.textMuted, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(onClick = {
                                                val send = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, msg.text)
                                                }
                                                context.startActivity(Intent.createChooser(send, "مشاركة إلى Gemini"))
                                            }) {
                                                Icon(Icons.Filled.Share, contentDescription = "Share to Gemini", tint = palette.accent, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                                Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            }
                        }
                    }
                }

                when (val s = aiState) {
                    is AiTurnState.Loading -> {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(8.dp)) {
                                CircularProgressIndicator(color = palette.ledCyan, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Gemini يبني ويعدّل مشروعك الآن...", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    is AiTurnState.Streaming -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.panelAlt)
                                    .border(1.dp, palette.accent, RoundedCornerShape(8.dp))
                                    .padding(10.dp)
                            ) {
                                Text(s.text, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            }
                        }
                    }
                    is AiTurnState.PlanReady -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.recessed)
                                    .border(1.2.dp, if (s.applied) palette.ledGreen else palette.ledCyan, RoundedCornerShape(8.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        if (s.applied) Icons.Filled.CheckCircle else Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (s.applied) palette.ledGreen else palette.ledCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(s.plan.title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                }
                                if (s.plan.summary.isNotBlank()) {
                                    Text(s.plan.summary, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                                }
                                Text(
                                    "${s.plan.actions.size} إجراءات تنفيذية • ${if (s.applied) "تم التطبيق على المشروع ✓" else "بانتظار التأكيد"}",
                                    style = StudioMonoStyle.copy(fontSize = 10.sp),
                                    color = if (s.applied) palette.ledGreen else palette.ledCyan
                                )
                                Button(
                                    onClick = {
                                        onApplyAiPlan(s.plan)
                                        collabVm.markPlanApplied(s.plan)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (s.applied) palette.panelAlt else palette.accent,
                                        contentColor = if (s.applied) palette.textPrimary else palette.onAccent
                                    ),
                                    modifier = Modifier.fillMaxWidth().testTag("apply_ai_plan_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (s.applied) "إعادة تطبيق الخطة" else "تنفيذ الأوامر على المشروع الآن")
                                }
                            }
                        }
                    }
                    is AiTurnState.MelodyReady -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.recessed)
                                    .border(1.dp, palette.ledGreen, RoundedCornerShape(8.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("لحن جاهز: ${s.result.title}", style = MaterialTheme.typography.titleSmall, color = palette.ledGreen)
                                Text(s.result.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                                Button(
                                    onClick = { onInsertAiMelody(s.result.notes) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                    modifier = Modifier.fillMaxWidth().testTag("insert_ai_melody_button")
                                ) {
                                    Icon(Icons.Filled.Piano, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("إدراج ${s.result.notes.size} نوتة في Piano Roll")
                                }
                            }
                        }
                    }
                    is AiTurnState.Error -> {
                        item {
                            Text(s.message, color = palette.ledRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                        }
                    }
                    AiTurnState.Idle -> {}
                }
            }

            // Gemini prompt input bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.panel)
                    .border(0.75.dp, palette.border)
                    .padding(8.dp)
            ) {
                OutlinedTextField(
                    value = aiPrompt,
                    onValueChange = { aiPrompt = it },
                    placeholder = {
                        Text(
                            when (aiMode) {
                                ProducerAiMode.CONTROL -> "قل لـ Gemini ماذا يصنع أو يعدّل..."
                                ProducerAiMode.MELODY -> "مثال: لحن عود حزين 16 خطوة"
                                else -> "اسأل Gemini..."
                            }
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.ledCyan,
                        unfocusedBorderColor = palette.border,
                        focusedContainerColor = palette.recessed,
                        unfocusedContainerColor = palette.recessed
                    ),
                    modifier = Modifier.weight(1f).testTag("gemini_prompt_input")
                )
                Button(
                    onClick = {
                        if (aiPrompt.isNotBlank()) {
                            collabVm.askGemini(aiMode, aiPrompt, activeProject, onApplyAiPlan)
                            aiPrompt = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    modifier = Modifier.testTag("gemini_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send to Gemini", modifier = Modifier.size(18.dp))
                }
            }
        } else {
            // Artist Collaboration & Cloud Projects Tab
            if (!isSignedIn) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(20.dp)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.panel)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(24.dp)
                    ) {
                        Icon(Icons.Filled.Groups, contentDescription = null, tint = palette.ledCyan, modifier = Modifier.size(36.dp))
                        Text("أنت الآن في وضع الضيف (بدون حساب)", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        Text(
                            "كل أدوات الاستوديو، الـ 1000 آلة، الـ 600 FX، التصدير، ومساعد Gemini AI تعمل لديك الآن! لتفعيل المزامنة السحابية بين الأجهزة ودردشة الفنانين الفورية، سجّل دخولك عبر Google.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Button(
                            onClick = onRequestSignIn,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            modifier = Modifier.fillMaxWidth().testTag("guest_sign_in_cta")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("تسجيل الدخول عبر Google الآن")
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.panel)
                            .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Groups, contentDescription = null, tint = palette.ledBlue)
                            Column {
                                Text(activeProject.title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                Text(
                                    if (activeCloudId != null) "متصل بالسحابة" else "اضغط مزامنة لفتح الدردشة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (activeCloudId != null) palette.ledGreen else palette.ledAmber
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { collabVm.syncActiveProject(activeProject) },
                            modifier = Modifier.testTag("sync_project_cloud_button")
                        ) {
                            Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مزامنة")
                        }
                    }

                    if (cloudProjects is CloudListState.Success && (cloudProjects as CloudListState.Success).data.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            (cloudProjects as CloudListState.Success).data.forEach { cp ->
                                HardwarePillToggle(
                                    label = "${cp.title} (${cp.bpm})",
                                    active = cp.id == activeCloudId,
                                    activeColor = palette.ledBlue,
                                    onClick = { collabVm.selectCloudProjectForChat(cp.id) }
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.recessed)
                            .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (val msgs = chatMessages) {
                            is CloudListState.Loading -> item { CircularProgressIndicator(color = palette.ledBlue, modifier = Modifier.size(22.dp)) }
                            is CloudListState.Error -> item { Text(msgs.message, color = palette.ledRed, style = MaterialTheme.typography.bodySmall) }
                            is CloudListState.Success -> {
                                if (msgs.data.isEmpty()) {
                                    item {
                                        Text(
                                            "لا توجد رسائل بعد. زامن المشروع ثم ابدأ المحادثة مع فريقك.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textMuted
                                        )
                                    }
                                }
                                items(msgs.data, key = { it.id }) { m ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.panel)
                                            .border(0.5.dp, palette.border, RoundedCornerShape(6.dp))
                                            .padding(8.dp)
                                    ) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(m.senderName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = palette.ledBlue)
                                            if (m.barTag.isNotBlank()) {
                                                Text(m.barTag, style = StudioMonoStyle.copy(fontSize = 9.sp), color = palette.accent)
                                            }
                                        }
                                        Text(m.text, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        HardwarePillToggle(
                            label = barTag,
                            active = true,
                            activeColor = palette.accent,
                            onClick = {
                                val nextBar = (barTag.removePrefix("BAR ").toIntOrNull() ?: 1).let { if (it >= 16) 1 else it + 1 }
                                barTag = "BAR $nextBar"
                            }
                        )
                        OutlinedTextField(
                            value = chatInput,
                            onValueChange = { chatInput = it },
                            placeholder = { Text("اكتب ملاحظة للفنانين...") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.ledBlue,
                                unfocusedBorderColor = palette.border,
                                focusedContainerColor = palette.recessed,
                                unfocusedContainerColor = palette.recessed
                            ),
                            modifier = Modifier.weight(1f).testTag("collab_chat_input")
                        )
                        Button(
                            onClick = {
                                if (chatInput.isNotBlank()) {
                                    collabVm.sendChat(chatInput, barTag)
                                    chatInput = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.ledBlue, contentColor = palette.bg),
                            modifier = Modifier.testTag("collab_chat_send")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send chat", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
