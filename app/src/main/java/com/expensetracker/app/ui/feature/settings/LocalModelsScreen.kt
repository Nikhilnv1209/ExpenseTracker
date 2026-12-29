package com.expensetracker.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.expensetracker.app.ai.AiSettingsStore
import com.expensetracker.app.ai.LocalLlmEngine
import com.expensetracker.app.ai.LocalModel
import com.expensetracker.app.ai.LocalModelStore
import com.expensetracker.app.ai.VoiceModelStore
import com.expensetracker.app.sms.LocalParseOutcome
import com.expensetracker.app.sms.LocalSmsParser
import com.expensetracker.app.sms.SmsMessage
import com.expensetracker.app.sms.TransactionType
import com.expensetracker.app.ui.theme.AppTheme
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalModelsScreen(
    onBack: () -> Unit,
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AiSettingsStore(context) }
    val states by LocalModelStore.states.collectAsState()
    val voiceStates by VoiceModelStore.states.collectAsState()
    var parseSms by remember { mutableStateOf(store.localSmsParsing) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<LocalModel?>(null) }
    var pendingDeleteVoice by remember { mutableStateOf<VoiceModelStore.VoiceModel?>(null) }
    var pendingDeleteFile by remember { mutableStateOf<LocalModelStore.StoredModel?>(null) }
    var storedFiles by remember { mutableStateOf(LocalModelStore.storedModels(context)) }
    LaunchedEffect(states, voiceStates) { storedFiles = LocalModelStore.storedModels(context) }
    val anyDownloaded = LocalModelStore.parserModel(context) != null
    val qwenDownloaded = LocalModelStore.isDownloaded(context, LocalModelStore.QWEN35)
    val voiceDownloaded = VoiceModelStore.models.count { VoiceModelStore.isDownloaded(context, it) }
    val totalModels = 1 + VoiceModelStore.models.size
    val downloadedModels = (if (qwenDownloaded) 1 else 0) + voiceDownloaded
    val missingModels = totalModels - downloadedModels

    Scaffold(
        containerColor = colors.canvas,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Local models",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                    )
                },
                navigationIcon = {
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable {
                                onBack()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.gold,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.canvas),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.card.copy(alpha = 0.42f))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "On-device models",
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    if (missingModels == 0) "All $totalModels models downloaded · ready offline"
                    else "$downloadedModels of $totalModels downloaded",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                if (missingModels > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                if (!qwenDownloaded) LocalModelStore.startDownload(context, LocalModelStore.QWEN35)
                                VoiceModelStore.models.forEach { m ->
                                    if (!VoiceModelStore.isDownloaded(context, m)) {
                                        VoiceModelStore.startDownload(context, m)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.gold,
                                contentColor = colors.canvas,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text("Download all", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        Text(
                            "${VoiceModelStore.models.sumOf { it.approxDownloadMb } + 464} MB total",
                            color = colors.textMuted,
                            fontSize = 11.5.sp,
                        )
                    }
                }
            }

            Text(
                "SMS & chat",
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )

            LocalModelStore.models.forEach { model ->
                ModelCard(
                    model = model,
                    state = states[model.id] ?: LocalModelStore.DownloadState(),
                    downloaded = LocalModelStore.isDownloaded(context, model),
                    onDownload = { LocalModelStore.startDownload(context, model) },
                    onCancel = { LocalModelStore.cancel(model) },
                    onDelete = { pendingDelete = model },
                )
            }

            Text(
                "Voice input & output",
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )

            VoiceModelStore.models.forEach { model ->
                VoiceModelCard(
                    model = model,
                    state = voiceStates[model.id] ?: VoiceModelStore.DownloadState(),
                    downloaded = VoiceModelStore.isDownloaded(context, model),
                    onDownload = { VoiceModelStore.startDownload(context, model) },
                    onCancel = { VoiceModelStore.cancel(model) },
                    onDelete = { pendingDeleteVoice = model },
                )
            }

            val extraStored = storedFiles.filter { it.fileName != LocalModelStore.QWEN35.fileName }
            if (extraStored.isNotEmpty()) {
                Text(
                    "Other files",
                    color = colors.textPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                extraStored.forEach { file ->
                    StoredModelRow(
                        file = file,
                        onDelete = { pendingDeleteFile = file },
                    )
                }
            }

            if (anyDownloaded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.card.copy(alpha = 0.42f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Test parser",
                                color = colors.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Uses ${LocalModelStore.parserModel(context)?.displayName ?: "local model"} on one sample SMS",
                                color = colors.textMuted,
                                fontSize = 12.sp,
                            )
                        }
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
                                    modifier = Modifier.size(15.dp),
                                    color = colors.gold,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text("Run", color = colors.gold, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    testResult?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            it,
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.card.copy(alpha = 0.42f))
                    .toggleable(
                        value = parseSms,
                        role = Role.Switch,
                        onValueChange = {
                            parseSms = it
                            store.localSmsParsing = it
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Parse bank SMS on-device",
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Local model first · regex fallback only if the model fails",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.size(10.dp))
                SlimSwitch(checked = parseSms, onCheckedChange = {
                    parseSms = it
                    store.localSmsParsing = it
                })
            }

            Text(
                "Models are stored only on this phone and loaded only while parsing or chatting. The first request loads the file; later requests are faster.",
                color = colors.textMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    pendingDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = colors.cardRaised,
            title = { Text("Delete ${model.displayName}?", color = colors.textPrimary, fontSize = 17.sp) },
            text = {
                Text(
                    "The ${model.expectedBytes / (1024 * 1024)} MB model file will be removed from this phone. You can download it again later.",
                    color = colors.textMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    LocalLlmEngine.unloadAsync()
                    LocalModelStore.delete(context, model)
                    storedFiles = LocalModelStore.storedModels(context)
                    testResult = null
                }) { Text("Delete", color = colors.expense, fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = colors.textMuted, fontSize = 13.sp)
                }
            },
        )
    }

    pendingDeleteVoice?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDeleteVoice = null },
            containerColor = colors.cardRaised,
            title = { Text("Delete ${model.displayName}?", color = colors.textPrimary, fontSize = 17.sp) },
            text = {
                Text(
                    "The downloaded files (~${model.approxDownloadMb} MB) will be removed from this phone. You can download them again later.",
                    color = colors.textMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteVoice = null
                    VoiceModelStore.delete(context, model)
                }) { Text("Delete", color = colors.expense, fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteVoice = null }) {
                    Text("Cancel", color = colors.textMuted, fontSize = 13.sp)
                }
            },
        )
    }

    pendingDeleteFile?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFile = null },
            containerColor = colors.cardRaised,
            title = { Text("Delete ${file.fileName}?", color = colors.textPrimary, fontSize = 17.sp) },
            text = {
                Text(
                    "The ${file.sizeBytes / (1024 * 1024)} MB model file will be removed from this phone.",
                    color = colors.textMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteFile = null
                    LocalLlmEngine.unloadAsync()
                    LocalModelStore.deleteStored(context, file.fileName)
                    storedFiles = LocalModelStore.storedModels(context)
                    testResult = null
                }) { Text("Delete", color = colors.expense, fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFile = null }) {
                    Text("Cancel", color = colors.textMuted, fontSize = 13.sp)
                }
            },
        )
    }
}

