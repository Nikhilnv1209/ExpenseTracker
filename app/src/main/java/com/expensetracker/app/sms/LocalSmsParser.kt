package com.expensetracker.app.sms

import android.content.Context
import com.expensetracker.app.ai.LocalAnalyticsLog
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
 * On-device bank SMS parser backed by Qwen3.5-0.8B through LiteRT-LM. Every field is derived
 * locally; the SMS text never leaves the phone. The regex parser stays as the
 * fallback when the model is missing or returns something unusable.
 */
object LocalSmsParser {

    private const val MAX_AMOUNT = 50_000_000.0

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // Exact names from the app's Category enum. The model must return one of
    // these; any custom category added to the enum is automatically included.
    private val categoryNames = Category.entries.joinToString(", ") { it.displayName }

    private fun buildSystemPrompt(): String = """
Extract one bank SMS into one JSON object with keys: is_transaction, type, amount, merchant, category, date, bank, account_last4.

Rules:
- is_transaction is true for confirmed money movement; type is DEBIT when money leaves the account and CREDIT when it enters.
- merchant is the actual payee or business in the SMS (not the bank, card, or account); category must match that payee.
- amount is the transaction amount exactly as shown in the SMS with its decimal value; date is the transaction date or SMS date, and account_last4 is the 4-digit card/account suffix as a string.
Return one JSON object only.
""".trimIndent()

    private fun buildUserPrompt(address: String, body: String, dateMillis: Long): String {
        val date = LocalDate.ofEpochDay(dateMillis / 86_400_000L)
        return "Sender: $address\nSMS date: $date\nSMS: $body"
    }

    /**
     * FunctionGemma 270M is trained for short instruction/function-call style
     * turns, not long developer system prompts. Keep it single-turn and brief.
     */
    private fun buildCompactPrompt(address: String, body: String, dateMillis: Long): String {
        val date = LocalDate.ofEpochDay(dateMillis / 86_400_000L)
        return """
Read the bank SMS and reply with ONE JSON object only.
Keys: is_transaction (boolean), type (DEBIT or CREDIT), amount (number), merchant (clean payee name; no UPI/NEFT/reference/bank prefix; not the bank, card, or account name), category (one of: $categoryNames), date (YYYY-MM-DD), bank (string), account_last4 (last 4 digits of card/account, not reference).
is_transaction MUST be true if the SMS says debited, debited for, spent, paid, sent, credited, received, refunded, or withdrawn.
is_transaction is false ONLY for OTP, offer, balance/limit alert, payment request, pending, or failed.
type is money direction: debited/spent/paid/sent/withdrawn = DEBIT; credited/received/refunded = CREDIT. Ignore the card name "Credit Card" when choosing type.
category must fit the payee; use Transfer for UPI/person transfers and Other if unclear. Do not guess from the bank or card.
For a non-transaction SMS reply only: {"is_transaction": false}
Sender: $address
SMS date: $date
SMS: $body
JSON:
""".trimIndent()
    }

    private fun buildResponseSchema(): String {
        val categoryJson = Category.entries.joinToString(", ") { "\"${it.displayName}\"" }
        return """
{
  "type": "object",
  "properties": {
    "is_transaction": { "type": "boolean" },
    "type": { "type": "string", "enum": ["DEBIT", "CREDIT"] },
    "amount": { "type": "number" },
    "merchant": { "type": "string" },
    "category": { "type": "string", "enum": [$categoryJson] },
    "date": { "type": "string" },
    "bank": { "type": "string" },
    "account_last4": { "type": "string" }
  },
  "required": ["is_transaction", "type", "amount", "merchant", "category", "date", "bank", "account_last4"],
  "additionalProperties": false
}
""".trimIndent()
    }

    /**
     * Runs the local model once for [message] through LiteRT-LM with
     * schema-constrained JSON output.
     */
    suspend fun parse(context: Context, message: SmsMessage): LocalParseOutcome = withContext(Dispatchers.IO) {
        val model = LocalModelStore.parserModel(context)
            ?: return@withContext LocalParseOutcome.Failed("model not downloaded")
        val modelPath = LocalModelStore.modelFile(context, model).absolutePath
        if (!LocalLlmEngine.ensureLoaded(modelPath)) {
            return@withContext LocalParseOutcome.Failed("model load failed")
        }
        val rawSms = message.body.replace("\n", " ")

        val output = try {
            LocalLlmEngine.generateChat(
                messages = listOf(
                    "system" to buildSystemPrompt(),
                    "user" to buildUserPrompt(message.address, message.body.take(800), message.date),
                ),
                modelPath = modelPath,
                maxTokens = 160,
                responseFormat = buildResponseSchema(),
            )
        } catch (e: Exception) {
            LocalAnalyticsLog.log(
                "sms_parse_failed",
                "stage" to "generate",
                "sender" to message.address,
                "sms" to rawSms,
                "error" to e.message,
            )
            return@withContext LocalParseOutcome.Failed(e.message ?: "generation failed")
        }
        val raw = extractJson(output) ?: run {
            LocalAnalyticsLog.log(
                "sms_parse_failed",
                "stage" to "extract",
                "sender" to message.address,
                "sms" to rawSms,
                "output" to output.take(260).replace("\n", " "),
            )
            return@withContext LocalParseOutcome.Failed("no json in model output")
        }

        val obj = parseJsonObjectLenient(raw) ?: run {
            LocalAnalyticsLog.log(
                "sms_parse_failed",
                "stage" to "parse",
                "sender" to message.address,
                "sms" to rawSms,
                "raw" to raw.replace("\n", " "),
            )
            return@withContext LocalParseOutcome.Failed("invalid json")
        }
        val outcome = toOutcome(obj, message)
        val result = when (outcome) {
            is LocalParseOutcome.Parsed -> {
                val t = outcome.transaction
                "type=${t.type} amount=${t.amount} merchant=${t.description} category=${t.category} date=${t.date} bank=${t.bankName} last4=${t.accountLast4}"
            }
            LocalParseOutcome.NotTransaction -> "not_transaction"
            is LocalParseOutcome.Failed -> "failed reason=${outcome.reason}"
        }
        LocalAnalyticsLog.log(
            "sms_parse_result",
            "sender" to message.address,
            "sms" to rawSms,
            "raw" to raw.replace("\n", " "),
            "result" to result,
        )
        outcome
    }

