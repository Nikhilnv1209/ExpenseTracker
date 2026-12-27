package com.expensetracker.app.ai

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.app.data.local.ChatMessageDao
import com.expensetracker.app.data.local.ChatMessageEntity
import com.expensetracker.app.data.local.ChatSessionDao
import com.expensetracker.app.data.local.ChatSessionEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AgentViewModel @Inject constructor(
    application: Application,
    private val chatSessionDao: ChatSessionDao,
    private val chatMessageDao: ChatMessageDao,
) : AndroidViewModel(application) {

    private val financeAgent = FinanceAgent(application)
    private val settingsStore = AiSettingsStore(application)
    private var idleUnloadJob: Job? = null

    private val _messages = MutableStateFlow<List<AgentMessage>>(emptyList())
    val messages: StateFlow<List<AgentMessage>> = _messages.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _currentSessionId = MutableStateFlow<Long?>(null)
    val currentSessionId: StateFlow<Long?> = _currentSessionId.asStateFlow()

    private val _sessions = MutableStateFlow<List<ChatSessionEntity>>(emptyList())
    val sessions: StateFlow<List<ChatSessionEntity>> = _sessions.asStateFlow()

    private var pendingPrompt: String? = null
    private var pendingHistory: List<Pair<String, String>>? = null

    @Volatile
    private var stopRequested = false

    init {
        loadSessions()
    }

    fun loadSessions() {
        viewModelScope.launch {
            _sessions.value = chatSessionDao.getAll()
        }
    }

    fun searchSessions(query: String) {
        viewModelScope.launch {
            if (query.isBlank()) {
                _sessions.value = chatSessionDao.getAll()
            } else {
                chatSessionDao.search(query).collect { _sessions.value = it }
            }
        }
    }

    fun loadSession(sessionId: Long) {
        viewModelScope.launch {
            val session = chatSessionDao.findById(sessionId) ?: return@launch
            val dbMessages = chatMessageDao.getBySession(sessionId)
            _currentSessionId.value = sessionId
            _messages.value = dbMessages.map { msg ->
                AgentMessage(
                    role = if (msg.role == "user") AgentMessageRole.USER else AgentMessageRole.MODEL,
                    text = msg.content,
                    reasoning = msg.reasoning,
                )
            }
        }
    }

    fun resumeLastSession() {
        if (_isLoading.value || _messages.value.isNotEmpty() || _currentSessionId.value != null) return
        // Only restore the previous conversation when navigating back inside the
        // same foreground session. A fresh app launch starts with a new chat.
        if (!AgentSessionPolicy.shouldResumeOnOpen()) return
        viewModelScope.launch {
            val latest = chatSessionDao.getAll().firstOrNull() ?: return@launch
            loadSession(latest.id)
        }
    }

    fun startNewSession() {
        _currentSessionId.value = null
        _messages.value = emptyList()
    }

    private suspend fun ensureSessionId(firstMessage: String): Long {
        _currentSessionId.value?.let { return it }
        val now = System.currentTimeMillis()
        val title = firstMessage.take(50).ifBlank { "New chat" }
        val id = chatSessionDao.insert(
            ChatSessionEntity(
                title = title,
                createdAt = now,
                updatedAt = now,
                preview = firstMessage.take(100),
                messageCount = 1,
            )
        )
        _currentSessionId.value = id
        loadSessions()
        return id
    }

    private suspend fun saveMessage(sessionId: Long, role: String, content: String, reasoning: String?) {
        chatMessageDao.insert(
            ChatMessageEntity(
                sessionId = sessionId,
                role = role,
                content = content,
                reasoning = reasoning,
                timestamp = System.currentTimeMillis(),
            )
        )
        chatSessionDao.updatePreview(
            sessionId = sessionId,
            preview = content.take(100),
            updatedAt = System.currentTimeMillis(),
        )
        loadSessions()
    }

    fun sendMessage(text: String) {
        if (text.isBlank()) return

        stopRequested = false
        val history = historySnapshot()

        _messages.value += AgentMessage(role = AgentMessageRole.USER, text = text)
        _isLoading.value = true

        viewModelScope.launch {
            val sessionId = ensureSessionId(text)
            saveMessage(sessionId, "user", text, null)
            pendingPrompt = text
            pendingHistory = history
            generate(sessionId, text, history)
        }
    }

    fun retryLast() {
        if (_isLoading.value) return
        val prompt = pendingPrompt ?: return
        val history = pendingHistory ?: return

        stopRequested = false
        _messages.value = _messages.value.filterNot { it.isError }
        _isLoading.value = true

        viewModelScope.launch {
            val sessionId = _currentSessionId.value ?: ensureSessionId(prompt)
            generate(sessionId, prompt, history)
        }
    }

    fun stop() {
        if (!_isLoading.value && _messages.value.none { it.isRunning }) return
        stopRequested = true
        LocalLlmEngine.cancel()
        _isLoading.value = false
        _messages.value = _messages.value.toMutableList().also { list ->
            val idx = list.indexOfLast { it.isRunning }
            if (idx >= 0) list[idx] = list[idx].copy(isRunning = false)
        }
    }

    private fun historySnapshot(): List<Pair<String, String>> = _messages.value
        .filter { it.text.isNotBlank() && !it.isError }
        .map { msg ->
            (if (msg.role == AgentMessageRole.USER) "user" else "assistant") to msg.text
        }

    private suspend fun generate(
        sessionId: Long,
        text: String,
        history: List<Pair<String, String>>,
    ) {
        var msgAdded = false
        val reasoningBuilder = StringBuilder()
        val steps = mutableListOf<AgentStep>()
        var openThinking = -1
        var thinkingStart = 0L
        val startedAt = System.currentTimeMillis()

        fun ensureMessage() {
            if (!msgAdded) {
                msgAdded = true
                _isLoading.value = false
                _messages.value += AgentMessage(
                    role = AgentMessageRole.MODEL,
                    text = "",
                    isRunning = true,
                )
            }
        }

        fun publish() {
            ensureMessage()
            _messages.value = _messages.value.toMutableList().also {
                it[it.lastIndex] = it[it.lastIndex].copy(
                    reasoning = reasoningBuilder.toString().ifBlank { null },
                    steps = steps.toList(),
                )
            }
        }

        fun closeThinking() {
            if (openThinking >= 0) {
                steps[openThinking] = steps[openThinking].copy(
                    seconds = ((System.currentTimeMillis() - thinkingStart) / 1000L).coerceAtLeast(1L),
                    isRunning = false,
                )
                openThinking = -1
            }
        }

        val onStepStart: (Int) -> Unit = {
            closeThinking()
        }
        val onToolCall: (String, String) -> Unit = { name, args ->
            closeThinking()
            steps += AgentStep(
                kind = AgentStepKind.TOOL,
                label = toolLabel(name),
                detail = toolDetail(args),
            )
            Log.d("AiAgent", "run step ${steps.size}: tool $name")
            publish()
        }
        val onReasoning: (String) -> Unit = { delta ->
            if (openThinking < 0) {
                thinkingStart = System.currentTimeMillis()
                steps += AgentStep(
                    kind = AgentStepKind.THINKING,
                    label = "Thinking",
                    detail = "",
                    isRunning = true,
                )
                openThinking = steps.lastIndex
                Log.d("AiAgent", "run step ${steps.size}: thinking segment opened")
                if (reasoningBuilder.isNotEmpty()) reasoningBuilder.append("\n\n")
            }
            steps[openThinking] = steps[openThinking].copy(
                detail = steps[openThinking].detail + delta,
            )
            reasoningBuilder.append(delta)
            publish()
        }
        val onContent: (String) -> Unit = { partial ->
            if (partial.isNotBlank()) {
                if (!msgAdded) {
                    ensureMessage()
                }
                _messages.value = _messages.value.toMutableList().also {
                    it[it.lastIndex] = it[it.lastIndex].copy(
                        text = partial,
                        steps = steps.toList(),
                    )
                }
            }
        }

        val useLocal = settingsStore.provider == AiSettingsStore.PROVIDER_LOCAL
        val response = try {
            if (useLocal) {
                LocalFinanceAgent(getApplication()).chat(
                    userMessage = text,
                    history = history,
                    onStepStart = onStepStart,
                    onToolCall = onToolCall,
                    onReasoning = onReasoning,
                    onContent = onContent,
                    shouldStop = { stopRequested },
                )
            } else {
                financeAgent.chat(
                    userMessage = text,
                    history = history,
                    onStepStart = onStepStart,
                    onToolCall = onToolCall,
                    onReasoning = onReasoning,
                    onContent = onContent,
                    shouldStop = { stopRequested },
                )
            }
        } catch (e: Exception) {
            Log.d("AiAgent", "chat() threw: ${e.message}")
            "AI error: ${e.message ?: "Something went wrong"}"
        } finally {
            if (useLocal) scheduleLocalUnload()
        }

        closeThinking()
        _isLoading.value = false

        if (stopRequested) {
            stopRequested = false
            _messages.value = _messages.value.toMutableList().also { list ->
                val idx = list.indexOfLast { it.role == AgentMessageRole.MODEL }
                if (idx >= 0) {
                    if (list[idx].text.isBlank() && list[idx].reasoning.isNullOrBlank()) {
                        list.removeAt(idx)
                    } else {
                        list[idx] = list[idx].copy(isRunning = false)
                    }
                }
            }
            pendingPrompt = null
            pendingHistory = null
            return
        }

        if (response.startsWith("AI error:")) {
            val detail = response.removePrefix("AI error:").trim().ifBlank { "Something went wrong" }
            if (!msgAdded) {
                _messages.value += AgentMessage(role = AgentMessageRole.MODEL, text = detail, isError = true)
            } else {
                _messages.value = _messages.value.toMutableList().also {
                    it[it.lastIndex] = it[it.lastIndex].copy(
                        text = detail,
                        isError = true,
                        isRunning = false,
                    )
                }
            }
            pendingPrompt = text
            pendingHistory = history
            return
        }

        pendingPrompt = null
        pendingHistory = null

        val reasoningMillis = (System.currentTimeMillis() - startedAt).coerceAtLeast(1_000L)

        if (!msgAdded) {
            _messages.value += AgentMessage(role = AgentMessageRole.MODEL, text = response)
        }

        _messages.value = _messages.value.toMutableList().also {
            it[it.lastIndex] = it[it.lastIndex].copy(
                text = response,
                steps = steps.toList(),
                reasoning = reasoningBuilder.toString().ifBlank { null },
                reasoningMillis = if (steps.isEmpty()) null else reasoningMillis,
                isRunning = false,
            )
        }

        val finalReasoning = if (reasoningBuilder.isNotEmpty()) reasoningBuilder.toString() else null
        saveMessage(sessionId, "assistant", response, finalReasoning)
    }

    private fun scheduleLocalUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = viewModelScope.launch {
            delay(120_000L)
            LocalLlmEngine.unloadIfIdle(120_000L)
        }
    }

    override fun onCleared() {
        idleUnloadJob?.cancel()
        super.onCleared()
        if (settingsStore.provider == AiSettingsStore.PROVIDER_LOCAL) {
            LocalLlmEngine.unloadAsync()
        }
    }

    fun deleteSession(id: Long) {
        viewModelScope.launch {
            chatMessageDao.deleteBySession(id)
            chatSessionDao.delete(id)
            if (_currentSessionId.value == id) {
                startNewSession()
            }
            loadSessions()
        }
    }

    fun clear() {
        startNewSession()
    }
}

