package com.openfolio.core.domain.usecase

import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.ui.components.ManualTransactionInput
import com.openfolio.core.utils.runSuspendCatching
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared use case for recording manual asset/transaction entries without coupling tabs to HomeViewModel.
 */
@Singleton
class ManualTransactionUseCase @Inject constructor(
    private val assetRepository: AssetRepository,
) {
    suspend operator fun invoke(input: ManualTransactionInput): Result<Unit> = runSuspendCatching {
        val hasExtendedDetails = input.currency != "INR" ||
            input.fxRate != null ||
            input.detailsJson != null ||
            input.splitRatioOrAllocationFactor != null ||
            !input.transferLinkId.isNullOrBlank() ||
            input.originalAcquisitionDate != null
        if (!hasExtendedDetails) {
            assetRepository.recordManualTransaction(
                assetName = input.assetName,
                assetClass = input.assetClass,
                type = input.type,
                tradeDate = input.tradeDate,
                quantity = input.quantity,
                unitPrice = input.unitPrice,
                netAmount = input.netAmount,
                fees = input.fees,
                taxes = input.taxes,
                notes = input.notes,
                broker = input.broker,
                tickerOrIsin = input.tickerOrIsin,
                selectedAssetId = input.selectedAssetId,
            )
        } else {
            assetRepository.recordManualTransactionWithDetails(
                assetName = input.assetName,
                assetClass = input.assetClass,
                type = input.type,
                tradeDate = input.tradeDate,
                quantity = input.quantity,
                unitPrice = input.unitPrice,
                netAmount = input.netAmount,
                fees = input.fees,
                taxes = input.taxes,
                notes = input.notes,
                broker = input.broker,
                tickerOrIsin = input.tickerOrIsin,
                selectedAssetId = input.selectedAssetId,
                currency = input.currency,
                fxRate = input.fxRate,
                detailsJson = input.detailsJson,
                splitRatioOrAllocationFactor = input.splitRatioOrAllocationFactor,
                transferLinkId = input.transferLinkId,
                originalAcquisitionDate = input.originalAcquisitionDate,
            )
        }
        Unit
    }
}
