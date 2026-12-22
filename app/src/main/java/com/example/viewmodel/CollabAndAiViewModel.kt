package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.LocalPreferences
import com.example.firebase.ChatMessageDoc
import com.example.firebase.CloudProjectDoc
import com.example.firebase.CloudSyncRepository
import com.example.firebase.GeminiMessageDoc
import com.example.firebase.GeminiProducerService
import com.example.firebase.GeneratedMelodyResult
import com.example.firebase.ProducerAiMode
import com.example.firebase.StudioAiPlan
import com.example.model.StudioProject
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed interface CloudListState<out T> {
    data object Loading : CloudListState<Nothing>
    data class Success<T>(val data: T) : CloudListState<T>
    data class Error(val message: String) : CloudListState<Nothing>
}

sealed interface AiTurnState {
    data object Idle : AiTurnState
    data object Loading : AiTurnState
    data class Streaming(val text: String) : AiTurnState
    data class MelodyReady(val result: GeneratedMelodyResult) : AiTurnState
    data class PlanReady(val plan: StudioAiPlan, val applied: Boolean) : AiTurnState
    data class Error(val message: String) : AiTurnState
}

/**
 * Dual-mode ViewModel powering:
 * - Signed-in users: Firestore Cloud Sync, real-time Artist Chat, and cloud-saved Gemini AI history.
 * - Guest users ("Skip Sign-In"): Full Gemini AI Studio Controller with locally persisted chat history.
 */
