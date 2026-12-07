package com.openfolio.core.ui.components

import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.domain.model.SourceTrailUiState
import com.openfolio.core.domain.usecase.SourceTrailUseCase
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shared ViewModel delegate managing loading, error handling, and dismissal of [SourceTrailUiState].
 */
class SourceTrailStateHolder(
    private val scope: CoroutineScope,
    private val sourceTrailUseCase: SourceTrailUseCase?,
) {
    private val _state = MutableStateFlow<SourceTrailUiState?>(null)
    val state: StateFlow<SourceTrailUiState?> = _state.asStateFlow()

    private var loadJob: Job? = null

    fun openForTransaction(
        transaction: TransactionEntity,
        asset: AssetEntity? = null,
        netWorth: BigDecimal? = null,
        currency: String = transaction.currency,
    ) {
        val useCase = sourceTrailUseCase ?: run {
            _state.value = SourceTrailUiState.Error("Source trail audit is unavailable.")
            return
        }
        launchLoad {
            useCase.loadForTransaction(
                transaction = transaction,
                asset = asset,
                netWorth = netWorth,
                currency = currency,
            )
        }
    }

    fun openForAsset(
        assetId: String,
        netWorth: BigDecimal? = null,
        currency: String = "INR",
    ) {
        val useCase = sourceTrailUseCase ?: run {
            _state.value = SourceTrailUiState.Error("Source trail audit is unavailable.")
            return
        }
        launchLoad {
            useCase.loadForAsset(
                assetId = assetId,
                netWorth = netWorth,
                currency = currency,
            )
        }
    }

    fun openForNetWorth(
        netWorth: BigDecimal,
        currency: String = "INR",
    ) {
        val useCase = sourceTrailUseCase ?: run {
            _state.value = SourceTrailUiState.Error("Source trail audit is unavailable.")
            return
        }
        launchLoad {
            useCase.loadForNetWorth(
                netWorth = netWorth,
                currency = currency,
            )
        }
    }

    fun dismiss() {
        loadJob?.cancel()
        _state.value = null
    }

    private fun launchLoad(loader: suspend () -> com.openfolio.core.domain.model.SourceTrailData) {
        loadJob?.cancel()
        _state.value = SourceTrailUiState.Loading
        loadJob = scope.launch {
            try {
                _state.value = SourceTrailUiState.Loaded(loader())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.value = SourceTrailUiState.Error(e.message ?: "Unable to verify source trail.")
            }
        }
    }
}
