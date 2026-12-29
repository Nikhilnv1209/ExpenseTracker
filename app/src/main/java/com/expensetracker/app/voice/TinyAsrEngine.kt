package com.expensetracker.app.voice

import android.content.Context
import java.io.File

/**
 * On-device speech-to-text assets (TinyASR packs + silero VAD + tinylid).
 * Assets are extracted once from the APK into app-private storage because the
 * native API takes file paths. English pack: `en-es-it-pt`, Hindi: `hi-mr-ur`.
 */
object TinyAsrEngine {
    internal fun modelFile(context: Context, outName: String): File =
        File(File(context.filesDir, "tinyasr").apply { mkdirs() }, outName)

    internal fun assetFile(context: Context, outName: String): File {
        val dir = File(context.filesDir, "tinyasr").apply { mkdirs() }
        synchronized(this) {
            val out = File(dir, outName)
            if (out.exists() && out.length() > 0L) return out
            val tmp = File(dir, "$outName.part")
            context.assets.open("tinyasr/$outName").use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            return out
        }
    }
}
