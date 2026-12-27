package com.expensetracker.app.sms

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.expensetracker.app.ExpenseTrackerApplication
import com.expensetracker.app.ai.LocalLlmEngine

/**
 * Runs the on-device parser for one incoming bank SMS, off the broadcast
 * thread. Falls back to the regex parser inside [SmsTransactionSaver].
 */
class SmsLocalParseWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_ADDRESS = "address"
        const val KEY_BODY = "body"
        const val KEY_DATE = "date"
    }

    override suspend fun doWork(): Result {
        val address = inputData.getString(KEY_ADDRESS) ?: return Result.failure()
        val body = inputData.getString(KEY_BODY) ?: return Result.failure()
        val date = inputData.getLong(KEY_DATE, System.currentTimeMillis())
        val app = applicationContext as ExpenseTrackerApplication

        return try {
            SmsTransactionSaver.parseAndSave(
                app = app,
                context = applicationContext,
                message = SmsMessage(address, body, date),
                useLocal = true,
            )
            Result.success()
        } catch (e: Exception) {
            Log.e("SmsLocalParseWorker", "parse failed", e)
            Result.retry()
        } finally {
            // Keep the model warm briefly for follow-up SMS, then free the RAM.
            LocalLlmEngine.scheduleIdleUnload(120_000L)
        }
    }
}
