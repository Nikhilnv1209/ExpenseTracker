package com.expensetracker.app.ui.feature.accounts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.app.ai.LocalAnalyticsLog
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.data.local.AccountDao
import com.expensetracker.app.data.local.AccountEntity
import com.expensetracker.app.data.local.AccountKind
import com.expensetracker.app.data.local.AccountVariant
import com.expensetracker.app.data.local.DetectedAccount
import com.expensetracker.app.data.local.TransactionDao
import com.expensetracker.app.data.local.toDomain
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.data.local.allVariants
import com.expensetracker.app.data.local.bankSimilar
import com.expensetracker.app.data.local.encodeAccountVariations
import com.expensetracker.app.data.local.isSameAccountVariant
import com.expensetracker.app.data.local.mergeDetectedAccounts
import com.expensetracker.app.data.local.normalizeBankName
import com.expensetracker.app.data.local.primaryVariant
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject

data class AccountRow(
    val account: AccountEntity,
    val transactionCount: Int,
)

data class AccountDetail(
    val title: String,
    val subtitle: String,
    val transactions: List<Transaction>,
    val account: AccountEntity? = null,
)

data class AccountsUiState(
    val accounts: List<AccountRow> = emptyList(),
    val detected: List<DetectedAccount> = emptyList(),
    val variants: List<DetectedAccount> = emptyList(),
    val banks: List<String> = emptyList(),
    val message: String? = null,
    val aiWorking: Boolean = false,
    val detail: AccountDetail? = null,
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    init {
        load()
    }

    fun load() {
        viewModelScope.launch { loadInternal() }
    }

    private suspend fun loadInternal() {
        val accounts = accountDao.getAll().map { account ->
            AccountRow(
                account = account,
                transactionCount = transactionDao.countTransactionsForAccount(account.id),
            )
        }
        val detected = mergeDetectedAccounts(
            transactionDao.getDetectedAccounts()
                .filter { it.bankName.isNotBlank() && it.last4.isNotBlank() && it.bankName != "Bank" }
        )
        val variants = mergeDetectedAccounts(
            transactionDao.getAllAccountVariants()
                .filter { it.bankName.isNotBlank() && it.last4.isNotBlank() && it.bankName != "Bank" }
        )
        val banks = (transactionDao.getUniqueBanks().filterNotNull() + accounts.map { it.account.bankName })
            .filter { it.isNotBlank() && it != "Bank" }
            .distinct()
            .sorted()

        _uiState.update {
            it.copy(
                accounts = accounts,
                detected = detected,
                variants = variants,
                banks = banks,
            )
        }
    }

    fun saveAccount(
        id: Long?,
        name: String,
        bankName: String,
        kind: AccountKind,
        last4: String,
        variations: List<AccountVariant> = emptyList(),
    ) {
        val cleanName = name.trim()
        val cleanBank = bankName.trim()
        val cleanLast4 = last4.filter(Char::isDigit).take(4)
        if (cleanName.isBlank() || cleanBank.isBlank() || cleanLast4.length !in 2..4) return

        val cleanVariations = variations
            .map {
                AccountVariant(
                    bankName = it.bankName.trim(),
                    last4 = it.last4.filter(Char::isDigit).take(4),
                )
            }
            .filter { it.bankName.isNotBlank() && it.last4.length in 2..4 }
            .distinctBy { normalizeBankName(it.bankName) to it.last4 }
            .filterNot {
                normalizeBankName(it.bankName) == normalizeBankName(cleanBank) && it.last4 == cleanLast4
            }

        viewModelScope.launch {
            val duplicate = accountDao.findByBankAndLast4(cleanBank, cleanLast4)
            if (duplicate != null && duplicate.id != id) {
                _uiState.update {
                    it.copy(message = "$cleanBank ··$cleanLast4 is already added as \"${duplicate.name}\".")
                }
                return@launch
            }

            if (id == null) {
                val newId = accountDao.insert(
                    AccountEntity(
                        name = cleanName,
                        bankName = cleanBank,
                        kind = kind.name,
                        last4 = cleanLast4,
                        variations = encodeAccountVariations(cleanVariations),
                    ),
                )
                val saved = accountDao.findById(newId)
                val linked = if (saved != null) linkAccountTransactions(saved) else 0
                _uiState.update {
                    it.copy(
                        message = if (linked > 0) {
                            "Account added and linked to $linked transaction${if (linked == 1) "" else "s"}."
                        } else {
                            "Account added."
                        },
                    )
                }
            } else {
                val existing = accountDao.findById(id) ?: return@launch
                val updated = existing.copy(
                    name = cleanName,
                    bankName = cleanBank,
                    kind = kind.name,
                    last4 = cleanLast4,
                    variations = encodeAccountVariations(cleanVariations),
                )
                accountDao.update(updated)
                transactionDao.renameAccountInTransactions(id, cleanName)
                val linked = linkAccountTransactions(updated)
                _uiState.update {
                    it.copy(
                        message = if (linked > 0) {
                            "Account updated and linked to $linked transaction${if (linked == 1) "" else "s"}."
                        } else {
                            "Account updated."
                        },
                    )
                }
            }
            loadInternal()
        }
    }

    private suspend fun linkAccountTransactions(account: AccountEntity): Int {
        var total = 0
        for (variant in account.allVariants()) {
            val matching = transactionDao.getTransactionsByDigits(variant.last4).filter { tx ->
                val bank = tx.bankName?.takeIf { it.isNotBlank() } ?: return@filter false
                bankSimilar(bank, variant.bankName)
            }
            for (tx in matching) {
                if (tx.accountId != account.id || tx.accountName != account.name) {
                    transactionDao.setAccountForTransaction(tx.id, account.id, account.name)
                }
                total++
            }
        }
        return total
    }

    fun deleteAccount(account: AccountEntity) {
        viewModelScope.launch {
            transactionDao.unlinkAccountFromTransactions(account.id)
            accountDao.deleteById(account.id)
            _uiState.update { it.copy(message = "\"${account.name}\" removed. Its transactions are unlinked.") }
            loadInternal()
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun openAccountDetail(account: AccountEntity) {
        viewModelScope.launch {
            val tx = transactionDao.getTransactionsForAccount(account.id).map { it.toDomain() }
            val subtitle = account.allVariants().joinToString("  ·  ") { "${it.bankName} ··${it.last4}" }
            _uiState.update {
                it.copy(
                    detail = AccountDetail(
                        title = account.name,
                        subtitle = subtitle,
                        transactions = tx,
                        account = account,
                    )
                )
            }
        }
    }

    fun openDetectedDetail(detected: DetectedAccount) {
        viewModelScope.launch {
            val tx = transactionDao
                .getUnlinkedTransactionsForVariant(detected.bankName, detected.last4)
                .map { it.toDomain() }
            _uiState.update {
                it.copy(
                    detail = AccountDetail(
                        title = "${detected.bankName} ··${detected.last4}",
                        subtitle = "Detected from SMS · not linked to an account yet",
                        transactions = tx,
                        account = null,
                    )
                )
            }
        }
    }

    fun closeDetail() {
        _uiState.update { it.copy(detail = null) }
    }

    /** Asks the on-device model to group duplicate/variant account entries and relinks transactions. */
    fun organizeWithAi() {
        if (_uiState.value.aiWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(aiWorking = true) }
            val message = try {
                organizeWithAiInternal()
            } catch (e: Exception) {
                LocalAnalyticsLog.log("account_ai_failed", "error" to e.message)
                "Could not organize accounts: ${e.message ?: "unknown error"}"
            }
            _uiState.update { it.copy(aiWorking = false, message = message) }
            loadInternal()
        }
    }

    private suspend fun organizeWithAiInternal(): String = withContext(Dispatchers.IO) {
        val model = LocalModelStore.parserModel(context)
            ?: return@withContext "Download a local model in Settings → Local Models first."
        val accounts = accountDao.getAll()
        val detected = mergeDetectedAccounts(
            transactionDao.getDetectedAccounts()
                .filter { it.bankName.isNotBlank() && it.last4.isNotBlank() && it.bankName != "Bank" }
                .map { DetectedAccount(it.bankName, it.last4, it.transactionCount) }
        )

        data class Entry(
            val index: Int,
            val existingId: Long?,
            val name: String,
            val bankName: String,
            val kind: String,
            val last4: String,
        )

        val entries = buildList {
            accounts.forEach { a ->
                add(Entry(size, a.id, a.name, a.bankName, a.kind, a.last4))
            }
            detected.forEach { d ->
                add(Entry(size, null, "", d.bankName, AccountKind.BANK.name, d.last4))
            }
        }
        if (entries.size <= 1) return@withContext "No account entries to organize."

        val entriesJson = entries.joinToString(",", "[", "]") { e ->
            """{"index":${e.index},"name":"${jsonString(e.name)}","bank":"${jsonString(e.bankName)}","last4":"${e.last4}"}"""
        }
        val schema = """
{"type":"object","properties":{"groups":{"type":"array","minItems":1,"items":{"type":"object","properties":{"entry_indices":{"type":"array","minItems":1,"items":{"type":"integer"}}},"required":["entry_indices"],"additionalProperties":false}}},"required":["groups"],"additionalProperties":false}
""".trim()
        val maxIndex = entries.size - 1
        val system = """
Group account entries that are the same real card or bank account.
Same card examples: last4 9008 and last3 08, or 'ICICI Bank' and 'ICICI Credit Card' with matching digits.
Same bank spelling examples: 'Karnataka Bank' and 'KarnatakaBank'.
Different banks are different groups. Unrelated last digits are different groups.
Return JSON with a non-empty "groups" array; each group has "entry_indices".
Every index from 0 to $maxIndex must appear exactly once.
Only group indices; do not invent account names.
""".trimIndent()

        val raw = LocalLlmEngine.generateChat(
            messages = listOf(
                "system" to system,
                "user" to "Entries: $entriesJson",
            ),
            modelPath = LocalModelStore.modelFile(context, model).absolutePath,
            maxTokens = 1024,
            responseFormat = schema,
        )
        LocalAnalyticsLog.log("account_ai_result", "raw" to raw.replace("\n", " ").take(1200))
        LocalLlmEngine.scheduleIdleUnload(120_000L)

        val obj = extractJsonObject(raw) ?: return@withContext "AI returned no usable account groups."
        val groups = (obj["groups"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
        if (groups.isEmpty()) {
            val snippet = raw.replace("\n", " ").take(120)
            return@withContext "AI found no account groups. Raw: $snippet"
        }

        val consumed = mutableSetOf<Int>()
        var created = 0
        var updated = 0
        var linkedTotal = 0

        suspend fun applyCluster(cluster: List<Entry>) {
            if (cluster.isEmpty()) return
            val existingEntries = cluster.filter { it.existingId != null }
            val existingAccount = existingEntries.firstOrNull()?.existingId?.let { accountDao.findById(it) }
            val variants = cluster.map { AccountVariant(it.bankName, it.last4) }
                .filter { it.bankName.isNotBlank() && it.last4.length in 2..4 }
                .distinctBy { normalizeBankName(it.bankName) to it.last4 }
            if (variants.isEmpty()) return

            if (existingAccount != null) {
                val primary = existingAccount.primaryVariant()
                val extra = (variants + existingAccount.allVariants())
                    .distinctBy { normalizeBankName(it.bankName) to it.last4 }
                    .filterNot {
                        normalizeBankName(it.bankName) == normalizeBankName(primary.bankName) &&
                            it.last4 == primary.last4
                    }
                val merged = existingAccount.copy(
                    bankName = primary.bankName,
                    last4 = primary.last4,
                    variations = encodeAccountVariations(extra),
                )
                accountDao.update(merged)
                linkedTotal += linkAccountTransactions(merged)
                // Remove duplicate saved accounts merged into this one.
                existingEntries.drop(1).forEach { other ->
                    other.existingId?.let { id ->
                        if (id != merged.id) {
                            transactionDao.unlinkAccountFromTransactions(id)
                            accountDao.deleteById(id)
                        }
                    }
                }
                updated++
            } else {
                val primary = variants.first()
                val name = "${primary.bankName} ··${primary.last4}"
                val id = accountDao.insert(
                    AccountEntity(
                        name = name,
                        bankName = primary.bankName,
                        kind = AccountKind.BANK.name,
                        last4 = primary.last4,
                        variations = encodeAccountVariations(variants.drop(1)),
                    ),
                )
                val saved = accountDao.findById(id)
                if (saved != null) linkedTotal += linkAccountTransactions(saved)
                created++
            }
        }

        for (group in groups) {
            val indices = (group["entry_indices"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                ?.filter { idx -> entries.any { it.index == idx } && consumed.add(idx) }
                ?: emptyList()
            if (indices.isEmpty()) continue
            val rawEntries = indices.map { idx -> entries.first { it.index == idx } }
            // Validate AI groups: split entries that cannot be variants of the same bank/last digits.
            val clusters = mutableListOf<MutableList<Entry>>()
            for (entry in rawEntries) {
                val match = clusters.firstOrNull { sub ->
                    sub.any { isSameAccountVariant(it.bankName, it.last4, entry.bankName, entry.last4) }
                }
                if (match != null) match.add(entry) else clusters.add(mutableListOf(entry))
            }
            clusters.forEach { applyCluster(it) }
        }

        // Any entries the model omitted are grouped by the same compatibility rule.
        val leftovers = entries.filter { it.index !in consumed }
        val leftoverClusters = mutableListOf<MutableList<Entry>>()
        for (entry in leftovers) {
            val match = leftoverClusters.firstOrNull { sub ->
                sub.any { isSameAccountVariant(it.bankName, it.last4, entry.bankName, entry.last4) }
            }
            if (match != null) match.add(entry) else leftoverClusters.add(mutableListOf(entry))
        }
        leftoverClusters.forEach { applyCluster(it) }

        if (created == 0 && updated == 0) {
            "AI could not match any accounts."
        } else {
            "Grouped $created new and $updated existing account${if (created + updated == 1) "" else "s"}, linking $linkedTotal transaction${if (linkedTotal == 1) "" else "s"}. Tap an account to rename it."
        }
    }

    private fun extractJsonObject(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val slice = raw.substring(start, end + 1)
        return runCatching { json.parseToJsonElement(slice).jsonObject }.getOrNull()
    }

    private fun jsonString(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

    private fun JsonPrimitive.contentOrNull(): String? =
        if (this is JsonPrimitive) content.takeIf { it.isNotBlank() && it != "null" } else null
}
