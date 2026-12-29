package com.expensetracker.app.voice

import android.content.Context
import android.util.Log
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Live streaming transcription with TinyASR.
 *
 * Audio chunks are pushed from the recorder thread and processed in order on a
 * single worker thread (TinyASR sessions are not thread-safe). Speech is
 * buffered for the first ~2 s, then the language is detected locally and a
 * streaming session starts; everything buffered is replayed into it and
 * subsequent chunks produce live commit/partial events.
 *
 * [onUpdate] receives (committedText, partialText) from the worker thread;
 * the caller is responsible for hopping to the main thread.
 */
class TinyAsrStream(
    private val context: Context,
    private val onUpdate: (committed: String, partial: String) -> Unit,
    private val onMissingModel: () -> Unit = {},
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val started = AtomicBoolean(false)
    private var missingNotified = false

    private var vadFile: java.io.File? = null
    private var lidPtr = 0L
    private var modelsPtr = 0L
    private var sessionPtr = 0L

    private val bufferedChunks = ArrayList<FloatArray>()
    private var bufferedSamples = 0

    private val committed = StringBuilder()
    private var partial = ""

    fun start() {
        if (!started.compareAndSet(false, true)) return
        executor.execute {
            try {
                val vad = TinyAsrEngine.assetFile(context, "silero_vad.onnx")
                vadFile = vad
                val lidFile = TinyAsrEngine.assetFile(context, "tinylid.bin")
                lidPtr = TinyAsrNative.nativeLoadLid(lidFile.absolutePath, vad.absolutePath)
            } catch (t: Throwable) {
                Log.e("TinyAsr", "stream init failed", t)
            }
        }
    }

    /** Called from the recorder thread for every ~100 ms audio chunk. */
    fun push(pcm: FloatArray) {
        if (!started.get() || pcm.isEmpty()) return
        try {
            executor.execute { processChunk(pcm) }
        } catch (_: Throwable) {
            // Executor already shut down after stop; drop the chunk.
        }
    }

    /** Finishes the stream, frees native resources, and returns the final transcript. */
    fun stop(onDone: (String) -> Unit) {
        if (!started.getAndSet(false)) {
            onDone(committed.toString().trim())
            return
        }
        executor.execute {
            var finalText = committed.toString().trim()
            try {
                // Short utterances may end before the 2 s buffering threshold; transcribe what we have.
                if (sessionPtr == 0L && bufferedSamples > 0) {
                    initSession()
                }
                if (sessionPtr != 0L) {
                    val events = TinyAsrNative.nativeSessionFinish(sessionPtr)
                    handleEvents(events, emit = false)
                    finalText = committed.toString().trim()
                    if (finalText.isEmpty() && partial.isNotBlank()) finalText = partial.trim()
                }
            } catch (t: Throwable) {
                Log.e("TinyAsr", "stream finish failed", t)
            } finally {
                freeNative()
            }
            onDone(finalText)
            executor.shutdown()
        }
    }

    fun cancel() {
        started.set(false)
        runCatching {
            executor.execute {
                freeNative()
                executor.shutdown()
            }
        }
    }

    private fun freeNative() {
        if (sessionPtr != 0L) {
            runCatching { TinyAsrNative.nativeSessionFree(sessionPtr) }
            sessionPtr = 0L
        }
        if (modelsPtr != 0L) {
            runCatching { TinyAsrNative.nativeFree(modelsPtr) }
            modelsPtr = 0L
        }
        if (lidPtr != 0L) {
            runCatching { TinyAsrNative.nativeFreeLid(lidPtr) }
            lidPtr = 0L
        }
    }

    private fun processChunk(pcm: FloatArray) {
        if (!started.get() && sessionPtr == 0L) return
        if (sessionPtr == 0L) {
            bufferedChunks += pcm
            bufferedSamples += pcm.size
            if (bufferedSamples >= SAMPLE_RATE * 2) {
                initSession()
            }
            return
        }
        try {
            val events = TinyAsrNative.nativeSessionPush(sessionPtr, pcm)
            handleEvents(events, emit = true)
        } catch (t: Throwable) {
            Log.e("TinyAsr", "stream push failed", t)
        }
    }

    private fun initSession() {
        try {
            val flat = FloatArray(bufferedSamples)
            var offset = 0
            for (chunk in bufferedChunks) {
                System.arraycopy(chunk, 0, flat, offset, chunk.size)
                offset += chunk.size
            }
            bufferedChunks.clear()
            bufferedSamples = 0

            var lang = "en"
            if (lidPtr != 0L) {
                val detect = runCatching { TinyAsrNative.nativeDetectLanguage(lidPtr, flat, "en,hi") }
                    .getOrDefault("en|0")
                val parts = detect.split('|')
                lang = parts.getOrNull(0)?.ifBlank { "en" } ?: "en"
                val confidence = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                // Mixed/Hinglish speech often scores low for both languages; the Hindi
                // pack also handles English words, so prefer it unless English is confident.
                if (lang == "en" && confidence < 0.55f) lang = "hi"
            }
            val hindi = lang.equals("hi", ignoreCase = true)
            val pack = if (hindi) PACK_HI else PACK_EN
            val langCode = if (hindi) "hi" else "en"
            val vad = vadFile ?: return
            val asr = TinyAsrEngine.modelFile(context, "$pack.tzf")
            if (!asr.exists() || asr.length() == 0L) {
                if (!missingNotified) {
                    missingNotified = true
                    onMissingModel()
                }
                return
            }
            val models = TinyAsrNative.nativeLoad(asr.absolutePath, vad.absolutePath)
            if (models == 0L) {
                Log.e("TinyAsr", "stream model load failed pack=$pack")
                return
            }
            val session = TinyAsrNative.nativeSessionNew(models, langCode)
            if (session == 0L) {
                TinyAsrNative.nativeFree(models)
                Log.e("TinyAsr", "stream session create failed lang=$langCode")
                return
            }
            TinyAsrNative.nativeSessionContext(session)
            modelsPtr = models
            sessionPtr = session

            val events = TinyAsrNative.nativeSessionPush(session, flat)
            handleEvents(events, emit = true)
        } catch (t: Throwable) {
            Log.e("TinyAsr", "stream init session failed", t)
        }
    }

    private fun handleEvents(raw: String, emit: Boolean) {
        if (raw.isBlank()) return
        val arr = try {
            JSONArray(raw)
        } catch (_: Throwable) {
            return
        }
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            when (obj.optString("type")) {
                "commit" -> appendCommitted(wordsText(obj.optJSONArray("words")), obj.optJSONArray("words"))
                "replace" -> {
                    committed.setLength(0)
                    appendCommitted(wordsText(obj.optJSONArray("words")), obj.optJSONArray("words"))
                }
                "partial" -> {
                    val open = wordsText(obj.optJSONArray("open"))
                    val tail = wordsText(obj.optJSONArray("tail"))
                    partial = listOf(open, tail).filter { it.isNotBlank() }.joinToString(" ")
                }
            }
        }
        if (emit) {
            onUpdate(committed.toString().trim(), partial)
        }
    }

    private fun appendCommitted(text: String, words: JSONArray?) {
        if (text.isBlank()) return
        // Rebuild spacing from the words' join flags relative to the existing text.
        val firstJoin = words?.optJSONObject(0)?.optBoolean("join", false) ?: false
        if (committed.isNotEmpty() && !firstJoin) committed.append(' ')
        committed.append(text)
    }

    private fun wordsText(arr: JSONArray?): String {
        if (arr == null) return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text", "")
            if (text.isEmpty()) continue
            val join = o.optBoolean("join", false)
            if (sb.isNotEmpty() && !join) sb.append(' ')
            sb.append(text)
        }
        return sb.toString()
    }

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val PACK_EN = "en-es-it-pt"
        private const val PACK_HI = "hi-mr-ur"
    }
}