private fun toolLabel(name: String): String = when (name) {
    "get_transactions" -> "Searched transactions"
    "get_spending_summary" -> "Checked spending summary"
    "get_category_breakdown" -> "Broke down categories"
    "set_category" -> "Updated a category"
    "set_alias" -> "Renamed a merchant"
    "set_note" -> "Added a note"
    "exclude_transaction" -> "Excluded a transaction"
    "delete_transaction" -> "Deleted a transaction"
    "add_ignored_sender" -> "Ignored a sender"
    else -> name.replace('_', ' ')
}

private fun toolDetail(args: String): String = args
    .trim()
    .removePrefix("{")
    .removeSuffix("}")
    .replace("\"", "")
    .replace(":", " ")
    .replace(",", " · ")
    .take(90)

enum class AgentStepKind { THINKING, TOOL }

data class AgentStep(
    val kind: AgentStepKind,
    val label: String,
    val detail: String = "",
    val seconds: Long? = null,
    val isRunning: Boolean = false,
)

data class AgentMessage(
    val role: AgentMessageRole,
    val text: String,
    val reasoning: String? = null,
    val reasoningMillis: Long? = null,
    val isError: Boolean = false,
    val isRunning: Boolean = false,
    val steps: List<AgentStep> = emptyList(),
)

enum class AgentMessageRole { USER, MODEL }

/**
 * Decides whether opening the Agent should restore the last chat. The first
 * open after the app enters the foreground starts fresh; navigating away and
 * back within the same session resumes the conversation.
 */
object AgentSessionPolicy {
    @Volatile
    private var openedSinceForeground = false

    fun onAppForeground() {
        openedSinceForeground = false
    }

    fun shouldResumeOnOpen(): Boolean {
        val resume = openedSinceForeground
        openedSinceForeground = true
        return resume
    }
}
