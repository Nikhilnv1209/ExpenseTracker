package com.expensetracker.app.sms

import android.content.Context
import android.util.Log
import com.expensetracker.app.ai.AiSettingsStore
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.data.local.AccountDao
import com.expensetracker.app.data.local.AliasDao
import com.expensetracker.app.data.local.CategoryRuleDao
import com.expensetracker.app.data.local.IgnoredSenderDao
import com.expensetracker.app.data.local.TransactionDao
import com.expensetracker.app.data.local.toEntity
import com.expensetracker.app.domain.model.Category
import com.expensetracker.app.domain.model.Transaction
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SmsImportUseCase @Inject constructor(
    private val smsReader: SmsReader,
    private val transactionDao: TransactionDao,
    private val aliasDao: AliasDao,
    private val ignoredSenderDao: IgnoredSenderDao,
    private val categoryRuleDao: CategoryRuleDao,
    private val accountDao: AccountDao,
    private val context: Context,
) {

    suspend fun importTransactions(): SmsImportResult {
        Log.d("SmsImportUseCase", "Starting SMS import...")
        val messages = smsReader.readAllBankSms(limit = 500)
        Log.d("SmsImportUseCase", "Found ${messages.size} bank SMS messages")

        val aliases = aliasDao.getAll().associate { it.originalTitle to it.alias }
        val ignoredSenders = ignoredSenderDao.getAll().map { it.sender.lowercase() }.toSet()

        val settings = AiSettingsStore(context)
        val useLocal = settings.localSmsParsing && LocalModelStore.parserModel(context) != null
        Log.d("SmsImportUseCase", "Parsing with useLocal=$useLocal")

        val parsed = try {
            messages.mapNotNull { message ->
                if (useLocal && transactionDao.findByRawSms(message.body) != null) {
                    // Already imported: skip the model so a repeat import stays fast.
                    return@mapNotNull null
                }
                if (useLocal) {
                    val local = LocalSmsParser.parse(context, message)
                    when (local) {
                        is LocalParseOutcome.Parsed -> local.transaction
                        // Explicit non-transaction verdict: do not re-import via regex.
                        LocalParseOutcome.NotTransaction -> null
                        is LocalParseOutcome.Failed -> {
                            Log.d("SmsImportUseCase", "local parse failed (${local.reason}); regex fallback")
                            BankSmsParser.parse(message)
                        }
                    }
                } else {
                    BankSmsParser.parse(message)
                }
            }
        } finally {
            if (useLocal) LocalLlmEngine.scheduleIdleUnload(120_000L)
        }
        Log.d("SmsImportUseCase", "Parsed ${parsed.size} transactions")

        var imported = 0
        var skipped = 0

        parsed.forEach { parsedTx ->
            val account = parsedTx.accountLast4?.let { last4 ->
                accountDao.findByBankAndLast4(parsedTx.bankName, last4)
            }
            if (parsedTx.description.lowercase() in ignoredSenders) {
                skipped++
                return@forEach
            }
            val existing = parsedTx.smsDate?.let { transactionDao.findBySmsDate(it) }
            if (existing == null) {
                val existingBySms = transactionDao.findByRawSms(parsedTx.rawSms)
                if (existingBySms != null) {
                    skipped++
                    return@forEach
                }
            }
            val resolvedAlias = aliases[parsedTx.description]
            if (existing != null) {
                val keepCategory = existing.categoryExempt
                val resolvedCategory = if (keepCategory) {
                    Category.fromDisplayName(existing.category)
                } else {
                    categoryRuleDao.findByTitle(parsedTx.description)?.category
                        ?.let { Category.fromDisplayName(it) } ?: parsedTx.category
                }
                val updated = existing.copy(
                    title = parsedTx.description,
                    amount = parsedTx.amount,
                    category = resolvedCategory.displayName,
                    type = if (parsedTx.type == TransactionType.CREDIT) "INCOME" else "EXPENSE",
                    bankName = parsedTx.bankName,
                    accountLast4 = parsedTx.accountLast4,
                    accountId = account?.id ?: existing.accountId,
                    accountName = account?.name ?: existing.accountName,
                    rawSms = parsedTx.rawSms,
                    alias = resolvedAlias,
                )
                transactionDao.update(updated)
                skipped++
                return@forEach
            }

            val ruleCategory = categoryRuleDao.findByTitle(parsedTx.description)?.category
                ?.let { Category.fromDisplayName(it) } ?: parsedTx.category

            val transaction = Transaction(
                title = parsedTx.description,
                amount = parsedTx.amount,
                category = ruleCategory,
                isIncome = parsedTx.type == TransactionType.CREDIT,
                date = parsedTx.date,
                note = buildNote(parsedTx),
                bankName = parsedTx.bankName,
                accountLast4 = parsedTx.accountLast4,
                accountId = account?.id,
                accountName = account?.name,
                rawSms = parsedTx.rawSms,
                smsDate = parsedTx.smsDate,
                alias = resolvedAlias,
            )

            transactionDao.insert(transaction.toEntity())
            imported++
        }

        return SmsImportResult(
            scanned = messages.size,
            parsed = parsed.size,
            imported = imported,
            skipped = skipped,
        )
    }

    private fun buildNote(parsed: ParsedSmsTransaction): String {
        return parsed.time?.toString() ?: "Imported from SMS"
    }
}

data class SmsImportResult(
    val scanned: Int,
    val parsed: Int,
    val imported: Int,
    val skipped: Int,
)
