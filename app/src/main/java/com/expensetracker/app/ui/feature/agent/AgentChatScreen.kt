package com.expensetracker.app.ui.feature.agent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.expensetracker.app.R
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import com.expensetracker.app.ai.AiSettingsStore
import com.expensetracker.app.ai.AiClient
import com.expensetracker.app.ai.AgentMessageRole
import com.expensetracker.app.ai.AgentStep
import com.expensetracker.app.ai.AgentStepKind
import com.expensetracker.app.ai.AgentViewModel
import com.expensetracker.app.ui.components.GlassCard
import com.expensetracker.app.ui.components.rememberSheetProgress
import com.expensetracker.app.ui.components.MarkdownBlock
import com.expensetracker.app.ui.components.MarkdownTable
import com.expensetracker.app.ui.components.splitMarkdownByTables
import com.expensetracker.app.ui.theme.AppTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentChatScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    settingsVersion: Int,
    onSheetOpenChange: (Boolean) -> Unit = {},
    viewModel: AgentViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val settingsStore = remember { AiSettingsStore(context) }
    val isEnabled = remember(settingsVersion) { settingsStore.isConfigured() }
    var selectedModel by remember(settingsVersion) { mutableStateOf(settingsStore.model) }
    var reasoningEffort by remember(settingsVersion) {
        mutableStateOf(settingsStore.reasoningEffortFor(settingsStore.model))
    }
    var showThinkingSheet by remember { mutableStateOf(false) }
    LaunchedEffect(showThinkingSheet) { onSheetOpenChange(showThinkingSheet) }

    val aiClient = remember { AiClient() }
    val colors = AppTheme.colors

    val messages by viewModel.messages.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isRunning = isLoading || messages.any { it.isRunning }
    val sessions by viewModel.sessions.collectAsState()
    val currentSessionId by viewModel.currentSessionId.collectAsState()
    var input by remember { mutableStateOf("") }
    var showSessions by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var availableModels by remember(settingsVersion) { mutableStateOf(emptyList<String>()) }
    var effortsByModel by remember(settingsVersion) {
        mutableStateOf<Map<String, List<String>?>>(emptyMap())
    }
    var loadingModels by remember(settingsVersion) { mutableStateOf(false) }
    var modelMenuExpanded by remember(settingsVersion) { mutableStateOf(false) }
    var modelLoadError by remember(settingsVersion) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // The sheet carries the model picker, so fetch the list when it opens.
    LaunchedEffect(showThinkingSheet) {
        if (showThinkingSheet && availableModels.isEmpty() && !loadingModels) {
            loadingModels = true
            modelLoadError = null
            val result = aiClient.fetchModels(settingsStore.baseUrl, settingsStore.apiKey)
            availableModels = result.models
            effortsByModel = result.effortsByModel
            modelLoadError = result.error
            loadingModels = false
        }
    }

    // Reasoning levels come from the provider. Null means it did not say, so we
    // keep the familiar ladder; an empty list hides the control entirely.
    val effortLevels = remember(effortsByModel, selectedModel) {
        when (val advertised = effortsByModel[selectedModel]) {
            null -> listOf("auto", "low", "medium", "high")
            else -> listOf("auto") + advertised
        }
    }
    LaunchedEffect(effortLevels) {
        if (reasoningEffort !in effortLevels) {
            val fallback = effortLevels.firstOrNull() ?: "auto"
            reasoningEffort = fallback
            settingsStore.setReasoningEffortFor(settingsStore.model, fallback)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isEnabled) colors.secondary else colors.textFaint),
                        )
                        Text(
                            text = "Agent",
                            color = colors.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (!isEnabled) {
                            Text(
                                text = "SETUP",
                                color = colors.textFaint,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }
                },
                navigationIcon = {
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onBack,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_left),
                            contentDescription = "Back",
                            tint = colors.gold,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                },
                actions = {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                viewModel.startNewSession()
                                scope.launch { listState.animateScrollToItem(0) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_compose),
                            contentDescription = "New conversation",
                            tint = colors.gold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                showSessions = true
                                viewModel.loadSessions()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history_modern),
                            contentDescription = "Chat history",
                            tint = colors.gold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpenSettings,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tune_sliders),
                            contentDescription = "AI settings",
                            tint = colors.gold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.canvas,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp)
                    .padding(top = 6.dp, bottom = 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.cardRaised.copy(alpha = 0.94f))
                        .border(1.dp, colors.gold.copy(alpha = 0.16f), RoundedCornerShape(26.dp))
                        .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // One style for text, cursor and placeholder so they share a
                    // baseline and the cursor matches the hint's line box.
                    val composerStyle = TextStyle(
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        letterSpacing = 0.1.sp,
                    )
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 30.dp, max = 100.dp),
                        textStyle = composerStyle,
                        cursorBrush = SolidColor(colors.gold),
                        enabled = isEnabled && !isLoading,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Default),
                        decorationBox = { innerTextField ->
                            Box {
                                if (input.isBlank()) {
                                    Text(
                                        text = "Ask about your finances...",
                                        style = composerStyle.copy(color = colors.textMuted),
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (reasoningEffort == "auto") colors.card.copy(alpha = 0.6f)
                                        else colors.gold.copy(alpha = 0.14f)
                                    )
                                    .clickable(
                                        enabled = isEnabled && !isLoading,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { showThinkingSheet = true },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_brain),
                                    contentDescription = "Thinking level",
                                    tint = if (reasoningEffort == "auto") colors.textMuted else colors.gold,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        if (modelLoadError != null && availableModels.isEmpty() && !loadingModels) {
                            Text(
                                text = modelLoadError.orEmpty(),
                                modifier = Modifier.weight(1f),
                                color = colors.expense,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .alpha(if (isRunning || (isEnabled && !isLoading && input.isNotBlank())) 1f else 0.48f)
                                .then(
                                    if (isRunning) {
                                        Modifier.background(colors.expense.copy(alpha = 0.16f), CircleShape)
                                    } else {
                                        Modifier.background(
                                            Brush.linearGradient(listOf(colors.gold, colors.gold.copy(alpha = 0.78f))),
                                            CircleShape,
                                        )
                                    },
                                )
                                .clickable(
                                    enabled = isRunning || (isEnabled && !isLoading && input.isNotBlank()),
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (isRunning) {
                                            viewModel.stop()
                                        } else if (input.isNotBlank()) {
                                            viewModel.sendMessage(input)
                                            input = ""
                                            scope.launch { listState.animateScrollToItem(messages.size) }
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(if (isRunning) R.drawable.ic_stop else R.drawable.ic_arrow_up),
                                contentDescription = if (isRunning) "Stop" else "Send",
                                tint = if (isRunning) colors.expense else colors.canvas,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
            .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            if (messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.card.copy(alpha = 0.58f))
                            .border(1.dp, colors.gold.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Your finance companion", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Ask about spending, categories, merchants, or accounts. Set up an AI connection to enable replies.",
                            color = colors.textMuted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("This month’s spending", "Top merchants", "Compare months").forEach { suggestion ->
                            Text(
                                text = suggestion,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.card.copy(alpha = 0.72f))
                                    .border(1.dp, colors.gold.copy(alpha = 0.14f), CircleShape)
                                    .clickable {
                                        if (isEnabled) viewModel.sendMessage(suggestion) else onOpenSettings()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                color = colors.textMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            items(messages) { msg ->
                MessageBubble(
                    msg = msg,
                    isStreaming = msg.isRunning,
                    onRetry = viewModel::retryLast,
                )
            }

            if (isLoading) {
                item { TypingIndicator() }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (showThinkingSheet) {
        ThinkingSheet(
            selected = reasoningEffort,
            onSelect = { effort ->
                if (effort != reasoningEffort) {
                    reasoningEffort = effort
                    settingsStore.setReasoningEffortFor(settingsStore.model, effort)
                }
            },
            effortLevels = effortLevels,
            models = availableModels,
            loadingModels = loadingModels,
            modelError = modelLoadError,
            selectedModel = selectedModel,
            onSelectModel = { modelId ->
                selectedModel = modelId
                settingsStore.model = modelId
                reasoningEffort = settingsStore.reasoningEffortFor(modelId)
            },
            onRefreshModels = {
                if (!loadingModels) {
                    loadingModels = true
                    modelLoadError = null
                    scope.launch {
                        val result = aiClient.fetchModels(settingsStore.baseUrl, settingsStore.apiKey)
                        availableModels = result.models
                        effortsByModel = result.effortsByModel
                        modelLoadError = result.error
                        loadingModels = false
                    }
                }
            },
            onDismiss = { showThinkingSheet = false },
        )
    }

    if (showSessions) {
        SessionsListSheet(
            sessions = sessions,
            currentSessionId = currentSessionId,
            onDismiss = { showSessions = false },
            onSelect = { id ->
                viewModel.loadSession(id)
                showSessions = false
            },
            onNewChat = {
                viewModel.startNewSession()
                showSessions = false
            },
            onDelete = { id -> viewModel.deleteSession(id) },
            onSearch = { query -> viewModel.searchSessions(query) },
        )
    }

}

@Composable
private fun ThinkingSheet(
    selected: String,
    onSelect: (String) -> Unit,
    effortLevels: List<String>,
    models: List<String>,
    loadingModels: Boolean,
    modelError: String?,
    selectedModel: String,
    onSelectModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AppTheme.colors
    val progress = rememberSheetProgress(visible = true)
    val levels = effortLevels
    val labels = effortLevels.map { level ->
        level.replaceFirstChar { it.uppercase() }
    }
    var index by remember(levels) {
        mutableStateOf(levels.indexOf(selected).coerceAtLeast(0))
    }

    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f * progress))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = (1f - progress) * 280.dp.toPx() }
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(colors.cardRaised, colors.card)
                    )
                )
                .drawWithCache {
                    val bloom = Brush.radialGradient(
                        colors = listOf(colors.gold.copy(alpha = 0.09f), Color.Transparent),
                        center = Offset(size.width * 0.18f, 0f),
                        radius = size.width * 0.8f,
                    )
                    onDrawBehind { drawRect(bloom) }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.textPrimary.copy(alpha = 0.18f)),
            )

            var modelMenuOpen by remember { mutableStateOf(false) }
    // Never open straight into the model list, even if a stray tap lands while
    // the sheet is sliding in.
    LaunchedEffect(Unit) { modelMenuOpen = false }

            Row(
                modifier = Modifier.padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Chat settings",
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.textPrimary.copy(alpha = 0.05f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Model picker first: it decides which thinking levels are offered.
            if (loadingModels && models.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.canvas.copy(alpha = 0.5f))
                        .padding(horizontal = 13.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = colors.gold,
                        strokeWidth = 1.6.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Loading models…",
                        color = colors.textMuted,
                        fontSize = 12.5.sp,
                    )
                }
            } else if (models.isEmpty()) {
                Text(
                    text = modelError ?: "No models available",
                    color = if (modelError != null) colors.expense else colors.textMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            } else {
                // Current model, centred and free of chrome. Tapping it swaps the
                // thinking bar for the list of available models.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (!modelMenuOpen) {
                                onRefreshModels()
                                modelMenuOpen = true
                            } else {
                                modelMenuOpen = false
                            }
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = selectedModel.substringAfterLast('/').ifBlank { selectedModel },
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }

            androidx.compose.animation.AnimatedContent(
                targetState = modelMenuOpen,
                transitionSpec = {
                    (fadeIn(tween(180)) + expandVertically(tween(260), expandFrom = Alignment.Top)) togetherWith
                        (fadeOut(tween(140)) + shrinkVertically(tween(240), shrinkTowards = Alignment.Top))
                },
                label = "modelOrEffort",
            ) { picking ->
                if (picking) {
                    val listState = rememberLazyListState()
                    LaunchedEffect(models, selectedModel) {
                        val i = models.indexOf(selectedModel)
                        if (i > 0) listState.scrollToItem(i)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(models) { modelId ->
                            val isSelected = modelId == selectedModel
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) colors.gold.copy(alpha = 0.10f)
                                        else Color.Transparent
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        onSelectModel(modelId)
                                        modelMenuOpen = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = modelId,
                                    color = if (isSelected) colors.goldSoft else colors.textSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.gold,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (levels.size > 1) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // Effort name tracks the bar in real time.
                            androidx.compose.animation.AnimatedContent(
                                targetState = labels[index],
                                transitionSpec = {
                                    (fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                                        (fadeOut(tween(110)) + slideOutVertically(tween(200)) { -it / 3 })
                                },
                                label = "effortName",
                            ) { label ->
                                Text(
                                    text = label,
                                    color = colors.goldSoft,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            EffortBar(
                                labels = labels,
                                index = index,
                                onSelect = {
                                    index = it
                                    onSelect(levels[it])
                                },
                            )
                        }
                    } else {
                        Text(
                            text = "This model does not expose thinking levels.",
                            color = colors.textFaint,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Thinking level as a filled capsule: the champagne volume grows to the
 * selected stop while stop dots mark the levels that are still available.
 */
@Composable
private fun EffortBar(
    labels: List<String>,
    index: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = AppTheme.colors
    val shape = CircleShape
    val steps = labels.size
    var widthPx by remember { mutableStateOf(1f) }
    val haptics = LocalHapticFeedback.current
    val currentIndex by rememberUpdatedState(index)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val fillTarget = (index + 1).toFloat() / steps
    val fill by androidx.compose.animation.core.animateFloatAsState(
        targetValue = fillTarget,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 480f),
        label = "effortFill",
    )
    val safeFill = fill.coerceIn(0f, 1f)

    fun choose(x: Float) {
        if (widthPx <= 0f) return
        val next = ((x / widthPx) * steps).toInt().coerceIn(0, steps - 1)
        if (next != currentIndex) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            currentOnSelect(next)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(colors.canvas.copy(alpha = 0.42f))
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { widthPx = it.width.toFloat() }
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(colors.canvas.copy(alpha = 0.85f), colors.card.copy(alpha = 0.8f))
                    )
                )
                .pointerInput(steps) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        choose(down.position.x)
                        down.consume()
                        var pressed = true
                        while (pressed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            pressed = change.pressed
                            if (pressed) {
                                choose(change.position.x)
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safeFill)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(Brush.horizontalGradient(listOf(colors.goldSoft, colors.gold)))
                    .drawWithCache {
                        val gloss = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
                            startY = 0f,
                            endY = size.height * 0.7f,
                        )
                        onDrawBehind { drawRect(gloss) }
                    },
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val edge = size.width * safeFill
                val radius = 2.dp.toPx()
                for (i in 0 until steps) {
                    val x = size.width * (i + 0.5f) / steps
                    if (x > edge + radius * 2f) {
                        drawCircle(
                            color = colors.textMuted.copy(alpha = 0.35f),
                            radius = radius,
                            center = Offset(x, size.height / 2f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    msg: com.expensetracker.app.ai.AgentMessage,
    isStreaming: Boolean,
    onRetry: () -> Unit,
) {
    val colors = AppTheme.colors
    val isUser = msg.role == AgentMessageRole.USER
    val bg = if (isUser) colors.gold else colors.cardRaised.copy(alpha = 0.82f)
    val textColor = if (isUser) colors.canvas else colors.textPrimary
    val alignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart

    if (msg.isError) {
        ErrorState(detail = msg.text, onRetry = onRetry)
        return
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = alignment,
    ) {
        if (isUser) {
            Text(
                text = msg.text,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = textColor,
                modifier = Modifier
                    .wrapContentWidth()
                    .widthIn(max = 280.dp)
                    .background(bg, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp),
            ) {
                val runSteps = remember(msg.steps, msg.reasoning) {
                    if (msg.steps.isNotEmpty()) {
                        msg.steps
                    } else {
                        msg.reasoning?.takeIf { it.isNotBlank() }?.let { reasoning ->
                            listOf(
                                AgentStep(
                                    kind = AgentStepKind.THINKING,
                                    label = "Thinking",
                                    detail = reasoning,
                                ),
                            )
                        }.orEmpty()
                    }
                }
                if (runSteps.isNotEmpty()) {
                    RunActivity(
                        steps = runSteps,
                        isStreaming = isStreaming,
                        totalMillis = msg.reasoningMillis,
                    )
                    if (msg.text.isNotBlank()) Spacer(Modifier.height(8.dp))
                }

                if (msg.text.isNotBlank()) {
                    val segments = remember(msg.text) { splitMarkdownByTables(msg.text) }
                    Column(
                        modifier = Modifier
                            .widthIn(max = 320.dp),
                    ) {
                        segments.forEachIndexed { idx, segment ->
                            when (segment) {
                                is MarkdownBlock.Text -> {
                                    if (segment.content.isNotBlank()) {
                                        androidx.compose.runtime.CompositionLocalProvider(
                                            androidx.compose.material3.LocalTextStyle provides TextStyle(
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp,
                color = colors.textPrimary.copy(alpha = 0.88f),
                                            ),
                                        ) {
                                            com.mikepenz.markdown.m3.Markdown(
                                                content = segment.content,
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = com.mikepenz.markdown.m3.markdownColor(
                                                text = colors.textPrimary.copy(alpha = 0.88f),
                                                codeText = colors.gold,
                                                codeBackground = colors.canvas,
                                                dividerColor = colors.textMuted.copy(alpha = 0.18f),
                                                ),
                                                typography = com.mikepenz.markdown.m3.markdownTypography(
                                                    text = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, color = colors.textPrimary.copy(alpha = 0.85f)),
                                                    paragraph = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = colors.textPrimary.copy(alpha = 0.9f)),
                                                    h1 = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary),
                                                    h2 = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary),
                                                    h3 = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary),
                                                    h4 = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary.copy(alpha = 0.9f)),
                                                    h5 = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary.copy(alpha = 0.9f)),
                                                    h6 = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.textMuted),
                                                    bullet = TextStyle(fontSize = 14.sp, color = colors.textPrimary.copy(alpha = 0.85f)),
                                                    list = TextStyle(fontSize = 14.sp, color = colors.textPrimary.copy(alpha = 0.85f)),
                                                    ordered = TextStyle(fontSize = 14.sp, color = colors.textPrimary.copy(alpha = 0.85f)),
                                                    code = TextStyle(fontSize = 12.sp, color = colors.gold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                                    inlineCode = TextStyle(fontSize = 12.sp, color = colors.gold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                                    quote = TextStyle(fontSize = 13.sp, color = colors.textMuted, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                                                    link = TextStyle(fontSize = 14.sp, color = colors.gold, fontWeight = FontWeight.Medium),
                                                ),
                                            )
                                        }
                                    }
                                }
                                is MarkdownBlock.Table -> {
                                    if (idx > 0) Spacer(Modifier.height(8.dp))
                                    MarkdownTable(
                                        headers = segment.headers,
                                        rows = segment.rows,
                                        alignments = segment.alignments,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorState(detail: String, onRetry: () -> Unit) {
    val colors = AppTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.expense.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_alert_circle),
                contentDescription = null,
                tint = colors.expense.copy(alpha = 0.9f),
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = "Couldn't complete that",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary,
            )
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = friendlyError(detail),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = colors.textMuted,
            maxLines = 4,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(colors.gold.copy(alpha = 0.12f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onRetry,
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = null,
                tint = colors.gold,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "Retry",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.gold,
            )
        }
    }
}

private fun friendlyError(detail: String): String {
    val lower = detail.lowercase()
    return when {
        "401" in lower || "unauthorized" in lower || "invalid api" in lower ->
            "The API key was rejected. Check the provider settings and try again."
        "429" in lower || "rate limit" in lower ->
            "The provider is rate limiting requests. Wait a moment, then retry."
        "timeout" in lower || "timed out" in lower ->
            "The request timed out. Check your connection and retry."
        "unable to resolve host" in lower || "connect" in lower || "network" in lower ->
            "No connection to the provider. Check your network and retry."
        "500" in lower || "502" in lower || "503" in lower ->
            "The provider had a server error. Retry in a moment."
        else -> detail.take(220)
    }
}

@Composable
private fun RunActivity(
    steps: List<AgentStep>,
    isStreaming: Boolean,
    totalMillis: Long?,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = AppTheme.colors
    val toolCount = steps.count { it.kind == AgentStepKind.TOOL }
    val label = when {
        isStreaming -> "Thinking"
        totalMillis != null && toolCount > 0 ->
            "Worked for ${thinkingDuration(totalMillis)} · ${steps.size} steps"
        totalMillis != null -> "Thought for ${thinkingDuration(totalMillis)}"
        else -> "Thinking"
    }
    val transition = rememberInfiniteTransition(label = "reasoningShimmer")
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Restart),
        label = "reasoningShimmerValue",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_brain),
                contentDescription = null,
                tint = colors.gold.copy(alpha = if (isStreaming) 0.9f else 0.6f),
                modifier = Modifier
                    .size(13.dp)
                    .graphicsLayer { alpha = if (isStreaming) 0.6f + shimmer * 0.4f else 0.6f },
            )
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                style = if (isStreaming) {
                    TextStyle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                colors.textMuted.copy(alpha = 0.55f),
                                colors.goldSoft,
                                colors.textMuted.copy(alpha = 0.55f),
                            ),
                            start = Offset(shimmer * 260f - 90f, 0f),
                            end = Offset(shimmer * 260f - 90f + 150f, 0f),
                        ),
                    )
                } else {
                    TextStyle(color = colors.textMuted.copy(alpha = 0.85f))
                },
            )
            Text(
                text = "›",
                fontSize = 15.sp,
                color = colors.textFaint,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 90f else 0f },
            )
        }

        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                steps.forEach { step ->
                    RunStepRow(step)
                }
            }
        } else if (isStreaming) {
            Spacer(Modifier.height(6.dp))
            val live = steps.lastOrNull { it.isRunning }
            val labelText = if (live?.kind == AgentStepKind.TOOL) live.label else null
            if (labelText != null) {
                Text(
                    text = "$labelText…",
                    fontSize = 12.5.sp,
                    color = colors.textFaint,
                )
                Spacer(Modifier.height(4.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ShimmerLine(fraction = 0.92f, progress = shimmer)
                ShimmerLine(fraction = 0.58f, progress = (shimmer + 0.35f) % 1f)
            }
        }
    }
}

@Composable
private fun ShimmerLine(fraction: Float, progress: Float) {
    val colors = AppTheme.colors
    val density = LocalDensity.current
    val widthPx = with(density) { 320.dp.toPx() }
    val bandPx = with(density) { 150.dp.toPx() }
    val start = -bandPx + (widthPx + bandPx) * progress
    Box(
        modifier = Modifier
            .fillMaxWidth(fraction)
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        colors.textFaint.copy(alpha = 0.18f),
                        colors.goldSoft.copy(alpha = 0.5f),
                        colors.textFaint.copy(alpha = 0.18f),
                    ),
                    start = Offset(start, 0f),
                    end = Offset(start + bandPx, 0f),
                ),
            ),
    )
}

@Composable
private fun RunStepRow(step: AgentStep) {
    val colors = AppTheme.colors
    when (step.kind) {
        AgentStepKind.TOOL -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.income,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = step.label,
                    fontSize = 12.5.sp,
                    color = colors.textSecondary.copy(alpha = 0.9f),
                )
            }
            if (step.detail.isNotBlank()) {
                Text(
                    text = step.detail,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = colors.textFaint,
                    modifier = Modifier.padding(start = 18.dp, top = 1.dp),
                )
            }
        }

        AgentStepKind.THINKING -> {
            if (step.detail.isNotBlank()) {
                Text(
                    text = step.detail.trim(),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                )
            }
        }
    }
}

