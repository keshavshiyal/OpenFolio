package com.openfolio.feature.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.activity.ActivityViewModel
import com.openfolio.feature.assets.AssetDetailViewModel
import com.openfolio.feature.assets.AssetsViewModel
import com.openfolio.feature.home.HomeViewModel
import com.openfolio.feature.inbox.InboxViewModel
import com.openfolio.feature.review.ReviewViewModel
import com.openfolio.feature.screens.ActivityScreen
import com.openfolio.feature.screens.AssetDetailScreen
import com.openfolio.feature.screens.AssetsScreen
import com.openfolio.feature.screens.HelpScreen
import com.openfolio.feature.screens.HomeScreen
import com.openfolio.feature.screens.InboxScreen
import com.openfolio.feature.screens.ReviewScreen
import com.openfolio.feature.screens.SettingsScreen
import com.openfolio.feature.settings.SettingsViewModel

@Composable
fun OpenFolioApp() {
    val navController = rememberNavController()
    val chromeViewModel: NavigationChromeViewModel = hiltViewModel()
    val pendingInboxCount by chromeViewModel.pendingInboxCount.collectAsStateWithLifecycle()
    val compactMode by chromeViewModel.compactMode.collectAsStateWithLifecycle()

    val colors = LocalOpenFolioColors.current
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showNavigationChrome = currentRoute != OpenFolioRoutes.REVIEW_ROUTE &&
        currentRoute?.startsWith("review/") != true &&
        currentRoute != OpenFolioRoutes.ASSET_DETAIL_ROUTE &&
        currentRoute?.startsWith("asset_detail") != true &&
        currentRoute != OpenFolioRoutes.HELP_ROUTE

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp && showNavigationChrome

        val navigateToDestination: (AppDestination) -> Unit = { destination ->
            if (currentRoute != destination.route) {
                navController.navigate(destination.route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        inclusive = false
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            } else {
                navController.popBackStack(destination.route, inclusive = false)
            }
        }

        Scaffold(
            containerColor = colors.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showNavigationChrome && !useNavRail) {
                    NavigationBar(
                        modifier = Modifier.drawBehind {
                            drawLine(
                                color = colors.border,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx(),
                            )
                        },
                        containerColor = colors.surface,
                        contentColor = colors.content,
                        tonalElevation = 0.dp,
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentRoute == destination.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToDestination(destination) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colors.brand,
                                    selectedTextColor = colors.brand,
                                    unselectedIconColor = colors.muted,
                                    unselectedTextColor = colors.muted,
                                    indicatorColor = colors.brandSubtle,
                                ),
                                icon = {
                                    DestinationNavIcon(
                                        destination = destination,
                                        selected = selected,
                                        pendingInboxCount = pendingInboxCount,
                                    )
                                },
                                label = {
                                    Text(
                                        text = destination.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = colors.surface,
                        contentColor = colors.content,
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        AppDestination.entries.forEach { destination ->
                            val selected = currentRoute == destination.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToDestination(destination) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colors.brand,
                                    selectedTextColor = colors.brand,
                                    unselectedIconColor = colors.muted,
                                    unselectedTextColor = colors.muted,
                                    indicatorColor = colors.brandSubtle,
                                ),
                                icon = {
                                    DestinationNavIcon(
                                        destination = destination,
                                        selected = selected,
                                        pendingInboxCount = pendingInboxCount,
                                    )
                                },
                                label = {
                                    Text(
                                        text = destination.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                    )
                                },
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(colors.border),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = AppDestination.Home.route,
                        modifier = if (
                            currentRoute == OpenFolioRoutes.REVIEW_ROUTE ||
                            currentRoute?.startsWith("review/") == true
                        ) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .widthIn(max = 840.dp)
                                .fillMaxSize()
                        },
                    ) {
                        composable(AppDestination.Home.route) {
                            val homeViewModel: HomeViewModel = hiltViewModel()
                            HomeScreen(
                                viewModel = homeViewModel,
                                onImportSuccess = { navigateToDestination(AppDestination.Inbox) },
                                onSettings = { navigateToDestination(AppDestination.Settings) },
                                onOpenInbox = { navigateToDestination(AppDestination.Inbox) },
                                onViewAllAssets = { navigateToDestination(AppDestination.Assets) },
                                onViewAllActivity = { navigateToDestination(AppDestination.Activity) },
                                onAssetClick = { assetId ->
                                    navController.navigate(OpenFolioRoutes.assetDetail(assetId))
                                },
                                onOpenDocumentPage = { documentId, page ->
                                    navController.navigate(OpenFolioRoutes.review(documentId, page))
                                },
                                compactMode = compactMode,
                            )
                        }
                        composable(AppDestination.Assets.route) {
                            val assetsViewModel: AssetsViewModel = hiltViewModel()
                            AssetsScreen(
                                viewModel = assetsViewModel,
                                onAssetClick = { assetId ->
                                    navController.navigate(OpenFolioRoutes.assetDetail(assetId))
                                },
                                onImportClick = { navigateToDestination(AppDestination.Inbox) },
                                onOpenDocumentPage = { documentId, page ->
                                    navController.navigate(OpenFolioRoutes.review(documentId, page))
                                },
                                compactMode = compactMode,
                            )
                        }
                        composable(
                            route = OpenFolioRoutes.ASSET_DETAIL_ROUTE,
                            arguments = listOf(navArgument("assetId") { type = NavType.StringType }),
                        ) { entry ->
                            val assetDetailViewModel: AssetDetailViewModel = hiltViewModel()
                            val assetId = entry.arguments?.getString("assetId").orEmpty()
                            LaunchedEffect(assetId) {
                                assetDetailViewModel.loadAsset(assetId)
                            }
                            AssetDetailScreen(
                                viewModel = assetDetailViewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDocumentPage = { documentId, page ->
                                    navController.navigate(OpenFolioRoutes.review(documentId, page))
                                },
                            )
                        }
                        composable(AppDestination.Activity.route) {
                            val activityViewModel: ActivityViewModel = hiltViewModel()
                            ActivityScreen(
                                viewModel = activityViewModel,
                                onNavigateToInbox = { navigateToDestination(AppDestination.Inbox) },
                                onNavigateToAsset = { assetId ->
                                    navController.navigate(OpenFolioRoutes.assetDetail(assetId))
                                },
                                onOpenDocumentPage = { documentId, page ->
                                    navController.navigate(OpenFolioRoutes.review(documentId, page))
                                },
                                compactMode = compactMode,
                            )
                        }
                        composable(AppDestination.Inbox.route) {
                            val inboxViewModel: InboxViewModel = hiltViewModel()
                            InboxScreen(
                                viewModel = inboxViewModel,
                                onDocumentClick = { documentId ->
                                    navController.navigate(OpenFolioRoutes.review(documentId))
                                },
                                onProcessWithAiClick = { documentId ->
                                    navController.navigate(OpenFolioRoutes.review(documentId))
                                },
                                onAssetClick = { assetId ->
                                    navController.navigate(OpenFolioRoutes.assetDetail(assetId))
                                },
                                compactMode = compactMode,
                            )
                        }
                        composable(
                            route = OpenFolioRoutes.REVIEW_ROUTE,
                            arguments = listOf(
                                navArgument("documentId") { type = NavType.StringType },
                                navArgument("page") {
                                    type = NavType.IntType
                                    defaultValue = 0
                                    nullable = false
                                },
                            ),
                        ) { entry ->
                            val reviewViewModel: ReviewViewModel = hiltViewModel()
                            val documentId = entry.arguments?.getString("documentId").orEmpty()
                            val initialPage = entry.arguments?.getInt("page")?.takeIf { it > 0 }
                            val reviewUiState by reviewViewModel.uiState.collectAsStateWithLifecycle()
                            val reviewDrafts by reviewViewModel.drafts.collectAsStateWithLifecycle()
                            val reviewDraftReviewItems by reviewViewModel.draftReviewItems.collectAsStateWithLifecycle()
                            val committedTransactions by reviewViewModel.committedTransactions.collectAsStateWithLifecycle()
                            val structuredHeaders by reviewViewModel.structuredHeaders.collectAsStateWithLifecycle()
                            val reviewActionState by reviewViewModel.actionState.collectAsStateWithLifecycle()
                            val reviewErrorMessage by reviewViewModel.errorMessage.collectAsStateWithLifecycle()
                            val reviewBatchBannerMessage by reviewViewModel.batchBannerMessage.collectAsStateWithLifecycle()
                            val isPasswordProtected by reviewViewModel.isPasswordProtected.collectAsStateWithLifecycle()
                            val passwordError by reviewViewModel.passwordError.collectAsStateWithLifecycle()
                            val unlockedPassword by reviewViewModel.unlockedPassword.collectAsStateWithLifecycle()
                            val activeAiProviderLabel by reviewViewModel.activeAiProviderLabel.collectAsStateWithLifecycle()
                            val focusedPreviewPage by reviewViewModel.focusedPreviewPage.collectAsStateWithLifecycle()
                            val focusedHighlightBox by reviewViewModel.focusedHighlightBox.collectAsStateWithLifecycle()
                            val savedColumnMappings by reviewViewModel.savedColumnMappings.collectAsStateWithLifecycle()

                            LaunchedEffect(documentId, initialPage) {
                                reviewViewModel.ensureDocumentLoaded(documentId, initialPage = initialPage)
                            }
                            ReviewScreen(
                                uiState = reviewUiState,
                                drafts = reviewDrafts,
                                structuredHeaders = structuredHeaders,
                                actionState = reviewActionState,
                                errorMessage = reviewErrorMessage,
                                draftReviewItems = reviewDraftReviewItems,
                                isPasswordProtected = isPasswordProtected,
                                passwordError = passwordError,
                                unlockedPassword = unlockedPassword,
                                onUnlockPdf = reviewViewModel::unlockPdf,
                                onBack = { navController.popBackStack() },
                                onSkip = { navController.popBackStack() },
                                onProcessWithAi = reviewViewModel::onProcessWithAi,
                                onProcessNextAiBatch = reviewViewModel::onProcessNextAiBatch,
                                onAutoProcessRemainingAi = reviewViewModel::onAutoProcessRemainingAi,
                                onCancelAiProcessing = reviewViewModel::onCancelAiProcessing,
                                batchBannerMessage = reviewBatchBannerMessage,
                                onRetryLocalExtraction = reviewViewModel::retryLocalExtraction,
                                onProcessMappedData = reviewViewModel::processMappedData,
                                onReloadHeaders = reviewViewModel::loadHeadersForHeaderRow,
                                onSaveDraft = { id, a, t, q, p, amt -> reviewViewModel.saveDraft(id, a, t, q, p, amt) },
                                onSaveDraftWithClass = { id, a, t, q, p, amt, cls -> reviewViewModel.saveDraft(id, a, t, q, p, amt, cls) },
                                onSaveDraftWithDetails = { id, a, t, q, p, amt, cls, brk ->
                                    reviewViewModel.saveDraft(id, a, t, q, p, amt, cls, brk)
                                },
                                onSaveDraftWithFullDetails = { id, a, t, q, p, amt, cls, brk, tradeDateMillis, currency ->
                                    reviewViewModel.saveDraft(
                                        draftId = id,
                                        assetName = a,
                                        transactionType = t,
                                        quantity = q,
                                        price = p,
                                        netAmount = amt,
                                        assetClass = cls,
                                        broker = brk,
                                        tradeDateMillis = tradeDateMillis,
                                        currency = currency,
                                    )
                                },
                                onSaveConfirmed = { reviewViewModel.saveConfirmed() },
                                onSaveComplete = { navController.popBackStack() },
                                onNavigateToInbox = { navController.popBackStack() },
                                onNavigateToSettings = { navController.navigate(AppDestination.Settings.route) },
                                onDismissMissingApiKey = reviewViewModel::dismissMissingApiKeyDialog,
                                onDismissError = reviewViewModel::clearErrorMessage,
                                onToggleDraftSelection = reviewViewModel::toggleDraftSelection,
                                onToggleRejectAsDraft = reviewViewModel::toggleRejectAsDraft,
                                onSkipAllDuplicates = reviewViewModel::skipAllDuplicates,
                                onSelectAllDrafts = reviewViewModel::selectAllDrafts,
                                onConfirmSkipDuplicatesAndSave = reviewViewModel::confirmSkipDuplicatesAndSave,
                                onConfirmSaveAllAnyway = reviewViewModel::confirmSaveAllAnyway,
                                onDismissDuplicatePrompt = reviewViewModel::dismissDuplicatePrompt,
                                onUpdateAllAssetClass = reviewViewModel::updateAllDraftsAssetClass,
                                onFocusDraftOnPreview = reviewViewModel::focusDraftOnPreview,
                                previewTargetPage = focusedPreviewPage,
                                previewHighlightBox = focusedHighlightBox,
                                aiProviderLabel = activeAiProviderLabel,
                                committedTransactions = committedTransactions,
                                onFocusTransactionOnPreview = reviewViewModel::focusTransactionOnPreview,
                                onUndoCompletedImport = reviewViewModel::rollbackCompletedImport,
                                onRolledBackConsumed = reviewViewModel::clearRolledBackState,
                                onPreviewPasswordSubmitted = reviewViewModel::onPreviewPasswordSubmitted,
                                onPreviewUnlocked = reviewViewModel::onPreviewUnlocked,
                                savedColumnMappings = savedColumnMappings,
                                onDeleteColumnMapping = reviewViewModel::deleteColumnMapping,
                                onReopenColumnMapping = reviewViewModel::reopenColumnMapping,
                                onDeleteDraft = reviewViewModel::deleteDraft,
                                onUpdateDraftAssetClass = reviewViewModel::updateDraftAssetClass,
                                onUpdateDraftTransactionType = reviewViewModel::updateDraftTransactionType,
                            )
                        }
                        composable(AppDestination.Settings.route) {
                            val settingsViewModel: SettingsViewModel = hiltViewModel()
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onOpenHelp = { navController.navigate(OpenFolioRoutes.HELP_ROUTE) },
                            )
                        }
                        composable(OpenFolioRoutes.HELP_ROUTE) {
                            HelpScreen(
                                onBack = { navController.popBackStack() },
                                onNavigateToInbox = { navigateToDestination(AppDestination.Inbox) },
                                onNavigateToAssets = { navigateToDestination(AppDestination.Assets) },
                                onNavigateToSettings = { navigateToDestination(AppDestination.Settings) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationNavIcon(
    destination: AppDestination,
    selected: Boolean,
    pendingInboxCount: Int,
) {
    val colors = LocalOpenFolioColors.current
    val iconVector = if (selected) destination.selectedIcon else destination.unselectedIcon

    if (destination == AppDestination.Inbox && pendingInboxCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = colors.lossGlyph,
                    contentColor = colors.onAccent,
                ) {
                    Text(
                        text = if (pendingInboxCount > 99) "99+" else pendingInboxCount.toString(),
                        style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                    )
                }
            },
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = destination.label,
            )
        }
    } else {
        Icon(
            imageVector = iconVector,
            contentDescription = destination.label,
        )
    }
}