class CollabAndAiViewModel(
    private val isSignedIn: Boolean,
    private val repo: CloudSyncRepository?,
    private val prefs: LocalPreferences,
    private val aiService: GeminiProducerService
) : ViewModel() {

    val cloudProjects: StateFlow<CloudListState<List<CloudProjectDoc>>> =
        if (isSignedIn && repo != null) {
            repo.observeCloudProjects()
                .map<List<CloudProjectDoc>, CloudListState<List<CloudProjectDoc>>> { CloudListState.Success(it) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    emit(CloudListState.Error((fsErr ?: error).message ?: "تعذر تحميل المشاريع السحابية"))
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)
        } else {
            MutableStateFlow<CloudListState<List<CloudProjectDoc>>>(CloudListState.Success(emptyList())).asStateFlow()
        }

    private val _localGeminiMessages = MutableStateFlow<List<GeminiMessageDoc>>(emptyList())

    val geminiHistory: StateFlow<CloudListState<List<GeminiMessageDoc>>> =
        if (isSignedIn && repo != null) {
            repo.observeGeminiMessages()
                .map<List<GeminiMessageDoc>, CloudListState<List<GeminiMessageDoc>>> { CloudListState.Success(it) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    emit(CloudListState.Error((fsErr ?: error).message ?: "تعذر تحميل سجل Gemini"))
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)
        } else {
            _localGeminiMessages
                .map<List<GeminiMessageDoc>, CloudListState<List<GeminiMessageDoc>>> { CloudListState.Success(it) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Success(emptyList()))
        }

    private val _chatMessages = MutableStateFlow<CloudListState<List<ChatMessageDoc>>>(CloudListState.Success(emptyList()))
    val chatMessages: StateFlow<CloudListState<List<ChatMessageDoc>>> = _chatMessages.asStateFlow()

    private val _activeCloudProjectId = MutableStateFlow<String?>(null)
    val activeCloudProjectId: StateFlow<String?> = _activeCloudProjectId.asStateFlow()

    private val _aiState = MutableStateFlow<AiTurnState>(AiTurnState.Idle)
    val aiState: StateFlow<AiTurnState> = _aiState.asStateFlow()

    private val _autoApplyControl = MutableStateFlow(true)
    val autoApplyControl: StateFlow<Boolean> = _autoApplyControl.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private var chatJob: Job? = null

    init {
        if (isSignedIn && repo != null) {
            viewModelScope.launch { repo.ensureUserProfile("OBSIDIAN_PRISM") }
        } else {
            viewModelScope.launch { loadLocalGeminiHistory() }
        }
    }

    fun setAutoApplyControl(enabled: Boolean) {
        _autoApplyControl.value = enabled
    }

    fun clearFeedback() { _feedback.value = null }

    fun markPlanApplied(plan: StudioAiPlan) {
        _aiState.value = AiTurnState.PlanReady(plan, applied = true)
    }

    fun syncActiveProject(project: StudioProject) {
        val activeRepo = repo ?: run {
            _feedback.value = "سجّل الدخول عبر Google لتفعيل المزامنة السحابية."
            return
        }
        viewModelScope.launch {
            val res = activeRepo.syncProject(project)
            res.onSuccess { cloudId ->
                _activeCloudProjectId.value = cloudId
                observeChat(cloudId)
                _feedback.value = "تمت مزامنة المشروع سحابياً بنجاح"
            }.onFailure { err ->
                _feedback.value = err.localizedMessage ?: "فشلت المزامنة السحابية"
            }
        }
    }

    fun selectCloudProjectForChat(projectId: String) {
        _activeCloudProjectId.value = projectId
        observeChat(projectId)
    }

    private fun observeChat(projectId: String) {
        val activeRepo = repo ?: return
        chatJob?.cancel()
        _chatMessages.value = CloudListState.Loading
        chatJob = viewModelScope.launch {
            activeRepo.observeChatMessages(projectId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    _chatMessages.value = CloudListState.Error((fsErr ?: error).message ?: "تعذر تحميل الدردشة")
                }
                .collect { msgs ->
                    _chatMessages.value = CloudListState.Success(msgs)
                }
        }
    }

    fun sendChat(text: String, barTag: String?) {
        val activeRepo = repo ?: run {
            _feedback.value = "سجّل الدخول عبر Google لاستخدام دردشة الفنانين."
            return
        }
        val pid = _activeCloudProjectId.value
        if (pid.isNullOrBlank()) {
            _feedback.value = "اضغط مزامنة المشروع أولاً لفتح غرفة الدردشة."
            return
        }
        viewModelScope.launch {
            activeRepo.sendChatMessage(pid, text, barTag)
                .onFailure { _feedback.value = it.localizedMessage ?: "تعذر إرسال الرسالة" }
        }
    }

    fun askGemini(
        mode: ProducerAiMode,
        prompt: String,
        project: StudioProject,
        onAutoApplyPlan: (StudioAiPlan) -> Unit
    ) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _aiState.value = AiTurnState.Loading
            saveMessage("user", mode.name, clean, 0)
            try {
                when (mode) {
                    ProducerAiMode.CONTROL -> {
                        val plan = aiService.generateStudioControlPlan(clean, project)
                        val auto = _autoApplyControl.value && plan.actions.isNotEmpty()
                        if (auto) onAutoApplyPlan(plan)
                        _aiState.value = AiTurnState.PlanReady(plan, applied = auto)
                        val summary = buildString {
                            appendLine("🎛️ ${plan.title}")
                            if (plan.summary.isNotBlank()) appendLine(plan.summary)
                            append("(${plan.actions.size} إجراء ${if (auto) "تم تطبيقه تلقائياً" else "جاهز للتطبيق"})")
                        }
                        saveMessage("model", mode.name, summary, plan.actions.size)
                    }
                    ProducerAiMode.MELODY -> {
                        val result = aiService.generateStructuredMelody(clean, project.bpm, project.scaleType.labelEn)
                        _aiState.value = AiTurnState.MelodyReady(result)
                        val summary = "تم توليد لحن: ${result.title}\n${result.description}\n(${result.notes.size} نوتة MIDI جاهزة للإدراج في Piano Roll)"
                        saveMessage("model", mode.name, summary, result.notes.size)
                    }
                    else -> {
                        val fullReply = aiService.streamProducerReply(mode, clean, project.bpm, project.scaleType.labelEn) { partial ->
                            _aiState.value = AiTurnState.Streaming(partial)
                        }
                        if (fullReply.isNotBlank()) {
                            saveMessage("model", mode.name, fullReply, 0)
                            _aiState.value = AiTurnState.Idle
                        } else {
                            _aiState.value = AiTurnState.Error("أعاد النموذج إجابة فارغة.")
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("CollabAndAiVM", "Gemini timed out", e)
                _aiState.value = AiTurnState.Error("انتهت مهلة الاتصال بـ Gemini. أعد المحاولة.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CollabAndAiVM", "Gemini call failed", e)
                _aiState.value = AiTurnState.Error(e.localizedMessage ?: "تعذر الاتصال بـ Gemini.")
            }
        }
    }

    private suspend fun saveMessage(role: String, mode: String, text: String, count: Int) {
        if (isSignedIn && repo != null) {
            repo.saveGeminiMessage(role, mode, text, count)
        } else {
            val doc = GeminiMessageDoc(
                id = "loc_${UUID.randomUUID().toString().take(8)}",
                userId = "guest",
                role = role,
                mode = mode,
                text = text,
                melodyNotesCount = count.toLong()
            )
            val updated = (_localGeminiMessages.value + doc).takeLast(60)
            _localGeminiMessages.value = updated
            val arr = JSONArray()
            updated.forEach { m ->
                arr.put(JSONObject().apply {
                    put("id", m.id)
                    put("role", m.role)
                    put("mode", m.mode)
                    put("text", m.text)
                    put("count", m.melodyNotesCount)
                })
            }
            prefs.setLocalGeminiHistoryJson(arr.toString())
        }
    }

    private suspend fun loadLocalGeminiHistory() {
        try {
            val raw = prefs.localGeminiHistoryJson.first()
            val arr = JSONArray(raw)
            _localGeminiMessages.value = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        GeminiMessageDoc(
                            id = o.optString("id", "loc_$i"),
                            userId = "guest",
                            role = o.optString("role", "user"),
                            mode = o.optString("mode", "CONTROL"),
                            text = o.optString("text", ""),
                            melodyNotesCount = o.optLong("count", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            _localGeminiMessages.value = emptyList()
        }
    }

    companion object {
        fun factory(context: Context, isSignedIn: Boolean): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appCtx = context.applicationContext
                CollabAndAiViewModel(
                    isSignedIn = isSignedIn,
                    repo = if (isSignedIn) CloudSyncRepository(appCtx) else null,
                    prefs = LocalPreferences(appCtx),
                    aiService = GeminiProducerService()
                )
            }
        }
    }
}
