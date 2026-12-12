package com.openfolio.feature.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openfolio.core.data.local.NormalizedBoundingBox
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.ColumnMappingEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.data.repository.DocumentRepositoryImpl
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.ui.components.AnimatedSearchField
import com.openfolio.core.ui.components.currencySymbolFor
import com.openfolio.core.ui.components.formatCurrency
import com.openfolio.feature.assets.toDisplayTitle
import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.core.utils.DateParser
import com.openfolio.feature.review.CommittedDocumentTransactionItem
import com.openfolio.feature.review.DocumentPreview
import com.openfolio.feature.review.DraftReviewItem
import com.openfolio.feature.review.ReviewActionState
import com.openfolio.feature.review.ReviewUiState
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(
    uiState: ReviewUiState,
    drafts: List<DraftTransactionEntity>,
    structuredHeaders: List<String>,
    actionState: ReviewActionState,
    errorMessage: String? = null,
    draftReviewItems: List<DraftReviewItem> = emptyList(),
    isPasswordProtected: Boolean = false,
    passwordError: String? = null,
    unlockedPassword: String? = null,
    onUnlockPdf: (String) -> Unit = {},
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onProcessWithAi: () -> Unit,
    onProcessNextAiBatch: () -> Unit = {},
    onAutoProcessRemainingAi: () -> Unit = {},
    onCancelAiProcessing: () -> Unit = {},
    batchBannerMessage: String? = null,
    onRetryLocalExtraction: () -> Unit = {},
    onProcessMappedData: (String, String, String, String, String, String, String, Int) -> Unit,
    onReloadHeaders: (Int) -> Unit,
    onSaveDraft: (String?, String, String, String, String, String) -> Unit,
    onSaveDraftWithClass: ((String?, String, String, String, String, String, String) -> Unit)? = null,
    onSaveDraftWithDetails: ((String?, String, String, String, String, String, String, String?) -> Unit)? = null,
    onSaveDraftWithFullDetails: ((String?, String, String, String, String, String, String, String?, Long?, String?) -> Unit)? = null,
    onSaveConfirmed: () -> Unit,
    onSaveComplete: () -> Unit,
    onNavigateToInbox: () -> Unit = onBack,
    onNavigateToSettings: () -> Unit = {},
    onDismissMissingApiKey: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onToggleDraftSelection: (String) -> Unit = {},
    onToggleRejectAsDraft: ((String) -> Unit)? = null,
    onSkipAllDuplicates: () -> Unit = {},
    onSelectAllDrafts: () -> Unit = {},
    onConfirmSkipDuplicatesAndSave: () -> Unit = {},
    onConfirmSaveAllAnyway: () -> Unit = {},
    onDismissDuplicatePrompt: () -> Unit = {},
    onUpdateAllAssetClass: (AssetClass) -> Unit = {},
    onFocusDraftOnPreview: ((DraftTransactionEntity) -> Unit)? = null,
    previewTargetPage: Int? = null,
    previewHighlightBox: NormalizedBoundingBox? = null,
    aiProviderLabel: String = "AI",
    committedTransactions: List<CommittedDocumentTransactionItem> = emptyList(),
    onFocusTransactionOnPreview: ((TransactionEntity) -> Unit)? = null,
    onUndoCompletedImport: ((Boolean) -> Unit)? = null,
    onRolledBackConsumed: () -> Unit = {},
    onPreviewPasswordSubmitted: ((String) -> Unit)? = null,
    onPreviewUnlocked: ((String) -> Unit)? = null,
    savedColumnMappings: List<ColumnMappingEntity> = emptyList(),
    onDeleteColumnMapping: ((String) -> Unit)? = null,
    onReopenColumnMapping: (() -> Unit)? = null,
    onDeleteDraft: ((String) -> Unit)? = null,
    onUpdateDraftAssetClass: ((String, AssetClass) -> Unit)? = null,
    onUpdateDraftTransactionType: ((String, TransactionType) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current
    val document = (uiState as? ReviewUiState.Loaded)?.document
    val snackbarHostState = remember { SnackbarHostState() }
    var showManualForm by rememberSaveable { mutableStateOf(false) }
    var editingDraftId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingDraft = editingDraftId?.let { targetId -> drafts.firstOrNull { it.id == targetId } }
    var headerRowText by rememberSaveable { mutableStateOf("1") }
    val headerRowNumber = headerRowText.toIntOrNull() ?: 1
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var showUndoConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var removeFileOnUndo by rememberSaveable { mutableStateOf(false) }
    var reviewSearchVisible by rememberSaveable { mutableStateOf(false) }
    var reviewSearchQuery by rememberSaveable { mutableStateOf("") }

    val isCompletedDoc = document?.status == DocumentStatus.COMPLETED.name
    val isStructuredFile = remember(document?.fileName) {
        val ext = document?.fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        ext in DocumentRepositoryImpl.STRUCTURED_EXTENSIONS
    }
    val isAiRunning = actionState == ReviewActionState.ProcessingAi ||
        document?.status == DocumentStatus.PROCESSING.name

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank() && actionState !is ReviewActionState.NoFinancialData) {
            snackbarHostState.showSnackbar(errorMessage)
            onDismissError()
        }
    }

    LaunchedEffect(actionState) {
        when (actionState) {
            is ReviewActionState.Saved -> {
                onSaveComplete()
            }
            is ReviewActionState.RolledBack -> {
                onRolledBackConsumed()
                if (actionState.removedDocument) {
                    onBack()
                } else {
                    snackbarHostState.showSnackbar(actionState.message)
                }
            }
            is ReviewActionState.NoFinancialData -> {
                onNavigateToInbox()
            }
            is ReviewActionState.Error -> {
                if (errorMessage.isNullOrBlank()) {
                    snackbarHostState.showSnackbar(actionState.message)
                }
            }
            else -> Unit
        }
    }

    if (showUndoConfirmDialog && document != null && onUndoCompletedImport != null) {
        val isManualDoc = document.id.startsWith("manual_") ||
            document.fileHash.startsWith("manual_") ||
            document.localPath.isBlank()
        AlertDialog(
            onDismissRequest = { showUndoConfirmDialog = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Undo Import?",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.content,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Remove all transactions imported from ${document.fileName}, delete any newly created empty assets, and recalculate FIFO cost basis for remaining holdings?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    if (!isManualDoc) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceSubtle)
                                .clickable { removeFileOnUndo = !removeFileOnUndo }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = removeFileOnUndo,
                                onCheckedChange = { removeFileOnUndo = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = colors.brand,
                                    uncheckedColor = colors.muted,
                                    checkmarkColor = colors.onAccent,
                                ),
                            )
                            Text(
                                text = "Also remove file from Inbox",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.content,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUndoConfirmDialog = false
                        onUndoCompletedImport(!isManualDoc && removeFileOnUndo)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.lossGlyph,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Undo Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUndoConfirmDialog = false }) {
                    Text("Cancel", color = colors.muted)
                }
            },
        )
    }

    if (actionState == ReviewActionState.MissingApiKey) {
        AlertDialog(
            onDismissRequest = onDismissMissingApiKey,
            title = {
                Text(
                    text = if (aiProviderLabel == "AI") "AI API Key Required" else "$aiProviderLabel API Key Required",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.content,
                )
            },
            text = {
                Text(
                    text = "Please configure your ${if (aiProviderLabel == "AI") "AI" else aiProviderLabel} API key in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismissMissingApiKey()
                        onNavigateToSettings()
                    },
                ) {
                    Text("Go to Settings", color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissMissingApiKey) {
                    Text("Cancel", color = colors.muted)
                }
            },
            containerColor = colors.surface,
        )
    }

    if (actionState is ReviewActionState.PromptDuplicateReview) {
        AlertDialog(
            onDismissRequest = onDismissDuplicatePrompt,
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Duplicate Transactions Detected",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.content,
                )
            },
            text = {
                Text(
                    text = "${actionState.duplicateCount} of the ${actionState.totalSelectedCount} selected transaction(s) are identical to records already present in your portfolio.\n\n" +
                        "Do you want to skip duplicates and save only unique transactions, or import all anyway?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmSkipDuplicatesAndSave,
                ) {
                    Text("Skip Duplicates & Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onDismissDuplicatePrompt,
                    ) {
                        Text("Cancel", color = colors.muted)
                    }
                    TextButton(
                        onClick = onConfirmSaveAllAnyway,
                    ) {
                        Text("Import Anyway", color = colors.lossGlyph)
                    }
                }
            },
        )
    }

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    val headerCount = if (isCompletedDoc) committedTransactions.size else drafts.size
                    Text(
                        text = if (isCompletedDoc) "Preview ($headerCount items)" else "Review ($headerCount items)",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!isCompletedDoc && drafts.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                if (reviewSearchVisible && reviewSearchQuery.isNotEmpty()) {
                                    reviewSearchQuery = ""
                                }
                                reviewSearchVisible = !reviewSearchVisible
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search drafts",
                                tint = if (reviewSearchVisible || reviewSearchQuery.isNotEmpty()) colors.brand else colors.content,
                            )
                        }
                    }
                    if (isCompletedDoc && onUndoCompletedImport != null) {
                        TextButton(
                            onClick = {
                                removeFileOnUndo = false
                                showUndoConfirmDialog = true
                            },
                            enabled = actionState != ReviewActionState.Saving,
                        ) {
                            Text("Undo", color = colors.lossGlyph)
                        }
                    } else {
                        TextButton(onClick = onSkip) {
                            Text("Skip", color = colors.brand)
                        }
                    }
                },
                windowInsets = TopAppBarDefaults.windowInsets,
            )
        },
    ) { innerPadding ->
        val density = LocalDensity.current
        val isKeyboardVisible = WindowInsets.ime.getBottom(density) > 0
        val isMapping = document?.status == DocumentStatus.READY_FOR_MAPPING.name && drafts.isEmpty()
        val hasPendingAiPages = document != null &&
            document.pageCount > 0 &&
            document.processedPages in 1 until document.pageCount &&
            document.status in setOf(
                DocumentStatus.AI_PAUSED.name,
                DocumentStatus.PROCESSING.name,
                DocumentStatus.FAILED.name,
            )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            val isWideSplit = maxWidth >= 600.dp
            val showPreview = !isMapping || !isKeyboardVisible || isWideSplit
            val editorShape = if (isWideSplit) {
                RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
            } else {
                RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            }

            ReviewAdaptiveSplitLayout(
                isWideSplit = isWideSplit,
                showPreview = showPreview,
                previewVerticalWeight = if (isMapping) 0.35f else 0.4f,
                editorVerticalWeight = if (isMapping && isKeyboardVisible) 1f else if (isMapping) 0.65f else 0.6f,
                previewContent = { previewModifier ->
                    Surface(
                        modifier = previewModifier,
                        color = colors.background,
                    ) {
                        if (document != null && document.localPath.isNotBlank()) {
                            val fileExtension = document.fileName.substringAfterLast('.', "")
                                .ifBlank { document.localPath.substringAfterLast('.', "") }
                            DocumentPreview(
                                filePath = document.localPath,
                                fileExtension = fileExtension,
                                headerRowIndex = headerRowNumber,
                                password = unlockedPassword,
                                targetPage = previewTargetPage,
                                highlightBox = previewHighlightBox,
                                onPasswordSubmitted = onPreviewPasswordSubmitted,
                                onPreviewUnlocked = onPreviewUnlocked,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                val isManualDoc = document?.id?.startsWith("manual_") == true ||
                                    document?.fileHash?.startsWith("manual_") == true
                                Text(
                                    text = when {
                                        uiState is ReviewUiState.Error -> uiState.message
                                        uiState is ReviewUiState.NotFound -> "This document is no longer available."
                                        isManualDoc -> document?.fileName ?: "Manual Entry"
                                        else -> "Loading document…"
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isManualDoc) colors.content else colors.muted,
                                )
                                document?.let {
                                    val subText = if (isManualDoc) it.extractedText.orEmpty() else it.fileName
                                    if (subText.isNotBlank()) {
                                        Text(
                                            text = subText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.muted,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                editorContent = { editorModifier ->
                    Surface(
                        modifier = editorModifier,
                        color = colors.surface,
                        shape = editorShape,
                    ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = when {
                            isMapping -> "Map File Columns"
                            isCompletedDoc -> "${committedTransactions.size} Inserted Transactions"
                            else -> "${drafts.size} Extracted Transactions"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                    )

                    if (isMapping) {
                        ColumnMappingForm(
                            headers = structuredHeaders,
                            headerRowText = headerRowText,
                            onHeaderRowChange = { headerRowText = it },
                            savedMappings = savedColumnMappings,
                            onDeleteSavedMapping = onDeleteColumnMapping,
                            isProcessing = actionState == ReviewActionState.ProcessingMapping ||
                                actionState == ReviewActionState.LoadingMapping,
                            onReloadHeaders = onReloadHeaders,
                            onProcess = onProcessMappedData,
                            modifier = Modifier.weight(1f),
                        )
                    } else if (isCompletedDoc && drafts.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.gainSubtle,
                            border = BorderStroke(1.dp, colors.gainGlyph.copy(alpha = 0.25f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = colors.gainGlyph,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Imported to portfolio. Tap a record to highlight its source page, or undo to revert.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.content,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        if (committedTransactions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "No inserted transactions remain for this document.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.muted,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(committedTransactions, key = { it.transaction.id }) { item ->
                                    CommittedTransactionRow(
                                        item = item,
                                        onLocateOnPreview = {
                                            onFocusTransactionOnPreview?.invoke(item.transaction)
                                        },
                                    )
                                }
                            }
                        }

                        if (onUndoCompletedImport != null) {
                            OutlinedButton(
                                onClick = {
                                    removeFileOnUndo = false
                                    showUndoConfirmDialog = true
                                },
                                enabled = actionState != ReviewActionState.Saving,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.lossGlyph.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.lossGlyph),
                            ) {
                                if (actionState == ReviewActionState.Saving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = colors.lossGlyph,
                                        strokeWidth = 2.dp,
                                    )
                                    Text("  Undoing…")
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Undo Import", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    } else if (drafts.isEmpty()) {
                        val isLocked = isPasswordProtected || document?.extractedText == "[PASSWORD_PROTECTED]"
                        if (isLocked) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = colors.brand.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, colors.brand.copy(alpha = 0.25f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = colors.brand,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = "Password-Protected PDF",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colors.content,
                                        )
                                    }
                                    Text(
                                        text = "This statement is encrypted. Common passwords: PAN number (e.g. ABCDE1234F) or Date of Birth (DDMMYYYY).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted,
                                    )
                                    OutlinedTextField(
                                        value = passwordInput,
                                        onValueChange = { passwordInput = it },
                                        label = { Text("PDF Password") },
                                        placeholder = { Text("Enter PAN or DOB") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            val image = if (passwordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff
                                            val description = if (passwordVisible) "Hide password" else "Show password"
                                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                                Icon(imageVector = image, contentDescription = description)
                                            }
                                        },
                                        isError = !passwordError.isNullOrBlank(),
                                        supportingText = if (!passwordError.isNullOrBlank()) {
                                            { Text(passwordError, color = colors.lossGlyph) }
                                        } else null,
                                    )
                                    Button(
                                        onClick = { onUnlockPdf(passwordInput) },
                                        enabled = passwordInput.isNotBlank() &&
                                            !isAiRunning &&
                                            actionState != ReviewActionState.ProcessingMapping,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.brand,
                                            contentColor = colors.onAccent,
                                        ),
                                    ) {
                                        Text("Unlock & Extract Pages")
                                    }
                                }
                            }
                        }

                        var batchClassExpanded by rememberSaveable { mutableStateOf(false) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Category: ${document?.getAssetClassEnum()?.toDisplayTitle() ?: "Mixed"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                            Box {
                                TextButton(onClick = { batchClassExpanded = true }) {
                                    Text("Change Category (All)", color = colors.brand)
                                }
                                DropdownMenu(
                                    expanded = batchClassExpanded,
                                    onDismissRequest = { batchClassExpanded = false },
                                    modifier = Modifier.background(colors.surface),
                                ) {
                                    AssetClass.entries.forEach { cls ->
                                        DropdownMenuItem(
                                            text = { Text(cls.toDisplayTitle(), color = colors.content) },
                                            onClick = {
                                                batchClassExpanded = false
                                                onUpdateAllAssetClass(cls)
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (document?.status != DocumentStatus.COMPLETED.name) {
                            Button(
                                onClick = {
                                    editingDraftId = null
                                    showManualForm = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Add Missing Record")
                            }
                        }
                        Text(
                            text = when {
                                uiState is ReviewUiState.Loading -> "Loading document…"
                                uiState is ReviewUiState.Error -> uiState.message
                                uiState == ReviewUiState.NotFound -> "No document found."
                                document?.status == DocumentStatus.COMPLETED.name ->
                                    "All transactions from this document have been saved to your portfolio. Use Undo in Inbox to revert."
                                isLocked -> "Enter password above to decrypt and parse transactions."
                                document?.status == DocumentStatus.PENDING_OCR.name ||
                                    document?.status == DocumentStatus.PROCESSING.name ->
                                    if ((document.pageCount) > 0) {
                                        "Page ${document.processedPages} of ${document.pageCount}"
                                    } else {
                                        "Local text extraction is in progress."
                                    }
                                document?.status == DocumentStatus.AI_PAUSED.name ->
                                    batchBannerMessage
                                        ?: "Paused at page ${document.processedPages} of ${document.pageCount}. Choose Next ${DocumentRepositoryImpl.DEFAULT_AI_BATCH_PAGES} Pages or Auto-Process Remaining."
                                document?.status == DocumentStatus.OCR_FAILED.name ->
                                    document.extractionError ?: "Local text extraction failed. You can retry or add records manually."
                                document?.status == DocumentStatus.FAILED.name ->
                                    document.extractionError ?: "AI extraction was interrupted. Tap Resume or Retry to continue."
                                document?.status == DocumentStatus.OCR_COMPLETE.name ||
                                    document?.status == DocumentStatus.AI_COMPLETE.name ->
                                    "Ready to extract transactions from this statement."
                                else -> "Waiting for local text extraction."
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (document?.status == DocumentStatus.OCR_FAILED.name || document?.status == DocumentStatus.FAILED.name) {
                                colors.lossGlyph
                            } else {
                                colors.muted
                            },
                        )
                        if (isAiRunning) {
                            NonBlockingAiProgressCard(
                                processedPages = document?.processedPages ?: 0,
                                pageCount = document?.pageCount ?: 0,
                                stagedCount = drafts.size,
                                onPause = onCancelAiProcessing,
                            )
                        } else if (hasPendingAiPages) {
                            val activeDoc = document!!
                            BatchProgressControlsCard(
                                document = activeDoc,
                                stagedCount = drafts.size,
                                bannerMessage = batchBannerMessage ?: activeDoc.extractionError,
                                isProcessing = isAiRunning,
                                onNextBatch = onProcessNextAiBatch,
                                onAutoProcessRemaining = onAutoProcessRemainingAi,
                            )
                        } else if (document?.status == DocumentStatus.PENDING_OCR.name) {
                            if (document.pageCount > 0) {
                                val fraction = (document.processedPages.toFloat() / document.pageCount.coerceAtLeast(1))
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.brand,
                                    trackColor = colors.brandSubtle,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.brand,
                                    trackColor = colors.brandSubtle,
                                )
                            }
                        }
                        if (!isLocked && document?.status == DocumentStatus.OCR_FAILED.name) {
                            OutlinedButton(
                                onClick = onRetryLocalExtraction,
                                modifier = Modifier.fillMaxWidth(),
                                border = BorderStroke(1.dp, colors.brand),
                            ) {
                                Text("Retry Page Extraction", color = colors.brand)
                            }
                        }
                        if (
                            !isLocked && !isAiRunning && !hasPendingAiPages && (
                                document?.status == DocumentStatus.OCR_COMPLETE.name ||
                                document?.status == DocumentStatus.AI_COMPLETE.name ||
                                document?.status == DocumentStatus.FAILED.name
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Button(
                                    onClick = onProcessWithAi,
                                    enabled = actionState != ReviewActionState.ProcessingMapping,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.brand,
                                        contentColor = colors.onAccent,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    val providerSuffix = if (aiProviderLabel == "AI") "AI" else "$aiProviderLabel AI"
                                    val aiButtonLabel = when {
                                        document.status == DocumentStatus.FAILED.name && document.processedPages > 0 ->
                                            "Resume $providerSuffix (Page ${document.processedPages + 1})"
                                        document.status == DocumentStatus.FAILED.name ->
                                            "Retry $providerSuffix Extraction"
                                        else -> "Extract Records with $providerSuffix"
                                    }
                                    Text(aiButtonLabel)
                                }
                                if (document.pageCount > DocumentRepositoryImpl.DEFAULT_AI_BATCH_PAGES) {
                                    Text(
                                        text = "Sends up to ${DocumentRepositoryImpl.DEFAULT_AI_BATCH_PAGES} pages per request so you can verify Batch 1 before continuing.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted,
                                    )
                                }
                            }
                        }
                    } else {
                        if (isAiRunning) {
                            NonBlockingAiProgressCard(
                                processedPages = document?.processedPages ?: 0,
                                pageCount = document?.pageCount ?: 0,
                                stagedCount = drafts.size,
                                onPause = onCancelAiProcessing,
                            )
                        } else if (hasPendingAiPages) {
                            val activeDoc = document!!
                            BatchProgressControlsCard(
                                document = activeDoc,
                                stagedCount = drafts.size,
                                bannerMessage = batchBannerMessage ?: activeDoc.extractionError,
                                isProcessing = isAiRunning,
                                onNextBatch = onProcessNextAiBatch,
                                onAutoProcessRemaining = onAutoProcessRemainingAi,
                            )
                        } else if (document?.status == DocumentStatus.FAILED.name) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = colors.lossGlyph.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, colors.lossGlyph.copy(alpha = 0.25f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = document.extractionError
                                            ?: "Partial drafts extracted (${document.processedPages}/${document.pageCount} pages). Resume to finish remaining pages.",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.lossGlyph,
                                    )
                                    OutlinedButton(
                                        onClick = onProcessWithAi,
                                        enabled = !isAiRunning,
                                        border = BorderStroke(1.dp, colors.brand),
                                    ) {
                                        Text(
                                            text = if (document.processedPages > 0) {
                                                "Resume AI Extraction (Page ${document.processedPages + 1})"
                                            } else {
                                                "Retry AI Extraction"
                                            },
                                            color = colors.brand,
                                        )
                                    }
                                }
                            }
                        }
                        val itemsToDisplay = remember(drafts, draftReviewItems) {
                            if (draftReviewItems.isNotEmpty()) {
                                draftReviewItems
                            } else {
                                drafts.map { DraftReviewItem(draft = it, isDuplicate = false, isSelected = true) }
                            }
                        }
                        val duplicateCount = itemsToDisplay.count { it.isDuplicate }
                        val selectedCount = itemsToDisplay.count { it.isSelected }
                        val rejectedDraftCount = itemsToDisplay.count { it.isRejectedAsDraft }

                        if (duplicateCount > 0) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = colors.lossSubtle,
                                border = BorderStroke(1.dp, colors.lossGlyph.copy(alpha = 0.25f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Warning,
                                            contentDescription = null,
                                            tint = colors.lossGlyph,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "$duplicateCount Duplicate(s) Found",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colors.lossGlyph,
                                        )
                                    }
                                    Text(
                                        text = "Identical transactions already exist in your portfolio. They are unselected by default to prevent double counting.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.content,
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = onSkipAllDuplicates,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text("Skip All Duplicates", style = MaterialTheme.typography.labelMedium)
                                        }
                                        OutlinedButton(
                                            onClick = onSelectAllDrafts,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text("Select All", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }

                        var batchClassExpanded by rememberSaveable { mutableStateOf(false) }
                        AnimatedSearchField(
                            visible = reviewSearchVisible || reviewSearchQuery.isNotEmpty(),
                            query = reviewSearchQuery,
                            onQueryChange = { reviewSearchQuery = it },
                            placeholder = "Filter transactions by asset, type, or broker...",
                            contentPadding = PaddingValues(bottom = 4.dp),
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box {
                                OutlinedButton(
                                    onClick = { batchClassExpanded = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 34.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                ) {
                                    Text(
                                        text = "Category: ${document?.getAssetClassEnum()?.toDisplayTitle() ?: "Mixed"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.content,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.ExpandMore,
                                        contentDescription = "Change category for all",
                                        tint = colors.muted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = batchClassExpanded,
                                    onDismissRequest = { batchClassExpanded = false },
                                    modifier = Modifier.background(colors.surface),
                                ) {
                                    AssetClass.entries.forEach { cls ->
                                        DropdownMenuItem(
                                            text = { Text(cls.toDisplayTitle(), color = colors.content) },
                                            onClick = {
                                                batchClassExpanded = false
                                                onUpdateAllAssetClass(cls)
                                            },
                                        )
                                    }
                                }
                            }
                            if (isStructuredFile && onReopenColumnMapping != null) {
                                OutlinedButton(
                                    onClick = onReopenColumnMapping,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 34.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.TableChart,
                                        contentDescription = null,
                                        tint = colors.brand,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Remap Columns",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.content,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    editingDraftId = null
                                    showManualForm = true
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 34.dp),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, colors.brand.copy(alpha = 0.45f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = colors.brand,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Add Record",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.brand,
                                )
                            }
                        }
                        val filteredReviewItems = remember(itemsToDisplay, reviewSearchQuery) {
                            val q = reviewSearchQuery.trim()
                            if (q.isEmpty()) {
                                itemsToDisplay
                            } else {
                                itemsToDisplay.filter { item ->
                                    val d = item.draft
                                    d.assetName.contains(q, ignoreCase = true) ||
                                        d.transactionType.contains(q, ignoreCase = true) ||
                                        d.assetClass.contains(q, ignoreCase = true) ||
                                        (d.broker?.contains(q, ignoreCase = true) == true) ||
                                        (d.isin?.contains(q, ignoreCase = true) == true) ||
                                        (d.ticker?.contains(q, ignoreCase = true) == true)
                                }
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(filteredReviewItems, key = { it.draft.id }) { item ->
                                DraftTransactionRow(
                                    item = item,
                                    documentImportDate = document?.importDate,
                                    onToggleSelection = { onToggleDraftSelection(item.draft.id) },
                                    onToggleRejectAsDraft = onToggleRejectAsDraft?.let { fn ->
                                        { fn(item.draft.id) }
                                    },
                                    onLocateOnPreview = {
                                        onFocusDraftOnPreview?.invoke(item.draft)
                                    },
                                    onAssetClassChange = onUpdateDraftAssetClass?.let { fn ->
                                        { cls -> fn(item.draft.id, cls) }
                                    },
                                    onTransactionTypeChange = onUpdateDraftTransactionType?.let { fn ->
                                        { txType -> fn(item.draft.id, txType) }
                                    },
                                    onDelete = onDeleteDraft?.let { fn ->
                                        { fn(item.draft.id) }
                                    },
                                    onInlineQuickSave = { assetName, qty, price, amt ->
                                        val d = item.draft
                                        if (onSaveDraftWithFullDetails != null) {
                                            onSaveDraftWithFullDetails(
                                                d.id,
                                                assetName,
                                                d.transactionType,
                                                qty,
                                                price,
                                                amt,
                                                d.assetClass,
                                                d.broker,
                                                d.tradeDate,
                                                d.currency,
                                            )
                                        } else if (onSaveDraftWithDetails != null) {
                                            onSaveDraftWithDetails(
                                                d.id,
                                                assetName,
                                                d.transactionType,
                                                qty,
                                                price,
                                                amt,
                                                d.assetClass,
                                                d.broker,
                                            )
                                        } else {
                                            onSaveDraft(d.id, assetName, d.transactionType, qty, price, amt)
                                        }
                                    },
                                    onEdit = {
                                        editingDraftId = item.draft.id
                                        showManualForm = true
                                    },
                                )
                            }
                        }
                        (actionState as? ReviewActionState.Error)?.let { error ->
                            Text(
                                text = error.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.lossGlyph,
                            )
                        }
                        Button(
                            onClick = onSaveConfirmed,
                            enabled = !hasPendingAiPages &&
                                !isAiRunning &&
                                actionState != ReviewActionState.Saving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brand,
                                contentColor = colors.onAccent,
                            ),
                        ) {
                            if (actionState == ReviewActionState.Saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp,
                                )
                                Text("  Saving…")
                            } else {
                                val label = when {
                                    isAiRunning ->
                                        "Extracting in Background ($selectedCount Staged)"
                                    hasPendingAiPages ->
                                        "Complete All ${document!!.pageCount} Pages to Commit ($selectedCount Staged)"
                                    selectedCount == 0 && rejectedDraftCount > 0 ->
                                        "Save $rejectedDraftCount Rejected as DRAFT"
                                    selectedCount == 0 -> "Skip All & Complete"
                                    rejectedDraftCount > 0 ->
                                        "Accept $selectedCount • Keep $rejectedDraftCount Draft"
                                    selectedCount < itemsToDisplay.size -> "Save Selected ($selectedCount / ${itemsToDisplay.size})"
                                    else -> "Save Confirmed ($selectedCount)"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                }
            }
        },
        )
    }
    }



    if (showManualForm) {
        ModalBottomSheet(
            onDismissRequest = { showManualForm = false },
            containerColor = colors.surface,
        ) {
            ManualDraftForm(
                draft = editingDraft,
                documentImportDate = document?.importDate,
                onSave = { draftId, asset, type, quantity, price, amount, assetClass, broker, tradeDateMillis, currency ->
                    when {
                        onSaveDraftWithFullDetails != null ->
                            onSaveDraftWithFullDetails(
                                draftId,
                                asset,
                                type,
                                quantity,
                                price,
                                amount,
                                assetClass,
                                broker,
                                tradeDateMillis,
                                currency,
                            )
                        onSaveDraftWithDetails != null ->
                            onSaveDraftWithDetails(draftId, asset, type, quantity, price, amount, assetClass, broker)
                        onSaveDraftWithClass != null ->
                            onSaveDraftWithClass(draftId, asset, type, quantity, price, amount, assetClass)
                        else ->
                            onSaveDraft(draftId, asset, type, quantity, price, amount)
                    }
                    showManualForm = false
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ColumnMappingForm(
    headers: List<String>,
    headerRowText: String,
    onHeaderRowChange: (String) -> Unit,
    isProcessing: Boolean,
    onReloadHeaders: (Int) -> Unit,
    onProcess: (String, String, String, String, String, String, String, Int) -> Unit,
    modifier: Modifier = Modifier,
    savedMappings: List<ColumnMappingEntity> = emptyList(),
    onDeleteSavedMapping: ((String) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current
    var brokerName by rememberSaveable { mutableStateOf("") }

    var assetManuallyModified by rememberSaveable { mutableStateOf(false) }
    var typeManuallyModified by rememberSaveable { mutableStateOf(false) }
    var quantityManuallyModified by rememberSaveable { mutableStateOf(false) }
    var priceManuallyModified by rememberSaveable { mutableStateOf(false) }
    var amountManuallyModified by rememberSaveable { mutableStateOf(false) }
    var dateManuallyModified by rememberSaveable { mutableStateOf(false) }

    var assetColumn by rememberSaveable { mutableStateOf("") }
    var typeColumn by rememberSaveable { mutableStateOf("") }
    var quantityColumn by rememberSaveable { mutableStateOf("") }
    var priceColumn by rememberSaveable { mutableStateOf("") }
    var amountColumn by rememberSaveable { mutableStateOf("") }
    var dateColumn by rememberSaveable { mutableStateOf("") }
    var lastSeenHeaderRow by rememberSaveable { mutableStateOf(headerRowText) }

    // Only reset manual flags when the header row number actually changes
    LaunchedEffect(headerRowText) {
        if (lastSeenHeaderRow != headerRowText) {
            lastSeenHeaderRow = headerRowText
            assetManuallyModified = false
            typeManuallyModified = false
            quantityManuallyModified = false
            priceManuallyModified = false
            amountManuallyModified = false
            dateManuallyModified = false
        }
    }

    LaunchedEffect(headers, headerRowText) {
        if (headers.isNotEmpty()) {
            val autoMapping = autoMapHeaders(headers)
            if (!assetManuallyModified || assetColumn !in headers) {
                assetColumn = autoMapping["Asset"].orEmpty()
            }
            if (!typeManuallyModified || typeColumn !in headers) {
                typeColumn = autoMapping["Type"].orEmpty()
            }
            if (!quantityManuallyModified || quantityColumn !in headers) {
                quantityColumn = autoMapping["Quantity"].orEmpty()
            }
            if (!priceManuallyModified || priceColumn !in headers) {
                priceColumn = autoMapping["Price"].orEmpty()
            }
            if (!amountManuallyModified || amountColumn !in headers) {
                amountColumn = autoMapping["Amount"].orEmpty()
            }
            if (!dateManuallyModified || dateColumn !in headers) {
                dateColumn = autoMapping["Date"].orEmpty()
            }
        }
    }

    val headerRowNum = headerRowText.toIntOrNull()
    val isValidHeaderRow = headerRowNum != null && headerRowNum >= 1
    val mappedColumns = listOf(assetColumn, typeColumn, quantityColumn, priceColumn, amountColumn, dateColumn)
        .filter(String::isNotBlank)
    val isAssetMapped = assetColumn.isNotBlank()
    val hasDuplicateMapping = mappedColumns.toSet().size != mappedColumns.size
    val canProcess = !isProcessing &&
        isValidHeaderRow &&
        headers.isNotEmpty() &&
        isAssetMapped &&
        !hasDuplicateMapping

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = "Choose which file column matches each transaction field.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
            if (savedMappings.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Saved Broker Templates (tap to apply)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.content,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            savedMappings.forEach { saved ->
                                FilterChip(
                                    selected = brokerName.equals(saved.brokerName, ignoreCase = true),
                                    onClick = {
                                        brokerName = saved.brokerName
                                        val rowText = saved.headerRowNumber.coerceAtLeast(1).toString()
                                        if (headerRowText != rowText) {
                                            onHeaderRowChange(rowText)
                                            onReloadHeaders(saved.headerRowNumber.coerceAtLeast(1))
                                        }
                                        assetColumn = saved.assetColumn
                                        typeColumn = saved.typeColumn
                                        quantityColumn = saved.quantityColumn
                                        priceColumn = saved.priceColumn
                                        amountColumn = saved.amountColumn
                                        dateColumn = saved.dateColumn
                                        assetManuallyModified = true
                                        typeManuallyModified = true
                                        quantityManuallyModified = true
                                        priceManuallyModified = true
                                        amountManuallyModified = true
                                        dateManuallyModified = true
                                    },
                                    label = { Text(saved.brokerName) },
                                    trailingIcon = if (onDeleteSavedMapping != null) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Delete template ${saved.brokerName}",
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clickable { onDeleteSavedMapping(saved.id) },
                                            )
                                        }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.brandSubtle,
                                        selectedLabelColor = colors.brand,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = headerRowText,
                    onValueChange = { newText ->
                        val digitsOnly = newText.filter { it.isDigit() }
                        onHeaderRowChange(digitsOnly)
                        val parsed = digitsOnly.toIntOrNull()
                        if (parsed != null && parsed >= 1) {
                            onReloadHeaders(parsed)
                        }
                    },
                    label = { Text("Header Row Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            item {
                if (headers.isNotEmpty()) {
                    val previewHeaders = headers.take(4).joinToString(", ")
                    Text(
                        text = "Detected headers: $previewHeaders",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                } else if (!isProcessing) {
                    Text(
                        text = "No headers detected on row ${headerRowText.ifBlank { "0" }}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }
            }
            item {
                MappingColumnDropdown("Asset", headers, assetColumn) {
                    assetColumn = it
                    assetManuallyModified = true
                }
            }
            item {
                MappingColumnDropdown("Type", headers, typeColumn) {
                    typeColumn = it
                    typeManuallyModified = true
                }
            }
            item {
                MappingColumnDropdown("Quantity", headers, quantityColumn) {
                    quantityColumn = it
                    quantityManuallyModified = true
                }
            }
            item {
                MappingColumnDropdown("Price", headers, priceColumn) {
                    priceColumn = it
                    priceManuallyModified = true
                }
            }
            item {
                MappingColumnDropdown("Amount", headers, amountColumn) {
                    amountColumn = it
                    amountManuallyModified = true
                }
            }
            item {
                MappingColumnDropdown("Date", headers, dateColumn) {
                    dateColumn = it
                    dateManuallyModified = true
                }
            }
            item {
                OutlinedTextField(
                    value = brokerName,
                    onValueChange = { brokerName = it },
                    label = { Text("Save this mapping as (e.g., Zerodha)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            if (headers.isEmpty() && !isProcessing) {
                item {
                    Text(
                        text = "Could not read the file headers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }
            }
        }

        // Sticky Bottom Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!isAssetMapped) {
                    Text(
                        text = "Please map the Asset column to continue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.loss,
                    )
                } else if (hasDuplicateMapping) {
                    Text(
                        text = "Each file column can only be mapped to one field.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.loss,
                    )
                }
                Button(
                    onClick = {
                        onProcess(
                            brokerName.ifBlank { "Custom" },
                            assetColumn,
                            typeColumn,
                            quantityColumn,
                            priceColumn,
                            amountColumn,
                            dateColumn,
                            headerRowNum ?: 1,
                        )
                    },
                    enabled = canProcess,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.onAccent,
                            strokeWidth = 2.dp,
                        )
                        Text("  Processing mapped data…")
                    } else {
                        Text("Process Mapped Data")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MappingColumnDropdown(
    label: String,
    headers: List<String>,
    selected: String,
    allowUnmapped: Boolean = true,
    onSelect: (String) -> Unit,
) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = if (selected.isBlank()) "-- No map --" else selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = {
                androidx.compose.material3.ExposedDropdownMenuDefaults.TrailingIcon(expanded)
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            singleLine = true,
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            if (allowUnmapped) {
                DropdownMenuItem(
                    text = { Text("-- No map --") },
                    onClick = {
                        onSelect("")
                        expanded = false
                    },
                )
            }
            headers.forEach { header ->
                DropdownMenuItem(
                    text = { Text(header) },
                    onClick = {
                        onSelect(header)
                        expanded = false
                    },
                )
            }
        }
    }
}

internal fun autoMapHeaders(headers: List<String>): Map<String, String> {
    val result = mutableMapOf<String, String>()
    val rules = listOf(
        "Asset" to listOf("symbol", "name", "asset", "stock", "company", "instrument", "security", "scrip"),
        "Quantity" to listOf("qty", "quantity", "units", "shares", "nos", "volume"),
        "Price" to listOf("price", "rate", "nav", "cost"),
        "Amount" to listOf("amount", "amt", "total", "value", "consideration"),
        "Date" to listOf("date", "time"),
        "Type" to listOf("type", "action", "buy/sell", "side"),
    )

    val used = mutableSetOf<String>()
    for ((field, keywords) in rules) {
        val matched = headers.firstOrNull { header ->
            header !in used && keywords.any { it.equals(header.trim(), ignoreCase = true) }
        } ?: headers.firstOrNull { header ->
            header !in used && matchesKeyword(header, keywords)
        } ?: headers.firstOrNull { header ->
            matchesKeyword(header, keywords)
        }

        if (matched != null) {
            result[field] = matched
            used.add(matched)
        }
    }
    return result
}

private fun matchesKeyword(header: String, keywords: List<String>): Boolean {
    val lower = header.lowercase().trim()
    val compact = lower.replace(" ", "").replace("_", "").replace("-", "")
    return keywords.any { keyword ->
        val kw = keyword.lowercase().trim()
        lower.contains(kw) || compact.contains(kw.replace(" ", ""))
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DraftTransactionRow(
    item: DraftReviewItem,
    documentImportDate: Long? = null,
    onToggleSelection: () -> Unit,
    onToggleRejectAsDraft: (() -> Unit)? = null,
    onLocateOnPreview: () -> Unit = {},
    onAssetClassChange: ((AssetClass) -> Unit)? = null,
    onTransactionTypeChange: ((TransactionType) -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onInlineQuickSave: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onEdit: () -> Unit,
) {
    val draft = item.draft
    val colors = LocalOpenFolioColors.current
    var isInlineExpanded by rememberSaveable(draft.id) { mutableStateOf(false) }
    var assetClassMenuExpanded by rememberSaveable(draft.id) { mutableStateOf(false) }
    var txTypeMenuExpanded by rememberSaveable(draft.id) { mutableStateOf(false) }
    var inlineAsset by rememberSaveable(draft.id, draft.assetName) { mutableStateOf(draft.assetName) }
    var inlineQty by rememberSaveable(draft.id, draft.quantity) { mutableStateOf(draft.quantity) }
    var inlinePrice by rememberSaveable(draft.id, draft.price) { mutableStateOf(draft.price) }
    var inlineAmount by rememberSaveable(draft.id, draft.netAmount) { mutableStateOf(draft.netAmount) }

    val (dateText, isDateMissing) = when {
        draft.tradeDate != null -> formatEpochMillisToDate(draft.tradeDate) to false
        documentImportDate != null && documentImportDate > 0L ->
            "${formatEpochMillisToDate(documentImportDate)} (Import Date)" to true
        else -> "Unknown Date" to true
    }
    val currencyPrefix = currencySymbolFor(draft.currency)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onLocateOnPreview() },
        shape = RoundedCornerShape(12.dp),
        color = when {
            item.isRejectedAsDraft -> colors.warningSubtle.copy(alpha = 0.55f)
            draft.isManual -> colors.brandSubtle
            else -> colors.surfaceSubtle
        },
        border = when {
            item.isDuplicate -> BorderStroke(1.dp, colors.lossGlyph.copy(alpha = 0.35f))
            item.isRejectedAsDraft -> BorderStroke(1.dp, colors.warningGlyph.copy(alpha = 0.45f))
            item.isFlagged -> BorderStroke(1.dp, colors.lossGlyph.copy(alpha = 0.45f))
            else -> BorderStroke(1.dp, colors.border)
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onToggleSelection() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.size(18.dp),
                            shape = RoundedCornerShape(5.dp),
                            color = if (item.isSelected) colors.brand else colors.surface,
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (item.isSelected) colors.brand else colors.muted,
                            ),
                        ) {
                            if (item.isSelected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = colors.onAccent,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = draft.assetName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    ConfidenceBadge(draft.confidence)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (onToggleRejectAsDraft != null) {
                            CompactRowActionIcon(
                                icon = Icons.Filled.Close,
                                contentDescription = if (item.isRejectedAsDraft) "Undo reject draft" else "Reject (Keep as DRAFT)",
                                tint = if (item.isRejectedAsDraft) colors.warningGlyph else colors.muted,
                                onClick = onToggleRejectAsDraft,
                            )
                        }
                        CompactRowActionIcon(
                            icon = if (isInlineExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Quick inline edit",
                            tint = colors.muted,
                            onClick = { isInlineExpanded = !isInlineExpanded },
                        )
                        CompactRowActionIcon(
                            icon = Icons.Filled.Edit,
                            contentDescription = "Edit full transaction details",
                            tint = colors.muted,
                            onClick = onEdit,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box {
                        val resolvedClassTitle = runCatching {
                            AssetClass.valueOf(draft.assetClass.trim().uppercase()).toDisplayTitle()
                        }.getOrDefault(draft.assetClass)
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = colors.brand.copy(alpha = 0.12f),
                            modifier = if (onAssetClassChange != null) {
                                Modifier.clickable { assetClassMenuExpanded = true }
                            } else {
                                Modifier
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = resolvedClassTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.brand,
                                )
                                if (onAssetClassChange != null) {
                                    Icon(
                                        imageVector = Icons.Filled.ExpandMore,
                                        contentDescription = "Change asset type",
                                        tint = colors.brand,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                        if (onAssetClassChange != null) {
                            DropdownMenu(
                                expanded = assetClassMenuExpanded,
                                onDismissRequest = { assetClassMenuExpanded = false },
                                modifier = Modifier.background(colors.surface),
                            ) {
                                AssetClass.entries.forEach { cls ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = cls.toDisplayTitle(),
                                                color = if (cls.name == draft.assetClass) colors.brand else colors.content,
                                                fontWeight = if (cls.name == draft.assetClass) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            assetClassMenuExpanded = false
                                            onAssetClassChange(cls)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (!draft.broker.isNullOrBlank()) {
                        CompactDraftBadge(
                            text = draft.broker!!,
                            foreground = colors.muted,
                            background = colors.muted.copy(alpha = 0.12f),
                        )
                    }
                    val identifier = draft.isin ?: draft.ticker
                    if (!identifier.isNullOrBlank()) {
                        CompactDraftBadge(
                            text = identifier,
                            foreground = colors.brand,
                            background = colors.brand.copy(alpha = 0.08f),
                        )
                    }
                    if (draft.sourcePage != null && draft.sourcePage > 0) {
                        CompactDraftBadge(
                            text = "P.${draft.sourcePage}",
                            foreground = colors.infoGlyph,
                            background = colors.infoSubtle,
                            tabular = true,
                        )
                    }
                    if (item.isRejectedAsDraft) {
                        CompactDraftBadge(
                            text = "DRAFT",
                            foreground = colors.warningGlyph,
                            background = colors.warningSubtle,
                        )
                    } else if (item.isDuplicate) {
                        CompactDraftBadge(
                            text = "DUPLICATE",
                            foreground = colors.lossGlyph,
                            background = colors.lossGlyph.copy(alpha = 0.12f),
                        )
                    } else if (item.isFlagged) {
                        CompactDraftBadge(
                            text = "REVIEW",
                            foreground = colors.lossGlyph,
                            background = colors.lossGlyph.copy(alpha = 0.12f),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${draft.transactionType} · Qty ${draft.quantity} · $currencyPrefix ${draft.price}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isDateMissing) colors.lossGlyph else colors.muted,
                        maxLines = 1,
                    )
                }

                if (item.isDuplicate && !item.duplicateReason.isNullOrBlank()) {
                    Text(
                        text = item.duplicateReason,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.lossGlyph,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isInlineExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = inlineAsset,
                        onValueChange = { inlineAsset = it },
                        label = { Text("Asset Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (onTransactionTypeChange != null) {
                        ExposedDropdownMenuBox(
                            expanded = txTypeMenuExpanded,
                            onExpandedChange = { txTypeMenuExpanded = it },
                        ) {
                            OutlinedTextField(
                                value = draft.transactionType,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Transaction Type") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = txTypeMenuExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            )
                            ExposedDropdownMenu(
                                expanded = txTypeMenuExpanded,
                                onDismissRequest = { txTypeMenuExpanded = false },
                                modifier = Modifier.background(colors.surface),
                            ) {
                                TransactionType.entries.forEach { txType ->
                                    DropdownMenuItem(
                                        text = { Text(txType.name, color = colors.content) },
                                        onClick = {
                                            txTypeMenuExpanded = false
                                            onTransactionTypeChange(txType)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = inlineQty,
                            onValueChange = { inlineQty = it },
                            label = { Text("Qty") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = inlinePrice,
                            onValueChange = { inlinePrice = it },
                            label = { Text("Price") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = inlineAmount,
                            onValueChange = { inlineAmount = it },
                            label = { Text("Net") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onDelete != null) {
                            TextButton(onClick = {
                                isInlineExpanded = false
                                onDelete()
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = colors.lossGlyph,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Remove", color = colors.lossGlyph)
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { isInlineExpanded = false }) {
                                Text("Cancel", color = colors.muted)
                            }
                            Spacer(Modifier.width(6.dp))
                            Button(
                                onClick = {
                                    onInlineQuickSave(inlineAsset, inlineQty, inlinePrice, inlineAmount)
                                    isInlineExpanded = false
                                },
                                enabled = inlineAsset.isNotBlank() &&
                                    (inlineQty.toBigDecimalOrNull()?.signum() ?: -1) >= 0 &&
                                    (inlinePrice.toBigDecimalOrNull()?.signum() ?: -1) >= 0 &&
                                    (inlineAmount.toBigDecimalOrNull()?.signum() ?: -1) >= 0,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.brand,
                                    contentColor = colors.onAccent,
                                ),
                            ) {
                                Text("Apply")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfidenceBadge(confidence: Int) {
    val colors = LocalOpenFolioColors.current
    val (foreground, background) = when {
        confidence >= 90 -> colors.gainGlyph to colors.gainSubtle
        confidence >= 70 -> colors.warningGlyph to colors.warningSubtle
        else -> colors.lossGlyph to colors.lossSubtle
    }
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = background,
    ) {
        Text(
            text = "$confidence%",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = foreground,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun CompactDraftBadge(
    text: String,
    foreground: androidx.compose.ui.graphics.Color,
    background: androidx.compose.ui.graphics.Color,
    tabular: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = background,
    ) {
        Text(
            text = text,
            style = if (tabular) {
                MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = foreground,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun CompactRowActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommittedTransactionRow(
    item: CommittedDocumentTransactionItem,
    onLocateOnPreview: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val tx = item.transaction
    val currencyPrefix = currencySymbolFor(tx.currency)
    val qtyText = tx.quantity?.stripTrailingZeros()?.toPlainString() ?: "0"
    val priceText = tx.unitPrice?.stripTrailingZeros()?.toPlainString() ?: "0"
    val isDraft = tx.status == TransactionStatus.DRAFT

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onLocateOnPreview),
        shape = RoundedCornerShape(12.dp),
        color = if (isDraft) colors.warningSubtle.copy(alpha = 0.45f) else colors.surfaceSubtle,
        border = BorderStroke(
            width = 1.dp,
            color = if (isDraft) colors.warningGlyph.copy(alpha = 0.4f) else colors.border,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = item.assetDisplayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatCurrency(tx.netAmount, tx.currency),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.content,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CompactDraftBadge(
                    text = item.assetClass.toDisplayTitle(),
                    foreground = colors.brand,
                    background = colors.brand.copy(alpha = 0.12f),
                )
                if (!tx.broker.isNullOrBlank()) {
                    CompactDraftBadge(
                        text = tx.broker,
                        foreground = colors.muted,
                        background = colors.muted.copy(alpha = 0.12f),
                    )
                }
                if (tx.sourcePage != null && tx.sourcePage > 0) {
                    CompactDraftBadge(
                        text = "P.${tx.sourcePage}",
                        foreground = colors.infoGlyph,
                        background = colors.infoSubtle,
                        tabular = true,
                    )
                }
                CompactDraftBadge(
                    text = if (isDraft) "DRAFT" else "INSERTED",
                    foreground = if (isDraft) colors.warningGlyph else colors.gainGlyph,
                    background = if (isDraft) colors.warningSubtle else colors.gainSubtle,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${tx.type.name} · Qty $qtyText · $currencyPrefix $priceText",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tx.tradeDate.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.muted,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManualDraftForm(
    draft: DraftTransactionEntity?,
    documentImportDate: Long? = null,
    onSave: (String?, String, String, String, String, String, String, String?, Long?, String?) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var asset by rememberSaveable(draft?.id) { mutableStateOf(draft?.assetName.orEmpty()) }
    var type by rememberSaveable(draft?.id) { mutableStateOf(draft?.transactionType ?: "BUY") }
    var assetClass by rememberSaveable(draft?.id) { mutableStateOf(draft?.assetClass ?: "STOCK") }
    var broker by rememberSaveable(draft?.id) { mutableStateOf(draft?.broker.orEmpty()) }
    var quantity by rememberSaveable(draft?.id) { mutableStateOf(draft?.quantity.orEmpty()) }
    var price by rememberSaveable(draft?.id) { mutableStateOf(draft?.price.orEmpty()) }
    var amount by rememberSaveable(draft?.id) { mutableStateOf(draft?.netAmount.orEmpty()) }
    var currency by rememberSaveable(draft?.id) { mutableStateOf(draft?.currency ?: "INR") }
    val initialDateStr = remember(draft?.id, documentImportDate) {
        when {
            draft?.tradeDate != null -> formatEpochMillisToDate(draft.tradeDate)
            documentImportDate != null && documentImportDate > 0L -> formatEpochMillisToDate(documentImportDate)
            else -> java.time.LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        }
    }
    var tradeDateText by rememberSaveable(draft?.id) { mutableStateOf(initialDateStr) }
    val parsedTradeDateMillis = remember(tradeDateText) {
        DateParser.parseToEpochMilli(tradeDateText.trim())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = if (draft == null) "Add Missing Record" else "Edit Transaction",
            style = MaterialTheme.typography.titleLarge,
            color = colors.content,
        )
        OutlinedTextField(
            value = tradeDateText,
            onValueChange = { tradeDateText = it },
            label = { Text("Trade Date (YYYY-MM-DD)") },
            isError = tradeDateText.isNotBlank() && parsedTradeDateMillis == null,
            supportingText = if (tradeDateText.isNotBlank() && parsedTradeDateMillis == null) {
                { Text("Enter valid date (e.g. 2025-03-12)", color = colors.lossGlyph) }
            } else null,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = asset,
            onValueChange = { asset = it },
            label = { Text("Asset") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        var classDropdownExpanded by rememberSaveable(draft?.id) { mutableStateOf(false) }
        ExposedDropdownMenuBox(
            expanded = classDropdownExpanded,
            onExpandedChange = { classDropdownExpanded = it },
        ) {
            val resolvedClass = runCatching { AssetClass.valueOf(assetClass) }.getOrDefault(AssetClass.STOCK)
            OutlinedTextField(
                value = resolvedClass.toDisplayTitle(),
                onValueChange = {},
                readOnly = true,
                label = { Text("Asset Class") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = classDropdownExpanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(
                expanded = classDropdownExpanded,
                onDismissRequest = { classDropdownExpanded = false },
                modifier = Modifier.background(colors.surface),
            ) {
                AssetClass.entries.forEach { cls ->
                    DropdownMenuItem(
                        text = { Text(cls.toDisplayTitle(), color = colors.content) },
                        onClick = {
                            assetClass = cls.name
                            classDropdownExpanded = false
                        },
                    )
                }
            }
        }
        var typeDropdownExpanded by rememberSaveable(draft?.id) { mutableStateOf(false) }
        ExposedDropdownMenuBox(
            expanded = typeDropdownExpanded,
            onExpandedChange = { typeDropdownExpanded = it },
        ) {
            OutlinedTextField(
                value = type,
                onValueChange = {},
                readOnly = true,
                label = { Text("Transaction Type") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeDropdownExpanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(
                expanded = typeDropdownExpanded,
                onDismissRequest = { typeDropdownExpanded = false },
                modifier = Modifier.background(colors.surface),
            ) {
                TransactionType.entries.forEach { txType ->
                    DropdownMenuItem(
                        text = { Text(txType.name, color = colors.content) },
                        onClick = {
                            type = txType.name
                            typeDropdownExpanded = false
                        },
                    )
                }
            }
        }
        OutlinedTextField(
            value = quantity,
            onValueChange = { nextQty ->
                quantity = nextQty
                val q = nextQty.toBigDecimalOrNull()
                val p = price.toBigDecimalOrNull()
                if (q != null && p != null && q > java.math.BigDecimal.ZERO && p > java.math.BigDecimal.ZERO) {
                    amount = q.multiply(p).stripTrailingZeros().toPlainString()
                }
            },
            label = { Text("Quantity") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = price,
            onValueChange = { nextPrice ->
                price = nextPrice
                val q = quantity.toBigDecimalOrNull()
                val p = nextPrice.toBigDecimalOrNull()
                if (q != null && p != null && q > java.math.BigDecimal.ZERO && p > java.math.BigDecimal.ZERO) {
                    amount = q.multiply(p).stripTrailingZeros().toPlainString()
                }
            },
            label = { Text("Price") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it },
            label = { Text("Amount") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = broker,
            onValueChange = { broker = it },
            label = { Text("Broker / AMC / Depository (optional)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsRepository.SUPPORTED_BASE_CURRENCIES.forEach { code ->
                FilterChip(
                    selected = currency.equals(code, ignoreCase = true),
                    onClick = { currency = code },
                    label = { Text("${currencySymbolFor(code)} $code") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.brandSubtle,
                        selectedLabelColor = colors.brand,
                    ),
                )
            }
        }
        Button(
            onClick = {
                onSave(
                    draft?.id,
                    asset,
                    type,
                    quantity,
                    price,
                    amount,
                    assetClass,
                    broker.trim().takeIf(String::isNotBlank),
                    parsedTradeDateMillis,
                    currency,
                )
            },
            enabled = asset.isNotBlank() &&
                com.openfolio.core.data.local.entity.TransactionType.entries.any { it.name == type.trim().uppercase() } &&
                (quantity.isBlank() || quantity.toBigDecimalOrNull()?.let { it.signum() >= 0 } == true) &&
                (price.isBlank() || price.toBigDecimalOrNull()?.let { it.signum() >= 0 } == true) &&
                amount.toBigDecimalOrNull()?.let { it.signum() > 0 } == true &&
                (tradeDateText.isBlank() || parsedTradeDateMillis != null),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text("Save Record")
        }
    }
}

@Composable
private fun NonBlockingAiProgressCard(
    processedPages: Int,
    pageCount: Int,
    stagedCount: Int,
    onPause: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.brandSubtle,
        border = BorderStroke(1.dp, colors.brand.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = colors.brand,
                        strokeWidth = 2.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "AI extraction running (non-blocking)",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.content,
                        )
                        val progressLabel = if (pageCount > 0) {
                            "Page $processedPages of $pageCount · $stagedCount staged"
                        } else {
                            "$stagedCount staged"
                        }
                        Text(
                            text = progressLabel,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.muted,
                        )
                    }
                }
                TextButton(onClick = onPause) {
                    Text("Pause", color = colors.brand)
                }
            }
            if (pageCount > 0) {
                val fraction = (processedPages.toFloat() / pageCount.coerceAtLeast(1)).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.brand,
                    trackColor = colors.surface,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.brand,
                    trackColor = colors.surface,
                )
            }
        }
    }
}

@Composable
private fun BatchProgressControlsCard(
    document: com.openfolio.core.data.local.entity.DocumentEntity,
    stagedCount: Int,
    bannerMessage: String?,
    isProcessing: Boolean,
    onNextBatch: () -> Unit,
    onAutoProcessRemaining: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val hasAlert = !document.extractionError.isNullOrBlank() ||
        document.status == DocumentStatus.FAILED.name
    val fraction = (document.processedPages.toFloat() / document.pageCount.coerceAtLeast(1))
        .coerceIn(0f, 1f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (hasAlert) colors.lossGlyph.copy(alpha = 0.08f) else colors.brandSubtle,
        border = BorderStroke(
            1.dp,
            if (hasAlert) colors.lossGlyph.copy(alpha = 0.3f) else colors.brand.copy(alpha = 0.25f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Page ${document.processedPages} of ${document.pageCount}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.content,
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = colors.surface,
                ) {
                    Text(
                        text = "$stagedCount staged",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.brand,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = colors.brand,
                trackColor = colors.surface,
            )
            if (!bannerMessage.isNullOrBlank()) {
                Text(
                    text = bannerMessage,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (hasAlert) colors.lossGlyph else colors.muted,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onNextBatch,
                    enabled = !isProcessing,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, colors.brand),
                ) {
                    Text(
                        text = "Next ${DocumentRepositoryImpl.DEFAULT_AI_BATCH_PAGES} Pages",
                        color = colors.brand,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onAutoProcessRemaining,
                    enabled = !isProcessing,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                ) {
                    Text(
                        text = "Auto-Process Remaining",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal fun formatEpochMillisToDate(millis: Long): String {
    return try {
        Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
    } catch (_: Exception) {
        "Unknown Date"
    }
}

@Composable
private fun ReviewAdaptiveSplitLayout(
    isWideSplit: Boolean,
    showPreview: Boolean,
    previewVerticalWeight: Float,
    editorVerticalWeight: Float,
    previewContent: @Composable (Modifier) -> Unit,
    editorContent: @Composable (Modifier) -> Unit,
) {
    if (isWideSplit) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (showPreview) {
                previewContent(
                    Modifier
                        .fillMaxHeight()
                        .weight(0.45f),
                )
            }
            editorContent(
                Modifier
                    .fillMaxHeight()
                    .weight(if (showPreview) 0.55f else 1f),
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showPreview) {
                previewContent(
                    Modifier
                        .fillMaxWidth()
                        .weight(previewVerticalWeight),
                )
            }
            editorContent(
                Modifier
                    .fillMaxWidth()
                    .weight(if (!showPreview) 1f else editorVerticalWeight),
            )
        }
    }
}
