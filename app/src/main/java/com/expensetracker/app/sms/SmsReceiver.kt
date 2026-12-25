package com.expensetracker.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.expensetracker.app.ExpenseTrackerApplication
import com.expensetracker.app.ai.AiSettingsStore
import com.expensetracker.app.ai.LocalModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SmsReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val app = context.applicationContext as ExpenseTrackerApplication
        val smsReader = SmsReader(context)

        val rawMessages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (rawMessages.isEmpty()) return

        val bankMessages = rawMessages.mapNotNull { sms ->
            val address = sms.displayOriginatingAddress ?: return@mapNotNull null
            val body = sms.messageBody ?: return@mapNotNull null
            val timestamp = sms.timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
            if (!smsReader.isBankSmsPublic(address, body)) return@mapNotNull null
            SmsMessage(address, body, timestamp)
        }
        if (bankMessages.isEmpty()) return

        val settings = AiSettingsStore(context)
        val useLocal = settings.localSmsParsing && LocalModelStore.parserModel(context) != null

        if (useLocal) {
            // Never hold the broadcast open while the model loads/generates; hand off to WorkManager.
            bankMessages.forEach { message ->
                val request = OneTimeWorkRequestBuilder<SmsLocalParseWorker>()
                    .setInputData(
                        workDataOf(
                            SmsLocalParseWorker.KEY_ADDRESS to message.address,
                            SmsLocalParseWorker.KEY_BODY to message.body,
                            SmsLocalParseWorker.KEY_DATE to message.date,
                        ),
                    )
                    .build()
                WorkManager.getInstance(context).enqueue(request)
            }
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                bankMessages.forEach { message ->
                    Log.d(TAG, "Bank SMS received from ${message.address} (regex path)")
                    SmsTransactionSaver.parseAndSave(app, context, message, useLocal = false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error processing SMS", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
