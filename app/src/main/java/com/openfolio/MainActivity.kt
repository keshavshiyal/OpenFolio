package com.openfolio

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openfolio.core.data.local.DatabasePassphraseProvider
import com.openfolio.core.data.local.DatabasePassphraseProvider.DatabaseKeyState
import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.data.repository.ThemeMode
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.core.ui.theme.OpenFolioTheme
import com.openfolio.feature.navigation.OpenFolioApp
import com.openfolio.feature.screens.OnboardingScreen
import com.openfolio.feature.security.AppLockScreen
import com.openfolio.feature.security.AppLockSessionGuard
import com.openfolio.feature.security.BiometricAuthHelper
import com.openfolio.feature.security.LocalAppLockSessionGuard
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject
    lateinit var databasePassphraseProvider: DatabasePassphraseProvider

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var database: dagger.Lazy<OpenFolioDatabase>

    @Inject
    lateinit var appLockSessionGuard: AppLockSessionGuard

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            val themeMode by settingsRepository.themeModeFlow.collectAsStateWithLifecycle()
            val appLockEnabled by settingsRepository.appLockEnabledFlow.collectAsStateWithLifecycle()
            val allowScreenshots by settingsRepository.allowScreenshotsFlow.collectAsStateWithLifecycle()
            val hasVaultPin by settingsRepository.hasVaultPinFlow.collectAsStateWithLifecycle()
            val onboardingCompleted by settingsRepository.onboardingCompletedFlow.collectAsStateWithLifecycle()
            val baseCurrency by settingsRepository.baseCurrencyFlow.collectAsStateWithLifecycle()
            val localOnlyMode by settingsRepository.localOnlyModeFlow.collectAsStateWithLifecycle()
            val storageInitialized by settingsRepository.storageInitializedFlow.collectAsStateWithLifecycle()

            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(appLockEnabled, allowScreenshots) {
                if (appLockEnabled && !allowScreenshots) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            OpenFolioTheme(darkTheme = darkTheme, dynamicColor = false) {
                val colors = LocalOpenFolioColors.current
                val view = LocalView.current
                val coroutineScope = rememberCoroutineScope()
                if (!view.isInEditMode) {
                    SideEffect {
                        val insetsController = WindowCompat.getInsetsController(window, view)
                        insetsController.isAppearanceLightStatusBars = !darkTheme
                        insetsController.isAppearanceLightNavigationBars = !darkTheme
                        @Suppress("DEPRECATION")
                        window.statusBarColor = android.graphics.Color.TRANSPARENT
                        @Suppress("DEPRECATION")
                        window.navigationBarColor = colors.surface.toArgb()
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background,
                ) {
                    var keyState by remember {
                        mutableStateOf(databasePassphraseProvider.resolveDatabaseKeyState())
                    }

                    var isVaultUnlocked by remember { mutableStateOf(false) }
                    var hasUnlockedOnce by remember { mutableStateOf(false) }
                    var wasBackgrounded by remember { mutableStateOf(false) }
                    var biometricPromptActive by remember { mutableStateOf(false) }
                    var biometricError by remember { mutableStateOf<String?>(null) }

                    LaunchedEffect(storageInitialized, appLockEnabled) {
                        if (storageInitialized && !appLockEnabled) {
                            isVaultUnlocked = true
                            hasUnlockedOnce = true
                        }
                    }

                    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner, appLockEnabled) {
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_STOP -> {
                                    if (appLockEnabled &&
                                        !biometricPromptActive &&
                                        !isChangingConfigurations &&
                                        !appLockSessionGuard.shouldSuppressLock()
                                    ) {
                                        wasBackgrounded = true
                                    }
                                }
                                Lifecycle.Event.ON_START -> {
                                    if (appLockEnabled &&
                                        wasBackgrounded &&
                                        !biometricPromptActive &&
                                        !appLockSessionGuard.shouldSuppressLock()
                                    ) {
                                        wasBackgrounded = false
                                        isVaultUnlocked = false
                                    } else {
                                        wasBackgrounded = false
                                    }
                                }
                                Lifecycle.Event.ON_RESUME -> {
                                    appLockSessionGuard.onActivityResumed()
                                }
                                else -> Unit
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                        }
                    }

                    var checkedUpgradeOnboarding by remember { mutableStateOf(false) }
                    LaunchedEffect(storageInitialized, keyState, onboardingCompleted) {
                        if (storageInitialized &&
                            keyState is DatabaseKeyState.Ready &&
                            !onboardingCompleted &&
                            !checkedUpgradeOnboarding
                        ) {
                            checkedUpgradeOnboarding = true
                            val hasExistingVaultData = withContext(Dispatchers.IO) {
                                runCatching {
                                    val db = database.get()
                                    db.assetDao().getAllOnce().isNotEmpty() ||
                                        db.documentDao().getAllDocumentsOnce().isNotEmpty()
                                }.getOrDefault(false)
                            }
                            if (hasExistingVaultData) {
                                settingsRepository.setOnboardingCompleted(true)
                            }
                        }
                    }

                    when (val state = keyState) {
                        is DatabaseKeyState.Ready -> {
                            CompositionLocalProvider(LocalAppLockSessionGuard provides appLockSessionGuard) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    when {
                                        !storageInitialized -> {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                CircularProgressIndicator(color = colors.brand)
                                            }
                                        }
                                        !onboardingCompleted && (!appLockEnabled || isVaultUnlocked) -> {
                                            OnboardingScreen(
                                                baseCurrency = baseCurrency,
                                                themeMode = themeMode,
                                                appLockEnabled = appLockEnabled,
                                                localOnlyMode = localOnlyMode,
                                                onSelectBaseCurrency = { code ->
                                                    coroutineScope.launch { settingsRepository.setBaseCurrency(code) }
                                                },
                                                onSelectThemeMode = { mode ->
                                                    coroutineScope.launch { settingsRepository.setThemeMode(mode) }
                                                },
                                                onToggleAppLock = { enabled ->
                                                    coroutineScope.launch {
                                                        settingsRepository.setAppLockEnabled(enabled)
                                                        if (!enabled) {
                                                            isVaultUnlocked = true
                                                            hasUnlockedOnce = true
                                                        }
                                                    }
                                                },
                                                onToggleLocalOnlyMode = { enabled ->
                                                    coroutineScope.launch { settingsRepository.setLocalOnlyMode(enabled) }
                                                },
                                                onCompleteOnboarding = {
                                                    coroutineScope.launch {
                                                        isVaultUnlocked = true
                                                        hasUnlockedOnce = true
                                                        settingsRepository.setOnboardingCompleted(true)
                                                    }
                                                },
                                            )
                                        }
                                        isVaultUnlocked || hasUnlockedOnce -> {
                                            OpenFolioApp()
                                        }
                                    }

                                    // Keep OpenFolioApp() mounted once unlocked so system pickers/navigation state
                                    // survive temporary backgrounding, while shielding content when locked.
                                    if (storageInitialized && appLockEnabled && !isVaultUnlocked) {
                                        val bioAvailable = remember {
                                            BiometricAuthHelper.isDeviceUnlockAvailable(this@MainActivity)
                                        }
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            color = colors.background,
                                        ) {
                                            AppLockScreen(
                                                hasVaultPin = hasVaultPin,
                                                biometricsAvailable = bioAvailable,
                                                externalErrorMessage = biometricError,
                                                onRequestBiometricUnlock = {
                                                    BiometricAuthHelper.authenticate(
                                                        activity = this@MainActivity,
                                                        onPromptStarted = { biometricPromptActive = true },
                                                        onPromptEnded = { biometricPromptActive = false },
                                                        onSuccess = {
                                                            biometricError = null
                                                            wasBackgrounded = false
                                                            isVaultUnlocked = true
                                                            hasUnlockedOnce = true
                                                        },
                                                        onError = { msg ->
                                                            biometricError = msg
                                                        },
                                                    )
                                                },
                                                onVerifyPin = { pin -> settingsRepository.verifyVaultPin(pin) },
                                                onUnlocked = {
                                                    biometricError = null
                                                    wasBackgrounded = false
                                                    isVaultUnlocked = true
                                                    hasUnlockedOnce = true
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        is DatabaseKeyState.Corrupted -> {
                            DatabaseRecoveryScreen(
                                reason = state.reason,
                                onRetryUnlock = {
                                    val refreshed = databasePassphraseProvider.resolveDatabaseKeyState(forceRefresh = true)
                                    if (refreshed is DatabaseKeyState.Ready) {
                                        restartProcessCleanly()
                                    } else {
                                        keyState = refreshed
                                    }
                                },
                                onResetStorage = {
                                    if (databasePassphraseProvider.resetCorruptedDatabaseAndKey()) {
                                        restartProcessCleanly()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun restartProcessCleanly() {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        if (launchIntent != null) {
            startActivity(launchIntent)
        }
        finishAffinity()
        Runtime.getRuntime().exit(0)
    }
}

@Composable
private fun DatabaseRecoveryScreen(
    reason: String,
    onRetryUnlock: () -> Unit,
    onResetStorage: () -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    var showConfirmReset by remember { mutableStateOf(false) }

    if (showConfirmReset) {
        AlertDialog(
            onDismissRequest = { showConfirmReset = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Reset Encrypted Database?",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.content,
                )
            },
            text = {
                Text(
                    text = "This will permanently delete the unreadable encrypted local database so OpenFolio can start fresh. You can restore your portfolio afterward from an .ofbackup archive in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmReset = false
                        onResetStorage()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.lossGlyph,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Reset Database")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmReset = false }) {
                    Text("Cancel", color = colors.muted)
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.lossSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.lossGlyph,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    text = "Encrypted Storage Locked",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.content,
                )
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.content,
                )
                Text(
                    text = "OpenFolio preserved your encrypted database instead of overwriting it. Retry after unlocking your device, or reset storage to start fresh and restore from an encrypted backup.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRetryUnlock,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brand,
                        contentColor = colors.onAccent,
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Retry Unlock", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = { showConfirmReset = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    border = BorderStroke(1.dp, colors.lossGlyph),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.lossGlyph),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Reset Encrypted Database", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
