package com.expensetracker.app.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * On-device text-to-speech using Supertonic 3 (int8 ONNX) through sherpa-onnx.
 *
 * - 31 languages incl. English and Hindi (Hindi chosen when text has Devanagari)
 * - Everything local: models extracted once from assets/tts/supertonic to filesDir
 * - Single worker thread; callbacks are posted to the main thread
 */
class LocalTts(private val context: Context) {
    private var tts: OfflineTts? = null
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger(0)

    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var released = false

    fun speak(
        text: String,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val clean = text.trim()
            .replace(Regex("[*_#`>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isEmpty() || released) {
            mainHandler.post(onDone)
            return
        }
        val token = generation.incrementAndGet()
        executor.execute {
            try {
                val engine = ensureEngine()
                if (token != generation.get()) return@execute
                val lang = if (clean.any { it in '\u0900'..'\u097F' }) "hi" else "en"
                val audio = engine.generateWithConfig(
                    clean,
                    GenerationConfig(
                        speed = 1.0f,
                        extra = mapOf("lang" to lang),
                    ),
                )
                if (token != generation.get()) return@execute
                if (audio.samples.isEmpty()) {
                    mainHandler.post { onError("Empty audio") }
                    return@execute
                }
                mainHandler.post {
                    if (token == generation.get()) onStart()
                }
                play(audio.samples, audio.sampleRate, token)
                if (token == generation.get()) {
                    mainHandler.post {
                        if (token == generation.get()) onDone()
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "TTS failed", t)
                if (token == generation.get()) {
                    mainHandler.post { onError(t.message ?: "TTS failed") }
                }
            }
        }
    }

    fun stop() {
        generation.incrementAndGet()
        val t = track
        runCatching {
            t?.pause()
            t?.flush()
        }
    }

    fun release() {
        if (released) return
        released = true
        generation.incrementAndGet()
        val t = track
        runCatching {
            t?.pause()
            t?.flush()
        }
        runCatching {
            executor.execute {
                runCatching { tts?.release() }
                tts = null
            }
            executor.shutdown()
        }
    }

    private fun ensureEngine(): OfflineTts {
        tts?.let { return it }
        synchronized(this) {
            tts?.let { return it }
            val dir = File(context.filesDir, "tts/supertonic").apply { mkdirs() }
            val files = listOf(
                "duration_predictor.int8.onnx",
                "text_encoder.int8.onnx",
                "vector_estimator.int8.onnx",
                "vocoder.int8.onnx",
                "tts.json",
                "unicode_indexer.bin",
                "voice.bin",
            )
            for (name in files) extractAsset(dir, name)
            fun path(name: String) = File(dir, name).absolutePath
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    supertonic = OfflineTtsSupertonicModelConfig(
                        durationPredictor = path("duration_predictor.int8.onnx"),
                        textEncoder = path("text_encoder.int8.onnx"),
                        vectorEstimator = path("vector_estimator.int8.onnx"),
                        vocoder = path("vocoder.int8.onnx"),
                        ttsJson = path("tts.json"),
                        unicodeIndexer = path("unicode_indexer.bin"),
                        voiceStyle = path("voice.bin"),
                    ),
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                ),
                maxNumSentences = 1,
                silenceScale = 0.2f,
            )
            val engine = OfflineTts(config = config)
            tts = engine
            return engine
        }
    }

    private fun extractAsset(dir: File, name: String) {
        val out = File(dir, name)
        if (out.exists() && out.length() > 0L) return
        val tmp = File(dir, "$name.part")
        context.assets.open("tts/supertonic/$name").use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        }
        if (out.exists()) out.delete()
        if (!tmp.renameTo(out)) {
            tmp.copyTo(out, overwrite = true)
            tmp.delete()
        }
    }

    private fun play(samples: FloatArray, sampleRate: Int, token: Int) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        val bufBytes = maxOf(minBuf, sampleRate * 4)
        val at = AudioTrack(
            attrs,
            format,
            bufBytes,
            AudioTrack.MODE_STREAM,
            android.media.AudioManager.AUDIO_SESSION_ID_GENERATE,
        )
        track = at
        try {
            at.play()
            var offset = 0
            while (offset < samples.size && token == generation.get()) {
                val n = minOf(2048, samples.size - offset)
                val written = at.write(samples, offset, n, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }
            if (token == generation.get()) {
                val start = SystemClock.uptimeMillis()
                while (token == generation.get() &&
                    at.playbackHeadPosition < offset &&
                    SystemClock.uptimeMillis() - start < 60_000
                ) {
                    Thread.sleep(15)
                }
            }
        } finally {
            runCatching { at.stop() }
            at.release()
            if (track === at) track = null
        }
    }

    companion object {
        private const val TAG = "LocalTts"
    }
}
