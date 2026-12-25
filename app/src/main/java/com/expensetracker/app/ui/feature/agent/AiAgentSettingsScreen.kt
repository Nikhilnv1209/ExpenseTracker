package com.expensetracker.app.ui.feature.agent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.expensetracker.app.R
import com.expensetracker.app.ai.AiClient
import com.expensetracker.app.ai.AiSettingsStore
import com.expensetracker.app.ai.ConnectionTestResult
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.sms.LocalParseOutcome
import com.expensetracker.app.sms.LocalSmsParser
import com.expensetracker.app.sms.SmsMessage
import com.expensetracker.app.sms.TransactionType
import com.expensetracker.app.ui.components.WarmBackdrop
import com.expensetracker.app.ui.theme.AppTheme
import com.expensetracker.app.ui.theme.Inter
import kotlinx.coroutines.launch
import java.time.LocalDate

private data class ProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
)

private val providerPresets = listOf(
    ProviderPreset("openai", "OpenAI", "https://api.openai.com/v1/"),
    ProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1/"),
    ProviderPreset("ollama", "Ollama (Local)", "http://localhost:11434/v1/"),
    ProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1/"),
)

private fun providerLabel(id: String): String = when (id) {
    "local" -> "On-device"
    "custom" -> "Custom endpoint"
    else -> providerPresets.firstOrNull { it.id == id }?.label ?: "OpenAI"
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AiAgentSettingsScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { AiSettingsStore(context) }
    val client = remember { AiClient() }
    val colors = AppTheme.colors
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf(store.isEnabled) }
    val initialProvider = remember {
        val savedId = store.provider
        val savedUrl = store.baseUrl.trim()
        val presetById = providerPresets.firstOrNull { it.id == savedId }
        when {
            savedId == AiSettingsStore.PROVIDER_LOCAL -> "local"
            savedId == "custom" -> "custom"
            presetById != null && presetById.baseUrl.trim() == savedUrl -> savedId
            providerPresets.any { it.baseUrl.trim() == savedUrl } ->
                providerPresets.first { it.baseUrl.trim() == savedUrl }.id
            else -> "custom"
        }
    }
    var provider by remember { mutableStateOf(initialProvider) }
    var baseUrl by remember { mutableStateOf(store.baseUrl) }
    var model by remember {
        mutableStateOf(if (initialProvider == "local") LocalModelStore.MODEL_ID else store.model)
    }
    var availableModels by remember { mutableStateOf(emptyList<String>()) }
    var modelLoadError by remember { mutableStateOf<String?>(null) }
    var loadingModels by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf(store.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var responseStreaming by remember { mutableStateOf(store.responseStreaming) }
    var toolsEnabled by remember { mutableStateOf(store.toolsEnabled) }
    var localSmsParsing by remember { mutableStateOf(store.localSmsParsing) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }
    var testing by remember { mutableStateOf(false) }
    var showResetConfirmation by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var resetNotice by remember { mutableStateOf(false) }
    var enabledTouched by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }
    val providerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialSignature = remember {
        listOf(
            store.isEnabled,
            initialProvider,
            store.baseUrl.trim(),
            if (initialProvider == "local") LocalModelStore.MODEL_ID else store.model.trim(),
            store.apiKey,
            store.responseStreaming,
            store.toolsEnabled,
            store.localSmsParsing,
        ).joinToString("|")
    }
    var savedSignature by remember { mutableStateOf(initialSignature) }
    val currentSignature = listOf(
        enabled,
        provider,
        baseUrl.trim(),
        model.trim(),
        apiKey,
        responseStreaming,
        toolsEnabled,
        localSmsParsing,
    ).joinToString("|")
    val hasChanges = currentSignature != savedSignature

    val downloadState by LocalModelStore.state.collectAsState()
    val localDownloaded = LocalModelStore.isDownloaded(context)

    val hasProviderConfiguration = if (provider == "local") {
        localDownloaded
    } else {
        baseUrl.isNotBlank() && model.isNotBlank() &&
            (apiKey.isNotBlank() || provider == "ollama")
    }
    val configured = enabled && hasProviderConfiguration

    BackHandler(onBack = onBack)

    CompositionLocalProvider(
        androidx.compose.material3.LocalTextStyle provides TextStyle(
            fontFamily = Inter,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            letterSpacing = 0.sp,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WarmBackdrop()
            Column(modifier = Modifier.fillMaxSize()) {
                // ---- Header ---------------------------------------------------
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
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
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Agent configuration",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        when {
                            configured -> "Ready"
                            enabled -> "Setup"
                            else -> "Off"
                        },
                        color = when {
                            configured -> colors.income
                            enabled -> colors.gold
                            else -> colors.textMuted
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // ---- Agent card -------------------------------------------
                    SectionCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconBox(Icons.Rounded.Hub)
                            Spacer(Modifier.width(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable AI Agent", color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Turns the assistant on or off",
                                    color = colors.textMuted,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )
                            }
                            AgentToggle(
                                checked = enabled,
                                onCheckedChange = {
                                    enabled = it
                                    enabledTouched = true
                                    saved = false
                                },
                            )
                        }
                    }

                    // ---- Provider card ----------------------------------------
                    SectionCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showProviderSheet = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconBox(Icons.Rounded.Dns)
                            Spacer(Modifier.width(13.dp))
                            Text(
                                "Provider",
                                color = colors.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                providerLabel(provider),
                                color = colors.textMuted,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = colors.textFaint,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        if (provider == "local") {
                            Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 12.dp)) {
                                LocalModelBlock(
                                    state = downloadState,
                                    downloaded = localDownloaded,
                                    onDownload = { LocalModelStore.startDownload(context) },
                                    onCancel = { LocalModelStore.cancel() },
                                    onDelete = { LocalModelStore.delete(context) },
                                )
                            }
                        } else {
                            FieldRow(
                                icon = Icons.Rounded.Dns,
                                label = "Base URL",
                                value = baseUrl,
                                onValueChange = {
                                    baseUrl = it
                                    provider = "custom"
                                    model = ""
                                    availableModels = emptyList()
                                    modelLoadError = null
                                    modelMenuExpanded = false
                                    saved = false
                                    testResult = null
                                },
                                placeholder = "https://api.domain.com/v1/",
                                keyboardType = KeyboardType.Uri,
                            )
                            FieldRow(
                                icon = Icons.Rounded.Key,
                                label = "API Key",
                                value = apiKey,
                                onValueChange = {
                                    apiKey = it
                                    availableModels = emptyList()
                                    modelLoadError = null
                                    modelMenuExpanded = false
                                    saved = false
                                    testResult = null
                                },
                                placeholder = if (provider == "ollama") "Not required" else "sk-...",
                                keyboardType = KeyboardType.Password,
                                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailing = {
                                    IconButton(
                                        onClick = { showKey = !showKey },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            painterResource(if (showKey) R.drawable.ic_eye_off else R.drawable.ic_eye),
                                            contentDescription = if (showKey) "Hide API key" else "Show API key",
                                            tint = colors.textMuted,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                },
                            )

                            // Model row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .heightIn(min = 52.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconBox(Icons.Rounded.Psychology)
                                Spacer(Modifier.width(13.dp))
                                Text(
                                    "Model",
                                    color = colors.textMuted,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.width(72.dp),
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.ifBlank {
                                            if (availableModels.isEmpty()) "Not selected" else "Choose a model"
                                        },
                                        color = if (model.isBlank()) colors.textMuted else colors.textPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(
                                                enabled = availableModels.isNotEmpty(),
                                                role = Role.Button,
                                                onClick = { modelMenuExpanded = true },
                                            )
                                            .padding(vertical = 8.dp),
                                    )
                                    DropdownMenu(
                                        expanded = modelMenuExpanded,
                                        onDismissRequest = { modelMenuExpanded = false },
                                        containerColor = colors.cardRaised,
                                    ) {
                                        availableModels.forEach { modelId ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        modelId,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        fontSize = 14.sp,
                                                    )
                                                },
                                                onClick = {
                                                    model = modelId
                                                    modelMenuExpanded = false
                                                    saved = false
                                                    testResult = null
                                                },
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                IconButton(
                                    onClick = {
                                        loadingModels = true
                                        modelLoadError = null
                                        scope.launch {
                                            val result = client.fetchModels(baseUrl, apiKey)
                                            availableModels = result.models
                                            modelLoadError = result.error
                                            if (result.models.isNotEmpty() && model !in result.models) {
                                                model = ""
                                                saved = false
                                                testResult = null
                                            }
                                            loadingModels = false
                                        }
                                    },
                                    enabled = !loadingModels && baseUrl.isNotBlank(),
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    if (loadingModels) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            color = colors.gold,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.Refresh,
                                            contentDescription = "Load models",
                                            tint = if (baseUrl.isNotBlank()) colors.gold else colors.textFaint,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            modelLoadError?.let { error ->
                                Text(
                                    error,
                                    color = colors.expense,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.padding(start = 63.dp, end = 14.dp, bottom = 8.dp),
                                )
                            }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 63.dp, end = 14.dp, top = 2.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            when {
                                testing -> Text("Testing connection…", color = colors.textMuted, fontSize = 12.sp)
                                testResult?.connected == true -> Text("Connected", color = colors.income, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                testResult != null -> Text(
                                    testResult?.message?.take(48) ?: "Connection failed",
                                    color = colors.expense,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (!testing) {
                                Text(
                                    "Test connection",
                                    color = if (model.isNotBlank() && baseUrl.isNotBlank()) colors.gold else colors.textFaint,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(
                                            enabled = model.isNotBlank() && baseUrl.isNotBlank(),
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            testing = true
                                            testResult = null
                                            scope.launch {
                                                testResult = client.testConnection(baseUrl, model, apiKey)
                                                testing = false
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                        }
                    }

                    // ---- Behavior card ----------------------------------------
                    SectionCard {
                        BehaviorRow(
                            icon = Icons.Rounded.Tune,
                            title = "Response streaming",
                            subtitle = "Shows each reply as it arrives",
                            checked = responseStreaming,
                            onCheckedChange = { responseStreaming = it; saved = false },
                        )
                        BehaviorRow(
                            icon = Icons.Rounded.Build,
                            title = "Tools & function calling",
                            subtitle = "Read and edit ledger entries",
                            checked = toolsEnabled,
                            onCheckedChange = { toolsEnabled = it; saved = false },
                        )
                        BehaviorRow(
                            icon = Icons.Rounded.Sms,
                            title = "On-device SMS parsing",
                            subtitle = "Local model · regex fallback",
                            checked = localSmsParsing,
                            onCheckedChange = { localSmsParsing = it; saved = false },
                        )
                    }

                    if (resetNotice) {
                        Text(
                            "Defaults loaded. Save configuration to apply them.",
                            color = colors.textMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }

                    // ---- Actions ----------------------------------------------
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    ) {
                        TextButton(
                            onClick = { showResetConfirmation = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text("Reset", color = colors.textMuted, fontSize = 12.5.sp, maxLines = 1)
                        }
                        Button(
                            onClick = {
                                val shouldEnable = if (enabledTouched) enabled else enabled || hasProviderConfiguration
                                store.isEnabled = shouldEnable
                                if (provider == "local") {
                                    store.provider = AiSettingsStore.PROVIDER_LOCAL
                                    store.model = LocalModelStore.MODEL_ID
                                    model = LocalModelStore.MODEL_ID
                                } else {
                                    store.provider = provider
                                    store.baseUrl = baseUrl.trim()
                                    store.model = model.trim()
                                    store.apiKey = apiKey
                                }
                                store.responseStreaming = responseStreaming
                                store.toolsEnabled = toolsEnabled
                                store.localSmsParsing = localSmsParsing
                                enabled = shouldEnable
                                savedSignature = listOf(
                                    shouldEnable,
                                    provider,
                                    baseUrl.trim(),
                                    model.trim(),
                                    apiKey,
                                    responseStreaming,
                                    toolsEnabled,
                                    localSmsParsing,
                                ).joinToString("|")
                                saved = true
                                resetNotice = false
                                onSaved()
                            },
                            enabled = hasChanges,
                            modifier = Modifier.height(38.dp),
                            shape = RoundedCornerShape(19.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.gold,
                                contentColor = colors.canvas,
                                disabledContainerColor = colors.cardRaised.copy(alpha = 0.7f),
                                disabledContentColor = colors.textFaint,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Save,
                                contentDescription = null,
                                tint = if (hasChanges) colors.canvas else colors.textFaint,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (!hasChanges && saved) "Saved" else "Save",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (showProviderSheet) {
            ModalBottomSheet(
                onDismissRequest = { showProviderSheet = false },
                sheetState = providerSheetState,
                containerColor = colors.cardRaised,
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 6.dp)
                            .size(width = 34.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(colors.textFaint.copy(alpha = 0.5f)),
                    )
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 18.dp),
                ) {
                    Text(
                        "Provider",
                        color = colors.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    val options = buildList {
                        add(Triple("local", "On-device", "Qwen3.5 0.8B · private, offline"))
                        addAll(providerPresets.map { Triple(it.id, it.label, it.baseUrl) })
                        add(Triple("custom", "Custom endpoint", "Any OpenAI-compatible base URL"))
                    }
                    options.forEach { (id, label, detail) ->
                        val selected = provider == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val preset = providerPresets.firstOrNull { it.id == id }
                                    val endpointChanged = preset != null && baseUrl != preset.baseUrl
                                    provider = id
                                    if (id == "local") {
                                        model = LocalModelStore.MODEL_ID
                                    } else if (preset != null) {
                                        baseUrl = preset.baseUrl
                                        if (endpointChanged) {
                                            model = ""
                                            availableModels = emptyList()
                                            modelLoadError = null
                                        }
                                    }
                                    modelMenuExpanded = false
                                    testResult = null
                                    saved = false
                                    showProviderSheet = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    label,
                                    color = if (selected) colors.gold else colors.textPrimary,
                                    fontSize = 15.sp,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    detail,
                                    color = colors.textMuted,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.gold,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showResetConfirmation) {
            AlertDialog(
                onDismissRequest = { showResetConfirmation = false },
                containerColor = colors.cardRaised,
                title = { Text("Reset agent configuration?", color = colors.textPrimary, fontSize = 17.sp) },
                text = {
                    Text(
                        "This clears the API key from the form and loads the default OpenAI endpoint. Save to apply the changes.",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val openAi = providerPresets.first()
                            enabled = false
                            enabledTouched = false
                            provider = openAi.id
                            baseUrl = openAi.baseUrl
                            model = ""
                            availableModels = emptyList()
                            modelLoadError = null
                            modelMenuExpanded = false
                            apiKey = ""
                            showKey = false
                            responseStreaming = true
                            toolsEnabled = true
                            localSmsParsing = true
                            testResult = null
                            saved = false
                            resetNotice = true
                            showResetConfirmation = false
                        },
                    ) { Text("Reset", color = colors.gold) }
                },
                dismissButton = {
                    TextButton(onClick = { showResetConfirmation = false }) {
                        Text("Cancel", color = colors.textMuted)
                    }
                },
            )
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.card.copy(alpha = 0.9f))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        colors.gold.copy(alpha = 0.05f),
                        Color.Transparent,
                        colors.secondary.copy(alpha = 0.03f),
                    ),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            ),
        content = content,
    )
}

@Composable
private fun IconBox(icon: ImageVector) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.gold.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = colors.gold, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FieldRow(
    icon: ImageVector,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(icon)
        Spacer(Modifier.width(13.dp))
        Text(
            label,
            color = colors.textMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.width(72.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            interactionSource = interactionSource,
            singleLine = true,
            textStyle = TextStyle(
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontFamily = Inter,
            ),
            cursorBrush = SolidColor(colors.gold),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = visualTransformation,
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            color = colors.textMuted,
                            fontSize = 14.sp,
                            fontFamily = Inter,
                        )
                    }
                    innerTextField()
                }
            },
        )
        trailing?.invoke()
    }
}

@Composable
private fun BehaviorRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(icon)
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = colors.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(8.dp))
        AgentToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AgentToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .size(40.dp, 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .size(36.dp, 20.dp)
                .background(if (checked) colors.gold else colors.cardRaised)
                .padding(2.dp),
            horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.canvas else colors.textMuted),
            )
        }
    }
}

