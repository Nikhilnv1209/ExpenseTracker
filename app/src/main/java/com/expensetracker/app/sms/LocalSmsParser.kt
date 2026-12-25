package com.expensetracker.app.sms

import android.content.Context
import android.util.Log
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.domain.model.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed interface LocalParseOutcome {
    data class Parsed(val transaction: ParsedSmsTransaction) : LocalParseOutcome
    data object NotTransaction : LocalParseOutcome
    data class Failed(val reason: String) : LocalParseOutcome
}

/**
 * On-device bank SMS parser backed by Qwen3.5 0.8B. Every field is derived
 * locally; the SMS text never leaves the phone. The regex parser stays as the
 * fallback when the model is missing or returns something unusable.
 */
object LocalSmsParser {

    private const val TAG = "LocalSmsParser"
    private const val MAX_AMOUNT = 50_000_000.0

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val categories = Category.entries.joinToString(", ") { it.displayName }

    private fun buildPrompt(address: String, body: String, dateMillis: Long): String {
        val date = LocalDate.ofEpochDay(dateMillis / 86_400_000L)
        return """
Extract the bank transaction from this SMS. Reply with JSON only, no markdown.

JSON shape:
{"is_transaction": true, "type": "DEBIT", "amount": 249.0, "merchant": "Swiggy", "category": "Food", "date": "2026-11-30", "bank": "HDFC Bank", "account_last4": "1234"}

Rules:
- is_transaction is false for OTPs, promos, balance alerts, declined/failed payments, or service messages.
- amount is the transaction amount, never the account balance.
- type is DEBIT for money spent/sent, CREDIT for money received/refunded.
- merchant is a short human name (no transaction IDs, no UPI reference numbers).
- category must be one of: $categories.
- date is YYYY-MM-DD when the SMS contains one, otherwise use $date.
- bank is the bank name, account_last4 is the last 4 digits of the account/card when present (else null).

Sender: $address
SMS date: $date
SMS: $body
""".trimIndent()
    }

    /**
     * Runs the local model once for [message]. The caller is responsible for
     * unloading the engine after a batch (or letting the idle timer release it).
     */
    suspend fun parse(context: Context, message: SmsMessage): LocalParseOutcome = withContext(Dispatchers.IO) {
        if (!LocalModelStore.isDownloaded(context)) {
            return@withContext LocalParseOutcome.Failed("model not downloaded")
        }
        val modelPath = LocalModelStore.modelFile(context).absolutePath
        if (!LocalLlmEngine.ensureLoaded(modelPath)) {
            return@withContext LocalParseOutcome.Failed("model load failed")
        }

        val raw = try {
            val output = LocalLlmEngine.generate(buildPrompt(message.address, message.body.take(800), message.date))
            extractJson(output)
        } catch (e: Exception) {
            Log.d(TAG, "generation failed: ${e.message}")
            return@withContext LocalParseOutcome.Failed(e.message ?: "generation failed")
        } ?: return@withContext LocalParseOutcome.Failed("no json in model output")

        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return@withContext LocalParseOutcome.Failed("invalid json")
        toOutcome(obj, message)
    }

    private fun toOutcome(obj: JsonObject, message: SmsMessage): LocalParseOutcome {
        val isTransaction = obj.bool("is_transaction")
            ?: obj.bool("isTransaction")
            ?: obj.bool("transaction")
            ?: return LocalParseOutcome.Failed("missing is_transaction")
        if (!isTransaction) return LocalParseOutcome.NotTransaction

        val type = when (obj.str("type")?.uppercase()) {
            "DEBIT", "EXPENSE", "DEBITED" -> TransactionType.DEBIT
            "CREDIT", "INCOME", "CREDITED" -> TransactionType.CREDIT
            null -> return LocalParseOutcome.Failed("missing type")
            else -> return LocalParseOutcome.Failed("unknown type")
        }

        val amount = obj.number("amount") ?: return LocalParseOutcome.Failed("missing amount")
        if (amount <= 0.0 || amount >= MAX_AMOUNT) return LocalParseOutcome.Failed("invalid amount")

        val body = message.body
        val upperBody = body.uppercase()

        val merchant = obj.str("merchant")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: BankSmsParser.extractDescription(body, type)

        val categoryName = obj.str("category")
        val category = if (categoryName.isNullOrBlank()) {
            BankSmsParser.classifyCategory(upperBody, type)
        } else {
            Category.fromDisplayName(categoryName)
        }

        val date = obj.str("date")
            ?.let { runCatching { LocalDate.parse(it, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull() }
            ?: BankSmsParser.extractDate(upperBody, message.date)

        val bank = obj.str("bank")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: BankSmsParser.extractBankName(message.address, upperBody)

        val last4 = obj.str("account_last4")
            ?.filter { it.isDigit() }
            ?.takeLast(4)
            ?.takeIf { it.length == 4 }
            ?: BankSmsParser.extractAccountLast4(upperBody)

        val time = BankSmsParser.extractTime(upperBody)

        return LocalParseOutcome.Parsed(
            ParsedSmsTransaction(
                type = type,
                amount = amount,
                bankName = bank,
                accountLast4 = last4,
                date = date,
                time = time,
                category = category,
                description = merchant,
                rawSms = message.body,
                smsDate = message.date,
            ),
        )
    }

    private fun extractJson(output: String): String? {
        val start = output.indexOf('{')
        val end = output.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return output.substring(start, end + 1)
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.let { if (it.isString) it.content else it.toString() }

    private fun JsonObject.bool(key: String): Boolean? {
        val p = this[key] as? JsonPrimitive ?: return null
        if (p.isString) {
            return when (p.content.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }
        return p.booleanOrNull
    }

    private fun JsonObject.number(key: String): Double? =
        (this[key] as? JsonPrimitive)?.let { p ->
            if (p.isString) p.content.replace(",", "").toDoubleOrNull()
            else p.doubleOrNull ?: p.content.toDoubleOrNull()
        }
}
