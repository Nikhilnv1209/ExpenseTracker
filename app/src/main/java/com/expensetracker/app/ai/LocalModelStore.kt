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

/**
 * Stores the on-device GGUF model in app-private storage. Nothing is downloaded
 * until the user explicitly asks for it from Agent settings, and the file lives
 * outside the APK so the app stays small.
 */
object LocalModelStore {

    const val DISPLAY_NAME = "Qwen3.5 0.8B"
    const val QUANT = "Q4_K_M"
    const val FILE_NAME = "qwen3.5-0.8b-q4_k_m.gguf"
    const val DOWNLOAD_URL =
        "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf"
    const val EXPECTED_BYTES = 532_517_120L
    const val MODEL_ID = "qwen3.5-0.8b-q4_k_m"

    data class DownloadState(
        val downloading: Boolean = false,
        val progress: Float = 0f,
        val downloadedBytes: Long = 0L,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(DownloadState())
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun modelFile(context: Context): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, FILE_NAME)

    private fun partFile(context: Context): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, "$FILE_NAME.part")

    fun isDownloaded(context: Context): Boolean {
        val file = modelFile(context)
        return file.exists() && file.length() == EXPECTED_BYTES
    }

    fun delete(context: Context) {
        downloadJob?.cancel()
        downloadJob = null
        modelFile(context).delete()
        partFile(context).delete()
        _state.value = DownloadState()
    }

    fun cancel() {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = _state.value.copy(downloading = false)
    }

    fun startDownload(context: Context) {
        if (downloadJob?.isActive == true) return
        val appContext = context.applicationContext
        val part = partFile(appContext)
        if (isDownloaded(appContext)) {
            _state.value = DownloadState(downloadedBytes = EXPECTED_BYTES, progress = 1f)
            return
        }
        _state.value = DownloadState(
            downloading = true,
            downloadedBytes = if (part.exists()) part.length() else 0L,
            progress = if (part.exists()) part.length().toFloat() / EXPECTED_BYTES else 0f,
        )
        downloadJob = scope.launch {
            try {
                downloadResumable(appContext, part)
                val target = modelFile(appContext)
                if (part.length() != EXPECTED_BYTES) {
                    _state.value = DownloadState(
                        error = "Download incomplete (${part.length() / (1024 * 1024)} of ${EXPECTED_BYTES / (1024 * 1024)} MB). Tap resume.",
                        downloadedBytes = part.length(),
                        progress = part.length().toFloat() / EXPECTED_BYTES,
                    )
                    return@launch
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    _state.value = DownloadState(error = "Could not save the model file.")
                    return@launch
                }
                _state.value = DownloadState(downloadedBytes = EXPECTED_BYTES, progress = 1f)
            } catch (e: Exception) {
                _state.value = DownloadState(
                    downloading = false,
                    downloadedBytes = if (part.exists()) part.length() else 0L,
                    progress = if (part.exists()) part.length().toFloat() / EXPECTED_BYTES else 0f,
                    error = e.message ?: "Download failed",
                )
            }
        }
    }

    private suspend fun downloadResumable(context: Context, part: File) {
        var existing = if (part.exists()) part.length() else 0L
        // A corrupt/oversized partial cannot be resumed.
        if (existing > EXPECTED_BYTES) {
            part.delete()
            existing = 0L
        }
        val builder = Request.Builder().url(DOWNLOAD_URL)
        if (existing > 0L) builder.addHeader("Range", "bytes=$existing-")
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Server returned HTTP ${response.code}")
            }
            val append = response.code == 206 && existing > 0L
            if (!append && part.exists()) part.delete()
            val startBytes = if (append) existing else 0L
            var written = startBytes
            _state.value = DownloadState(
                downloading = true,
                downloadedBytes = written,
                progress = written.toFloat() / EXPECTED_BYTES,
            )
            response.body?.byteStream()?.use { input ->
                RandomAccessFile(part, "rw").use { output ->
                    output.seek(startBytes)
                    val buffer = ByteArray(64 * 1024)
                    var lastEmit = 0L
                    while (true) {
                        if (downloadJob?.isActive == false) break
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 200) {
                            lastEmit = now
                            _state.value = DownloadState(
                                downloading = true,
                                downloadedBytes = written,
                                progress = (written.toFloat() / EXPECTED_BYTES).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
            _state.value = DownloadState(
                downloading = false,
                downloadedBytes = written,
                progress = (written.toFloat() / EXPECTED_BYTES).coerceIn(0f, 1f),
            )
        }
    }
}
