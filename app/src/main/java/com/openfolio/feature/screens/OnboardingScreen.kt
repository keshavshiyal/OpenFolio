package com.openfolio.feature.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import com.openfolio.core.ui.components.currencySymbolFor
import com.openfolio.core.ui.theme.LocalOpenFolioColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    baseCurrency: String,
    themeMode: ThemeMode,
    appLockEnabled: Boolean,
    localOnlyMode: Boolean,
    onSelectBaseCurrency: (String) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleLocalOnlyMode: (Boolean) -> Unit,
    onCompleteOnboarding: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var currentStep by rememberSaveable { mutableIntStateOf(0) }
    val totalSteps = 3

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(totalSteps) { index ->
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (index == currentStep) 28.dp else 10.dp)
                            .clip(CircleShape)
                            .background(if (index <= currentStep) colors.brand else colors.border),
                    )
                }
            }
            TextButton(onClick = onCompleteOnboarding) {
                Text("Skip", color = colors.muted)
            }
        }

        AnimatedContent(
            targetState = currentStep,
            label = "onboarding_step",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) { step ->
            when (step) {
                0 -> OnboardingHeroStep(
                    icon = Icons.Filled.Shield,
                    badge = "LOCAL-FIRST PRIVACY",
                    title = "Your wealth ledger stays on your device",
                    description = "OpenFolio stores transactions in an encrypted SQLCipher database and encrypts every imported statement using Android Keystore AES-256-GCM. Cloud backups and analytics telemetry are disabled by default.",
                    highlights = listOf(
                        "Zero developer servers, accounts, or tracking SDKs",
                        "SHA-256 tamper-evident file digests & transaction deduplication",
                        "Passphrase-encrypted .ofbackup archives you control",
                    ),
                )
                1 -> OnboardingHeroStep(
                    icon = Icons.Filled.AutoAwesome,
                    badge = "AUDITABLE EXTRACTION",
                    title = "Turn statements into verified numbers",
                    description = "Import bank PDFs, scanned images, CSVs, or Excel sheets. Review extracted trades side-by-side against the source document with math checksums before committing anything to your portfolio.",
                    highlights = listOf(
                        "On-device PDF text extraction, ML Kit OCR, & zero-AI CSV/XLSX mapping",
                        "PII redaction strips PAN, Aadhaar, phones & folio labels before BYOK AI",
                        "Connect Gemini, Grok, OpenAI-compatible APIs, or local Ollama",
                    ),
                )
                else -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(colors.brandSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = colors.brand,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Text(
                        text = "Configure your vault",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.content,
                    )
                    Text(
                        text = "Choose your reporting currency, theme, and privacy defaults. You can update these anytime in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Portfolio Base Currency",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SettingsRepository.SUPPORTED_BASE_CURRENCIES.forEach { code ->
                                    FilterChip(
                                        selected = baseCurrency == code,
                                        onClick = { onSelectBaseCurrency(code) },
                                        shape = CircleShape,
                                        label = { Text("${currencySymbolFor(code)} $code") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colors.brandSubtle,
                                            selectedLabelColor = colors.brand,
                                            containerColor = colors.surfaceSubtle,
                                            labelColor = colors.content,
                                        ),
                                    )
                                }
                            }

                            Text(
                                text = "Appearance Theme",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.content,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = themeMode == mode,
                                        onClick = { onSelectThemeMode(mode) },
                                        shape = CircleShape,
                                        label = {
                                            Text(
                                                mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colors.brandSubtle,
                                            selectedLabelColor = colors.brand,
                                            containerColor = colors.surfaceSubtle,
                                            labelColor = colors.content,
                                        ),
                                    )
                                }
                            }

                            OnboardingSwitchRow(
                                title = "App Lock (Biometric / PIN)",
                                subtitle = "Require authentication whenever opening OpenFolio",
                                checked = appLockEnabled,
                                onCheckedChange = onToggleAppLock,
                            )

                            OnboardingSwitchRow(
                                title = "Local-Only Mode",
                                subtitle = "Disable external market quotes and cloud AI APIs",
                                checked = localOnlyMode,
                                onCheckedChange = onToggleLocalOnlyMode,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (currentStep > 0) {
                OutlinedButton(
                    onClick = { currentStep-- },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.border),
                ) {
                    Text("Back", color = colors.content)
                }
            }
            Button(
                onClick = {
                    if (currentStep < totalSteps - 1) {
                        currentStep++
                    } else {
                        onCompleteOnboarding()
                    }
                },
                modifier = Modifier
                    .weight(if (currentStep > 0) 1.5f else 1f)
                    .defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text(if (currentStep < totalSteps - 1) "Continue" else "Enter OpenFolio")
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = if (currentStep < totalSteps - 1) Icons.AutoMirrored.Filled.ArrowForward else Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun OnboardingHeroStep(
    icon: ImageVector,
    badge: String,
    title: String,
    description: String,
    highlights: List<String>,
) {
    val colors = LocalOpenFolioColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.brandSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.brand,
                modifier = Modifier.size(32.dp),
            )
        }
        Surface(
            shape = CircleShape,
            color = colors.brandSubtle,
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.brand,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.content,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                highlights.forEach { line ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = colors.brand,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.content,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.content,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.brand,
            ),
        )
    }
}
