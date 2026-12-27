package com.expensetracker.app.ai

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the LiteRT-LM engine and conversation lifecycle.
 *
 * The model is loaded lazily on first use, runs on the phone GPU when available
 * (CPU fallback), and is released again after it has been idle. All native calls
 * are serialized because LiteRT-LM conversations are stateful and closing an
 * engine requires its conversations to be closed first.
 */
object LocalLlmEngine {

    private val mutex = Mutex()

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var loadedBackend: String = ""

    @Volatile
    private var lastUsedAt: Long = 0L

    @Volatile
    private var generating: Boolean = false

    @Volatile
    private var cancelRequested: Boolean = false

    private var engine: Engine? = null
    private var runningConversation: Conversation? = null

    private val scope = CoroutineScope(Dispatchers.IO)
    private var idleJob: Job? = null

    private val threads: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    val isLoaded: Boolean
        get() = loadedPath != null

    suspend fun ensureLoaded(path: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked(path) }
    }

    /** Must be called while holding [mutex]. */
    private fun loadLocked(path: String): Boolean {
        if (loadedPath == path && engine?.isInitialized() == true) {
            lastUsedAt = System.currentTimeMillis()
            return true
        }
        unloadLocked()
        val startedAt = System.currentTimeMillis()
        val backends = listOf(Backend.GPU(), Backend.CPU(threadCount = threads))
        for (backend in backends) {
            var candidate: Engine? = null
            try {
                candidate = Engine(
                    EngineConfig(
                        modelPath = path,
                        backend = backend,
                        maxNumTokens = 4096,
                    )
                )
                candidate.initialize()
                engine = candidate
                loadedPath = path
                loadedBackend = backend.name
                lastUsedAt = System.currentTimeMillis()
                LocalAnalyticsLog.log(
                    "model_loaded",
                    "backend" to backend.name,
                    "threads" to threads,
                    "ms" to (System.currentTimeMillis() - startedAt),
                    "path" to path,
                )
                return true
            } catch (t: Throwable) {
                LocalAnalyticsLog.log(
                    "model_load_attempt_failed",
                    "backend" to backend.name,
                    "error" to t.message,
                )
                runCatching { candidate?.close() }
            }
        }
        loadedPath = null
        engine = null
        LocalAnalyticsLog.log("model_load_failed", "path" to path)
        return false
    }

    suspend fun unload() = withContext(Dispatchers.IO) {
        mutex.withLock { unloadLocked() }
    }

    /** Must be called while holding [mutex]. */
    private fun unloadLocked() {
        val current = engine
        if (current != null) {
            runCatching { runningConversation?.close() }
            runningConversation = null
            runCatching { current.close() }
            engine = null
            loadedPath = null
            loadedBackend = ""
            LocalAnalyticsLog.log("model_unloaded")
        }
    }

    fun unloadAsync() {
        scope.launch { unload() }
    }

    /** Releases the engine after [idleMillis] with no generation, unless used again. */
    fun scheduleIdleUnload(idleMillis: Long = 120_000L) {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(idleMillis)
            unloadIfIdle(idleMillis)
        }
    }

    suspend fun unloadIfIdle(idleMillis: Long) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (generating) return@withLock
                if (System.currentTimeMillis() - lastUsedAt >= idleMillis) {
                    unloadLocked()
                }
            }
        }
    }

    fun cancel() {
        cancelRequested = true
        if (generating) {
            runCatching { runningConversation?.close() }
        }
    }

    /**
     * Runs one chat turn through LiteRT-LM's built-in chat template.
     * [responseFormat] is an optional JSON Schema for constrained decoding.
     * History messages are supplied as (role, content) pairs using
     * "system", "user" and "assistant".
     */
    suspend fun generateChat(
        messages: List<Pair<String, String>>,
        modelPath: String? = null,
        maxTokens: Int = 512,
        responseFormat: String? = null,
        onDelta: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (modelPath != null && loadedPath != modelPath) {
                if (!loadLocked(modelPath)) {
                    throw IllegalStateException("Model is not loaded")
                }
            }
            val active = engine ?: throw IllegalStateException("Model is not loaded")
            val system = messages.firstOrNull { it.first == "system" }?.second?.trim()?.takeIf { it.isNotEmpty() }
            val turns = messages.filter { it.first != "system" && it.second.isNotBlank() }
            require(turns.isNotEmpty()) { "No message to send" }
            val last = turns.last()
            val history = turns.dropLast(1)

            cancelRequested = false
            generating = true
            lastUsedAt = System.currentTimeMillis()
            val startedAt = System.currentTimeMillis()

            val conversationConfig = ConversationConfig(
                systemInstruction = system?.let { Contents.of(it) },
                initialMessages = history.map { (role, content) ->
                    if (role == "assistant") Message.model(content) else Message.user(content)
                },
                samplerConfig = SamplerConfig(
                    topK = 50,
                    topP = 0.9,
                    temperature = 0.1,
                    seed = 0,
                ),
                thinkingConfig = ThinkingConfig(enableThinking = false),
                enableResponseFormat = responseFormat != null,
                maxOutputToken = maxTokens,
            )

            var conversation: Conversation? = null
            try {
                conversation = active.createConversation(conversationConfig)
                runningConversation = conversation
                val response = conversation.sendMessage(
                    text = last.second,
                    maxOutputToken = maxTokens,
                    thinkingConfig = ThinkingConfig(enableThinking = false),
                    responseFormat = responseFormat?.let { ResponseFormat.json(it) },
                )
                val output = response.toString()
                if (output.isNotEmpty()) onDelta(output)
                LocalAnalyticsLog.log(
                    "generate_done",
                    "ms" to (System.currentTimeMillis() - startedAt),
                    "chars" to output.length,
                    "max_tokens" to maxTokens,
                    "schema" to (responseFormat != null),
                    "backend" to loadedBackend,
                )
                output
            } catch (t: Throwable) {
                LocalAnalyticsLog.log(
                    "generate_failed",
                    "ms" to (System.currentTimeMillis() - startedAt),
                    "error" to t.message,
                    "backend" to loadedBackend,
                )
                throw t
            } finally {
                runningConversation = null
                runCatching { conversation?.close() }
                generating = false
                lastUsedAt = System.currentTimeMillis()
            }
        }
    }
}
