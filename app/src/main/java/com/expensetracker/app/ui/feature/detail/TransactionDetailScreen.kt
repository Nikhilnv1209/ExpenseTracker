package com.expensetracker.app.ui.feature.detail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.data.local.ReminderEntity
import com.expensetracker.app.domain.model.Category
import com.expensetracker.app.domain.model.Transaction
import com.expensetracker.app.sms.SmsReparseOutcome
import com.expensetracker.app.sms.TransactionType
import com.expensetracker.app.ui.components.ReminderPanel
import com.expensetracker.app.ui.components.WarmBackdrop
import com.expensetracker.app.ui.feature.home.HomeViewModel
import com.expensetracker.app.ui.feature.home.categoryColor
import com.expensetracker.app.ui.feature.home.categoryIcon
import com.expensetracker.app.ui.feature.home.currencies
import com.expensetracker.app.ui.feature.home.formatAmount
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.AppType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class Overlay { NONE, CATEGORY, ALIAS, REMINDER }

private sealed interface ReparseUiState {
    data object Idle : ReparseUiState
    data object Parsing : ReparseUiState
    data class Suggestion(val preview: SmsReparseOutcome.Preview) : ReparseUiState
    data class Message(val text: String) : ReparseUiState
    data object Saving : ReparseUiState
}

/**
 * Transaction Detail on a single flat warm canvas: no modal card, no nested
 * panels. Content is grouped into hero, type control, details, preferences,
 * SMS provenance and a quiet delete action.
 */
