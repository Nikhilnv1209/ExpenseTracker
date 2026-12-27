package com.expensetracker.app.ui.feature.home

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.expensetracker.app.R
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LocalDining
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.expensetracker.app.domain.model.Category
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.ui.components.AddTransactionSheet
import com.expensetracker.app.ui.components.Dot
import com.expensetracker.app.ui.components.ExpandableFab
import com.expensetracker.app.ui.components.FabAction
import com.expensetracker.app.ui.components.GlassSurface
import com.expensetracker.app.ui.components.IconOrb
import com.expensetracker.app.ui.components.LiquidGlassLayout
import com.expensetracker.app.ui.components.SegmentedTextTabs
import com.expensetracker.app.ui.components.TransactionRow
import com.expensetracker.app.ui.components.TransactionDetailSheet
import com.expensetracker.app.ui.components.TrendChart
import com.expensetracker.app.ui.components.WarmBackdrop
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.AppType
import com.expensetracker.app.ui.theme.CategoryBronze
import com.expensetracker.app.ui.theme.CategoryClay
import com.expensetracker.app.ui.theme.CategoryGold
import com.expensetracker.app.ui.theme.CategoryMoss
import com.expensetracker.app.ui.theme.CategorySage
import com.expensetracker.app.ui.theme.CategorySand
import com.expensetracker.app.ui.theme.CategoryTerracotta
import com.expensetracker.app.ui.theme.CategoryWheat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class Currency(
    val symbol: String,
    val code: String,
    val name: String,
)

val currencies = listOf(
    Currency("$", "USD", "US Dollar"),
    Currency("\u20B9", "INR", "Indian Rupee"),
    Currency("\u00A3", "GBP", "British Pound"),
    Currency("\u20AC", "EUR", "Euro"),
    Currency("\u00A5", "JPY", "Japanese Yen"),
    Currency("A$", "AUD", "Australian Dollar"),
    Currency("C$", "CAD", "Canadian Dollar"),
)

fun formatAmount(amount: Double, currency: Currency): String {
    val sym = currency.symbol
    if (currency.code == "JPY") return "$sym${amount.toInt()}"
    return "$sym${String.format("%.2f", amount)}"
}