@Composable
private fun StoredModelRow(
    file: LocalModelStore.StoredModel,
    onDelete: () -> Unit,
) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.card.copy(alpha = 0.42f))
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                file.displayName,
                color = colors.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "${file.sizeBytes / (1024 * 1024)} MB · ${file.fileName}",
                color = colors.textMuted,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = onDelete,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text("Delete", color = colors.expense, fontSize = 13.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ModelCard(
    model: LocalModel,
    state: LocalModelStore.DownloadState,
    downloaded: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card.copy(alpha = 0.42f))
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${model.displayName} · ${model.quant}",
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${model.role} · ${model.expectedBytes / (1024 * 1024)} MB",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
            if (downloaded) {
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Delete", color = colors.expense, fontSize = 13.sp, maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        val errorText = state.error
        when {
            downloaded -> {
                Text("Downloaded · ready offline", color = colors.income, fontSize = 12.5.sp)
            }
            state.downloading -> {
                LinearProgress(state.progress)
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
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text("Cancel", color = colors.textMuted, fontSize = 13.sp)
                    }
                }
            }
            else -> {
                if (state.downloadedBytes > 0) {
                    LinearProgress(state.progress)
                    Spacer(Modifier.height(8.dp))
                }
                if (errorText != null) {
                    Text(errorText, color = colors.expense, fontSize = 12.sp, lineHeight = 17.sp)
                    Spacer(Modifier.height(6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Button(
                        onClick = onDownload,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.gold,
                            contentColor = colors.canvas,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            if (state.downloadedBytes > 0) "Resume download" else "Download",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (state.downloadedBytes > 0) {
                        TextButton(
                            onClick = onDelete,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text("Delete", color = colors.expense, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceModelCard(
    model: VoiceModelStore.VoiceModel,
    state: VoiceModelStore.DownloadState,
    downloaded: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card.copy(alpha = 0.42f))
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    model.displayName,
                    color = colors.textPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${model.detail} · ~${model.approxDownloadMb} MB",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
            if (downloaded) {
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Delete", color = colors.expense, fontSize = 13.sp, maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        when {
            downloaded -> {
                Text("Downloaded · ready offline", color = colors.income, fontSize = 12.5.sp)
            }
            state.downloading -> {
                LinearProgress(state.progress)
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
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text("Cancel", color = colors.textMuted, fontSize = 13.sp)
                    }
                }
            }
            state.extracting -> {
                LinearProgress(state.progress)
                Spacer(Modifier.height(8.dp))
                Text("Extracting…", color = colors.textMuted, fontSize = 12.sp)
            }
            else -> {
                if (state.downloadedBytes > 0) {
                    LinearProgress(state.progress)
                    Spacer(Modifier.height(8.dp))
                }
                val errorText = state.error
                if (errorText != null) {
                    Text(errorText, color = colors.expense, fontSize = 12.sp, lineHeight = 17.sp)
                    Spacer(Modifier.height(6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Button(
                        onClick = onDownload,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.gold,
                            contentColor = colors.canvas,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            if (state.downloadedBytes > 0) "Resume download" else "Download",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (state.downloadedBytes > 0) {
                        TextButton(
                            onClick = onDelete,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text("Delete", color = colors.expense, fontSize = 13.sp)
                        }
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

@Composable
private fun SlimSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .size(44.dp, 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .size(34.dp, 18.dp)
                .background(if (checked) colors.gold else colors.cardRaised.copy(alpha = 0.8f))
                .padding(3.dp),
            horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.canvas else colors.textFaint),
            )
        }
    }
}
