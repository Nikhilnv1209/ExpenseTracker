package com.expensetracker.app.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Streams mono 16 kHz float PCM from the microphone in ~100 ms chunks,
 * ready for TinyASR's live session API.
 */
class TinyAsrRecorder {
    private var record: AudioRecord? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    @SuppressLint("MissingPermission")
    fun start(onSamples: (FloatArray) -> Unit): Boolean {
        val sampleRate = 16000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return false

        val ar = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, 4096))
                .build()
        } catch (_: Throwable) {
            return false
        }

        if (ar.state != AudioRecord.STATE_INITIALIZED) {
            ar.release()
            return false
        }

        try {
            ar.startRecording()
        } catch (_: Throwable) {
            ar.release()
            return false
        }

        record = ar
        running = true
        thread = Thread {
            val buf = ShortArray(1600) // 100 ms at 16 kHz
            try {
                while (running) {
                    val n = ar.read(buf, 0, buf.size)
                    if (n > 0) {
                        val out = FloatArray(n)
                        for (i in 0 until n) {
                            out[i] = buf[i] / 32768f
                        }
                        onSamples(out)
                    } else if (n < 0) {
                        break
                    }
                }
            } catch (_: Throwable) {
                // Fall through to cleanup.
            } finally {
                runCatching { ar.stop() }
                ar.release()
            }
        }.also { it.start() }
        return true
    }

    fun stop() {
        running = false
        // Unblock a pending read() so the reader thread exits promptly.
        runCatching { record?.stop() }
        thread?.let { t ->
            if (Thread.currentThread() != t) {
                runCatching { t.join(250) }
            }
        }
        thread = null
        record = null
    }
}
