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
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

data class LocalModel(
    val id: String,
    val displayName: String,
    val quant: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedBytes: Long,
    val role: String,
)

/**
 * Stores on-device GGUF models in app-private storage. Nothing is downloaded
 * until the user explicitly asks for it, and files live outside the APK.
 *
 * Two models can coexist:
 *  - Qwen3 0.6B: fast non-thinking parser for bank SMS.
 *  - Qwen3.5 0.8B: general/chat model (also a fallback parser).
 */
object LocalModelStore {

    val QWEN3 = LocalModel(
        id = "qwen3-0.6b-q4_k_m",
        displayName = "Qwen3 0.6B",
        quant = "Q4_K_M",
        fileName = "qwen3-0.6b-q4_k_m.gguf",
        downloadUrl = "https://huggingface.co/unsloth/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q4_K_M.gguf",
        expectedBytes = 396_705_472L,
        role = "Fast SMS parser · non-thinking",
    )

    val QWEN35 = LocalModel(
        id = "qwen3.5-0.8b-q4_k_m",
        displayName = "Qwen3.5 0.8B",
        quant = "Q4_K_M",
        fileName = "qwen3.5-0.8b-q4_k_m.gguf",
        downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf",
        expectedBytes = 532_517_120L,
        role = "Chat · general",
    )

    /** Order shown in the UI: parser first, then chat model. */
    val models: List<LocalModel> = listOf(QWEN3, QWEN35)

    // Compatibility aliases for the original single-model code paths.
    const val MODEL_ID = "qwen3.5-0.8b-q4_k_m"
    const val DISPLAY_NAME = "Qwen3.5 0.8B"
    const val QUANT = "Q4_K_M"
    const val FILE_NAME = "qwen3.5-0.8b-q4_k_m.gguf"
    const val DOWNLOAD_URL =
        "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf"
    const val EXPECTED_BYTES = 532_517_120L

    data class DownloadState(
        val downloading: Boolean = false,
        val progress: Float = 0f,
        val downloadedBytes: Long = 0L,
        val error: String? = null,
    )

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun stateFor(id: String): DownloadState = _states.value[id] ?: DownloadState()

    private fun updateState(id: String, state: DownloadState) {
        _states.value = _states.value.toMutableMap().also { it[id] = state }
    }

    fun modelFile(context: Context, model: LocalModel): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, model.fileName)

    private fun partFile(context: Context, model: LocalModel): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, "${model.fileName}.part")

    fun isDownloaded(context: Context, model: LocalModel): Boolean {
        val file = modelFile(context, model)
        return file.exists() && file.length() == model.expectedBytes
    }

    fun anyDownloaded(context: Context): Boolean =
        models.any { isDownloaded(context, it) }

    /** Fast SMS parser: prefer Qwen3 0.6B, fall back to Qwen3.5 0.8B. */
    fun parserModel(context: Context): LocalModel? =
        when {
            isDownloaded(context, QWEN3) -> QWEN3
            isDownloaded(context, QWEN35) -> QWEN35
            else -> null
        }

    /** Chat: prefer Qwen3.5 0.8B, fall back to Qwen3 0.6B. */
    fun chatModel(context: Context): LocalModel? =
        when {
            isDownloaded(context, QWEN35) -> QWEN35
            isDownloaded(context, QWEN3) -> QWEN3
            else -> null
        }

    fun delete(context: Context, model: LocalModel) {
        jobs.remove(model.id)?.cancel()
        modelFile(context, model).delete()
        partFile(context, model).delete()
        updateState(model.id, DownloadState())
    }

    fun cancel(model: LocalModel) {
        jobs.remove(model.id)?.cancel()
        val current = stateFor(model.id)
        updateState(model.id, current.copy(downloading = false))
    }

    fun startDownload(context: Context, model: LocalModel) {
        if (jobs[model.id]?.isActive == true) return
        val appContext = context.applicationContext
        val part = partFile(appContext, model)
        if (isDownloaded(appContext, model)) {
            updateState(model.id, DownloadState(downloadedBytes = model.expectedBytes, progress = 1f))
            return
        }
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
                val target = modelFile(appContext, model)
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
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    updateState(model.id, DownloadState(error = "Could not save the model file."))
                    return@launch
                }
                updateState(model.id, DownloadState(downloadedBytes = model.expectedBytes, progress = 1f))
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

    private suspend fun downloadResumable(context: Context, model: LocalModel, part: File) {
        var existing = if (part.exists()) part.length() else 0L
        if (existing > model.expectedBytes) {
            part.delete()
            existing = 0L
        }
        val builder = Request.Builder().url(model.downloadUrl)
        if (existing > 0L) builder.addHeader("Range", "bytes=$existing-")
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Server returned HTTP ${response.code}")
            }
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
                        if (jobs[model.id]?.isActive == false) break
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
}
