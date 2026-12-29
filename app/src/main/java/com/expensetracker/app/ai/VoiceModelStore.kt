package com.expensetracker.app.ai

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * On-demand downloads for the local voice stack:
 *  - TinyASR language packs (gzip compressed TZF, extracted to filesDir/tinyasr)
 *  - Supertonic 3 int8 TTS bundle (tar.bz2, extracted to filesDir/tts/supertonic)
 *
 * Shared files (silero_vad.onnx, tinylid.bin) stay tiny and bundled in assets/tinyasr.
 */
object VoiceModelStore {

    enum class Kind { STT_PACK, TTS_BUNDLE }

    data class VoiceModel(
        val id: String,
        val displayName: String,
        val detail: String,
        val downloadUrl: String,
        val expectedBytes: Long,
        val kind: Kind,
        val storedName: String = "",
        val extractedBytes: Long = 0L,
        val approxDownloadMb: Int,
    )

    data class DownloadState(
        val downloading: Boolean = false,
        val extracting: Boolean = false,
        val progress: Float = 0f,
        val downloadedBytes: Long = 0L,
        val error: String? = null,
    )

    val ENGLISH = VoiceModel(
        id = "stt-en",
        displayName = "Voice input · English",
        detail = "TinyASR EN pack · handles Hinglish",
        downloadUrl = "https://raw.githubusercontent.com/dkaraush/tinyasr/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0/models/en-es-it-pt.tzf.gz",
        expectedBytes = 32_201_841L,
        kind = Kind.STT_PACK,
        storedName = "en-es-it-pt.tzf",
        extractedBytes = 36_923_569L,
        approxDownloadMb = 31,
    )

    val HINDI = VoiceModel(
        id = "stt-hi",
        displayName = "Voice input · Hindi",
        detail = "TinyASR HI/MR/UR pack",
        downloadUrl = "https://raw.githubusercontent.com/dkaraush/tinyasr/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0/models/hi-mr-ur.tzf.gz",
        expectedBytes = 31_845_599L,
        kind = Kind.STT_PACK,
        storedName = "hi-mr-ur.tzf",
        extractedBytes = 42_916_681L,
        approxDownloadMb = 30,
    )

    val TTS = VoiceModel(
        id = "tts-supertonic3",
        displayName = "Speech output · Supertonic 3",
        detail = "31 languages incl. Hindi · int8",
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
        expectedBytes = 128_774_318L,
        kind = Kind.TTS_BUNDLE,
        approxDownloadMb = 123,
    )

    val models: List<VoiceModel> = listOf(ENGLISH, HINDI, TTS)

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun stateFor(id: String): DownloadState = _states.value[id] ?: DownloadState()

    private fun updateState(id: String, state: DownloadState) {
        _states.value = _states.value.toMutableMap().also { it[id] = state }
    }

    fun dirFor(context: Context, model: VoiceModel): File = when (model.kind) {
        Kind.STT_PACK -> File(context.filesDir, "tinyasr").apply { mkdirs() }
        Kind.TTS_BUNDLE -> File(context.filesDir, "tts/supertonic").apply { mkdirs() }
    }

    private fun downloadDir(context: Context): File =
        File(context.filesDir, "voice_downloads").apply { mkdirs() }

    private fun partFile(context: Context, model: VoiceModel): File =
        File(downloadDir(context), "${model.id}.part")

    fun isDownloaded(context: Context, model: VoiceModel): Boolean = when (model.kind) {
        Kind.STT_PACK -> {
            val f = File(dirFor(context, model), model.storedName)
            f.exists() && f.length() == model.extractedBytes
        }
        Kind.TTS_BUNDLE -> {
            val dir = dirFor(context, model)
            TTS_FILES.all { name ->
                val f = File(dir, name)
                f.exists() && f.length() > 0L
            }
        }
    }

    fun downloadedCount(context: Context): Int = models.count { isDownloaded(context, it) }

