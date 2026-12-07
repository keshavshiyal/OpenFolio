package com.openfolio.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openfolio.core.data.local.DocumentVaultAuditResult
import com.openfolio.core.data.local.VaultAuditStatus
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.domain.model.SourceTrailData
import com.openfolio.core.domain.model.SourceTrailDocumentEntry
import com.openfolio.core.domain.model.SourceTrailOrigin
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.feature.assets.toDisplayTitle
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Interactive data-lineage inspector modal showing how Net Worth / Asset / Transaction
 * figures trace to cryptographically verified Vault documents and source pages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceTrailBottomSheet(
    state: SourceTrailUiState,
    showValues: Boolean,
    onDismiss: () -> Unit,
    onOpenDocumentPage: (documentId: String, page: Int?) -> Unit,
    onNavigateToAsset: ((assetId: String) -> Unit)? = null,
) {
    val colors = LocalOpenFolioColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
    ) {
        when (state) {
            SourceTrailUiState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = colors.brand)
                    Text(
                        text = "Verifying cryptographic source trail...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            }

            is SourceTrailUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = colors.lossGlyph,
                        )
                        Text(
                            text = "Source Trail Unavailable",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                    }
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.brand,
                            contentColor = colors.onAccent,
                        ),
                    ) {
                        Text("Close")
                    }
                }
            }

            is SourceTrailUiState.Loaded -> {
                SourceTrailLoadedContent(
                    data = state.data,
                    showValues = showValues,
                    onDismiss = onDismiss,
                    onOpenDocumentPage = onOpenDocumentPage,
                    onNavigateToAsset = onNavigateToAsset,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceTrailLoadedContent(
    data: SourceTrailData,
    showValues: Boolean,
    onDismiss: () -> Unit,
    onOpenDocumentPage: (String, Int?) -> Unit,
    onNavigateToAsset: ((String) -> Unit)?,
) {
    val colors = LocalOpenFolioColors.current
    val clipboard = LocalClipboardManager.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()) }

    val copyText: (String, String) -> Unit = { label, text ->
        clipboard.setText(AnnotatedString(text))
        copiedLabel = label
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Source Trail & Proof",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.content,
                )
                data.summaryNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            }
            copiedLabel?.let { label ->
                StatusPill(
                    label = "Copied $label",
                    foreground = colors.gainGlyph,
                    background = colors.gainSubtle,
                )
            }
        }

        // Lineage Chain Pills: Net Worth -> Asset -> Transaction -> Document
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(
                label = if (data.portfolioNetWorth != null && showValues) {
                    "Net Worth ${formatCurrency(data.portfolioNetWorth, data.portfolioCurrency)}"
                } else {
                    "Net Worth"
                },
                foreground = colors.brand,
                background = colors.brandSubtle,
            )
            data.asset?.let { asset ->
                StatusPill(
                    label = "→ ${asset.displayName}",
                    foreground = colors.content,
                    background = colors.surfaceSubtle,
                )
            }
            data.focusedTransaction?.let { tx ->
                StatusPill(
                    label = "→ ${tx.type.name} (${tx.tradeDate.format(dateFormatter)})",
                    foreground = colors.content,
                    background = colors.surfaceSubtle,
                )
            }
            data.focusedDocument?.let { doc ->
                val pageSuffix = data.focusedPage?.let { " • p.$it" }.orEmpty()
                StatusPill(
                    label = "→ ${doc.fileName}$pageSuffix",
                    foreground = colors.infoGlyph,
                    background = colors.infoSubtle,
                )
            }
        }

        // Focused Transaction Card
        data.focusedTransaction?.let { tx ->
            SectionSurfaceCard(
                containerColor = colors.surfaceSubtle,
                cornerRadius = 14.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Transaction Record",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.content,
                        )
                        StatusPill(
                            label = tx.status.name,
                            foreground = colors.brand,
                            background = colors.brandSubtle,
                        )
                    }
                    TrailKeyValueRow("Date", tx.tradeDate.format(dateFormatter))
                    TrailKeyValueRow(
                        "Net Amount",
                        if (showValues) formatCurrency(tx.netAmount, tx.currency) else "— — —",
                    )
                    if (tx.quantity != null && tx.quantity > BigDecimal.ZERO) {
                        TrailKeyValueRow(
                            "Quantity",
                            tx.quantity.stripTrailingZeros().toPlainString(),
                        )
                    }
                    if (tx.unitPrice != null && tx.unitPrice > BigDecimal.ZERO) {
                        TrailKeyValueRow(
                            "Unit Price",
                            if (showValues) formatUnitPrice(tx.unitPrice, tx.currency) else "— — —",
                        )
                    }
                    tx.broker?.takeIf { it.isNotBlank() }?.let {
                        TrailKeyValueRow("Broker / Account", it)
                    }
                    val originText = when {
                        tx.documentId.isNullOrBlank() || tx.documentId.startsWith("manual_") ->
                            "● Manual Entry"
                        tx.confidence != null -> {
                            val pct = BigDecimal.valueOf(tx.confidence)
                                .multiply(BigDecimal(100))
                                .setScale(0, RoundingMode.HALF_UP)
                                .max(BigDecimal.ZERO)
                                .min(BigDecimal(100))
                                .toInt()
                            "◐ AI / Document ($pct% confidence)"
                        }
                        else -> "○ Structured Parser"
                    }
                    TrailKeyValueRow("Provenance", originText)

                    HorizontalDivider(color = colors.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Transaction Fingerprint",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                            Text(
                                text = tx.fingerprint,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ).withTabularFigures(),
                                color = colors.content,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { copyText("Fingerprint", tx.fingerprint) }) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copy fingerprint",
                                tint = colors.brand,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Focused Cryptographic Document Card
        data.focusedDocument?.let { doc ->
            val isPhysicalDoc = !doc.id.startsWith("manual_") && doc.localPath.isNotBlank()
            DocumentProofCard(
                document = doc,
                auditResult = data.focusedAuditResult,
                page = data.focusedPage,
                showOpenAction = isPhysicalDoc,
                onCopyHash = { copyText("SHA-256", doc.fileHash) },
                onOpenDocumentPage = { page ->
                    onDismiss()
                    onOpenDocumentPage(doc.id, page)
                },
            )
        }

        // Asset Jump Action (when inspecting Asset or Transaction)
        data.asset?.takeIf { onNavigateToAsset != null }?.let { asset ->
            OutlinedButton(
                onClick = {
                    onDismiss()
                    onNavigateToAsset?.invoke(asset.id)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.border),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.brand,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Open ${asset.displayName} Detail",
                    color = colors.brand,
                )
            }
        }

        // Additional Linked Documents (for Asset or Net Worth trails)
        val extraDocs = data.linkedDocuments.filter { it.document.id != data.focusedDocument?.id }
        if (extraDocs.isNotEmpty() || (data.focusedDocument == null && data.linkedDocuments.isNotEmpty())) {
            val docsToShow = if (data.focusedDocument == null) data.linkedDocuments else extraDocs
            Text(
                text = "Linked Vault Documents (${docsToShow.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
            docsToShow.forEach { entry ->
                LinkedDocumentRow(
                    entry = entry,
                    onCopyHash = { copyText("SHA-256", entry.document.fileHash) },
                    onOpenPage = { targetPage ->
                        onDismiss()
                        onOpenDocumentPage(entry.document.id, targetPage)
                    },
                )
            }
        }

        // Top Holdings (for Net Worth trail)
        if (data.origin == SourceTrailOrigin.NET_WORTH && data.topAssets.isNotEmpty()) {
            Text(
                text = "Core Portfolio Holdings",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
            GroupedListCard(cornerRadius = 14.dp) {
                data.topAssets.forEachIndexed { idx, asset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = onNavigateToAsset != null) {
                                onDismiss()
                                onNavigateToAsset?.invoke(asset.id)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = asset.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = asset.assetClass.toDisplayTitle(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        MoneyText(
                            amount = asset.totalInvested,
                            showValues = showValues,
                            style = MoneyTextStyle.Body,
                            currencyCode = asset.currency,
                        )
                    }
                    if (idx < data.topAssets.lastIndex) {
                        HorizontalDivider(color = colors.divider)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentProofCard(
    document: DocumentEntity,
    auditResult: DocumentVaultAuditResult?,
    page: Int?,
    showOpenAction: Boolean,
    onCopyHash: () -> Unit,
    onOpenDocumentPage: (Int?) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val (auditLabel, auditFg, auditBg, auditIcon) = resolveAuditVisuals(auditResult)

    SectionSurfaceCard(
        containerColor = colors.surfaceSubtle,
        cornerRadius = 14.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Description,
                        contentDescription = null,
                        tint = colors.brand,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = document.fileName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(
                    label = auditLabel,
                    foreground = auditFg,
                    background = auditBg,
                    leadingIcon = auditIcon,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (document.fileSize > 0L) {
                    StatusPill(
                        label = formatByteSize(document.fileSize),
                        foreground = colors.muted,
                        background = colors.surface,
                    )
                }
                if (auditResult?.isEncryptedAtRest == true) {
                    StatusPill(
                        label = "AES-256 Encrypted",
                        foreground = colors.brand,
                        background = colors.brandSubtle,
                        leadingIcon = Icons.Filled.Lock,
                    )
                }
                if (page != null && page > 0) {
                    StatusPill(
                        label = "Page $page",
                        foreground = colors.infoGlyph,
                        background = colors.infoSubtle,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SHA-256 Digest",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Text(
                        text = document.fileHash,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ).withTabularFigures(),
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onCopyHash) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy SHA-256",
                        tint = colors.brand,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (showOpenAction) {
                Button(
                    onClick = { onOpenDocumentPage(page) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (page != null && page > 0) {
                            "Open Page $page in Viewer"
                        } else {
                            "Open Document in Viewer"
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkedDocumentRow(
    entry: SourceTrailDocumentEntry,
    onCopyHash: () -> Unit,
    onOpenPage: (Int?) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val doc = entry.document
    val isPhysical = !doc.id.startsWith("manual_") && doc.localPath.isNotBlank()
    val (auditLabel, auditFg, auditBg, auditIcon) = resolveAuditVisuals(entry.auditResult)
    val defaultPage = entry.matchedPages.firstOrNull() ?: 1.takeIf { isPhysical }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = doc.fileName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusPill(
                    label = auditLabel,
                    foreground = auditFg,
                    background = auditBg,
                    leadingIcon = auditIcon,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "SHA-256: ${doc.fileHash}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ).withTabularFigures(),
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onCopyHash,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy SHA-256",
                        tint = colors.brand,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (isPhysical) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    entry.matchedPages.forEach { page ->
                        TextButton(
                            onClick = { onOpenPage(page) },
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                        ) {
                            Text(
                                text = "Open Page $page",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.brand,
                            )
                        }
                    }
                    if (entry.matchedPages.isEmpty()) {
                        TextButton(
                            onClick = { onOpenPage(defaultPage) },
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                        ) {
                            Text(
                                text = "Open in Viewer",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.brand,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrailKeyValueRow(
    label: String,
    value: String,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium).withTabularFigures(),
            color = colors.content,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

private data class AuditVisuals(
    val label: String,
    val foreground: androidx.compose.ui.graphics.Color,
    val background: androidx.compose.ui.graphics.Color,
    val icon: ImageVector,
)

@Composable
private fun resolveAuditVisuals(result: DocumentVaultAuditResult?): AuditVisuals {
    val colors = LocalOpenFolioColors.current
    return when (result?.status) {
        VaultAuditStatus.VERIFIED_INTACT -> AuditVisuals(
            label = "Audit Verified",
            foreground = colors.gainGlyph,
            background = colors.gainSubtle,
            icon = Icons.Filled.VerifiedUser,
        )
        VaultAuditStatus.ENCRYPTED_HASH_MISMATCH -> AuditVisuals(
            label = "Hash Mismatch",
            foreground = colors.lossGlyph,
            background = colors.lossSubtle,
            icon = Icons.Filled.Warning,
        )
        VaultAuditStatus.FILE_MISSING -> AuditVisuals(
            label = "File Missing",
            foreground = colors.lossGlyph,
            background = colors.lossSubtle,
            icon = Icons.Filled.Warning,
        )
        VaultAuditStatus.MANUAL_ENTRY -> AuditVisuals(
            label = "Manual Ledger",
            foreground = colors.muted,
            background = colors.surface,
            icon = Icons.Filled.Shield,
        )
        null -> AuditVisuals(
            label = "Stored",
            foreground = colors.infoGlyph,
            background = colors.infoSubtle,
            icon = Icons.Filled.CheckCircle,
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
