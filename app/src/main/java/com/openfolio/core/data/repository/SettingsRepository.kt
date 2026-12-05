package com.openfolio.core.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.openfolio.core.data.remote.ai.AiProviderType
import com.openfolio.core.di.ApplicationScope
import com.openfolio.core.domain.market.GoldPriceBasis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Singleton
class SettingsRepository internal constructor(
    private val securePrefs: SharedPreferences,
    private val uiPrefs: SharedPreferences,
    private val legacyFallbackPrefs: SharedPreferences?,
    private val keyProvider: () -> SecretKey,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    applicationScope: CoroutineScope? = null,
    private val deleteLegacyFallbackFn: () -> Unit = {},
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @ApplicationScope applicationScope: CoroutineScope,
    ) : this(
        securePrefs = context.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE),
        uiPrefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE),
        legacyFallbackPrefs = context.getSharedPreferences(LEGACY_FALLBACK_PREFS_NAME, Context.MODE_PRIVATE),
        keyProvider = { getOrCreateSettingsKey() },
        ioDispatcher = Dispatchers.IO,
        applicationScope = applicationScope,
        deleteLegacyFallbackFn = {
            try {
                context.deleteSharedPreferences(LEGACY_FALLBACK_PREFS_NAME)
            } catch (_: Exception) {
                // Ignore cleanup failure on legacy preferences file.
            }
        },
    )

    private val _aiProvider = MutableStateFlow(AiProviderType.GEMINI)
    val aiProviderFlow: StateFlow<AiProviderType> = _aiProvider.asStateFlow()

    private val _geminiApiKey = MutableStateFlow("")
    val geminiApiKeyFlow: StateFlow<String> = _geminiApiKey.asStateFlow()

    private val _geminiModelName = MutableStateFlow(DEFAULT_GEMINI_MODEL_NAME)
    val geminiModelNameFlow: StateFlow<String> = _geminiModelName.asStateFlow()

    private val _grokApiKey = MutableStateFlow("")
    val grokApiKeyFlow: StateFlow<String> = _grokApiKey.asStateFlow()

    private val _grokModelName = MutableStateFlow(DEFAULT_GROK_MODEL_NAME)
    val grokModelNameFlow: StateFlow<String> = _grokModelName.asStateFlow()

    private val _showValues = MutableStateFlow(true)
    val showValuesFlow: StateFlow<Boolean> = _showValues.asStateFlow()

    private val _baseCurrency = MutableStateFlow(DEFAULT_BASE_CURRENCY)
    val baseCurrencyFlow: StateFlow<String> = _baseCurrency.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeModeFlow: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _compactMode = MutableStateFlow(false)
    val compactModeFlow: StateFlow<Boolean> = _compactMode.asStateFlow()

    private val _autoPriceSyncEnabled = MutableStateFlow(true)
    val autoPriceSyncEnabledFlow: StateFlow<Boolean> = _autoPriceSyncEnabled.asStateFlow()

    private val _priceSyncIntervalHours = MutableStateFlow(DEFAULT_PRICE_SYNC_INTERVAL_HOURS)
    val priceSyncIntervalHoursFlow: StateFlow<Int> = _priceSyncIntervalHours.asStateFlow()

    private val _priceSyncWifiOnly = MutableStateFlow(false)
    val priceSyncWifiOnlyFlow: StateFlow<Boolean> = _priceSyncWifiOnly.asStateFlow()

    private val _goldPriceBasis = MutableStateFlow(GoldPriceBasis.INTERNATIONAL_SPOT)
    val goldPriceBasisFlow: StateFlow<GoldPriceBasis> = _goldPriceBasis.asStateFlow()

    private val _lastMarketSyncAtMillis = MutableStateFlow<Long?>(null)
    val lastMarketSyncAtMillisFlow: StateFlow<Long?> = _lastMarketSyncAtMillis.asStateFlow()

    private val _lastMarketSyncSummary = MutableStateFlow<String?>(null)
    val lastMarketSyncSummaryFlow: StateFlow<String?> = _lastMarketSyncSummary.asStateFlow()

    private val _apiKeyStorageError = MutableStateFlow<String?>(null)
    val apiKeyStorageError: StateFlow<String?> = _apiKeyStorageError.asStateFlow()

    private val _grokApiKeyStorageError = MutableStateFlow<String?>(null)
    val grokApiKeyStorageError: StateFlow<String?> = _grokApiKeyStorageError.asStateFlow()

    @Volatile
    private var initializedFromStorage = false

    private val lock = Any()

    init {
        if (applicationScope != null) {
            applicationScope.launch(ioDispatcher) {
                ensureInitialized()
            }
        } else {
            ensureInitialized()
        }
    }

    private fun ensureInitialized() {
        if (initializedFromStorage) return
        synchronized(lock) {
            if (initializedFromStorage) return
            migrateLegacyFallbackIfPresent()
            _aiProvider.value = readAiProviderLocked()
            _geminiApiKey.value = readEncryptedKeyLocked(
                ivPrefKey = KEY_GEMINI_API_KEY_IV,
                ctPrefKey = KEY_GEMINI_API_KEY_CIPHERTEXT,
                providerLabel = "Gemini",
                errorFlow = _apiKeyStorageError,
            )
            _geminiModelName.value = readModelNameLocked()
            _grokApiKey.value = readEncryptedKeyLocked(
                ivPrefKey = KEY_GROK_API_KEY_IV,
                ctPrefKey = KEY_GROK_API_KEY_CIPHERTEXT,
                providerLabel = "Grok",
                errorFlow = _grokApiKeyStorageError,
            )
            _grokModelName.value = readGrokModelNameLocked()
            _showValues.value = readShowValuesLocked()
            _baseCurrency.value = readBaseCurrencyLocked()
            _themeMode.value = readThemeModeLocked()
            _compactMode.value = readCompactModeLocked()
            _autoPriceSyncEnabled.value = readAutoPriceSyncEnabledLocked()
            _priceSyncIntervalHours.value = readPriceSyncIntervalHoursLocked()
            _priceSyncWifiOnly.value = readPriceSyncWifiOnlyLocked()
            _goldPriceBasis.value = readGoldPriceBasisLocked()
            _lastMarketSyncAtMillis.value = readLastMarketSyncAtLocked()
            _lastMarketSyncSummary.value = readLastMarketSyncSummaryLocked()
            initializedFromStorage = true
        }
    }

    fun getAiProviderType(): AiProviderType {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readAiProviderLocked()
            _aiProvider.value = resolved
            resolved
        }
    }

    suspend fun setAiProviderType(provider: AiProviderType) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putString(KEY_AI_PROVIDER, provider.name).commit()
            _aiProvider.value = provider
        }
    }

    fun getActiveApiKey(): String = when (getAiProviderType()) {
        AiProviderType.GEMINI -> getGeminiApiKey()
        AiProviderType.GROK -> getGrokApiKey()
    }

    fun getActiveModelName(): String = when (getAiProviderType()) {
        AiProviderType.GEMINI -> getGeminiModelName()
        AiProviderType.GROK -> getGrokModelName()
    }

    fun getGeminiApiKey(): String {
        ensureInitialized()
        return synchronized(lock) {
            val loaded = readEncryptedKeyLocked(
                ivPrefKey = KEY_GEMINI_API_KEY_IV,
                ctPrefKey = KEY_GEMINI_API_KEY_CIPHERTEXT,
                providerLabel = "Gemini",
                errorFlow = _apiKeyStorageError,
            )
            _geminiApiKey.value = loaded
            loaded
        }
    }

    suspend fun setGeminiApiKey(apiKey: String) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            writeEncryptedKeyLocked(
                apiKey = apiKey,
                ivPrefKey = KEY_GEMINI_API_KEY_IV,
                ctPrefKey = KEY_GEMINI_API_KEY_CIPHERTEXT,
                keyFlow = _geminiApiKey,
                errorFlow = _apiKeyStorageError,
            )
        }
    }

    suspend fun clearCorruptedApiKey() = withContext(ioDispatcher) {
        synchronized(lock) {
            clearEncryptedKeyLocked(
                ivPrefKey = KEY_GEMINI_API_KEY_IV,
                ctPrefKey = KEY_GEMINI_API_KEY_CIPHERTEXT,
                keyFlow = _geminiApiKey,
                errorFlow = _apiKeyStorageError,
            )
        }
    }

    fun getGrokApiKey(): String {
        ensureInitialized()
        return synchronized(lock) {
            val loaded = readEncryptedKeyLocked(
                ivPrefKey = KEY_GROK_API_KEY_IV,
                ctPrefKey = KEY_GROK_API_KEY_CIPHERTEXT,
                providerLabel = "Grok",
                errorFlow = _grokApiKeyStorageError,
            )
            _grokApiKey.value = loaded
            loaded
        }
    }

    suspend fun setGrokApiKey(apiKey: String) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            writeEncryptedKeyLocked(
                apiKey = apiKey,
                ivPrefKey = KEY_GROK_API_KEY_IV,
                ctPrefKey = KEY_GROK_API_KEY_CIPHERTEXT,
                keyFlow = _grokApiKey,
                errorFlow = _grokApiKeyStorageError,
            )
        }
    }

    suspend fun clearCorruptedGrokApiKey() = withContext(ioDispatcher) {
        synchronized(lock) {
            clearEncryptedKeyLocked(
                ivPrefKey = KEY_GROK_API_KEY_IV,
                ctPrefKey = KEY_GROK_API_KEY_CIPHERTEXT,
                keyFlow = _grokApiKey,
                errorFlow = _grokApiKeyStorageError,
            )
        }
    }

    fun getGeminiModelName(): String {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readModelNameLocked()
            _geminiModelName.value = resolved
            resolved
        }
    }

    suspend fun setGeminiModelName(modelName: String) = withContext(ioDispatcher) {
        ensureInitialized()
        val resolved = modelName.trim().ifBlank { DEFAULT_GEMINI_MODEL_NAME }
        synchronized(lock) {
            uiPrefs.edit().putString(KEY_GEMINI_MODEL_NAME, resolved).commit()
            _geminiModelName.value = resolved
        }
    }

    fun getGrokModelName(): String {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readGrokModelNameLocked()
            _grokModelName.value = resolved
            resolved
        }
    }

    suspend fun setGrokModelName(modelName: String) = withContext(ioDispatcher) {
        ensureInitialized()
        val resolved = modelName.trim().ifBlank { DEFAULT_GROK_MODEL_NAME }
        synchronized(lock) {
            uiPrefs.edit().putString(KEY_GROK_MODEL_NAME, resolved).commit()
            _grokModelName.value = resolved
        }
    }

    fun getShowValues(): Boolean {
        ensureInitialized()
        return synchronized(lock) {
            val show = readShowValuesLocked()
            _showValues.value = show
            show
        }
    }

    suspend fun setShowValues(show: Boolean) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putBoolean(KEY_SHOW_VALUES, show).commit()
            _showValues.value = show
        }
    }

    suspend fun toggleShowValues() = withContext(ioDispatcher) {
        ensureInitialized()
        val next = synchronized(lock) { !_showValues.value }
        setShowValues(next)
    }

    fun getBaseCurrency(): String {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readBaseCurrencyLocked()
            _baseCurrency.value = resolved
            resolved
        }
    }

    suspend fun setBaseCurrency(currencyCode: String) = withContext(ioDispatcher) {
        ensureInitialized()
        val resolved = currencyCode.trim().uppercase().takeIf { it in SUPPORTED_BASE_CURRENCIES }
            ?: DEFAULT_BASE_CURRENCY
        synchronized(lock) {
            uiPrefs.edit().putString(KEY_BASE_CURRENCY, resolved).commit()
            _baseCurrency.value = resolved
        }
    }

    fun getThemeMode(): ThemeMode {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readThemeModeLocked()
            _themeMode.value = resolved
            resolved
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putString(KEY_THEME_MODE, mode.name).commit()
            _themeMode.value = mode
        }
    }

    fun getCompactMode(): Boolean {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readCompactModeLocked()
            _compactMode.value = resolved
            resolved
        }
    }

    suspend fun setCompactMode(enabled: Boolean) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putBoolean(KEY_COMPACT_MODE, enabled).commit()
            _compactMode.value = enabled
        }
    }

    fun getAutoPriceSyncEnabled(): Boolean {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readAutoPriceSyncEnabledLocked()
            _autoPriceSyncEnabled.value = resolved
            resolved
        }
    }

    suspend fun setAutoPriceSyncEnabled(enabled: Boolean) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putBoolean(KEY_AUTO_PRICE_SYNC_ENABLED, enabled).commit()
            _autoPriceSyncEnabled.value = enabled
        }
    }

    fun getPriceSyncIntervalHours(): Int {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readPriceSyncIntervalHoursLocked()
            _priceSyncIntervalHours.value = resolved
            resolved
        }
    }

    suspend fun setPriceSyncIntervalHours(hours: Int) = withContext(ioDispatcher) {
        ensureInitialized()
        val resolved = hours.takeIf { it in SUPPORTED_PRICE_SYNC_INTERVALS } ?: DEFAULT_PRICE_SYNC_INTERVAL_HOURS
        synchronized(lock) {
            uiPrefs.edit().putInt(KEY_PRICE_SYNC_INTERVAL_HOURS, resolved).commit()
            _priceSyncIntervalHours.value = resolved
        }
    }

    fun getPriceSyncWifiOnly(): Boolean {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readPriceSyncWifiOnlyLocked()
            _priceSyncWifiOnly.value = resolved
            resolved
        }
    }

    suspend fun setPriceSyncWifiOnly(wifiOnly: Boolean) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putBoolean(KEY_PRICE_SYNC_WIFI_ONLY, wifiOnly).commit()
            _priceSyncWifiOnly.value = wifiOnly
        }
    }

    fun getGoldPriceBasis(): GoldPriceBasis {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readGoldPriceBasisLocked()
            _goldPriceBasis.value = resolved
            resolved
        }
    }

    suspend fun setGoldPriceBasis(basis: GoldPriceBasis) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            uiPrefs.edit().putString(KEY_GOLD_PRICE_BASIS, basis.name).commit()
            _goldPriceBasis.value = basis
        }
    }

    fun getLastMarketSyncAtMillis(): Long? {
        ensureInitialized()
        return synchronized(lock) {
            val resolved = readLastMarketSyncAtLocked()
            _lastMarketSyncAtMillis.value = resolved
            resolved
        }
    }

    suspend fun recordMarketSyncResult(timestampMillis: Long, summaryMessage: String?) = withContext(ioDispatcher) {
        ensureInitialized()
        synchronized(lock) {
            val editor = uiPrefs.edit().putLong(KEY_LAST_MARKET_SYNC_AT, timestampMillis)
            if (summaryMessage != null) {
                editor.putString(KEY_LAST_MARKET_SYNC_SUMMARY, summaryMessage)
            } else {
                editor.remove(KEY_LAST_MARKET_SYNC_SUMMARY)
            }
            editor.commit()
            _lastMarketSyncAtMillis.value = timestampMillis
            _lastMarketSyncSummary.value = summaryMessage
        }
    }

    private fun writeEncryptedKeyLocked(
        apiKey: String,
        ivPrefKey: String,
        ctPrefKey: String,
        keyFlow: MutableStateFlow<String>,
        errorFlow: MutableStateFlow<String?>,
    ) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            val cleared = securePrefs.edit()
                .remove(ivPrefKey)
                .remove(ctPrefKey)
                .commit()
            check(cleared) { "Unable to clear stored API key." }
            errorFlow.value = null
            keyFlow.value = ""
            return
        }

        try {
            val key = keyProvider()
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key)
            }
            val ivB64 = Base64.getEncoder().encodeToString(cipher.iv)
            val ctB64 = Base64.getEncoder().encodeToString(
                cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8)),
            )
            val committed = securePrefs.edit()
                .putString(ivPrefKey, ivB64)
                .putString(ctPrefKey, ctB64)
                .commit()
            check(committed) { "Failed to persist encrypted API key." }
            errorFlow.value = null
            keyFlow.value = trimmed
        } catch (e: GeneralSecurityException) {
            errorFlow.value =
                "Secure hardware storage rejected encryption. Please unlock your screen lock or reset the stored API key."
            throw IllegalStateException("Unable to encrypt API key via Android Keystore.", e)
        }
    }

    private fun clearEncryptedKeyLocked(
        ivPrefKey: String,
        ctPrefKey: String,
        keyFlow: MutableStateFlow<String>,
        errorFlow: MutableStateFlow<String?>,
    ) {
        securePrefs.edit()
            .remove(ivPrefKey)
            .remove(ctPrefKey)
            .commit()
        errorFlow.value = null
        keyFlow.value = ""
    }

    private fun readEncryptedKeyLocked(
        ivPrefKey: String,
        ctPrefKey: String,
        providerLabel: String,
        errorFlow: MutableStateFlow<String?>,
    ): String {
        val ivStr = securePrefs.getString(ivPrefKey, null)
        val ctStr = securePrefs.getString(ctPrefKey, null)
        if (ivStr == null && ctStr == null) {
            errorFlow.value = null
            return ""
        }
        if (ivStr == null || ctStr == null) {
            errorFlow.value =
                "Encrypted $providerLabel API key metadata is incomplete. Reset and re-enter your API key."
            return ""
        }
        return try {
            val iv = Base64.getDecoder().decode(ivStr)
            val ct = Base64.getDecoder().decode(ctStr)
            val key = keyProvider()
            val plain = Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                doFinal(ct)
            }
            errorFlow.value = null
            String(plain, StandardCharsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            errorFlow.value =
                "Unable to decrypt stored $providerLabel API key (Keystore changed or corrupted). Reset and re-enter your API key."
            ""
        } catch (_: IllegalArgumentException) {
            errorFlow.value =
                "Stored $providerLabel API key payload is malformed. Reset and re-enter your API key."
            ""
        }
    }

    private fun readAiProviderLocked(): AiProviderType =
        uiPrefs.getString(KEY_AI_PROVIDER, AiProviderType.GEMINI.name)
            ?.let { raw -> runCatching { AiProviderType.valueOf(raw.trim().uppercase()) }.getOrNull() }
            ?: AiProviderType.GEMINI

    private fun readModelNameLocked(): String {
        val saved = uiPrefs.getString(KEY_GEMINI_MODEL_NAME, null)
            ?.trim()
            ?.takeIf(String::isNotBlank)
        val resolved = resolveMigratedModelName(saved)
        if (saved != null && resolved != saved) {
            runCatching { uiPrefs.edit().putString(KEY_GEMINI_MODEL_NAME, resolved).apply() }
        }
        return resolved
    }

    private fun readGrokModelNameLocked(): String =
        uiPrefs.getString(KEY_GROK_MODEL_NAME, null)
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?: DEFAULT_GROK_MODEL_NAME

    private fun readShowValuesLocked(): Boolean = uiPrefs.getBoolean(KEY_SHOW_VALUES, true)

    private fun readBaseCurrencyLocked(): String =
        uiPrefs.getString(KEY_BASE_CURRENCY, DEFAULT_BASE_CURRENCY)
            ?.trim()
            ?.uppercase()
            ?.takeIf { it in SUPPORTED_BASE_CURRENCIES }
            ?: DEFAULT_BASE_CURRENCY

    private fun readThemeModeLocked(): ThemeMode =
        uiPrefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
            ?.let { raw -> runCatching { ThemeMode.valueOf(raw.trim().uppercase()) }.getOrNull() }
            ?: ThemeMode.SYSTEM

    private fun readCompactModeLocked(): Boolean = uiPrefs.getBoolean(KEY_COMPACT_MODE, false)

    private fun readAutoPriceSyncEnabledLocked(): Boolean =
        uiPrefs.getBoolean(KEY_AUTO_PRICE_SYNC_ENABLED, true)

    private fun readPriceSyncIntervalHoursLocked(): Int =
        uiPrefs.getInt(KEY_PRICE_SYNC_INTERVAL_HOURS, DEFAULT_PRICE_SYNC_INTERVAL_HOURS)
            .takeIf { it in SUPPORTED_PRICE_SYNC_INTERVALS }
            ?: DEFAULT_PRICE_SYNC_INTERVAL_HOURS

    private fun readPriceSyncWifiOnlyLocked(): Boolean =
        uiPrefs.getBoolean(KEY_PRICE_SYNC_WIFI_ONLY, false)

    private fun readGoldPriceBasisLocked(): GoldPriceBasis =
        uiPrefs.getString(KEY_GOLD_PRICE_BASIS, GoldPriceBasis.INTERNATIONAL_SPOT.name)
            ?.let { raw -> runCatching { GoldPriceBasis.valueOf(raw.trim().uppercase()) }.getOrNull() }
            ?: GoldPriceBasis.INTERNATIONAL_SPOT

    private fun readLastMarketSyncAtLocked(): Long? =
        if (uiPrefs.contains(KEY_LAST_MARKET_SYNC_AT)) {
            uiPrefs.getLong(KEY_LAST_MARKET_SYNC_AT, 0L).takeIf { it > 0L }
        } else {
            null
        }

    private fun readLastMarketSyncSummaryLocked(): String? =
        uiPrefs.getString(KEY_LAST_MARKET_SYNC_SUMMARY, null)?.takeIf(String::isNotBlank)

    private fun migrateLegacyFallbackIfPresent() {
        val fallback = legacyFallbackPrefs ?: return
        val hasEncryptedAlready = securePrefs.contains(KEY_GEMINI_API_KEY_IV) &&
            securePrefs.contains(KEY_GEMINI_API_KEY_CIPHERTEXT)

        val legacyKey = fallback.getString(KEY_GEMINI_API_KEY, null)?.trim()
        val legacyModel = fallback.getString(KEY_GEMINI_MODEL_NAME, null)?.trim()
        val legacyHasShowValues = fallback.contains(KEY_SHOW_VALUES)

        if (!legacyModel.isNullOrBlank() && !uiPrefs.contains(KEY_GEMINI_MODEL_NAME)) {
            uiPrefs.edit().putString(KEY_GEMINI_MODEL_NAME, resolveMigratedModelName(legacyModel)).commit()
        }
        if (legacyHasShowValues && !uiPrefs.contains(KEY_SHOW_VALUES)) {
            uiPrefs.edit().putBoolean(KEY_SHOW_VALUES, fallback.getBoolean(KEY_SHOW_VALUES, true)).commit()
        }

        if (!legacyKey.isNullOrBlank() && !hasEncryptedAlready) {
            val migrated = runCatching {
                val key = keyProvider()
                val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                    init(Cipher.ENCRYPT_MODE, key)
                }
                securePrefs.edit()
                    .putString(KEY_GEMINI_API_KEY_IV, Base64.getEncoder().encodeToString(cipher.iv))
                    .putString(
                        KEY_GEMINI_API_KEY_CIPHERTEXT,
                        Base64.getEncoder().encodeToString(
                            cipher.doFinal(legacyKey.toByteArray(StandardCharsets.UTF_8)),
                        ),
                    )
                    .commit()
            }.getOrDefault(false)
            if (migrated) {
                fallback.edit().clear().commit()
                deleteLegacyFallbackFn()
            }
        } else if (fallback.all.isNotEmpty()) {
            fallback.edit().clear().commit()
            deleteLegacyFallbackFn()
        }
    }

    companion object {
        private const val SECURE_PREFS_NAME = "openfolio_keystore_settings"
        private const val UI_PREFS_NAME = "openfolio_ui_prefs"
        private const val LEGACY_FALLBACK_PREFS_NAME = "openfolio_prefs_fallback"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val SETTINGS_KEY_ALIAS = "openfolio_settings_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        const val KEY_AI_PROVIDER = "ai_provider"
        const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_API_KEY_IV = "gemini_api_key_iv_v1"
        private const val KEY_GEMINI_API_KEY_CIPHERTEXT = "gemini_api_key_ct_v1"
        const val KEY_GEMINI_MODEL_NAME = "gemini_model_name"
        const val DEFAULT_GEMINI_MODEL_NAME = "gemini-3.8-flash"
        private const val KEY_GROK_API_KEY_IV = "grok_api_key_iv_v1"
        private const val KEY_GROK_API_KEY_CIPHERTEXT = "grok_api_key_ct_v1"
        const val KEY_GROK_MODEL_NAME = "grok_model_name"
        const val DEFAULT_GROK_MODEL_NAME = "grok-4.3"
        const val KEY_SHOW_VALUES = "show_values"
        const val KEY_BASE_CURRENCY = "base_currency"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_COMPACT_MODE = "compact_mode"
        const val KEY_AUTO_PRICE_SYNC_ENABLED = "auto_price_sync_enabled"
        const val KEY_PRICE_SYNC_INTERVAL_HOURS = "price_sync_interval_hours"
        const val KEY_PRICE_SYNC_WIFI_ONLY = "price_sync_wifi_only"
        const val KEY_GOLD_PRICE_BASIS = "gold_price_basis"
        const val KEY_LAST_MARKET_SYNC_AT = "last_market_sync_at_ms"
        const val KEY_LAST_MARKET_SYNC_SUMMARY = "last_market_sync_summary"
        const val DEFAULT_PRICE_SYNC_INTERVAL_HOURS = 6
        val SUPPORTED_PRICE_SYNC_INTERVALS = listOf(4, 6, 12, 24)
        const val DEFAULT_BASE_CURRENCY = "INR"
        val SUPPORTED_BASE_CURRENCIES = listOf("INR", "USD", "EUR", "GBP", "AED", "SGD")
        val SUPPORTED_GEMINI_MODELS = listOf(
            "gemini-3.8-flash",
            "gemini-4-hydrogen",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite",
        )
        val SUPPORTED_GROK_MODELS = listOf(
            "grok-4.3",
            "grok-4.7",
            "grok-4.6",
            "grok-4.20-0309-non-reasoning",
        )
        private val DEPRECATED_GEMINI_MODELS = setOf(
            "gemini-1.5-flash",
            "gemini-1.5-pro",
            "gemini-2.0-flash",
            "gemini-2.0-flash-lite",
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-3.5-flash",
            "gemini-3.7-flash",
        )

        @Synchronized
        private fun getOrCreateSettingsKey(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            (keyStore.getKey(SETTINGS_KEY_ALIAS, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).run {
                init(
                    KeyGenParameterSpec.Builder(
                        SETTINGS_KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .build(),
                )
                generateKey()
            }
        }

        internal fun resolveMigratedModelName(rawModelName: String?): String {
            val trimmed = rawModelName?.trim()?.takeIf(String::isNotBlank) ?: return DEFAULT_GEMINI_MODEL_NAME
            return if (trimmed.lowercase() in DEPRECATED_GEMINI_MODELS) {
                DEFAULT_GEMINI_MODEL_NAME
            } else {
                trimmed
            }
        }
    }
}