@Composable
private fun LocalModelBlock(
    state: LocalModelStore.DownloadState,
    downloaded: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "${LocalModelStore.DISPLAY_NAME} · ${LocalModelStore.QUANT}",
            color = colors.textPrimary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            "About 508 MB. Stored on this phone and loaded only while in use.",
            color = colors.textMuted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )

        state.error?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = colors.expense, fontSize = 12.sp, lineHeight = 17.sp)
        }

        Spacer(Modifier.height(8.dp))
        when {
            downloaded -> {
                Text("Downloaded · ready offline", color = colors.income, fontSize = 12.5.sp)
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            testing = true
                            testResult = null
                            scope.launch {
                                val started = System.currentTimeMillis()
                                val sample = SmsMessage(
                                    address = "HDFCBK",
                                    body = "Rs.249.00 debited from A/c XX1234 on ${LocalDate.now()} to UPI/SWIGGY. Avl Bal Rs.12,345.00. -HDFC Bank",
                                    date = System.currentTimeMillis(),
                                )
                                val outcome = LocalSmsParser.parse(context, sample)
                                val secs = (System.currentTimeMillis() - started) / 1000f
                                testResult = when (outcome) {
                                    is LocalParseOutcome.Parsed -> {
                                        val tx = outcome.transaction
                                        val kind = if (tx.type == TransactionType.CREDIT) "CREDIT" else "DEBIT"
                                        "Parsed in ${"%.1f".format(secs)}s: $kind ₹${tx.amount} · ${tx.description} · ${tx.category.displayName} · ${tx.bankName}"
                                    }
                                    LocalParseOutcome.NotTransaction ->
                                        "Model said: not a transaction (${"%.1f".format(secs)}s)"
                                    is LocalParseOutcome.Failed ->
                                        "Could not parse (${outcome.reason})"
                                }
                                LocalLlmEngine.scheduleIdleUnload(120_000L)
                                testing = false
                            }
                        },
                        enabled = !testing,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                color = colors.gold,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text("Test parser", color = colors.gold, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text("Delete", color = colors.expense, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                }
                testResult?.let {
                    Text(it, color = colors.textSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }

            state.downloading -> {
                LinearProgress(state.progress)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Downloading ${(state.progress * 100).toInt()}% · ${state.downloadedBytes / (1024 * 1024)} MB",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                    )
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) { Text("Cancel", color = colors.textMuted, fontSize = 13.sp) }
                }
            }

            else -> {
                if (state.downloadedBytes > 0) {
                    LinearProgress(state.progress)
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                    ) {
                        Text(
                            if (state.downloadedBytes > 0) "Resume download" else "Download model",
                            color = colors.gold,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (state.downloadedBytes > 0) {
                        TextButton(
                            onClick = onDelete,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) { Text("Delete", color = colors.expense, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinearProgress(progress: Float) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.cardRaised.copy(alpha = 0.8f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.gold),
        )
    }
}