@Composable
fun TransactionDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    currency: com.expensetracker.app.ui.feature.home.Currency = currencies[1],
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val c = AppTheme.colors
    val transaction by viewModel.observeTransaction(transactionId).collectAsState(initial = null)
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var lastSheet by remember { mutableStateOf(Overlay.CATEGORY) }
    if (overlay != Overlay.NONE) lastSheet = overlay
    val sheetVisible = overlay != Overlay.NONE

    BackHandler { if (overlay != Overlay.NONE) overlay = Overlay.NONE else onBack() }

    val txn = transaction
    if (txn == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Transaction not found", color = c.textMuted, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val categoryRule by produceState(initialValue = null as Category?, key1 = txn.title) {
        value = viewModel.getCategoryRule(txn.title)
    }
    val reminder by produceState(
        initialValue = null as ReminderEntity?,
        key1 = txn.id,
        key2 = viewModel.hashCode(),
    ) { value = viewModel.getReminder(txn.id) }
    val aliasCount by produceState(initialValue = 1, key1 = txn.title) {
        value = viewModel.getAliasImpactCount(txn.title)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reparse by remember(txn.id) { mutableStateOf<ReparseUiState>(ReparseUiState.Idle) }

    Box(modifier = Modifier.fillMaxSize()) {
        WarmBackdrop()

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (overlay != Overlay.NONE) overlay = Overlay.NONE else onBack() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = c.textSecondary,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Transaction",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                    color = c.textPrimary,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 28.dp),
            ) {
                Hero(
                    txn = txn,
                    currency = currency,
                    onSaveTitle = { viewModel.setCustomTitle(txn.id, it) },
                    onSaveNote = { note -> viewModel.setNote(txn.id, note) },
                    onSetType = { viewModel.setType(txn.id, it) },
                )

                Spacer(Modifier.height(20.dp))
                DetailsSection(
                    txn = txn,
                    categoryRule = categoryRule,
                    reminder = reminder,
                    aliasCount = aliasCount,
                    onCategory = { overlay = Overlay.CATEGORY },
                    onAlias = { overlay = Overlay.ALIAS },
                    onReminder = { overlay = Overlay.REMINDER },
                    onToggleExcluded = { viewModel.toggleExcluded(txn.id, it) },
                    onToggleCategoryExempt = { viewModel.setCategoryExempt(txn.id, txn.title, it) },
                    onDelete = {
                        viewModel.deleteTransaction(txn.id)
                        onBack()
                    },
                )

                val rawSms = txn.rawSms
                if (!rawSms.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    SmsSection(
                        txn = txn,
                        rawSms = rawSms,
                        currency = currency,
                        reparse = reparse,
                        onReparse = {
                            reparse = ReparseUiState.Parsing
                            scope.launch {
                                reparse = when (val outcome = viewModel.reparseSms(txn.id)) {
                                    is SmsReparseOutcome.Preview -> ReparseUiState.Suggestion(outcome)
                                    is SmsReparseOutcome.Unavailable -> ReparseUiState.Message(outcome.message)
                                }
                            }
                        },
                        onSavePreview = { parsed ->
                            reparse = ReparseUiState.Saving
                            scope.launch {
                                val ok = viewModel.applyReparsedSms(txn.id, parsed)
                                reparse = if (ok) {
                                    ReparseUiState.Idle
                                } else {
                                    ReparseUiState.Message("Could not save the re-parsed transaction.")
                                }
                            }
                        },
                        onCancel = { reparse = ReparseUiState.Idle },
                        onDismiss = { reparse = ReparseUiState.Idle },
                    )
                }
            }
        }

        // Sheets stay mounted while closing so they can slide away.
        when (lastSheet) {
            Overlay.CATEGORY -> CategoryRulesSheet(
                merchant = txn.title,
                currentCategory = txn.category,
                currentRule = categoryRule,
                currentAlias = txn.alias,
                visible = sheetVisible,
                onDismiss = { overlay = Overlay.NONE },
                onApply = { category, createRule, alias ->
                    viewModel.setCategory(txn.id, txn.title, category, createRule)
                    if (alias != null) viewModel.setAlias(txn.id, txn.title, alias)
                    overlay = Overlay.NONE
                },
            )

            Overlay.ALIAS -> MerchantAliasSheet(
                merchant = txn.title,
                currentAlias = txn.alias,
                transactionCount = aliasCount,
                visible = sheetVisible,
                onDismiss = { overlay = Overlay.NONE },
                onApply = { value ->
                    viewModel.setAlias(txn.id, txn.title, value)
                    overlay = Overlay.NONE
                },
            )

            else -> Unit
        }

        if (overlay == Overlay.REMINDER) {
            ReminderPanel(
                transaction = txn,
                existingReminder = reminder,
                onBack = { overlay = Overlay.NONE },
                onConfirm = { daysBefore, customDate, hour, minute ->
                    viewModel.setReminder(txn, daysBefore, customDate, hour, minute)
                    overlay = Overlay.NONE
                },
                onRemove = {
                    viewModel.removeReminder(txn.id)
                    overlay = Overlay.NONE
                },
            )
        }
    }
}

/* ---------------------------------- hero ---------------------------------- */