    private fun parseJsonObjectLenient(raw: String): JsonObject? {
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()?.let { return it }
        val repaired = raw.replace(Regex(",\\s*([}\\]])"), "$1")
        return runCatching { json.parseToJsonElement(repaired).jsonObject }.getOrNull()
    }

    private fun toOutcome(obj: JsonObject, message: SmsMessage): LocalParseOutcome {
        val isTransaction = obj.bool("is_transaction")
            ?: obj.bool("isTransaction")
            ?: obj.bool("transaction")
            ?: return LocalParseOutcome.Failed("missing is_transaction")
        if (!isTransaction) return LocalParseOutcome.NotTransaction

        val modelType = when (obj.str("type")?.uppercase()) {
            "DEBIT", "EXPENSE", "DEBITED" -> TransactionType.DEBIT
            "CREDIT", "INCOME", "CREDITED" -> TransactionType.CREDIT
            null -> return LocalParseOutcome.Failed("missing type")
            else -> return LocalParseOutcome.Failed("unknown type")
        }
        val body = message.body
        val type = modelType

        val amount = obj.number("amount") ?: return LocalParseOutcome.Failed("missing amount")
        if (amount <= 0.0 || amount >= MAX_AMOUNT) return LocalParseOutcome.Failed("invalid amount")
        if (!amountMentioned(body, amount)) {
            return LocalParseOutcome.Failed("model amount $amount is not in the SMS")
        }

        val upperBody = body.uppercase()

        val bank = obj.str("bank")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: BankSmsParser.extractBankName(message.address, upperBody)

        val modelMerchant = obj.str("merchant")?.trim()?.takeIf { it.isNotBlank() }
        val merchant = modelMerchant.orEmpty()
        val cleanMerchant = cleanMerchant(merchant)

        val categoryName = obj.str("category")
        val category = if (categoryName.isNullOrBlank()) {
            BankSmsParser.classifyCategory(upperBody, type)
        } else {
            Category.fromDisplayName(categoryName)
        }

        val date = obj.str("date")
            ?.let { runCatching { LocalDate.parse(it, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull() }
            ?: BankSmsParser.extractDate(upperBody, message.date)

        // Prefer the card/account digits in the SMS; models sometimes pick
        // digits from a UPI reference number instead.
        val smsLast4 = BankSmsParser.extractAccountLast4(upperBody)?.takeIf { it.length == 4 }
        val modelLast4 = obj.str("account_last4")
            ?.filter { it.isDigit() }
            ?.takeLast(4)
            ?.takeIf { it.length == 4 && upperBody.contains(it) }
        val last4 = smsLast4 ?: modelLast4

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
                description = cleanMerchant,
                rawSms = message.body,
                smsDate = message.date,
            ),
        )
    }

    /** Rejects amounts the model invented instead of reading from the SMS. */
    private fun amountMentioned(body: String, amount: Double): Boolean {
        val normalized = body.replace(",", "")
        val candidates = linkedSetOf(
            java.math.BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString(),
            String.format(java.util.Locale.US, "%.2f", amount),
            amount.toLong().toString(),
        )
        return candidates.any { candidate ->
            Regex("(?<![0-9])" + Regex.escape(candidate) + "(?![0-9])").containsMatchIn(normalized)
        }
    }

    private fun isGenericMerchant(value: String): Boolean =
        value.trim().uppercase() in setOf("UPI", "UPI PAYMENT", "PAYMENT", "TRANSFER", "DEBIT", "CREDIT", "CARD", "BANK")

    /**
     * Strips narration prefixes/reference numbers without assuming payee names:
     * receiver apps can put any name after a UPI/NEFT reference.
     */
    private fun cleanMerchant(value: String): String {
        val trimmed = value.trim()
        val segments = trimmed.split(Regex("[-/|]")).map { it.trim() }.filter { it.isNotBlank() }
        if (segments.size < 2) return trimmed
        val firstToken = segments.first().uppercase()
        val narrationPrefix = firstToken in setOf("UPI", "NEFT", "IMPS", "RTGS", "REF", "TXN", "PAYMENT")
        val hasReferenceNumber = segments.any { it.matches(Regex("\\d{5,}")) }
        if (!narrationPrefix && !hasReferenceNumber) return trimmed
        val nameSegments = segments.filter { segment ->
            segment.any { it.isLetter() } &&
                segment.uppercase() !in setOf("UPI", "NEFT", "IMPS", "RTGS", "REF", "TXN", "PAYMENT", "PAYTM")
        }
        return nameSegments.lastOrNull() ?: trimmed
    }

    private fun extractJson(output: String): String? {
        var start = output.indexOf('{')
        while (start >= 0) {
            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until output.length) {
                val ch = output[i]
                if (inString) {
                    when {
                        escaped -> escaped = false
                        ch == '\\' -> escaped = true
                        ch == '"' -> inString = false
                    }
                } else {
                    when (ch) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) return output.substring(start, i + 1)
                        }
                    }
                }
            }
            start = output.indexOf('{', start + 1)
        }
        return null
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
