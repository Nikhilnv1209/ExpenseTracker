package com.expensetracker.app.ai

import android.util.Log
import com.llamatik.library.platform.GenStream
import com.llamatik.library.platform.LlamaBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns the native llama.cpp context. The model is loaded lazily the first time a
 * local request is made and released again when it has been idle, so nothing is
 * resident unless the user is actually using the on-device provider.
 */
object LocalLlmEngine {

    private const val TAG = "LocalLlm"
    private val mutex = Mutex()

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var lastUsedAt: Long = 0L

    @Volatile
    private var cancelRequested: Boolean = false

    private val activeGenerations = AtomicInteger(0)

    private val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO)
    private var idleJob: kotlinx.coroutines.Job? = null

    val isLoaded: Boolean
        get() = loadedPath != null

    suspend fun ensureLoaded(path: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loadedPath == path) {
                lastUsedAt = System.currentTimeMillis()
                return@withLock true
            }
            // Switching models or reloading after corruption: free the old context first.
            if (loadedPath != null) {
                runCatching { LlamaBridge.shutdown() }
                loadedPath = null
            }
            try {
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                LlamaBridge.updateGenerateParams(
                    temperature = 0.2f,
                    maxTokens = 1024,
                    topP = 0.9f,
                    topK = 40,
                    repeatPenalty = 1.1f,
                    contextLength = 4096,
                    numThreads = threads,
                    useMmap = true,
                    flashAttention = true,
                    batchSize = 256,
                    gpuLayers = 0,
                )
                val loaded = LlamaBridge.initGenerateModel(path)
                loadedPath = if (loaded) path else null
                lastUsedAt = System.currentTimeMillis()
                Log.d(TAG, "model loaded=$loaded path=$path threads=$threads")
                loaded
            } catch (e: Exception) {
                Log.e(TAG, "load failed", e)
                loadedPath = null
                false
            }
        }
    }

    suspend fun unload() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (loadedPath != null) {
                runCatching { LlamaBridge.shutdown() }
                loadedPath = null
                Log.d(TAG, "model unloaded")
            }
        }
    }

    fun unloadAsync() {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            if (activeGenerations.get() == 0) unload()
        }
    }

    /** Releases the context after [idleMillis] with no generation, unless used again. */
    fun scheduleIdleUnload(idleMillis: Long = 120_000L) {
        idleJob?.cancel()
        idleJob = scope.launch {
            kotlinx.coroutines.delay(idleMillis)
            unloadIfIdle(idleMillis)
        }
    }

    suspend fun unloadIfIdle(idleMillis: Long) {
        if (System.currentTimeMillis() - lastUsedAt < idleMillis) return
        if (activeGenerations.get() > 0) return
        unload()
    }

    fun cancel() {
        cancelRequested = true
        runCatching { LlamaBridge.nativeCancelGenerate() }
    }

    /**
     * Renders the conversation with the GGUF's own chat template so Qwen's
     * special tokens line up. Falls back to ChatML if the file has no template.
     */
    fun renderPrompt(messages: List<Pair<String, String>>, addAssistant: Boolean = true): String {
        val rendered = runCatching { LlamaBridge.applyChatTemplate(messages, addAssistant) }.getOrNull()
        if (!rendered.isNullOrBlank()) return rendered
        return buildString {
            messages.forEach { (role, content) ->
                append("<|im_start|>").append(role).append('\n')
                append(content.trim()).append("<|im_end|>\n")
            }
            if (addAssistant) append("<|im_start|>assistant\n")
        }
    }

    /** Blocking generation that streams deltas to [onDelta] and returns the full text. */
    suspend fun generate(prompt: String, onDelta: (String) -> Unit = {}): String =
        withContext(Dispatchers.IO) {
            activeGenerations.incrementAndGet()
            cancelRequested = false
            lastUsedAt = System.currentTimeMillis()
            val builder = StringBuilder()
            var error: String? = null
            try {
                val callback = object : GenStream {
                    override fun onDelta(text: String) {
                        builder.append(text)
                        onDelta(text)
                    }

                    override fun onComplete() = Unit

                    override fun onError(message: String) {
                        error = message
                    }
                }
                LlamaBridge.generateStream(prompt, callback)
            } catch (e: Exception) {
                error = e.message ?: "Generation failed"
            } finally {
                activeGenerations.decrementAndGet()
                lastUsedAt = System.currentTimeMillis()
            }
            if (error != null && builder.isEmpty()) {
                throw IllegalStateException(error)
            }
            builder.toString()
        }
}