@Composable
private fun Hero(
    txn: Transaction,
    currency: com.expensetracker.app.ui.feature.home.Currency,
    onSaveTitle: (String?) -> Unit,
    onSaveNote: (String?) -> Unit,
    onSetType: (Boolean) -> Unit,
) {
    val c = AppTheme.colors
    val catColor = categoryColor(txn.category)
    val manualNote = txn.note?.takeIf { txn.noteIsManual }
    var editingTitle by remember(txn.id) { mutableStateOf(false) }
    var titleText by remember(txn.id, txn.customTitle) { mutableStateOf(txn.customTitle ?: "") }
    var editingNote by remember(txn.id) { mutableStateOf(false) }
    var noteText by remember(txn.id, manualNote) { mutableStateOf(manualNote ?: "") }
    val titleFocus = remember { FocusRequester() }
    val noteFocus = remember { FocusRequester() }

    LaunchedEffect(editingTitle) { if (editingTitle) titleFocus.requestFocus() }
    LaunchedEffect(editingNote) { if (editingNote) noteFocus.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        if (editingTitle) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.card.copy(alpha = 0.62f))
                    .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Transaction name",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = c.textMuted,
                )
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (titleText.isEmpty()) {
                        Text(
                            text = txn.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp),
                            color = c.textFaint,
                        )
                    }
                    BasicTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary,
                        ),
                        cursorBrush = SolidColor(c.gold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(titleFocus),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (txn.customTitle != null) {
                        EdgeTextAction(
                            text = "Reset",
                            color = c.textMuted,
                            onClick = {
                                titleText = ""
                                editingTitle = false
                                onSaveTitle(null)
                            },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextAction(
                        text = "Cancel",
                        color = c.textSecondary,
                        onClick = {
                            titleText = txn.customTitle ?: ""
                            editingTitle = false
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    PrimaryAction(
                        text = "Save",
                        onClick = {
                            editingTitle = false
                            onSaveTitle(titleText.trim().ifBlank { null })
                        },
                    )
                }
            }
        } else {
            Text(
                text = txn.displayTitle,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 28.sp,
                ),
                color = c.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { editingTitle = true }
                    .padding(vertical = 2.dp),
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = formatAmount(txn.amount, currency),
                style = AppType.amount(38),
                color = if (txn.isIncome) c.incomeBright else c.expense,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                Text(
                    text = heroDate(txn),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = c.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
                heroTime(txn)?.let { time ->
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = c.textMuted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TypeSelector(isIncome = txn.isIncome, onSelect = onSetType)
            Spacer(Modifier.width(12.dp))
            if (!editingNote) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { editingNote = true }
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = manualNote ?: "Add note",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                        color = if (manualNote == null) c.textMuted else c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (editingNote) {
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.card.copy(alpha = 0.62f))
                    .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.StickyNote2,
                        contentDescription = null,
                        tint = c.gold.copy(alpha = 0.75f),
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Private note",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = c.textMuted,
                    )
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (noteText.isEmpty()) {
                        Text(
                            text = "Why this spend? e.g. split with Rahul",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textFaint,
                        )
                    }
                    BasicTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.textPrimary),
                        cursorBrush = SolidColor(c.gold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 34.dp, max = 80.dp)
                            .focusRequester(noteFocus),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (manualNote != null) {
                        EdgeTextAction(
                            text = "Clear",
                            color = c.expense,
                            onClick = {
                                noteText = ""
                                editingNote = false
                                onSaveNote(null)
                            },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextAction(
                        text = "Cancel",
                        color = c.textSecondary,
                        onClick = {
                            noteText = manualNote ?: ""
                            editingNote = false
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    PrimaryAction(
                        text = "Save",
                        onClick = {
                            editingNote = false
                            onSaveNote(noteText.trim().ifBlank { null })
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TextAction(
    text: String,
    color: Color,
    bold: Boolean = false,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 12.5.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = color,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun EdgeTextAction(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = color,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(top = 6.dp, bottom = 6.dp, end = 10.dp),
    )
}

@Composable
private fun PrimaryAction(
    text: String,
    onClick: () -> Unit,
) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(c.gold)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = c.canvas,
            maxLines = 1,
        )
    }
}

/* -------------------------------- sections -------------------------------- */

@Composable
private fun SectionLabel(text: String) {
    val c = AppTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = c.textMuted,
        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
    )
}

@Composable
private fun DetailsSection(
    txn: Transaction,
    categoryRule: Category?,
    reminder: ReminderEntity?,
    aliasCount: Int,
    onCategory: () -> Unit,
    onAlias: () -> Unit,
    onReminder: () -> Unit,
    onToggleExcluded: (Boolean) -> Unit,
    onToggleCategoryExempt: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val c = AppTheme.colors
    val catColor = categoryColor(txn.category)
    var excluded by remember(txn.isExcluded) { mutableStateOf(txn.isExcluded) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.card.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        DetailRow(
            icon = Icons.Rounded.Category,
            tint = catColor,
            title = "Category",
            subtitle = txn.category.displayName,
            onClick = onCategory,
            trailing = {
                if (categoryRule != null) {
                    StatusLabel(text = "Rule", color = c.gold)
                    Spacer(Modifier.width(8.dp))
                }
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = c.textFaint,
                    modifier = Modifier.size(18.dp),
                )
            },
        )

        DetailRow(
            icon = Icons.Rounded.CreditCard,
            tint = c.textSecondary,
            title = "Bank / Card",
            subtitle = bankLine(txn),
            subtitleSingleLine = false,
            onClick = null,
            trailing = {},
        )

        DetailRow(
            icon = Icons.Rounded.NotificationsNone,
            tint = c.textSecondary,
            title = "Reminder",
            subtitle = reminderSubtitle(reminder),
            onClick = onReminder,
            trailing = {
                if (reminder != null) {
                    Text(
                        text = "%02d:%02d".format(reminder.hour, reminder.minute),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                        color = c.goldSoft,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = c.textFaint,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
    }

    Spacer(Modifier.height(12.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.card.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        DetailRow(
            icon = Icons.Rounded.Store,
            tint = c.gold,
            title = "Merchant alias",
            subtitle = if (txn.alias != null) "Renames all imports" else "Applies to all imports",
            onClick = onAlias,
            trailing = {
                Text(
                    text = txn.alias ?: "Not set",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                    color = if (txn.alias == null) c.textFaint else c.goldSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 104.dp),
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = c.textFaint,
                    modifier = Modifier.size(18.dp),
                )
            },
        )

        if (categoryRule != null) {
            DetailRow(
                icon = Icons.Rounded.AutoAwesome,
                tint = c.gold,
                title = "Category rule",
                subtitle = if (txn.categoryExempt) "Keeping its own category" else "Inherits merchant rule",
                onClick = { onToggleCategoryExempt(!txn.categoryExempt) },
                trailing = {
                    StatusLabel(
                        text = if (txn.categoryExempt) "Own category" else "Following rule",
                        color = if (txn.categoryExempt) c.gold else c.income,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.SyncAlt,
                        contentDescription = null,
                        tint = c.textFaint,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }

        DetailRow(
            icon = Icons.Rounded.VisibilityOff,
            tint = if (excluded) c.gold else c.textSecondary,
            title = "Exclude from totals",
            subtitle = "Hide from totals & charts, keep record",
            subtitleSingleLine = false,
            onClick = {
                excluded = !excluded
                onToggleExcluded(excluded)
            },
            trailing = {
                WarmSwitch(
                    checked = excluded,
                    onCheckedChange = {
                        excluded = it
                        onToggleExcluded(it)
                    },
                )
            },
        )

        DeleteAction(onDelete = onDelete)
    }
}

@Composable
private fun SmsSection(
    txn: Transaction,
    rawSms: String,
    currency: com.expensetracker.app.ui.feature.home.Currency,
    reparse: ReparseUiState,
    onReparse: () -> Unit,
    onSavePreview: (com.expensetracker.app.sms.ParsedSmsTransaction) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = AppTheme.colors
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.card.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = txn.bankName ?: "SMS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                ),
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (txn.smsDate != null) {
                Text(
                    text = formatShort(txn.smsDate!!),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = c.textMuted,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.width(10.dp))
            }
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(c.income),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "On-device",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = c.income,
                maxLines = 1,
                softWrap = false,
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = rawSms,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            ),
            color = c.textSecondary,
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        Spacer(Modifier.height(12.dp))
        when (reparse) {
            is ReparseUiState.Suggestion -> {
                val preview = reparse.preview
                val parsed = preview.parsed
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = c.gold,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Re-parsed with ${LocalModelStore.parserModel(context)?.displayName ?: "local model"}",
                            color = c.gold,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReparseRow("Amount", formatAmount(parsed.amount, currency))
                        ReparseRow(
                            "Type",
                            if (parsed.type == TransactionType.CREDIT) "Income · Credit" else "Expense · Debit",
                        )
                        ReparseRow("Merchant", parsed.description)
                        ReparseRow("Category", preview.category.displayName)
                        ReparseRow(
                            "Date",
                            parsed.date.format(DateTimeFormatter.ofPattern("d MMM yyyy")),
                        )
                        ReparseRow("Bank", preview.accountLabel)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Not saved until you tap Save",
                            color = c.textMuted,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TextAction(text = "Cancel", color = c.textSecondary, onClick = onCancel)
                        Spacer(Modifier.width(2.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.gold)
                                .clickable(onClick = { onSavePreview(parsed) })
                                .padding(horizontal = 15.dp, vertical = 7.dp),
                        ) {
                            Text(
                                "Save",
                                color = c.canvas,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            is ReparseUiState.Message -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = reparse.text,
                        color = c.textSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextAction(text = "Dismiss", color = c.gold, onClick = onDismiss)
                    }
                }
            }

            else -> {
                val busy = reparse is ReparseUiState.Parsing || reparse is ReparseUiState.Saving
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = !busy, onClick = onReparse)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                color = c.gold,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = c.gold,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        val label = when {
                            reparse is ReparseUiState.Parsing -> "Re-parsing…"
                            reparse is ReparseUiState.Saving -> "Saving…"
                            else -> "Re-parse SMS"
                        }
                        Text(
                            text = label,
                            color = c.gold,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReparseRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        val c = AppTheme.colors
        Text(
            text = label,
            color = c.textMuted,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            modifier = Modifier.width(68.dp),
        )
        Text(
            text = value,
            color = c.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DeleteAction(onDelete: () -> Unit) {
    val c = AppTheme.colors
    val rose = Color(0xFFE57373)
    var deleteArmed by remember { mutableStateOf(false) }

    LaunchedEffect(deleteArmed) {
        if (deleteArmed) {
            delay(2500)
            deleteArmed = false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (deleteArmed) onDelete() else deleteArmed = true
            }
            .padding(horizontal = 4.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.DeleteOutline,
            contentDescription = null,
            tint = rose,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = if (deleteArmed) "Tap again to confirm" else "Delete transaction",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = rose,
            modifier = Modifier.weight(1f),
        )
    }
}

/* ---------------------------------- rows ---------------------------------- */

@Composable
private fun DetailRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String?,
    subtitleSingleLine: Boolean = true,
    onClick: (() -> Unit)?,
    trailing: @Composable () -> Unit,
) {
    val c = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = c.textMuted,
                    maxLines = if (subtitleSingleLine) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

@Composable
private fun StatusLabel(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun TypeSelector(
    isIncome: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.045f))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = AppTheme.colors
        TypeChip(
            text = "Expense",
            selected = !isIncome,
            activeColor = c.expense,
            onClick = { onSelect(false) },
        )
        TypeChip(
            text = "Income",
            selected = isIncome,
            activeColor = c.incomeBright,
            onClick = { onSelect(true) },
        )
    }
}

@Composable
private fun TypeChip(
    text: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) activeColor.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) activeColor else c.textMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun WarmSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val c = AppTheme.colors
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 24.dp)
            .clip(CircleShape)
            .background(if (checked) c.secondary else c.cardRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (checked) c.canvas else c.textMuted),
        )
    }
}

/* -------------------------------- helpers -------------------------------- */

private fun heroDate(txn: Transaction): String {
    val millis = txn.smsDate
    return if (millis != null) {
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    } else {
        txn.date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    }
}

private fun heroTime(txn: Transaction): String? =
    txn.smsDate?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("h:mm a"))
    }

private fun formatShort(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("d-MMM-yy HH:mm"))

private fun bankLine(txn: Transaction): String {
    val name = txn.displayAccount ?: txn.bankName ?: "Unknown bank"
    val last4 = txn.accountLast4
    return if (last4 != null && !name.contains(last4)) "$name (··$last4)" else name
}

private fun reminderSubtitle(reminder: ReminderEntity?): String {
    if (reminder == null) return "No reminder set"
    val day = when {
        reminder.customDate != null -> java.time.LocalDate.ofEpochDay(reminder.customDate)
            .format(DateTimeFormatter.ofPattern("MMM d"))
        reminder.daysBefore == 0 -> "payment day"
        else -> "${reminder.daysBefore}d before"
    }
    return if (reminder.customDate != null) "Reminds on $day" else "Reminds $day"
}
