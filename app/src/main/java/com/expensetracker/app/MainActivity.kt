package com.expensetracker.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.expensetracker.app.ui.components.AppBottomBar
import com.expensetracker.app.ui.feature.agent.AgentChatScreen
import com.expensetracker.app.ui.feature.agent.AiAgentSettingsScreen
import com.expensetracker.app.ui.feature.accounts.AccountsScreen
import com.expensetracker.app.ui.feature.aliases.AliasesScreen
import com.expensetracker.app.ui.feature.categoryrules.CategoryRulesScreen
import com.expensetracker.app.ui.feature.detail.TransactionDetailScreen
import com.expensetracker.app.ui.feature.excluded.ExcludedTransactionsScreen
import com.expensetracker.app.ui.feature.home.HomeScreen
import com.expensetracker.app.ui.feature.profile.ProfileScreen
import com.expensetracker.app.ui.feature.home.currencies
import com.expensetracker.app.ui.feature.ignored.IgnoredSendersScreen
import com.expensetracker.app.ui.feature.settings.SettingsScreen
import com.expensetracker.app.ui.feature.transactionlist.TransactionListScreen
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import com.expensetracker.app.notification.TransactionNotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

private const val ANIM_DURATION = 350

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val pendingTransactionId = mutableStateOf<Long?>(null)
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onStart() {
        super.onStart()
        com.expensetracker.app.ai.AgentSessionPolicy.onAppForeground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingTransactionId.value = intent.notificationTransactionId()
        requestNotificationPermissionIfNeeded()
        enableEdgeToEdge()
        setContent {
            ExpenseTrackerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val navController = rememberNavController()
                    var selectedCurrency by remember { mutableStateOf(currencies[1]) }
                    var settingsSheetOpen by remember { mutableStateOf(false) }
                    var agentSheetOpen by remember { mutableStateOf(false) }
                    var aiSettingsVersion by remember { mutableStateOf(0) }
                    var addTransactionRequest by remember { mutableStateOf(0) }
                    val pendingId = pendingTransactionId.value
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route
                    val hazeState = remember { HazeState() }
                    dev.chrisbanes.haze.HazeFeatureFlags.isPlatformBackdropEnabled = true
                    Box(modifier = Modifier.fillMaxSize()) {
                    LaunchedEffect(pendingId, currentRoute) {
                        if (pendingId != null && currentRoute != null && currentRoute != "home") {
                            navController.navigate("home") {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    }
                    NavHost(
                        navController = navController,
                        startDestination = "home",
                        modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                        enterTransition = {
                            slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.Start,
                                animationSpec = tween(ANIM_DURATION),
                            )
                        },
                        exitTransition = {
                            slideOutOfContainer(
                                AnimatedContentTransitionScope.SlideDirection.Start,
                                animationSpec = tween(ANIM_DURATION),
                            )
                        },
                        popEnterTransition = {
                            slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(ANIM_DURATION),
                            )
                        },
                        popExitTransition = {
                            slideOutOfContainer(
                                AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(ANIM_DURATION),
                            )
                        },
                    ) {
                        composable("home") {
                            HomeScreen(
                                onSeeAll = { navController.navigate("transactions") },
                                onOpenProfile = { navController.navigate("profile") },
                                selectedCurrency = selectedCurrency,
                                pendingTransactionId = pendingId,
                                onTransactionHandled = { pendingTransactionId.value = null },
                                addTransactionRequest = addTransactionRequest,
                                onAddTransactionHandled = { addTransactionRequest = 0 },
                                onOpenTransaction = { id ->
                                    navController.navigate("transaction_detail/$id")
                                },
                            )
                        }
                        composable("profile") {
                            ProfileScreen(
                                onOpenSettings = { navController.navigate("settings") },
                                onManageAccounts = { navController.navigate("accounts") },
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                onBack = { navController.popBackStack() },
                                onSheetOpenChange = { settingsSheetOpen = it },
                                selectedCurrency = selectedCurrency,
                                onSelectCurrency = { selectedCurrency = it },
                                onViewExcluded = { navController.navigate("excluded") },
                                onManageAliases = { navController.navigate("aliases") },
                                onManageAccounts = { navController.navigate("accounts") },
                                onIgnoredSenders = { navController.navigate("ignored") },
                                onCategoryRules = { navController.navigate("category_rules") },
                                onReminders = { navController.navigate("reminders") },
                                onOpenAgent = { navController.navigate("agent") },
                                onOpenLocalModels = { navController.navigate("local_models") },
                            )
                        }
                        composable("transactions") {
                            TransactionListScreen(
                                currency = selectedCurrency,
                                onOpenTransaction = { id ->
                                    navController.navigate("transaction_detail/$id")
                                },
                            )
                        }
                        composable("excluded") {
                            ExcludedTransactionsScreen(onBack = { navController.popBackStack() })
                        }
                        composable("aliases") {
                            AliasesScreen(onBack = { navController.popBackStack() })
                        }
                        composable("accounts") {
                            AccountsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenTransaction = { id ->
                                    navController.navigate("transaction_detail/$id")
                                },
                            )
                        }
                        composable("ignored") {
                            IgnoredSendersScreen(onBack = { navController.popBackStack() })
                        }
                        composable("category_rules") {
                            CategoryRulesScreen(onBack = { navController.popBackStack() })
                        }
                        composable("reminders") {
                            com.expensetracker.app.ui.feature.reminders.RemindersScreen(onBack = { navController.popBackStack() })
                        }
                        composable("agent") {
                            AgentChatScreen(
                                onBack = { navController.popBackStack() },
                                onOpenSettings = { navController.navigate("agent_settings") },
                                settingsVersion = aiSettingsVersion,
                                onSheetOpenChange = { agentSheetOpen = it },
                            )
                        }
                        composable("agent_settings") {
                            AiAgentSettingsScreen(
                                onBack = { navController.popBackStack() },
                                onSaved = {
                                    aiSettingsVersion++
                                    navController.popBackStack("agent", inclusive = false)
                                },
                            )
                        }
                        composable("local_models") {
                            com.expensetracker.app.ui.feature.settings.LocalModelsScreen(
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable("transaction_detail/{id}") { entry ->
                            val id = entry.arguments?.getString("id")?.toLongOrNull() ?: -1L
                            TransactionDetailScreen(
                                transactionId = id,
                                currency = selectedCurrency,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }

                    val tabRoutes = setOf("home", "transactions", "agent", "settings")
                    // The chat owns the whole screen: no tab bar while talking to the agent.
                    if (currentRoute in tabRoutes && currentRoute != "agent" &&
                        !settingsSheetOpen && !agentSheetOpen
                    ) {
                        AppBottomBar(
                            currentRoute = currentRoute,
                            onNavigate = { route ->
                                if (route != currentRoute) {
                                    navController.navigate(route) {
                                        popUpTo("home") { inclusive = route == "home" }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onAddClick = {
                                addTransactionRequest++
                                if (currentRoute != "home") {
                                    navController.navigate("home") {
                                        popUpTo("home") { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(2f),
                            hazeState = hazeState,
                        )
                    }
                }
            }
        }
    }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.notificationTransactionId()?.let { pendingTransactionId.value = it }
    }

    private fun Intent.notificationTransactionId(): Long? {
        val id = getLongExtra(TransactionNotificationHelper.EXTRA_TRANSACTION_ID, -1L)
        return id.takeIf { it >= 0L }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
