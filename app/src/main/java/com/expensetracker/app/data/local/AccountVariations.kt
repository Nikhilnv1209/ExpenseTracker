package com.expensetracker.app.data.local

/** One SMS-visible variant (bank label + last 3/4 digits) belonging to an account. */
data class AccountVariant(
    val bankName: String,
    val last4: String,
)

private const val SEP = "|"

fun encodeAccountVariations(variants: List<AccountVariant>): String =
    variants
        .map { AccountVariant(it.bankName.trim(), it.last4.filter(Char::isDigit).take(4)) }
        .filter { it.bankName.isNotBlank() && it.last4.length in 2..4 }
        .distinctBy { normalizeBankName(it.bankName) to it.last4 }
        .joinToString("\n") { "${it.bankName}$SEP${it.last4}" }

fun decodeAccountVariations(raw: String?): List<AccountVariant> =
    raw.orEmpty()
        .lineSequence()
        .mapNotNull { line ->
            val idx = line.lastIndexOf(SEP)
            if (idx <= 0) return@mapNotNull null
            val bank = line.substring(0, idx).trim()
            val last4 = line.substring(idx + 1).trim()
            if (bank.isBlank() || last4.length !in 2..4) null else AccountVariant(bank, last4)
        }
        .toList()

fun AccountEntity.primaryVariant(): AccountVariant = AccountVariant(bankName, last4)

fun AccountEntity.allVariants(): List<AccountVariant> =
    (listOf(primaryVariant()) + decodeAccountVariations(variations))
        .distinctBy { normalizeBankName(it.bankName) to it.last4 }

/** Lowercase core bank token, ignoring Bank/Credit/Card/Account suffix noise. */
fun normalizeBankName(name: String): String {
    val lower = name.lowercase().filter { it.isLetterOrDigit() }
    val suffixes = listOf("creditcard", "debitcard", "bankaccount", "account", "bank", "card")
    var result = lower
    for (suffix in suffixes) {
        if (result.endsWith(suffix) && result.length > suffix.length) {
            result = result.removeSuffix(suffix)
        }
    }
    return result
}

internal fun bankSimilar(a: String, b: String): Boolean {
    val na = normalizeBankName(a)
    val nb = normalizeBankName(b)
    if (na.isBlank() || nb.isBlank()) return false
    if (na == nb) return true
    return na.length >= 3 && nb.length >= 3 && (na.contains(nb) || nb.contains(na))
}

/** Last-3 vs last-4 tolerant digit comparison. */
internal fun digitsCompatible(a: String, b: String): Boolean {
    val da = a.filter(Char::isDigit)
    val db = b.filter(Char::isDigit)
    if (da.length !in 2..4 || db.length !in 2..4) return false
    return da == db || da.endsWith(db) || db.endsWith(da)
}

internal fun isSameAccountVariant(bankA: String, lastA: String, bankB: String, lastB: String): Boolean =
    bankSimilar(bankA, bankB) && digitsCompatible(lastA, lastB)

/** Merges detected bank/last-digit variants that refer to the same real account. */
fun mergeDetectedAccounts(entries: List<DetectedAccount>): List<DetectedAccount> {
    val merged = mutableListOf<DetectedAccount>()
    for (entry in entries.sortedByDescending { it.transactionCount }) {
        val matches = merged.indices.filter {
            isSameAccountVariant(merged[it].bankName, merged[it].last4, entry.bankName, entry.last4)
        }
        // A 2-digit suffix such as "08" can match both "9008" and "1208".
        // Only merge when the candidate is unambiguous.
        if (matches.size == 1) {
            val idx = matches.first()
            val existing = merged[idx]
            val keepLongerDigits = entry.last4.length > existing.last4.length
            merged[idx] = DetectedAccount(
                bankName = if (keepLongerDigits) entry.bankName else existing.bankName,
                last4 = if (keepLongerDigits) entry.last4 else existing.last4,
                transactionCount = existing.transactionCount + entry.transactionCount,
            )
        } else {
            merged += entry
        }
    }
    return merged.sortedWith(compareByDescending<DetectedAccount> { it.transactionCount }.thenBy { it.bankName })
}

object AccountMatcher {

    /** Finds the best saved account for a model-parsed bank + last digits. */
    fun findBest(accounts: List<AccountEntity>, bankName: String?, last4: String?): AccountEntity? {
        val bank = bankName?.trim().orEmpty()
        val digits = last4?.filter(Char::isDigit)?.take(4).orEmpty()
        if (bank.isBlank() || digits.length !in 2..4) return null

        val normBank = normalizeBankName(bank)
        val scored = mutableListOf<Pair<AccountEntity, Int>>()
        for (account in accounts) {
            for (variant in account.allVariants()) {
                if (!bankSimilar(bank, variant.bankName)) continue
                if (!digitsCompatible(digits, variant.last4)) continue
                val exactDigits = digits == variant.last4
                val exactBank = normalizeBankName(variant.bankName) == normBank
                val score = when {
                    exactDigits && exactBank -> 5
                    exactDigits -> 4
                    else -> 2
                }
                scored += account to score
            }
        }
        if (scored.isEmpty()) return null
        val bestScore = scored.maxOf { it.second }
        val winners = scored.filter { it.second == bestScore }.distinctBy { it.first.id }
        // Ambiguous match (e.g. "08" with two cards ending 08) — leave unlinked instead of guessing.
        return winners.singleOrNull()?.first
    }
}
