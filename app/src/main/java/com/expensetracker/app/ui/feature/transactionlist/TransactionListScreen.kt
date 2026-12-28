package com.expensetracker.app.ui.feature.transactionlist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.expensetracker.app.domain.model.Category
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.ui.components.Dot
import com.expensetracker.app.ui.components.GlassSurface
import com.expensetracker.app.ui.components.SegmentedTextTabs
import com.expensetracker.app.ui.components.TransactionRow
import com.expensetracker.app.ui.components.WarmBackdrop
import com.expensetracker.app.ui.feature.home.Currency
import com.expensetracker.app.ui.feature.home.FilterPeriod
import com.expensetracker.app.ui.feature.home.TransactionFilter
import com.expensetracker.app.ui.feature.home.categoryColor
import com.expensetracker.app.ui.feature.home.categoryIcon
import com.expensetracker.app.ui.feature.home.currencies
import com.expensetracker.app.ui.feature.home.formatAmount
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.AppType
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

private val dayMonth = DateTimeFormatter.ofPattern("d MMM")
private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy")

/**
 * Activity ledger: clean header, optional search, active filter chips,
 * month summary and shared transaction cards.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransactionListScreen(
    onOpenTransaction: (Long) -> Unit = {},
    currency: Currency = currencies[1],
    viewModel: TransactionListViewModel = hiltViewModel(),
) {
    val c = AppTheme.colors
    val uiState by viewModel.uiState.collectAsState()
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf<String?>(null) }
    var selectedBank by remember { mutableStateOf<String?>(null) }
    var uncategorizedOnly by remember { mutableStateOf(false) }
    val hasFilters = selectedType != null || selectedBank != null || uncategorizedOnly

    fun resetFilters() {
        selectedType = null
        selectedBank = null
        uncategorizedOnly = false
    }

    LaunchedEffect(Unit) { viewModel.loadBankSuggestions() }

    LaunchedEffect(query, selectedType, selectedBank, uncategorizedOnly) {
        delay(160)
        viewModel.setFilter(
            TransactionFilter(
                search = query.trim(),
                type = selectedType,
                bank = selectedBank,
                category = if (uncategorizedOnly) Category.OTHER.displayName else null,
                period = FilterPeriod.ALL_TIME,
            )
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WarmBackdrop()

        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .height(74.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Activity",
                    style = MaterialTheme.typography.headlineLarge,
                    color = c.textPrimary,
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(c.card.copy(alpha = 0.55f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchOpen) "Close search" else "Search",
                            tint = if (searchOpen) c.gold else c.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasFilters) c.gold.copy(alpha = 0.16f) else c.card.copy(alpha = 0.55f)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { showFilters = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Filters",
                            tint = if (hasFilters) c.gold else c.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 2.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(visible = searchOpen) {
                    SearchPill(
                        query = query,
                        onQueryChange = { query = it },
                    )
                }
                if (hasFilters || query.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (selectedType != null) {
                            ActiveFilterChip(
                                label = if (selectedType == "EXPENSE") "Expenses" else "Income",
                                onRemove = { selectedType = null },
                            )
                        }
                        selectedBank?.let { bank ->
                            ActiveFilterChip(
                                label = bank,
                                onRemove = { selectedBank = null },
                            )
                        }
                        if (uncategorizedOnly) {
                            ActiveFilterChip(
                                label = "Uncategorized",
                                onRemove = { uncategorizedOnly = false },
                            )
                        }
                        if (query.isNotBlank()) {
                            ActiveFilterChip(
                                label = "“${query}”",
                                onRemove = { query = "" },
                            )
                        }
                        if (hasFilters) {
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textMuted,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { resetFilters() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            val grouped = uiState.transactions.groupBy { it.date.withDayOfMonth(1) }
            val listState = rememberLazyListState()

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 0.dp,
                    bottom = 128.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (uiState.isLoading && uiState.transactions.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Loading…", color = c.textMuted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (!uiState.isLoading && uiState.transactions.isEmpty()) {
                    item {
                        EmptyState(
                            onReset = {
                                query = ""
                                resetFilters()
                            }
                        )
                    }
                }

                grouped.entries.sortedByDescending { it.key }.forEach { (month, transactions) ->
                    val monthNet = transactions.sumOf { if (it.isIncome) it.amount else -it.amount }
                    item(key = month.toString()) {
                        MonthHeader(
                            month = month.format(monthTitle),
                            count = transactions.size,
                            total = monthNet,
                            currency = currency,
                        )
                    }

                    items(transactions, key = { it.id }) { transaction ->
                        TransactionRow(
                            transaction = transaction,
                            currency = currency,
                            onClick = { onOpenTransaction(transaction.id) },
                        )
                    }
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(
            onDismissRequest = { showFilters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = c.card,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 4.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(c.textFaint.copy(alpha = 0.35f)),
                )
            },
        ) {
            FilterSheetContent(
                selectedType = selectedType,
                onTypeChange = { selectedType = it },
                banks = uiState.bankSuggestions.distinct(),
                selectedBank = selectedBank,
                onBankChange = { selectedBank = it },
                uncategorizedOnly = uncategorizedOnly,
                onUncategorizedChange = { uncategorizedOnly = it },
                onReset = { resetFilters() },
                onApply = { showFilters = false },
            )
        }
    }
}

@Composable
private fun ActiveFilterChip(label: String, onRemove: () -> Unit) {
    val c = AppTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(c.gold.copy(alpha = 0.14f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRemove,
            )
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = c.gold,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = null,
            tint = c.gold.copy(alpha = 0.75f),
            modifier = Modifier.size(12.dp),
        )
    }
}

@Composable
private fun FilterSheetContent(
    selectedType: String?,
    onTypeChange: (String?) -> Unit,
    banks: List<String>,
    selectedBank: String?,
    onBankChange: (String?) -> Unit,
    uncategorizedOnly: Boolean,
    onUncategorizedChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
) {
    val c = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Filters",
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "Reset",
                style = MaterialTheme.typography.labelMedium,
                color = c.gold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onReset,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Spacer(Modifier.height(18.dp))
        Text(
            text = "Transaction type",
            style = MaterialTheme.typography.labelLarge,
            color = c.textSecondary,
        )
        Spacer(Modifier.height(10.dp))
        SegmentedTextTabs(
            labels = listOf("All", "Expenses", "Income"),
            selectedIndex = when (selectedType) {
                "EXPENSE" -> 1
                "INCOME" -> 2
                else -> 0
            },
            onSelect = { index ->
                onTypeChange(
                    when (index) {
                        1 -> "EXPENSE"
                        2 -> "INCOME"
                        else -> null
                    }
                )
            },
        )

        if (banks.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
            Text(
                text = "Bank / account",
                style = MaterialTheme.typography.labelLarge,
                color = c.textSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.canvas.copy(alpha = 0.45f)),
            ) {
                banks.forEach { bank ->
                    val selected = selectedBank == bank
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onBankChange(if (selected) null else bank) }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = bank,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) c.textPrimary else c.textMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) c.gold else c.cardRaised.copy(alpha = 0.7f)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF211A10),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(c.canvas.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onUncategorizedChange(!uncategorizedOnly) }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Uncategorized only",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Show transactions still marked as Other",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted,
                )
            }
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 24.dp)
                    .clip(CircleShape)
                    .background(if (uncategorizedOnly) c.gold else c.cardRaised.copy(alpha = 0.8f))
                    .padding(3.dp),
                contentAlignment = if (uncategorizedOnly) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (uncategorizedOnly) Color(0xFF211A10) else c.textFaint),
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = "Apply",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFF211A10),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(c.gold)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onApply,
                    )
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun SearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(c.card.copy(alpha = 0.55f))
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = c.textMuted.copy(alpha = 0.75f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search transactions or merchants…",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = c.textMuted.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, color = c.textPrimary),
                cursorBrush = SolidColor(c.gold),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(c.cardRaised)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = c.textMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = AppTheme.colors
    val bg by animateColorAsState(
        targetValue = if (selected) c.gold.copy(alpha = 0.15f) else c.card.copy(alpha = 0.45f),
        animationSpec = tween(220),
        label = "filter_bg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) c.gold else c.textMuted,
        animationSpec = tween(200),
        label = "filter_text",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
        color = textColor,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}

@Composable
private fun MonthHeader(month: String, count: Int, total: Double, currency: Currency) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = month,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = c.textMuted,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (count == 1) "1 item" else "$count items",
            style = MaterialTheme.typography.labelSmall,
            color = c.textFaint,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = "${if (total < 0) "−" else "+"}${formatAmount(kotlin.math.abs(total), currency)}",
            style = AppType.amount(13, FontWeight.Medium),
            color = if (total >= 0) c.income else c.expense,
        )
    }
}

@Composable
private fun ActivityRow(
    transaction: Transaction,
    currency: Currency,
    onClick: () -> Unit,
) {
    val c = AppTheme.colors
    // Income wins over category: a salary tagged "Other" is still green.
    val uncategorized = transaction.category == Category.OTHER && !transaction.isIncome
    val catColor = when {
        transaction.isIncome -> c.income
        uncategorized -> Color(0xFFE8A598)
        else -> categoryColor(transaction.category)
    }

    val meta = buildString {
        append(transaction.date.format(dayMonth))
        val bank = transaction.bankName?.substringBefore(' ')?.takeIf { it.isNotBlank() }
        val last4 = transaction.accountLast4
        if (!bank.isNullOrBlank()) append(" · ").append(bank)
        if (!last4.isNullOrBlank()) append(" ··").append(last4)
        append(" · ").append(transaction.category.displayName)
    }

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        fillAlpha = 0.85f,
        borderAlpha = 0f,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    if (transaction.isIncome) Color(0xFF262D24)
                    else if (uncategorized) Color(0xFF2A1D1A)
                    else c.gold.copy(alpha = 0.10f)
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = categoryIcon(transaction.category),
                contentDescription = null,
                tint = catColor,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = transaction.displayTitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = if (uncategorized) Color(0xFFE8A598).copy(alpha = 0.8f) else c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = "${if (transaction.isIncome) "+" else "−"}${formatAmount(transaction.amount, currency)}",
            style = AppType.amount(14, FontWeight.SemiBold),
            color = when {
                transaction.isIncome -> c.income
                uncategorized -> Color(0xFFF4A89E)
                else -> c.expense
            },
            maxLines = 1,
        )
        }
    }
}

@Composable
private fun EmptyState(onReset: () -> Unit) {
    val c = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(c.card.copy(alpha = 0.7f))
            .padding(vertical = 32.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(c.cardRaised)
                .border(1.dp, c.gold.copy(alpha = 0.2f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.ReceiptLong,
                contentDescription = null,
                tint = c.gold,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "No matching transactions",
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
            color = c.textPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Try another merchant name, bank, or clear your active filters.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = c.textMuted,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Reset filters",
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = c.gold,
            modifier = Modifier
                .clip(CircleShape)
                .background(c.gold.copy(alpha = 0.15f))
                .border(1.dp, c.gold.copy(alpha = 0.30f), CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onReset,
                )
                .padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}
