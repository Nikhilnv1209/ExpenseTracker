package com.expensetracker.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import com.expensetracker.app.ai.LocalModelStore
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
    val state by LocalModelStore.state.collectAsState()
    val downloaded = LocalModelStore.isDownloaded(context)
    var parseSms by remember { mutableStateOf(store.localSmsParsing) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val isDone = downloaded || (state.progress >= 1f && state.downloadedBytes >= LocalModelStore.EXPECTED_BYTES)

    Scaffold(
        containerColor = colors.canvas,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Local Models",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.gold,
                            modifier = Modifier.size(20.dp),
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
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))

            Text(
                "ON-DEVICE MODEL",
                color = colors.textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.4.sp,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.card.copy(alpha = 0.42f))
                    .padding(18.dp),
            ) {
                Text(
                    "${LocalModelStore.DISPLAY_NAME} · ${LocalModelStore.QUANT}",
                    color = colors.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "About 508 MB. Stored only on this phone. It loads when a request needs it and is released after two minutes of inactivity.",
                    color = colors.textMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                Spacer(Modifier.height(12.dp))

                val errorText = state.error
                if (errorText != null) {
                    Text(
                        errorText,
                        color = colors.expense,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                }

                when {
                    isDone -> {
                        Text(
                            "Downloaded · ready offline",
                            color = colors.income,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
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
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.gold,
                                    contentColor = colors.canvas,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                if (testing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = colors.canvas,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    Text("Testing…", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                } else {
                                    Text("Test parser", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            TextButton(
                                onClick = { confirmDelete = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text("Delete", color = colors.expense, fontSize = 12.sp)
                            }
                        }
                        if (testResult != null) {
                            Spacer(Modifier.height(8.dp))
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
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
                                onClick = { LocalModelStore.cancel() },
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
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
                                onClick = { LocalModelStore.startDownload(context) },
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
                                    onClick = { LocalModelStore.delete(context) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("Delete", color = colors.expense, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.card.copy(alpha = 0.42f))
                    .clickable { 
                        parseSms = !parseSms
                        store.localSmsParsing = parseSms
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Parse bank SMS on-device",
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Normal,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Uses the local model first; the regex parser is the fallback if the model isn't downloaded or fails.",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.size(10.dp))
                SlimSwitch(
                    checked = parseSms,
                    onCheckedChange = {
                        parseSms = it
                        store.localSmsParsing = it
                    },
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "When the model isn't downloaded, or the on-device parse fails, ExpenseTracker falls back to the built-in regex parser. No SMS text leaves this phone.",
                color = colors.textMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.cardRaised,
            title = { Text("Delete local model?", color = colors.textPrimary, fontSize = 17.sp) },
            text = {
                Text(
                    "The 508 MB model file will be removed from this phone. You can download it again later.",
                    color = colors.textMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    LocalLlmEngine.unloadAsync()
                    LocalModelStore.delete(context)
                    testResult = null
                }) { Text("Delete", color = colors.expense, fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = colors.textMuted, fontSize = 13.sp)
                }
            },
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
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .size(46.dp, 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .size(34.dp, 18.dp)
                .background(if (checked) colors.gold.copy(alpha = 0.26f) else colors.cardRaised.copy(alpha = 0.8f))
                .padding(3.dp),
            horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.gold else colors.textFaint),
            )
        }
    }
}
