package com.expensetracker.app.ai

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Small on-device analytics log for local AI runtime telemetry.
 * Stored in app-private storage; never uploaded.
 */
object LocalAnalyticsLog {

    private const val FILE_NAME = "analytics.log"
    private const val MAX_BYTES = 512L * 1024L

    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    private val lock = Any()

    @Volatile
    private var logFile: File? = null

    fun init(context: Context) {
        logFile = File(context.filesDir, FILE_NAME)
    }

    fun log(event: String, vararg fields: Pair<String, Any?>) {
        val details = fields.joinToString(" ") { (key, value) ->
            "$key=${value ?: "-"}"
        }
        val line = "${LocalDateTime.now().format(formatter)} $event" +
            if (details.isNotEmpty()) " $details" else ""
        synchronized(lock) {
            val file = logFile ?: return
            runCatching {
                if (file.exists() && file.length() > MAX_BYTES) {
                    val keep = (MAX_BYTES / 2).toInt()
                    val tail = file.readText().takeLast(keep)
                    file.writeText(tail)
                }
                file.appendText(line + "\n")
            }
        }
    }
}
