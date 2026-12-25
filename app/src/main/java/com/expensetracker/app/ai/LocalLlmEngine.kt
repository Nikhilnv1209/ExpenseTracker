package com.expensetracker.app.ai

import android.util.Log
import com.llamatik.library.platform.GenStream
import com.llamatik.library.platform.LlamaBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the native llama.cpp context. The model is loaded lazily the first time
 * a local request is made and released again when it has been idle.
 *
 * Every native call (load, template rendering, generation, shutdown) is
 * serialized through a single mutex: llama.cpp's context and OpenMP worker
 * pool are not safe to use concurrently, and shutting down while a generation
 * is inside ggml causes native crashes. Requests queue instead of overlapping,
 * and unload waits for the running generation to finish.
 */
object LocalLlmEngine {

    private const val TAG = "LocalLlm"
    private val mutex = Mutex()

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var lastUsedAt: Long = 0L

    @Volatile
    private var generating: Boolean = false

    private val scope = CoroutineScope(Dispatchers.IO)
    private var idleJob: Job? = null

    // Benchmarked on Snapdragon 8 Elite Gen 5 (2 prime + 6 performance cores):
    // 2 threads ~18.5s, 4 threads ~13-14s, 6/8 threads ~13-17s for the SMS test.
    // Four threads is the sweet spot; llama.cpp releases them as soon as generation returns.
    private val threads: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    private fun applyParams(maxTokens: Int) {
        LlamaBridge.updateGenerateParams(
            temperature = 0.2f,
            maxTokens = maxTokens,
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
    }

    val isLoaded: Boolean
        get() = loadedPath != null

    suspend fun ensureLoaded(path: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked(path) }
    }

    /** Must be called while holding [mutex]. */
    private fun loadLocked(path: String): Boolean {
        if (loadedPath == path) {
            lastUsedAt = System.currentTimeMillis()
            return true
        }
        if (loadedPath != null) {
            runCatching { LlamaBridge.shutdown() }
            loadedPath = null
        }
        return try {
            applyParams(maxTokens = 1024)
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

    suspend fun unload() = withContext(Dispatchers.IO) {
        mutex.withLock { unloadLocked() }
    }

    /** Must be called while holding [mutex]. */
    private fun unloadLocked() {
        if (loadedPath != null) {
            runCatching { LlamaBridge.shutdown() }
            loadedPath = null
            Log.d(TAG, "model unloaded")
        }
    }

    fun unloadAsync() {
        scope.launch { unload() }
    }

    /** Releases the context after [idleMillis] with no generation, unless used again. */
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
        // Native cancel is only meaningful while a generation is in flight.
        if (generating) {
            runCatching { LlamaBridge.nativeCancelGenerate() }
        }
    }

    /**
     * Renders the conversation with the GGUF's own chat template so Qwen's
     * special tokens line up. Falls back to ChatML if the file has no template.
     */
    suspend fun renderPrompt(
        messages: List<Pair<String, String>>,
        addAssistant: Boolean = true,
        forceNonThinking: Boolean = false,
    ): String {
        return mutex.withLock {
            val rendered = runCatching {
                LlamaBridge.applyChatTemplate(messages, addAssistant && !forceNonThinking)
            }.getOrNull()
            if (!rendered.isNullOrBlank()) {
                if (forceNonThinking) {
                    // Qwen3's template marks the non-thinking path by prefilling
                    // empty think tags (enable_thinking=false).
                    return@withLock rendered + "<|im_start|>assistant\n\u003cthink\u003e\n\n\u003c/think\u003e\n\n"
                }
                return@withLock rendered
            }
            buildString {
                messages.forEach { (role, content) ->
                    append("<|im_start|>").append(role).append('\n')
                    append(content.trim()).append("<|im_end|>\n")
                }
                if (addAssistant && !forceNonThinking) append("<|im_start|>assistant\n")
                if (forceNonThinking) append("<|im_start|>assistant\n\u003cthink\u003e\n\n\u003c/think\u003e\n\n")
            }
        }
    }

    /**
     * Blocking generation that streams deltas to [onDelta] and returns the full
     * text. When [modelPath] is supplied the model is (re)opened if needed, all
     * inside the same lock so a concurrent idle unload cannot pull the context
     * away mid-generation.
     */
    suspend fun generate(
        prompt: String,
        modelPath: String? = null,
        maxTokens: Int = 512,
        onDelta: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (modelPath != null && loadedPath != modelPath) {
                if (!loadLocked(modelPath)) {
                    throw IllegalStateException("Model is not loaded")
                }
            }
            if (loadedPath == null) {
                throw IllegalStateException("Model is not loaded")
            }
            applyParams(maxTokens = maxTokens)
            generating = true
            lastUsedAt = System.currentTimeMillis()
            val startedAt = System.currentTimeMillis()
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
                generating = false
                lastUsedAt = System.currentTimeMillis()
            }
            Log.d(
                TAG,
                "generate done in ${System.currentTimeMillis() - startedAt}ms chars=${builder.length} maxTokens=$maxTokens",
            )
            if (error != null && builder.isEmpty()) {
                throw IllegalStateException(error)
            }
            builder.toString()
        }
    }
}
