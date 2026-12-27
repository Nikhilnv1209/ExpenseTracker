package com.expensetracker.app.sms

import android.content.Context
import android.util.Log
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.data.local.AccountDao
import com.expensetracker.app.data.local.AccountEntity
import com.expensetracker.app.data.local.AliasDao
import com.expensetracker.app.data.local.CategoryRuleDao
import com.expensetracker.app.data.local.TransactionDao
import com.expensetracker.app.domain.model.Category
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SmsReparseOutcome {
    /** The model parsed the SMS. Nothing is saved until the user taps Save. */
    data class Preview(
        val parsed: ParsedSmsTransaction,
        val category: Category,
        val accountLabel: String,
    ) : SmsReparseOutcome

    /** Could not produce a transaction; the existing row is untouched. */
    data class Unavailable(val message: String) : SmsReparseOutcome
}

/**
 * Per-transaction re-parsing of an already imported SMS. Parsing is read-only:
 * the caller shows the suggestion and only persists it after explicit confirmation.
 */
@Singleton
class SmsReparser @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transactionDao: TransactionDao,
    private val categoryRuleDao: CategoryRuleDao,
    private val aliasDao: AliasDao,
    private val accountDao: AccountDao,
) {

    suspend fun parseExisting(transactionId: Long): SmsReparseOutcome {
        val entity = transactionDao.getById(transactionId)
            ?: return SmsReparseOutcome.Unavailable("Transaction not found.")
        val rawSms = entity.rawSms?.takeIf { it.isNotBlank() }
            ?: return SmsReparseOutcome.Unavailable("No SMS is saved for this transaction.")

        val model = LocalModelStore.parserModel(context)
            ?: return SmsReparseOutcome.Unavailable("No local model is downloaded. Add one in Settings → Local Models.")

        val message = SmsMessage(
            address = entity.bankName.orEmpty(),
            body = rawSms,
            date = entity.smsDate ?: (entity.date * 86_400_000L),
        )
        return try {
            when (val outcome = LocalSmsParser.parse(context, message)) {
                is LocalParseOutcome.Parsed -> {
                    val parsed = outcome.transaction
                    val category = resolveCategory(entity.category, entity.categoryExempt, parsed)
                    val account = resolveAccount(parsed)
                    val accountLabel = account?.name ?: formatBankLabel(parsed.bankName, parsed.accountLast4)
                    SmsReparseOutcome.Preview(parsed, category, accountLabel)
                }
                LocalParseOutcome.NotTransaction ->
                    SmsReparseOutcome.Unavailable("${model.displayName} says this SMS is not a transaction. Nothing changed.")
                is LocalParseOutcome.Failed ->
                    SmsReparseOutcome.Unavailable("Could not parse this SMS (${outcome.reason}). Nothing changed.")
            }
        } finally {
            LocalLlmEngine.scheduleIdleUnload(120_000L)
        }
    }

    /** Applies a confirmed parse to the existing row, keeping manual edits intact. */
    suspend fun apply(transactionId: Long, parsed: ParsedSmsTransaction): Boolean {
        val entity = transactionDao.getById(transactionId) ?: return false
        val category = resolveCategory(entity.category, entity.categoryExempt, parsed)
        val account = resolveAccount(parsed)
        val accountChanged = entity.bankName != parsed.bankName || entity.accountLast4 != parsed.accountLast4
        val alias = aliasDao.findByOriginalTitle(parsed.description)?.alias
        val note = if (entity.noteIsManual) {
            entity.note
        } else {
            parsed.time?.toString() ?: entity.note ?: "Imported from SMS"
        }

        val updated = entity.copy(
            title = parsed.description,
            amount = parsed.amount,
            category = category.displayName,
            type = if (parsed.type == TransactionType.CREDIT) "INCOME" else "EXPENSE",
            date = parsed.date.toEpochDay(),
            note = note,
            bankName = parsed.bankName,
            accountLast4 = parsed.accountLast4,
            accountId = account?.id ?: if (accountChanged) null else entity.accountId,
            accountName = account?.name ?: if (accountChanged) null else entity.accountName,
            alias = alias,
        )
        transactionDao.update(updated)
        Log.d(TAG, "Applied re-parsed SMS to transaction id=$transactionId")
        return true
    }

    private suspend fun resolveCategory(
        existingCategory: String,
        categoryExempt: Boolean,
        parsed: ParsedSmsTransaction,
    ): Category {
        if (categoryExempt) return Category.fromDisplayName(existingCategory)
        return categoryRuleDao.findByTitle(parsed.description)?.category
            ?.let { Category.fromDisplayName(it) } ?: parsed.category
    }

    /** Matches the parsed SMS bank/last4 to a saved account, tolerating name variants. */
    private suspend fun resolveAccount(parsed: ParsedSmsTransaction): AccountEntity? {
        val last4 = parsed.accountLast4 ?: return null
        val accounts = accountDao.getAll().filter { it.last4 == last4 }
        if (accounts.isEmpty()) return null
        accounts.find { it.bankName.equals(parsed.bankName, ignoreCase = true) }?.let { return it }
        val parsedBank = parsed.bankName.lowercase().trim()
        return accounts.find { saved ->
            val bank = saved.bankName.lowercase().trim()
            bank.contains(parsedBank) || parsedBank.contains(bank)
        } ?: accounts.singleOrNull()
    }

    private fun formatBankLabel(bank: String, last4: String?): String =
        if (last4.isNullOrBlank()) bank else "$bank ··$last4"

    private companion object {
        const val TAG = "SmsReparser"
    }
}
