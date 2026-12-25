package com.expensetracker.app.ui.feature.agent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.expensetracker.app.ai.AiClient
import com.expensetracker.app.ai.AiSettingsStore
import com.expensetracker.app.ai.ConnectionTestResult
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.sms.LocalParseOutcome
import com.expensetracker.app.sms.LocalSmsParser
import com.expensetracker.app.sms.SmsMessage
import com.expensetracker.app.sms.TransactionType
import java.time.LocalDate
import com.expensetracker.app.ui.theme.AppTheme
import kotlinx.coroutines.launch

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

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var provider by remember {
        val saved = store.provider
        mutableStateOf(
            when {
                saved == AiSettingsStore.PROVIDER_LOCAL -> "local"
                saved == "custom" -> "custom"
                providerPresets.any { it.id == saved } -> saved
                else -> "openai"
            },
        )
    }
    var baseUrl by remember { mutableStateOf(store.baseUrl) }
    var model by remember { mutableStateOf(store.model) }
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
    val downloadState by LocalModelStore.state.collectAsState()
    var localDownloaded by remember { mutableStateOf(LocalModelStore.isDownloaded(context)) }
    LaunchedEffect(downloadState.downloading, downloadState.progress) {
        localDownloaded = LocalModelStore.isDownloaded(context)
    }
    val hasProviderConfiguration = if (provider == "local") {
        localDownloaded
    } else {
        baseUrl.isNotBlank() && model.isNotBlank() &&
            (apiKey.isNotBlank() || provider == "ollama")
    }
    val configured = enabled && hasProviderConfiguration

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "Agent Configuration",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.canvas),
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.canvas.copy(alpha = 0.98f))
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Button(
                    onClick = {
                            val shouldEnable = if (enabledTouched) enabled else enabled || hasProviderConfiguration
                            store.isEnabled = shouldEnable
                            if (provider == "local") {
                                store.provider = AiSettingsStore.PROVIDER_LOCAL
                                store.model = LocalModelStore.MODEL_ID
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
                            saved = true
                            resetNotice = false
                            onSaved()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = colors.canvas,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Icon(
                        if (saved) Icons.Rounded.CheckCircle else Icons.Rounded.Save,
                        contentDescription = null,
                        tint = colors.canvas,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (saved) "Saved securely" else "Save configuration",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp,
                    )
                }
                TextButton(
                    onClick = { showResetConfirmation = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("Reset to factory defaults", color = colors.textMuted, fontSize = 12.5.sp)
                }
            }
        },
    ) { insets ->
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets),
            contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            
        ) {
            item {
                ConfigCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Enable AI Agent", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            StatusPill(
                                label = when {
                                    configured -> "Ready"
                                    enabled -> "Setup needed"
                                    else -> "Off"
                                },
                                active = configured,
                            )
                        }
                        AgentToggle(
                            checked = enabled,
                            onCheckedChange = {
                                enabled = it
                                enabledTouched = true
                                saved = false
                            },
                            large = true,
                        )
                    }
                }
            }

            item {
                ConfigCard {
                    ConfigSectionHeader("PROVIDER CONFIGURATION", Icons.Rounded.Hub)
                    Spacer(Modifier.height(16.dp))
                    FieldLabel("Quick Presets")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        providerPresets.forEach { preset ->
                            PresetChip(
                                label = preset.label,
                                selected = provider == preset.id,
                                onClick = {
                                    val endpointChanged = baseUrl != preset.baseUrl
                                    provider = preset.id
                                    baseUrl = preset.baseUrl
                                    if (endpointChanged) {
                                        model = ""
                                        availableModels = emptyList()
                                        modelLoadError = null
                                    }
                                    modelMenuExpanded = false
                                    testResult = null
                                    saved = false
                                },
                            )
                        }
                        PresetChip(
                            label = "Custom",
                            selected = provider == "custom",
                            onClick = { provider = "custom"; saved = false },
                        )
                        PresetChip(
                            label = "On-device",
                            selected = provider == "local",
                            onClick = {
                                provider = "local"
                                model = LocalModelStore.MODEL_ID
                                modelMenuExpanded = false
                                testResult = null
                                saved = false
                            },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    if (provider == "local") {
                        LocalModelSection(
                            state = downloadState,
                            downloaded = localDownloaded,
                            onDownload = { LocalModelStore.startDownload(context) },
                            onCancel = { LocalModelStore.cancel() },
                            onDelete = {
                                LocalModelStore.delete(context)
                                localDownloaded = false
                            },
                        )
                    } else {
                    FieldLabel("Base URL")
                    Spacer(Modifier.height(4.dp))
                    FieldHint("API endpoint for your provider, such as OpenAI or a local Ollama server.")
                    Spacer(Modifier.height(8.dp))
                    ConfigTextField(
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
                        icon = { Icon(Icons.Rounded.Dns, null, tint = colors.gold, modifier = Modifier.size(18.dp)) },
                        placeholder = "https://api.domain.com/v1/",
                        keyboardType = KeyboardType.Uri,
                    )
                    Spacer(Modifier.height(16.dp))
                    FieldLabel("API Key")
                    Spacer(Modifier.height(4.dp))
                    FieldHint("Required by most hosted providers; stored encrypted on this device.")
                    Spacer(Modifier.height(8.dp))
                    ConfigTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            availableModels = emptyList()
                            modelLoadError = null
                            modelMenuExpanded = false
                            saved = false
                            testResult = null
                        },
                        placeholder = "sk-...",
                        icon = { Icon(Icons.Rounded.Key, null, tint = colors.gold, modifier = Modifier.size(18.dp)) },
                        keyboardType = KeyboardType.Password,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailing = {
                            IconButton(onClick = { showKey = !showKey }, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showKey) "Hide API key" else "Show API key",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FieldLabel("Model Identifier")
                        TextButton(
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
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            if (loadingModels) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = colors.gold,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, null, tint = colors.gold, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (availableModels.isEmpty()) "Load models" else "Refresh",
                                color = colors.gold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.cardRaised.copy(alpha = 0.5f))
                                .clickable(
                                    enabled = availableModels.isNotEmpty(),
                                    role = Role.Button,
                                    onClick = { modelMenuExpanded = true },
                                )
                                .padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Icon(Icons.Rounded.Psychology, null, tint = colors.gold, modifier = Modifier.size(18.dp))
                            Text(
                                text = model.ifBlank {
                                    if (availableModels.isEmpty()) "Load models to choose" else "Select a model"
                                },
                                modifier = Modifier.weight(1f),
                                color = if (model.isBlank()) colors.textMuted else colors.textPrimary,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(Icons.Rounded.ArrowDropDown, null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = modelMenuExpanded,
                            onDismissRequest = { modelMenuExpanded = false },
                        ) {
                            availableModels.forEach { modelId ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            modelId,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontFamily = FontFamily.Monospace,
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
                    Spacer(Modifier.height(6.dp))
                    when {
                        modelLoadError != null -> Text(
                            modelLoadError.orEmpty(),
                            color = colors.expense,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                        availableModels.isNotEmpty() -> FieldHint("${availableModels.size} models available. Tap to select one.")
                        else -> FieldHint("Fetch the available models from this provider.")
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ConnectionStatus(result = testResult, testing = testing, modifier = Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.gold.copy(alpha = 0.12f))
                                .clickable(enabled = !testing && model.isNotBlank()) {
                                    testing = true
                                    testResult = null
                                    scope.launch {
                                        testResult = client.testConnection(baseUrl, model, apiKey)
                                        testing = false
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (testing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = colors.gold,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, null, tint = colors.gold, modifier = Modifier.size(15.dp))
                            }
                            Text(if (testing) "Testing…" else "Test Ping", color = colors.gold, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    }
                }
            }

            item {
                ConfigCard {
                    ConfigSectionHeader("RUNTIME PARAMETERS", Icons.Rounded.Tune)
                    Spacer(Modifier.height(10.dp))
                    ConfigSwitchRow(
                        title = "Response Streaming",
                        subtitle = "Shows each response as it arrives.",
                        checked = responseStreaming,
                        onCheckedChange = { responseStreaming = it; saved = false },
                    )
                    ConfigDivider()
                    ConfigSwitchRow(
                        title = "Tools & Function Calling",
                        subtitle = "Can read, edit, and delete ledger entries.",
                        checked = toolsEnabled,
                        onCheckedChange = { toolsEnabled = it; saved = false },
                    )
                    ConfigDivider()
                    ConfigSwitchRow(
                        title = "On-device SMS parsing",
                        subtitle = "Qwen3.5 0.8B reads bank SMS locally; regex is the fallback.",
                        checked = localSmsParsing,
                        onCheckedChange = { localSmsParsing = it; saved = false },
                    )
                }
            }

            if (resetNotice) {
                item {
                    Text(
                        "Factory defaults loaded. Save configuration to apply them.",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }

    if (showResetConfirmation) {
        AlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text("Reset agent configuration?") },
            text = { Text("This clears the API key from the form and loads the default OpenAI endpoint. Save to apply the changes.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val openAi = providerPresets.first()
                        enabled = false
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
            containerColor = colors.card,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textMuted,
        )
    }
}

@Composable
private fun ConfigCard(content: @Composable () -> Unit) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.card.copy(alpha = 0.42f))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        content()
    }
}

@Composable
private fun ConfigSectionHeader(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
        Icon(icon, null, tint = colors.gold.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun StatusPill(label: String, active: Boolean) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) colors.washSage else colors.cardRaised.copy(alpha = 0.6f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (active) colors.secondary else colors.textMuted))
        Text(label, color = if (active) colors.secondary else colors.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.gold.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) Box(Modifier.size(5.dp).clip(CircleShape).background(colors.gold))
        Text(label, color = if (selected) colors.gold else colors.textMuted, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun FieldLabel(label: String) {
    Text(label, color = AppTheme.colors.textMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun FieldHint(text: String) {
    Text(text, color = AppTheme.colors.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
}

@Composable
private fun ConfigTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = AppTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val fieldShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(fieldShape)
            .background(if (isFocused) colors.cardRaised.copy(alpha = 0.9f) else colors.cardRaised.copy(alpha = 0.5f))
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        icon?.invoke()
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            interactionSource = interactionSource,
            singleLine = true,
            textStyle = TextStyle(
                color = colors.textPrimary,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
            ),
            cursorBrush = SolidColor(colors.gold),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = visualTransformation,
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) Text(placeholder, color = colors.textMuted.copy(alpha = 0.55f), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    innerTextField()
                }
            },
        )
        trailing?.invoke()
    }
}

@Composable
private fun ConnectionStatus(result: ConnectionTestResult?, testing: Boolean, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val tint = when {
        testing -> colors.textMuted
        result?.connected == true -> colors.secondary
        result != null -> colors.expense
        else -> colors.textMuted
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier,
    ) {
        Icon(
            when {
                result?.connected == false -> Icons.Rounded.Warning
                result?.connected == true -> Icons.Rounded.CheckCircle
                else -> Icons.Rounded.Info
            },
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            when {
                testing -> "Checking connection…"
                result != null -> result.message
                else -> "Not tested"
            },
            color = tint,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LocalModelSection(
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
    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        FieldLabel("Local Model")
        Spacer(Modifier.height(6.dp))
        Text(
            "${LocalModelStore.DISPLAY_NAME} · ${LocalModelStore.QUANT}",
            color = colors.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "About 508 MB. Stored on this phone and loaded only while it is parsing or chatting.",
            color = colors.textMuted,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        if (state.error != null) {
            Spacer(Modifier.height(6.dp))
            Text(state.error, color = colors.expense, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.height(12.dp))
        when {
            downloaded -> {
                Text(
                    "Downloaded · ready offline",
                    color = colors.income,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                color = colors.gold,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text("Test parser", color = colors.gold, fontSize = 12.5.sp, maxLines = 1)
                        }
                    }
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Delete", color = colors.expense, fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                    }
                }
                if (testResult != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        testResult.orEmpty(),
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }

            state.downloading -> {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = colors.gold,
                    trackColor = colors.card,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Cancel", color = colors.textMuted, fontSize = 12.sp)
                    }
                }
            }

            else -> {
                if (state.downloadedBytes > 0) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = colors.gold,
                        trackColor = colors.card,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Button(
                        onClick = onDownload,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.gold,
                            contentColor = colors.canvas,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            if (state.downloadedBytes > 0) "Resume download" else "Download model",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (state.downloadedBytes > 0) {
                        TextButton(
                            onClick = onDelete,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text("Delete", color = colors.expense, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Normal)
            if (subtitle.isNotEmpty()) Text(subtitle, color = colors.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        AgentToggle(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun AgentToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    large: Boolean = false,
) {
    val colors = AppTheme.colors
    val width = if (large) 40.dp else 34.dp
    val height = if (large) 20.dp else 18.dp
    val thumb = if (large) 14.dp else 12.dp
    Box(
        modifier = Modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .size(if (large) 48.dp else 44.dp, 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .size(width, height)
                .background(if (checked) colors.gold.copy(alpha = 0.26f) else colors.cardRaised.copy(alpha = 0.8f))
                .padding(3.dp),
            horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(thumb)
                    .clip(CircleShape)
                    .background(if (checked) colors.gold else colors.textFaint),
            )
        }
    }
}

@Composable
private fun ConfigDivider() {
    Spacer(Modifier.height(10.dp))
}
