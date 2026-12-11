package com.openfolio.feature.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openfolio.core.ui.components.SectionSurfaceCard
import com.openfolio.core.ui.components.responsiveHorizontalPadding
import com.openfolio.core.ui.components.withTabularFigures
import com.openfolio.core.ui.theme.LocalOpenFolioColors

private data class HelpGuideStep(
    val number: Int,
    val title: String,
    val summary: String,
    val details: List<String>,
    val icon: ImageVector,
    val actionLabel: String? = null,
    val actionTarget: HelpActionTarget? = null,
)

private enum class HelpActionTarget {
    INBOX,
    ASSETS,
    SETTINGS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onBack: () -> Unit,
    onNavigateToInbox: () -> Unit = {},
    onNavigateToAssets: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
) {
    val colors = LocalOpenFolioColors.current
    var expandedStepIndex by rememberSaveable { mutableIntStateOf(0) }

    val steps = listOf(
        HelpGuideStep(
            number = 1,
            title = "Configure Privacy & Optional AI",
            summary = "Lock your vault and choose how statements are parsed.",
            details = listOf(
                "Enable App Lock (Biometric / Vault Fallback PIN) in Settings to protect your portfolio at rest with SQLCipher and AES-256-GCM file encryption.",
                "Need to capture a screenshot while App Lock is active? Toggle \"Allow Screenshots\" on in Settings -> Security & Privacy.",
                "For PDF or image statements, add your own API key (Gemini, Grok, OpenAI-compatible) or use local Ollama. CSV, Excel (.xlsx/.xls), and manual entries work with zero AI.",
            ),
            icon = Icons.Filled.Lock,
            actionLabel = "Open Settings",
            actionTarget = HelpActionTarget.SETTINGS,
        ),
        HelpGuideStep(
            number = 2,
            title = "Import Statements or Add Manually",
            summary = "Bring in PDFs, screenshots, CSVs, Excel sheets, or manual trades.",
            details = listOf(
                "Tap Import on Home or Inbox, pick the primary asset class (Stocks, Mutual Funds, FDs, Gold, Property, Bonds, etc.), and choose your file.",
                "Every imported file is encrypted inside private app storage with a SHA-256 integrity digest so nothing is uploaded unless you explicitly trigger AI extraction.",
                "Prefer direct entry? Choose \"Add Manually\" to record a buy, sell, dividend, interest, FD, or property purchase.",
            ),
            icon = Icons.Filled.FileUpload,
            actionLabel = "Go to Inbox",
            actionTarget = HelpActionTarget.INBOX,
        ),
        HelpGuideStep(
            number = 3,
            title = "Unlock PDFs & Extract Transactions",
            summary = "Decrypt password-protected statements and run extraction.",
            details = listOf(
                "If a broker or CAMS PDF is password-protected (typically PAN or DDMMYYYY), enter the password in the Review screen to decrypt pages locally.",
                "For CSV or Excel files, map the Date, Asset, Type, Quantity, Price, and Amount columns once—broker layouts are remembered for future imports.",
                "For multi-page PDFs, AI processes pages in safe batches so you can verify Batch 1 before continuing or auto-processing the rest.",
            ),
            icon = Icons.Filled.AutoAwesome,
        ),
        HelpGuideStep(
            number = 4,
            title = "Verify Against Preview & Save",
            summary = "Inspect extracted rows side-by-side with the source document.",
            details = listOf(
                "Tap any extracted transaction row to jump straight to its source page in the document preview.",
                "Duplicate records already present in your portfolio are automatically flagged and unchecked to prevent double counting.",
                "Use the quick inline editor or full edit form to adjust values, mark uncertain items as DRAFT, then tap Save Confirmed.",
            ),
            icon = Icons.Filled.CheckCircle,
        ),
        HelpGuideStep(
            number = 5,
            title = "Track Valuations, Source Trail & Undo",
            summary = "Monitor FIFO cost basis, live prices, and revert imports anytime.",
            details = listOf(
                "Home displays Net Worth, Assets, Liabilities, Allocation, and Net Worth Trajectory. Tap Refresh Prices or configure automatic background sync in Settings.",
                "Long-press Net Worth or tap \"View Source\" on any transaction/asset to trace numbers back to their exact source document and page.",
                "Need to revert a completed import? Open the document preview or tap Undo on its Inbox card to remove all inserted transactions and recalculate affected assets.",
            ),
            icon = Icons.Filled.Timeline,
            actionLabel = "View Assets",
            actionTarget = HelpActionTarget.ASSETS,
        ),
        HelpGuideStep(
            number = 6,
            title = "Export Backups, CSVs & PDF Reports",
            summary = "Take encrypted backups or generate tax-ready STCG/LTCG reports.",
            details = listOf(
                "Create a password-protected .ofbackup archive in Settings to move your database, encrypted documents, and preferences safely to a new device.",
                "Generate print-ready PDF reports (Capital Gains STCG/LTCG, Portfolio Snapshot, Transaction Ledger) or Excel-ready CSV sheets anytime.",
                "Use the Succession & Legal Dossier export for a tamper-evident Markdown manifest with SHA-256 file hashes.",
            ),
            icon = Icons.Filled.Description,
            actionLabel = "Open Reports & Backups",
            actionTarget = HelpActionTarget.SETTINGS,
        ),
    )

    val quickTips = listOf(
        Triple(
            Icons.Filled.Refresh,
            "Market Prices & Identifiers",
            "Traded stocks, ETFs, mutual funds, and listed bonds use Ticker/ISIN/AMFI codes for live sync. Non-traded assets (FDs, Real Estate, PPF/EPF, Cash) are valued locally without quote lookups.",
        ),
        Triple(
            Icons.AutoMirrored.Filled.Undo,
            "Safe Undo Cascade",
            "Undoing an import deletes all transactions from that document, removes orphaned assets with zero remaining trades, and recalculates FIFO lots across remaining holdings.",
        ),
        Triple(
            Icons.Filled.Shield,
            "Zero-Server Privacy",
            "OpenFolio has no backend servers, ads, or analytics. Enable Local-Only Mode in Settings to block all outbound network calls.",
        ),
    )

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Help & Quick Start",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        Text(
                            text = "Step-by-step guide to OpenFolio",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.content,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.content,
                ),
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
        ) {
            val horizontalPadding = responsiveHorizontalPadding(maxWidth)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            item(key = "help_intro") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.brandSubtle,
                    border = BorderStroke(1.dp, colors.brand.copy(alpha = 0.25f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Local-First Wealth Tracking in 6 Steps",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        Text(
                            text = "Tap any step below to expand detailed instructions and jump straight to the relevant screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                }
            }

            itemsIndexed(steps, key = { _, step -> step.number }) { index, step ->
                val isExpanded = expandedStepIndex == index
                SectionSurfaceCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.animateContentSize(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedStepIndex = if (isExpanded) -1 else index
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (isExpanded) colors.brand else colors.brandSubtle),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = step.number.toString(),
                                    style = MaterialTheme.typography.labelLarge
                                        .copy(fontWeight = FontWeight.Bold)
                                        .withTabularFigures(),
                                    color = if (isExpanded) colors.onAccent else colors.brand,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.content,
                                )
                                Text(
                                    text = step.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.muted,
                                )
                            }
                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse step" else "Expand step",
                                tint = colors.muted,
                            )
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                HorizontalDivider(color = colors.divider)
                                step.details.forEach { bullet ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = colors.brand,
                                        )
                                        Text(
                                            text = bullet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.content,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                if (step.actionLabel != null && step.actionTarget != null) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    OutlinedButton(
                                        onClick = {
                                            when (step.actionTarget) {
                                                HelpActionTarget.INBOX -> onNavigateToInbox()
                                                HelpActionTarget.ASSETS -> onNavigateToAssets()
                                                HelpActionTarget.SETTINGS -> onNavigateToSettings()
                                            }
                                        },
                                        border = BorderStroke(1.dp, colors.brand),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = step.icon,
                                            contentDescription = null,
                                            tint = colors.brand,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(step.actionLabel, color = colors.brand)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "help_tips_header") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Good to Know",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
            }

            item(key = "help_tips_card") {
                SectionSurfaceCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        quickTips.forEachIndexed { idx, (icon, title, body) ->
                            if (idx > 0) {
                                HorizontalDivider(color = colors.divider)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceSubtle),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = colors.brand,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.content,
                                    )
                                    Text(
                                        text = body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted,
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
}