private val dayNumber = DateTimeFormatter.ofPattern("d")
private val shortMonth = DateTimeFormatter.ofPattern("MMM")
private val weekdayInitial = DateTimeFormatter.ofPattern("EEEEE")
private val rowDate = DateTimeFormatter.ofPattern("d MMM")
private val daySummaryDate = DateTimeFormatter.ofPattern("EEE, d MMM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSeeAll: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    selectedCurrency: Currency = currencies[1],
    pendingTransactionId: Long? = null,
    onTransactionHandled: () -> Unit = {},
    onOpenTransaction: (Long) -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    remember {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) {
            (context.applicationContext as com.expensetracker.app.ExpenseTrackerApplication)
                .registerSmsReceiverIfNeeded()
        }
        true
    }

    var showAddTransaction by remember { mutableStateOf(false) }
    var addTransactionIsIncome by remember { mutableStateOf(false) }
    var addTransactionContent by remember { mutableStateOf(false) }

    LaunchedEffect(showAddTransaction) {
        if (!showAddTransaction && addTransactionContent) {
            kotlinx.coroutines.delay(350)
            addTransactionContent = false
        }
    }

    LaunchedEffect(pendingTransactionId) {
        val id = pendingTransactionId ?: return@LaunchedEffect
        onOpenTransaction(id)
        onTransactionHandled()
    }

    val isSheetOpen = showAddTransaction
    BackHandler(enabled = isSheetOpen) {
        showAddTransaction = false
    }

    LiquidGlassLayout(
        isSheetOpen = isSheetOpen,
        onDismiss = {
            showAddTransaction = false
        },
        mainContent = {
            Box(modifier = Modifier.fillMaxSize()) {
                WarmBackdrop()

                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { viewModel.refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 8.dp,
                            bottom = 128.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item {
                            HomeHeader(
                                uiState = uiState,
                                currency = selectedCurrency,
                                onProfileClick = onOpenProfile,
                            )
                        }
                        item { Spacer(Modifier.height(2.dp)) }
                        item {
                            BalanceCard(
                                currency = selectedCurrency,
                                uiState = uiState,
                                onCycle = { viewModel.cycleBalanceMode() },
                            )
                        }
                        item { Spacer(Modifier.height(2.dp)) }
                        item {
                            AnalyticsCard(
                                uiState = uiState,
                                currency = selectedCurrency,
                                onMonthChanged = viewModel::setSelectedMonth,
                            )
                        }
                        item { Spacer(Modifier.height(2.dp)) }
                        item { RecentHeader(onSeeAll = onSeeAll) }

                        if (uiState.isLoading) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(80.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = AppTheme.colors.gold)
                                }
                            }
                        }

                        items(uiState.transactions.size) { index ->
                            val transaction = uiState.transactions[index]
                            TransactionRow(
                                transaction = transaction,
                                currency = selectedCurrency,
                                onClick = { onOpenTransaction(transaction.id) },
                            )
                        }

                        if (uiState.importResult != null) {
                            item {
                                ImportResultCard(
                                    result = uiState.importResult!!,
                                    onDismiss = viewModel::clearImportResult,
                                )
                            }
                        }
                    }
                }

                if (!isSheetOpen) {
                    ExpandableFab(
                        actions = listOf(
                            FabAction(
                                label = "Income",
                                icon = Icons.Rounded.ArrowUpward,
                                color = AppTheme.colors.income,
                            ) {
                                addTransactionIsIncome = true
                                addTransactionContent = true
                                showAddTransaction = true
                            },
                            FabAction(
                                label = "Expense",
                                icon = Icons.Rounded.ArrowDownward,
                                color = AppTheme.colors.expense,
                            ) {
                                addTransactionIsIncome = false
                                addTransactionContent = true
                                showAddTransaction = true
                            },
                        ),
                    )
                }
            }
        },
    ) {
        if (addTransactionContent) {
            AddTransactionSheet(
                isIncome = addTransactionIsIncome,
                onSave = { title, amount, category, date, note ->
                    viewModel.addTransaction(title, amount, category, addTransactionIsIncome, date, note)
                    showAddTransaction = false
                },
                onDismiss = { showAddTransaction = false },
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Top bar
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun HomeHeader(
    uiState: HomeUiState,
    currency: Currency,
    onProfileClick: () -> Unit,
) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher_foreground),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.requiredSize(64.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Cashlane",
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary,
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            c.gold.copy(alpha = 0.24f),
                            c.cardRaised.copy(alpha = 0.85f),
                        )
                    )
                )
                .clickable(onClick = onProfileClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = "Profile",
                tint = c.gold,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Balance card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun BalanceCard(
    currency: Currency,
    uiState: HomeUiState,
    onCycle: () -> Unit,
) {
    val c = AppTheme.colors
    val mode = uiState.balanceMode

    val label = when (mode) {
        0 -> "Total balance"
        1 -> "Total income"
        else -> "Total expense"
    }
    val amount = when (mode) {
        0 -> uiState.totalBalance
        1 -> uiState.totalIncome
        else -> uiState.totalExpense
    }
    val accent = when (mode) {
        0 -> c.gold
        1 -> c.income
        else -> c.expense
    }
    val amountColor = when (mode) {
        0 -> c.textPrimary
        1 -> c.incomeBright
        else -> c.expense
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(c.card.copy(alpha = 0.55f))
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        c.gold.copy(alpha = 0.05f),
                        androidx.compose.ui.graphics.Color.Transparent,
                        c.secondary.copy(alpha = 0.03f),
                    ),
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCycle,
            )
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(color = accent, size = 6.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label.uppercase(),
                        style = AppType.eyebrow.copy(letterSpacing = 0.8.sp),
                        color = c.textMuted,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Tap to cycle",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textFaint,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = c.textFaint,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = formatAmount(amount, currency),
                style = AppType.heroAmount,
                color = amountColor,
            )

            Spacer(Modifier.height(18.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip(
                    label = "Income",
                    amount = uiState.totalIncome,
                    color = c.income,
                    icon = Icons.Rounded.ArrowDownward,
                    currency = currency,
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = "Expense",
                    amount = uiState.totalExpense,
                    color = c.expense,
                    icon = Icons.Rounded.ArrowUpward,
                    currency = currency,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    amount: Double,
    color: Color,
    icon: ImageVector,
    currency: Currency,
    modifier: Modifier = Modifier,
) {
    val c = AppTheme.colors
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(c.surface.copy(alpha = 0.8f))
            .padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = c.textFaint,
                maxLines = 1,
            )
            Text(
                text = formatAmount(amount, currency),
                style = AppType.amount(12, FontWeight.SemiBold),
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Analytics card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun AnalyticsCard(
    uiState: HomeUiState,
    currency: Currency,
    onMonthChanged: (YearMonth) -> Unit,
) {
    val c = AppTheme.colors
    var page by remember { mutableStateOf(0) }
    var calendarMode by rememberSaveable { mutableIntStateOf(0) }
    var selectedEpochDay by rememberSaveable {
        mutableLongStateOf(defaultCalendarDate(uiState.selectedMonth).toEpochDay())
    }

    LaunchedEffect(uiState.selectedMonth) {
        val selected = LocalDate.ofEpochDay(selectedEpochDay)
        if (YearMonth.from(selected) != uiState.selectedMonth) {
            selectedEpochDay = defaultCalendarDate(uiState.selectedMonth).toEpochDay()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = c.gold,
                    modifier = Modifier.size(18.dp),
                )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = uiState.selectedMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                        style = MaterialTheme.typography.titleLarge,
                        color = c.textPrimary,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.card.copy(alpha = 0.5f))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    MonthChevron(Icons.Rounded.KeyboardArrowLeft) {
                        onMonthChanged(uiState.selectedMonth.minusMonths(1))
                    }
                    MonthChevron(Icons.Rounded.KeyboardArrowRight) {
                        onMonthChanged(uiState.selectedMonth.plusMonths(1))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SegmentedTextTabs(
                    labels = listOf("Calendar", "Category", "Banks"),
                    selectedIndex = page,
                    onSelect = { page = it },
                    compact = true,
                )
                if (page == 0) {
                    SegmentedTextTabs(
                        labels = listOf("Month", "Week"),
                        selectedIndex = calendarMode,
                        onSelect = { calendarMode = it },
                        compact = true,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState > initialState
                    (
                        slideInHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                        ) { width -> if (forward) width / 5 else -width / 5 } +
                            fadeIn(tween(220, easing = FastOutSlowInEasing))
                        ) togetherWith (
                        slideOutHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                        ) { width -> if (forward) -width / 7 else width / 7 } +
                            fadeOut(tween(160, easing = FastOutSlowInEasing))
                        ) using SizeTransform(clip = false)
                },
                label = "analytics_page",
            ) { currentPage ->
                when (currentPage) {
                    0 -> CalendarPage(
                        uiState = uiState,
                        currency = currency,
                        mode = calendarMode,
                        onModeChange = { calendarMode = it },
                        selectedDate = LocalDate.ofEpochDay(selectedEpochDay),
                        onSelectDate = { selectedEpochDay = it.toEpochDay() },
                        onMonthChanged = onMonthChanged,
                    )
                    1 -> CategoryPage(uiState)
                    else -> BankPage(uiState)
                }
            }
    }
}

@Composable
private fun MonthChevron(icon: ImageVector, onClick: () -> Unit) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .size(27.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CalendarPage(
    uiState: HomeUiState,
    currency: Currency,
    mode: Int,
    onModeChange: (Int) -> Unit,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onMonthChanged: (YearMonth) -> Unit,
) {
    val c = AppTheme.colors
    val today = remember { LocalDate.now() }
    val weekStart = selectedDate.minusDays((selectedDate.dayOfWeek.value - 1).toLong())
    val weekEnd = weekStart.plusDays(6)
    val weekDays = (0..6).map { weekStart.plusDays(it.toLong()) }

    fun shiftWeek(delta: Int) {
        val newDate = selectedDate.minusWeeks(delta.toLong())
        val target = if (delta < 0 && newDate.isAfter(today)) today else newDate
        onSelectDate(target)
        val month = YearMonth.from(target)
        if (month != uiState.selectedMonth) onMonthChanged(month)
    }

    val pinchModifier = Modifier.pointerInput(mode) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var scale = 1f
            var fired = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.count { it.pressed }
                if (pressed >= 2) {
                    val zoom = event.calculateZoom()
                    if (zoom != 1f) {
                        scale *= zoom
                        if (!fired) {
                            if (scale > 1.16f) {
                                fired = true
                                onModeChange(1)
                                event.changes.forEach { it.consume() }
                            } else if (scale < 0.86f) {
                                fired = true
                                onModeChange(0)
                                event.changes.forEach { it.consume() }
                            }
                        } else {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
                if (event.changes.none { it.pressed }) break
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth().then(pinchModifier)) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                val forward = targetState > initialState
                (
                    slideInHorizontally(
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                    ) { width -> if (forward) width / 4 else -width / 4 } +
                        fadeIn(tween(220, easing = FastOutSlowInEasing))
                    ) togetherWith (
                    slideOutHorizontally(
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                    ) { width -> if (forward) -width / 5 else width / 5 } +
                        fadeOut(tween(160, easing = FastOutSlowInEasing))
                    ) using SizeTransform(clip = false)
            },
            label = "calendar_mode",
        ) { current ->
            if (current == 0) {
                MonthTrendCalendar(
                    uiState = uiState,
                    currency = currency,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate,
                    onMonthChanged = onMonthChanged,
                )
            } else {
                WeekCalendar(
                    uiState = uiState,
                    currency = currency,
                    selectedDate = selectedDate,
                    onSelectDate = onSelectDate,
                    weekDays = weekDays,
                    canGoNewer = weekEnd.isBefore(today),
                    onShiftWeek = ::shiftWeek,
                )
            }
        }
    }
}

@Composable
private fun WeekCalendar(
    uiState: HomeUiState,
    currency: Currency,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    weekDays: List<LocalDate>,
    canGoNewer: Boolean,
    onShiftWeek: (Int) -> Unit,
) {
    val c = AppTheme.colors
    val byEpoch = remember(uiState.dailyExpenses) { uiState.dailyExpenses.associateBy { it.epochDay } }

    val values = weekDays.map { day ->
        val entry = byEpoch[day.toEpochDay()]
        val expense = entry?.total ?: 0.0
        val income = entry?.income ?: 0.0
        when (uiState.balanceMode) {
            1 -> income
            2 -> expense
            else -> income - expense
        }
    }
    val labels = weekDays.map { "${it.format(weekdayInitial)}|${it.format(dayNumber)}" }
    val first = weekDays.first()
    val last = weekDays.last()
    val rangeLabel = if (first.month == last.month) {
        "${first.format(dayNumber)} – ${last.format(dayNumber)} ${last.format(shortMonth)}"
    } else {
        "${first.format(dayNumber)} ${first.format(shortMonth)} – ${last.format(dayNumber)} ${last.format(shortMonth)}"
    }
    val highlightIndex = weekDays.indexOf(selectedDate).takeIf { it >= 0 }
    val selectedEntry = byEpoch[selectedDate.toEpochDay()]
    val selectedExpense = selectedEntry?.total ?: 0.0
    val selectedIncome = selectedEntry?.income ?: 0.0
    val hasSelectedData = selectedExpense > 0.0 || selectedIncome > 0.0
    val selectedValue = when (uiState.balanceMode) {
        1 -> selectedIncome
        2 -> selectedExpense
        else -> selectedIncome - selectedExpense
    }
    val selectedColor = when (uiState.balanceMode) {
        1 -> c.income
        2 -> c.expense
        else -> if (selectedValue >= 0.0) c.income else c.expense
    }
    val metricLabel = when (uiState.balanceMode) {
        1 -> "Received"
        2 -> "Spent"
        else -> "Net"
    }
    val weekTotal = kotlin.math.abs(values.sum())
    val metricDetail = if (hasSelectedData && weekTotal > 0.0) {
        val percent = (kotlin.math.abs(selectedValue) / weekTotal * 100.0)
            .coerceIn(0.0, 100.0)
        "$metricLabel · ${String.format("%.0f", percent)}% of week"
    } else if (hasSelectedData) {
        metricLabel
    } else {
        "No activity"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(c.card.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Daily rhythm",
                style = MaterialTheme.typography.labelSmall,
                color = c.textMuted,
            )
            Spacer(Modifier.weight(1f))
            WeekChevron(
                icon = Icons.Rounded.KeyboardArrowLeft,
                onClick = { onShiftWeek(1) },
            )
            Text(
                text = rangeLabel,
                modifier = Modifier.padding(horizontal = 6.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall,
                color = c.textFaint,
            )
            WeekChevron(
                icon = Icons.Rounded.KeyboardArrowRight,
                onClick = { onShiftWeek(-1) },
                enabled = canGoNewer,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatAmount(selectedValue, currency),
            style = AppType.amount(24, FontWeight.SemiBold),
            color = if (hasSelectedData) selectedColor else c.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color = if (hasSelectedData) selectedColor else c.textFaint, size = 5.dp, glow = false)
            Spacer(Modifier.width(6.dp))
            Text(
                text = metricDetail,
                style = MaterialTheme.typography.labelSmall,
                color = c.textFaint,
            )
        }

        Spacer(Modifier.height(8.dp))

        TrendChart(
            values = values,
            labels = labels,
            height = 152.dp,
            valueTexts = values.map { formatAmount(it, currency) },
            titleTexts = weekDays.map { it.format(rowDate) },
            onSwipeWeek = onShiftWeek,
            guideInterval = 0,
            highlightIndex = highlightIndex,
            showAxisTicks = true,
            onSelectIndex = { index -> index?.let { onSelectDate(weekDays[it]) } },
        )
    }
}

@Composable
private fun MonthTrendCalendar(
    uiState: HomeUiState,
    currency: Currency,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onMonthChanged: (YearMonth) -> Unit,
) {
    val c = AppTheme.colors
    val byEpoch = remember(uiState.dailyExpenses) { uiState.dailyExpenses.associateBy { it.epochDay } }
    val days = remember(uiState.selectedMonth) {
        (1..uiState.selectedMonth.lengthOfMonth()).map { uiState.selectedMonth.atDay(it) }
    }
    val values = days.map { day ->
        val entry = byEpoch[day.toEpochDay()]
        val expense = entry?.total ?: 0.0
        val income = entry?.income ?: 0.0
        when (uiState.balanceMode) {
            1 -> income
            2 -> expense
            else -> income - expense
        }
    }
    val highlightIndex = selectedDate
        .takeIf { YearMonth.from(it) == uiState.selectedMonth }
        ?.dayOfMonth?.minus(1)
    val selectedEntry = byEpoch[selectedDate.toEpochDay()]
    val selectedExpense = selectedEntry?.total ?: 0.0
    val selectedIncome = selectedEntry?.income ?: 0.0
    val hasSelectedData = selectedExpense > 0.0 || selectedIncome > 0.0
    val selectedValue = when (uiState.balanceMode) {
        1 -> selectedIncome
        2 -> selectedExpense
        else -> selectedIncome - selectedExpense
    }
    val selectedColor = when (uiState.balanceMode) {
        1 -> c.income
        2 -> c.expense
        else -> if (selectedValue >= 0.0) c.income else c.expense
    }
    val metricLabel = when (uiState.balanceMode) {
        1 -> "Received"
        2 -> "Spent"
        else -> "Net"
    }
    val monthTotal = when (uiState.balanceMode) {
        1 -> uiState.totalIncome
        2 -> uiState.totalExpense
        else -> uiState.totalExpense
    }
    val metricDetail = if (hasSelectedData && monthTotal > 0.0) {
        val percent = (kotlin.math.abs(selectedValue) / monthTotal * 100.0)
            .coerceIn(0.0, 100.0)
        "$metricLabel · ${String.format("%.0f", percent)}% of month"
    } else if (hasSelectedData) {
        metricLabel
    } else {
        "No activity"
    }
    val today = remember { LocalDate.now() }
    val todayMonth = YearMonth.from(today)
    val futureIndex = when {
        uiState.selectedMonth == todayMonth -> today.dayOfMonth - 1
        uiState.selectedMonth.isAfter(todayMonth) -> 0
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(c.card.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Daily rhythm",
                style = MaterialTheme.typography.labelSmall,
                color = c.textMuted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = selectedDate.format(daySummaryDate),
                style = MaterialTheme.typography.labelSmall,
                color = c.textFaint,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatAmount(selectedValue, currency),
            style = AppType.amount(24, FontWeight.SemiBold),
            color = if (hasSelectedData) selectedColor else c.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color = if (hasSelectedData) selectedColor else c.textFaint, size = 5.dp, glow = false)
            Spacer(Modifier.width(6.dp))
            Text(
                text = metricDetail,
                style = MaterialTheme.typography.labelSmall,
                color = c.textFaint,
            )
        }

        Spacer(Modifier.height(8.dp))

        TrendChart(
            values = values,
            labels = days.map { "|${it.format(dayNumber)}" },
            height = 152.dp,
            valueTexts = values.map { formatAmount(it, currency) },
            titleTexts = days.map { it.format(rowDate) },
            onSwipeWeek = { delta -> onMonthChanged(uiState.selectedMonth.minusMonths(delta.toLong())) },
            labelInterval = 5,
            guideInterval = 0,
            highlightIndex = highlightIndex,
            futureFromIndex = futureIndex,
            showDateLabels = true,
            showAxisTicks = true,
            onSelectIndex = { index -> index?.let { onSelectDate(days[it]) } },
        )
    }
}

private fun defaultCalendarDate(month: YearMonth): LocalDate {
    val now = LocalDate.now()
    return if (YearMonth.from(now) == month) now else month.atDay(1)
}

@Composable
private fun WeekChevron(icon: ImageVector, onClick: () -> Unit, enabled: Boolean = true) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(c.cardRaised.copy(alpha = if (enabled) 0.45f else 0.18f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) c.textFaint else c.textFaint.copy(alpha = 0.35f),
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun CategoryPage(uiState: HomeUiState) {
    val c = AppTheme.colors
    if (uiState.categoryTotals.isEmpty()) {
        EmptyPanel("No spending this month")
        return
    }
    val max = uiState.categoryTotals.maxOf { it.total }.coerceAtLeast(0.001)
    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        uiState.categoryTotals.take(5).forEach { item ->
            val category = runCatching { Category.valueOf(item.category) }.getOrElse { Category.OTHER }
            val color = categoryColor(category)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(color = color, size = 6.dp, glow = false)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = category.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "₹${String.format("%.0f", item.total)}",
                        style = AppType.amount(13, FontWeight.Medium),
                        color = c.textPrimary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(c.textFaint.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((item.total / max).toFloat().coerceIn(0f, 1f))
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
        }
    }
}

@Composable
private fun BankPage(uiState: HomeUiState) {
    val c = AppTheme.colors
    if (uiState.bankTotals.isEmpty()) {
        EmptyPanel("No spending this month")
        return
    }
    val max = uiState.bankTotals.maxOf { it.total }.coerceAtLeast(0.001)
    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        uiState.bankTotals.take(5).forEachIndexed { index, item ->
            val color = categoryColor(Category.values()[index % Category.values().size])
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(color = color, size = 6.dp, glow = false)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "₹${String.format("%.0f", item.total)}",
                        style = AppType.amount(13, FontWeight.Medium),
                        color = c.textPrimary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(c.textFaint.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((item.total / max).toFloat().coerceIn(0f, 1f))
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyPanel(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textFaint)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Recent list
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RecentHeader(onSeeAll: () -> Unit) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Recent activity",
            style = MaterialTheme.typography.headlineMedium,
            color = c.textPrimary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(CircleShape)
                .background(c.gold.copy(alpha = 0.10f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSeeAll,
                )
                .padding(vertical = 6.dp, horizontal = 10.dp),
        ) {
            Text(text = "See all", style = MaterialTheme.typography.labelMedium, color = c.gold)
            Icon(
                Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.gold,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun TransactionCard(
    transaction: Transaction,
    currency: Currency,
    onClick: () -> Unit,
) {
    val c = AppTheme.colors
    val catColor = categoryColor(transaction.category)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardRaised.copy(alpha = 0.80f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = categoryIcon(transaction.category),
            contentDescription = null,
            tint = catColor,
            modifier = Modifier.size(22.dp),
        )

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = transaction.displayTitle,
                style = MaterialTheme.typography.labelLarge,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildString {
                    append(transaction.date.format(rowDate))
                    append(" · ").append(transaction.category.displayName)
                    transaction.displayAccount?.let { append(" · ").append(it) }
                },
                style = MaterialTheme.typography.labelSmall,
                color = c.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(10.dp))

        Text(
            text = if (transaction.isIncome) "+${formatAmount(transaction.amount, currency)}"
            else "−${formatAmount(transaction.amount, currency)}",
            style = AppType.amount(15, FontWeight.SemiBold),
            color = if (transaction.isIncome) c.income else c.expense,
        )
    }
}

@Composable
private fun ImportResultCard(
    result: com.expensetracker.app.sms.SmsImportResult,
    onDismiss: () -> Unit,
) {
    val c = AppTheme.colors
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        tint = c.gold,
        tintAlpha = 0.03f,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "SMS import",
                    style = MaterialTheme.typography.titleLarge,
                    color = c.textPrimary,
                )
                Text(
                    text = "Dismiss",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.gold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                        .padding(4.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Scanned ${result.scanned} messages, found ${result.parsed} transactions.",
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
            )
            Text(
                text = "Imported ${result.imported} · Skipped ${result.skipped}",
                style = MaterialTheme.typography.labelSmall,
                color = c.textMuted,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Category helpers (shared with the detail / add sheets)
// ─────────────────────────────────────────────────────────────────────────────

internal fun categoryColor(category: Category): Color = when (category) {
    Category.SALARY -> CategorySage
    Category.FOOD -> CategoryGold
    Category.ENTERTAINMENT -> CategoryClay
    Category.TRANSPORT -> CategoryBronze
    Category.SHOPPING -> CategoryTerracotta
    Category.HEALTH -> CategoryMoss
    Category.BILLS -> CategoryWheat
    Category.GROCERY -> CategorySage
    Category.CASH -> CategorySand
    Category.TRANSFER -> CategoryBronze
    Category.OTHER -> CategorySand
}

internal fun categoryIcon(category: Category): ImageVector = when (category) {
    Category.SALARY -> Icons.Rounded.AccountBalanceWallet
    Category.FOOD -> Icons.Rounded.LocalDining
    Category.ENTERTAINMENT -> Icons.Rounded.Theaters
    Category.TRANSPORT -> Icons.Rounded.DirectionsCar
    Category.SHOPPING -> Icons.Rounded.ShoppingBag
    Category.HEALTH -> Icons.Rounded.MedicalServices
    Category.BILLS -> Icons.Rounded.Receipt
    Category.GROCERY -> Icons.Rounded.Storefront
    Category.CASH -> Icons.Rounded.Payments
    Category.TRANSFER -> Icons.Rounded.SwapHoriz
    Category.OTHER -> Icons.Rounded.MoreHoriz
}
