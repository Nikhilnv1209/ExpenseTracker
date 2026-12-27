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
 * Qwen3.5-0.8B in LiteRT-LM format (mixed 4/8-bit, 464 MiB) for SMS extraction.
 */
object LocalModelStore {

    val QWEN35 = LocalModel(
        id = "qwen3.5-0.8b-litertlm-mixed48",
        displayName = "Qwen3.5 0.8B",
        quant = "Mixed 4/8-bit",
        fileName = "Qwen3.5-0.8B_mixed48_h1024.litertlm",
        downloadUrl = "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_mixed48_h1024.litertlm",
        expectedBytes = 486_539_264L,
        role = "SMS parser · LiteRT-LM",
    )

    /** Order shown in the UI. */
    val models: List<LocalModel> = listOf(QWEN35)

    /** ChatML BOS token used by LFM2's GGUF chat template. */
    const val CHAT_BOS = "<|startoftext|>"

    // Compatibility aliases for the original single-model code paths.
    const val MODEL_ID = "qwen3.5-0.8b-litertlm-mixed48"
    const val DISPLAY_NAME = "Qwen3.5 0.8B"
    const val QUANT = "Mixed 4/8-bit"
    const val FILE_NAME = "Qwen3.5-0.8B_mixed48_h1024.litertlm"
    const val DOWNLOAD_URL =
        "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_mixed48_h1024.litertlm"
    const val EXPECTED_BYTES = 486_539_264L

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

    data class StoredModel(
        val fileName: String,
        val displayName: String,
        val sizeBytes: Long,
    )

    /** Lists every downloaded model file on disk, including files no longer in the catalog. */
    fun storedModels(context: Context): List<StoredModel> {
        val dir = File(context.filesDir, "models")
        if (!dir.exists()) return emptyList()
        val catalog = models.associateBy { it.fileName }
        return dir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".gguf") || it.name.endsWith(".litertlm")) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { file ->
                val known = catalog[file.name]
                StoredModel(
                    fileName = file.name,
                    displayName = known?.let { "${it.displayName} · ${it.quant}" } ?: file.name.removeSuffix(".gguf"),
                    sizeBytes = file.length(),
                )
            }
            ?: emptyList()
    }

    fun deleteStored(context: Context, fileName: String): Boolean {
        val known = models.find { it.fileName == fileName }
        if (known != null) {
            delete(context, known)
            return true
        }
        return File(File(context.filesDir, "models"), fileName).delete()
    }

    private fun partFile(context: Context, model: LocalModel): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, "${model.fileName}.part")

    fun isDownloaded(context: Context, model: LocalModel): Boolean {
        val file = modelFile(context, model)
        return file.exists() && file.length() == model.expectedBytes
    }

    fun anyDownloaded(context: Context): Boolean =
        models.any { isDownloaded(context, it) }

    /** Deletes GGUF files left behind after a model entry is replaced/removed. */
    fun cleanupOrphaned(context: Context): List<String> {
        val dir = File(context.filesDir, "models")
        if (!dir.exists()) return emptyList()
        val keep = models.flatMap { listOf(it.fileName, "${it.fileName}.part") }.toSet()
        val removed = mutableListOf<String>()
        dir.listFiles()?.forEach { file ->
            if (file.isFile &&
                (file.name.endsWith(".gguf") || file.name.endsWith(".litertlm") || file.name.endsWith(".part")) &&
                file.name !in keep
            ) {
                val mb = file.length() / (1024 * 1024)
                if (file.delete()) removed += "${file.name} (${mb} MB)"
            }
        }
        if (removed.isNotEmpty()) {
            android.util.Log.d("LocalModelStore", "Removed old models: ${removed.joinToString()}")
        }
        return removed
    }

    /** SMS parser and chat both use the single local model when downloaded. */
    fun parserModel(context: Context): LocalModel? =
        if (isDownloaded(context, QWEN35)) QWEN35 else null

    fun chatModel(context: Context): LocalModel? =
        if (isDownloaded(context, QWEN35)) QWEN35 else null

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
