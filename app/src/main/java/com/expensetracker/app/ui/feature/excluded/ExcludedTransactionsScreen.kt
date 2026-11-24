package com.expensetracker.app.ui.feature.excluded

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.ui.components.GlassSurface
import com.expensetracker.app.ui.components.WarmBackdrop
import com.expensetracker.app.ui.feature.home.currencies
import com.expensetracker.app.ui.feature.home.formatAmount
import com.expensetracker.app.ui.theme.AppTheme
import java.time.format.DateTimeFormatter

private val shortDate = DateTimeFormatter.ofPattern("d MMM yyyy")
private val currency = currencies[1]

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExcludedTransactionsScreen(
    onBack: () -> Unit,
    viewModel: ExcludedViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    var query by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Transaction?>(null) }
    val c = AppTheme.colors

    val visible = remember(uiState.transactions, query) {
        val q = query.trim()
        if (q.isBlank()) {
            uiState.transactions
        } else {
            uiState.transactions.filter { txn ->
                listOf(
                    txn.displayTitle,
                    txn.title,
                    txn.note.orEmpty(),
                    txn.bankName.orEmpty(),
                    txn.accountName.orEmpty(),
                    txn.accountLast4.orEmpty(),
                ).any { it.contains(q, ignoreCase = true) }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WarmBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(c.cardRaised.copy(alpha = 0.7f))
                        .border(1.dp, c.hairline, CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onBack,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = c.goldSoft,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Excluded Transactions",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                    ),
                    color = c.textPrimary,
                )
            }

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "EXCLUDED TRANSACTIONS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.6.sp,
                        ),
                        color = c.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${uiState.transactions.size} records",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = c.textFaint,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Excluding a transaction keeps it stored but hides it from your totals, " +
                        "charts, and the Activity list. Nothing is deleted — restore it anytime.",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    ),
                    color = c.textMuted,
                )
                Spacer(Modifier.height(14.dp))
                SearchPill(query = query, onQueryChange = { query = it })
                Spacer(Modifier.height(10.dp))
            }

            if (visible.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = c.textFaint,
                            modifier = Modifier.size(30.dp),
                        )
                        Text(
                            text = if (query.isBlank()) "Nothing excluded" else "No matching transactions",
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                            color = c.textSecondary,
                        )
                        Text(
                            text = if (query.isBlank()) {
                                "Transactions you exclude will appear here."
                            } else {
                                "Try a merchant, bank or note."
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = c.textFaint,
                        )
                        if (query.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Clear search",
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
                                color = c.gold,
                                modifier = Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { query = "" },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visible, key = { it.id }) { transaction ->
                        ExcludedItem(
                            transaction = transaction,
                            onRestore = { viewModel.includeTransaction(transaction.id) },
                            onDelete = { pendingDelete = transaction },
                        )
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }

    pendingDelete?.let { txn ->
        DeleteDialog(
            transaction = txn,
            onConfirm = {
                viewModel.deleteTransaction(txn.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun SearchPill(query: String, onQueryChange: (String) -> Unit) {
    val c = AppTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(c.card.copy(alpha = 0.92f))
            .border(1.dp, c.hairline, shape)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = c.gold.copy(alpha = 0.85f),
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(11.dp))
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(18.dp)
                .background(c.hairlineStrong),
        )
        Spacer(Modifier.width(11.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search hidden transactions…",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                    color = c.textFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.5.sp,
                    color = c.textPrimary,
                ),
                cursorBrush = SolidColor(c.gold),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExcludedItem(
    transaction: Transaction,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = AppTheme.colors
    val parts = transaction.date.format(shortDate).split(" ")
    val day = parts.getOrNull(0).orEmpty()
    val month = parts.getOrNull(1).orEmpty()
    val year = parts.getOrNull(2).orEmpty()
    val bank = transaction.bankName ?: transaction.accountName ?: "Manual"
    val account = transaction.accountLast4?.let { "··$it" } ?: "—"
    val amount = if (transaction.isIncome) {
        "+${formatAmount(transaction.amount, currency)}"
    } else {
        "−${formatAmount(transaction.amount, currency)}"
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onDelete,
            ),
        shape = RoundedCornerShape(16.dp),
        fillAlpha = 0.85f,
        borderAlpha = 0f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(
                text = transaction.displayTitle,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = c.textPrimary.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.width(56.dp)) {
                    Text(
                        text = "$day $month",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        color = c.textMuted,
                    )
                    Text(
                        text = year,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        color = c.textFaint,
                    )
                }
                Column(modifier = Modifier.width(64.dp)) {
                    Text(
                        text = bank,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = account,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        color = c.textFaint,
                    )
                }
                Text(
                    text = amount,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = c.textSecondary.copy(alpha = 0.8f),
                    textDecoration = TextDecoration.LineThrough,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(c.gold.copy(alpha = 0.11f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRestore,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Restore,
                        contentDescription = "Restore",
                        tint = c.gold,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Restore",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = c.goldSoft,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteDialog(
    transaction: Transaction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(c.cardRaised)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Delete transaction?",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                color = c.textPrimary,
            )
            Text(
                text = "This permanently deletes \"${transaction.displayTitle}\" from your records.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                color = c.textSecondary,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = "Cancel",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = c.textMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Delete",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = c.expense,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onConfirm,
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}