private fun thinkingDuration(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(1L)
    return if (totalSeconds < 60L) {
        "${totalSeconds}s"
    } else {
        "${totalSeconds / 60L}m ${totalSeconds % 60L}s"
    }
}

@Composable
private fun TypingIndicator() {
    val colors = AppTheme.colors
    val transition = rememberInfiniteTransition(label = "thinking")
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Restart),
        label = "shimmer",
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Restart),
        label = "rotation",
    )
    val sweep = shimmer * 420f - 160f

    Row(
        modifier = Modifier.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_brain),
            contentDescription = null,
            tint = colors.gold.copy(alpha = 0.8f),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = rotation },
        )
        Text(
            text = "Thinking…",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        colors.textMuted,
                        colors.goldSoft,
                        colors.textMuted,
                    ),
                    start = Offset(sweep, 0f),
                    end = Offset(sweep + 220f, 0f),
                ),
            ),
        )
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionsListSheet(
    sessions: List<com.expensetracker.app.data.local.ChatSessionEntity>,
    currentSessionId: Long?,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
    onNewChat: () -> Unit,
    onDelete: (Long) -> Unit,
    onSearch: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }

    BackHandler { onDismiss() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            title = { Text("Chat History") },
            navigationIcon = {
                Box(
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                Box(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onNewChat,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "New chat")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
        )

        OutlinedTextField(
            value = search,
            onValueChange = {
                search = it
                onSearch(it)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Search chats...") },
            singleLine = true,
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp),
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF7C3AED),
                unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                cursorColor = Color(0xFF7C3AED),
            ),
            shape = RoundedCornerShape(24.dp),
        )

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "No chats yet",
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Start a conversation with the AI agent",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Spacer(Modifier.height(4.dp)) }

                items(sessions, key = { it.id }) { session ->
                    SessionItem(
                        session = session,
                        isActive = session.id == currentSessionId,
                        onClick = { onSelect(session.id) },
                        onDelete = { onDelete(session.id) },
                    )
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun SessionItem(
    session: com.expensetracker.app.data.local.ChatSessionEntity,
    isActive: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val timeAgo = formatTimeAgo(session.updatedAt)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(14.dp),
        tint = if (isActive) Color(0xFF7C3AED) else Color.White,
        tintAlpha = if (isActive) 0.08f else 0.04f,
        borderAlpha = if (isActive) 0.15f else 0.06f,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isActive) Color(0xFF7C3AED).copy(alpha = 0.15f)
                        else Color.White.copy(alpha = 0.05f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = if (isActive) Color(0xFF7C3AED) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.title,
                    fontSize = 14.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = session.preview.ifBlank { "No messages" },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))

            Column(
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = timeAgo,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${session.messageCount} msgs",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Delete chat",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatTimeAgo(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    val minutes = diff / 60000
    val hours = diff / 3600000
    val days = diff / 86400000

    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        hours < 24 -> "${hours}h ago"
        days < 7 -> "${days}d ago"
        days < 30 -> "${days / 7}w ago"
        else -> {
            val date = java.time.Instant.ofEpochMilli(timestamp)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate()
            date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))
        }
    }
}