    fun startDownload(context: Context, model: VoiceModel) {
        if (jobs[model.id]?.isActive == true) return
        val appContext = context.applicationContext
        if (isDownloaded(appContext, model)) {
            updateState(model.id, DownloadState(downloadedBytes = model.expectedBytes, progress = 1f))
            return
        }
        val part = partFile(appContext, model)
        updateState(
            model.id,
            DownloadState(
                downloading = true,
                downloadedBytes = if (part.exists()) part.length() else 0L,
                progress = if (part.exists()) part.length().toFloat() / model.expectedBytes else 0f,
            ),
        )
        jobs[model.id] = scope.launch {
            try {
                downloadResumable(appContext, model, part)
                if (part.length() != model.expectedBytes) {
                    updateState(
                        model.id,
                        DownloadState(
                            error = "Download incomplete (${part.length() / (1024 * 1024)} of ${model.expectedBytes / (1024 * 1024)} MB). Tap resume.",
                            downloadedBytes = part.length(),
                            progress = part.length().toFloat() / model.expectedBytes,
                        ),
                    )
                    return@launch
                }
                updateState(
                    model.id,
                    DownloadState(
                        downloading = false,
                        extracting = true,
                        progress = 1f,
                        downloadedBytes = model.expectedBytes,
                    ),
                )
                when (model.kind) {
                    Kind.STT_PACK -> extractGzip(part, File(dirFor(appContext, model), model.storedName), model.extractedBytes)
                    Kind.TTS_BUNDLE -> extractTtsTar(part, dirFor(appContext, model))
                }
                part.delete()
                if (!isDownloaded(appContext, model)) {
                    updateState(model.id, DownloadState(error = "Extraction failed. Tap download to retry."))
                    return@launch
                }
                updateState(
                    model.id,
                    DownloadState(downloadedBytes = model.expectedBytes, progress = 1f),
                )
            } catch (e: Exception) {
                updateState(
                    model.id,
                    DownloadState(
                        downloading = false,
                        downloadedBytes = if (part.exists()) part.length() else 0L,
                        progress = if (part.exists()) part.length().toFloat() / model.expectedBytes else 0f,
                        error = e.message ?: "Download failed",
                    ),
                )
            }
        }
    }

    fun cancel(model: VoiceModel) {
        jobs.remove(model.id)?.cancel()
        val current = stateFor(model.id)
        updateState(model.id, current.copy(downloading = false, extracting = false))
    }

    fun delete(context: Context, model: VoiceModel) {
        jobs.remove(model.id)?.cancel()
        val appContext = context.applicationContext
        partFile(appContext, model).delete()
        when (model.kind) {
            Kind.STT_PACK -> File(dirFor(appContext, model), model.storedName).delete()
            Kind.TTS_BUNDLE -> TTS_FILES.forEach { File(dirFor(appContext, model), it).delete() }
        }
        updateState(model.id, DownloadState())
    }

    private suspend fun downloadResumable(context: Context, model: VoiceModel, part: File) {
        var existing = if (part.exists()) part.length() else 0L
        if (existing > model.expectedBytes) {
            part.delete()
            existing = 0L
        }
        val builder = Request.Builder().url(model.downloadUrl)
        if (existing > 0L) builder.addHeader("Range", "bytes=$existing-")
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Server returned HTTP ${response.code}")
            val append = response.code == 206 && existing > 0L
            if (!append && part.exists()) part.delete()
            val startBytes = if (append) existing else 0L
            var written = startBytes
            updateState(
                model.id,
                DownloadState(
                    downloading = true,
                    downloadedBytes = written,
                    progress = written.toFloat() / model.expectedBytes,
                ),
            )
            response.body?.byteStream()?.use { input ->
                RandomAccessFile(part, "rw").use { output ->
                    output.seek(startBytes)
                    val buffer = ByteArray(64 * 1024)
                    var lastEmit = 0L
                    while (true) {
                        if (jobs[model.id]?.isActive != true) break
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 200) {
                            lastEmit = now
                            updateState(
                                model.id,
                                DownloadState(
                                    downloading = true,
                                    downloadedBytes = written,
                                    progress = (written.toFloat() / model.expectedBytes).coerceIn(0f, 1f),
                                ),
                            )
                        }
                    }
                }
            }
            updateState(
                model.id,
                DownloadState(
                    downloading = false,
                    downloadedBytes = written,
                    progress = (written.toFloat() / model.expectedBytes).coerceIn(0f, 1f),
                ),
            )
        }
    }

    private fun extractGzip(part: File, out: File, expectedBytes: Long) {
        val tmp = File(out.parentFile, "${out.name}.part")
        GZIPInputStream(part.inputStream().buffered()).use { input ->
            tmp.outputStream().use { output -> input.copyTo(output) }
        }
        if (tmp.length() != expectedBytes) {
            tmp.delete()
            throw IllegalStateException("Extracted pack size mismatch")
        }
        if (out.exists()) out.delete()
        if (!tmp.renameTo(out)) {
            tmp.copyTo(out, overwrite = true)
            tmp.delete()
        }
    }

    private fun extractTtsTar(part: File, dir: File) {
        val wanted = TTS_FILES.toSet() + setOf("LICENSE")
        var found = 0
        BZip2CompressorInputStream(part.inputStream().buffered()).use { bz ->
            TarArchiveInputStream(bz).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val base = entry.name.substringAfterLast('/')
                        if (base in wanted) {
                            val tmp = File(dir, "$base.part")
                            tmp.outputStream().use { out -> tar.copyTo(out) }
                            val target = File(dir, base)
                            if (target.exists()) target.delete()
                            if (!tmp.renameTo(target)) {
                                tmp.copyTo(target, overwrite = true)
                                tmp.delete()
                            }
                            if (base in TTS_FILES) found++
                        }
                    }
                    entry = tar.nextEntry
                }
            }
        }
        if (found < TTS_FILES.size) throw IllegalStateException("TTS bundle extraction incomplete")
    }

    private val TTS_FILES = listOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin",
    )
}
