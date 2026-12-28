package com.expensetracker.app.sms

import android.content.Context
import android.util.Log
import com.expensetracker.app.ExpenseTrackerApplication
import com.expensetracker.app.data.local.AccountMatcher
import com.expensetracker.app.data.local.toEntity
import com.expensetracker.app.domain.model.Category
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.notification.TransactionNotificationHelper

/**
 * Shared single-SMS persistence used by both the SMS receiver path and the
 * WorkManager worker that runs the on-device model.
 */
object SmsTransactionSaver {

    private const val TAG = "SmsTransactionSaver"

    /**
     * Parses one bank SMS. When [useLocal] is true the on-device model runs
     * first; a failed or negative model result falls back to the regex parser.
     */
    suspend fun parseAndSave(
        app: ExpenseTrackerApplication,
        context: Context,
        message: SmsMessage,
        useLocal: Boolean,
    ): Long {
        val parsed: ParsedSmsTransaction? = if (useLocal) {
            when (val outcome = LocalSmsParser.parse(context, message)) {
                is LocalParseOutcome.Parsed -> outcome.transaction
                // Trust the model's classification: promos/OTPs/alerts stay out.
                LocalParseOutcome.NotTransaction -> null
                is LocalParseOutcome.Failed -> {
                    Log.d(TAG, "local parse failed (${outcome.reason}); using regex fallback")
                    BankSmsParser.parse(message)
                }
            }
        } else {
            BankSmsParser.parse(message)
        }
        if (parsed == null) {
            Log.d(TAG, "SMS not parsed as a transaction")
            return -1L
        }
        return save(app, context, parsed)
    }

    suspend fun save(
        app: ExpenseTrackerApplication,
        context: Context,
        parsed: ParsedSmsTransaction,
    ): Long {
        val transactionDao = app.transactionDao
        val aliasDao = app.aliasDao
        val ignoredSenderDao = app.ignoredSenderDao
        val categoryRuleDao = app.categoryRuleDao
        val accountDao = app.accountDao

        val ignoredSenders = ignoredSenderDao.getAll().map { it.sender.lowercase() }.toSet()
        if (parsed.description.lowercase() in ignoredSenders) {
            Log.d(TAG, "Skipped ignored sender: ${parsed.description}")
            return -1L
        }

        val existing = parsed.smsDate?.let { transactionDao.findBySmsDate(it) }
        if (existing != null) {
            Log.d(TAG, "Transaction already exists for smsDate=${parsed.smsDate}")
            return -1L
        }
        val existingBySms = transactionDao.findByRawSms(parsed.rawSms)
        if (existingBySms != null) {
            Log.d(TAG, "Transaction already exists by rawSms")
            return -1L
        }

        val resolvedAlias = aliasDao.findByOriginalTitle(parsed.description)?.alias
        val account = parsed.accountLast4?.let { last4 ->
            AccountMatcher.findBest(accountDao.getAll(), parsed.bankName, last4)
        }
        val ruleCategory = categoryRuleDao.findByTitle(parsed.description)?.category
            ?.let { Category.fromDisplayName(it) } ?: parsed.category
        val transaction = Transaction(
            title = parsed.description,
            amount = parsed.amount,
            category = ruleCategory,
            isIncome = parsed.type == TransactionType.CREDIT,
            date = parsed.date,
            note = parsed.time?.toString() ?: "Imported from SMS",
            bankName = parsed.bankName,
            accountLast4 = parsed.accountLast4,
            accountId = account?.id,
            accountName = account?.name,
            rawSms = parsed.rawSms,
            smsDate = parsed.smsDate,
            alias = resolvedAlias,
        )

        val id = transactionDao.insert(transaction.toEntity())
        Log.d(TAG, "Auto-imported: ${parsed.description} ${parsed.amount} (id=$id)")
        if (id > 0) {
            TransactionNotificationHelper.showNewTransactionNotification(
                context = context,
                transactionId = id,
                title = parsed.description,
                amount = parsed.amount,
                isIncome = parsed.type == TransactionType.CREDIT,
                bankName = parsed.bankName,
                accountLast4 = parsed.accountLast4,
            )
        }
        return id
    }
}
