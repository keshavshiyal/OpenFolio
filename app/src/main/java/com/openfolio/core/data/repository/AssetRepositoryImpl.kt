package com.openfolio.core.data.repository

import androidx.room.withTransaction
import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.OpenFolioDatabase
import com.openfolio.core.data.local.dao.AssetDao
import com.openfolio.core.data.local.dao.AssetValuationDao
import com.openfolio.core.data.local.dao.FxRateDao
import com.openfolio.core.data.local.dao.LotDao
import com.openfolio.core.data.local.dao.TransactionDao
import com.openfolio.core.data.local.entity.AccountEntity
import com.openfolio.core.data.local.entity.AccountType
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.DocumentEntity
import com.openfolio.core.data.local.entity.DocumentStatus
import com.openfolio.core.data.local.entity.ExtractionStatus
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionStatus
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.domain.calculator.AssetLedgerSynchronizer
import com.openfolio.core.domain.calculator.FifoCostBasisCalculator
import com.openfolio.core.domain.calculator.RecalculationResult
import com.openfolio.core.domain.calculator.buildHistoricalFxRateMap
import com.openfolio.core.domain.repository.AssetRepository
import com.openfolio.core.domain.repository.DuplicateTransactionException
import com.openfolio.core.utils.AssetNameNormalizer
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.MarketQuote
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

class AssetRepositoryImpl(
    private val database: OpenFolioDatabase,
    private val assetDao: AssetDao,
    private val transactionDao: TransactionDao,
    private val lotDao: LotDao,
    private val runTransaction: suspend (suspend () -> Unit) -> Unit = { block -> database.withTransaction { block() } },
    private val assetValuationDao: AssetValuationDao? = null,
    private val fxRateDao: FxRateDao? = null,
    private val documentDao: com.openfolio.core.data.local.dao.DocumentDao? = null,
    private val accountDao: com.openfolio.core.data.local.dao.AccountDao? = null,
) : AssetRepository {

    override fun getAllAssets(): Flow<List<AssetEntity>> =
        assetDao.getAll().flowOn(Dispatchers.IO)

    override fun getAssetById(id: String): Flow<AssetEntity?> =
        assetDao.observeById(id).flowOn(Dispatchers.IO)

    override suspend fun getAssetByIdOnce(id: String): AssetEntity? = withContext(Dispatchers.IO) {
        assetDao.getById(id)
    }

    override fun getTransactionsForAsset(assetId: String): Flow<List<TransactionEntity>> =
        transactionDao.getByAssetId(assetId).flowOn(Dispatchers.IO)

    override suspend fun getTransactionsForAssetOnce(assetId: String): List<TransactionEntity> =
        withContext(Dispatchers.IO) {
            transactionDao.getByAssetIdOnce(assetId)
        }

    override suspend fun getTransactionByIdOnce(transactionId: String): TransactionEntity? =
        withContext(Dispatchers.IO) {
            transactionDao.getById(transactionId)
        }

    override fun getAllTransactions(): Flow<List<TransactionEntity>> =
        transactionDao.getAll().flowOn(Dispatchers.IO)

    override fun getAllValuations(): Flow<List<AssetValuationEntity>> =
        assetValuationDao?.getAll()?.flowOn(Dispatchers.IO) ?: flowOf(emptyList())

    override fun getValuationsForAsset(assetId: String): Flow<List<AssetValuationEntity>> =
        assetValuationDao?.getByAssetId(assetId)?.flowOn(Dispatchers.IO) ?: flowOf(emptyList())

    override fun getAllFxRates(): Flow<List<FxRateEntity>> =
        fxRateDao?.getAll()?.flowOn(Dispatchers.IO) ?: flowOf(emptyList())

    override fun getAllAccounts(): Flow<List<AccountEntity>> =
        accountDao?.getAll()?.flowOn(Dispatchers.IO) ?: flowOf(emptyList())

    override fun getDocumentsForAsset(assetId: String): Flow<List<DocumentEntity>> =
        documentDao?.getDocumentsForAsset(assetId)?.flowOn(Dispatchers.IO) ?: flowOf(emptyList())

    override suspend fun saveTransaction(transaction: TransactionEntity): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            transactionDao.insert(transaction)
            recalculateInternal(transaction.assetId)
        }
    }

    override suspend fun updateTransaction(transaction: TransactionEntity): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            val existing = transactionDao.getById(transaction.id)
            val oldAssetId = existing?.assetId
            transactionDao.update(transaction)
            recalculateInternal(transaction.assetId)
            if (oldAssetId != null && oldAssetId != transaction.assetId) {
                recalculateInternal(oldAssetId)
            }
        }
    }

    override suspend fun deleteTransaction(transactionId: String): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            val existing = transactionDao.getById(transactionId) ?: return@runTransaction
            val assetId = existing.assetId
            transactionDao.delete(existing)
            recalculateInternal(assetId)
        }
    }

    override suspend fun recalculateAsset(assetId: String): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            recalculateInternal(assetId)
        }
    }

    override suspend fun deleteAsset(assetId: String): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            lotDao.deleteByAssetId(assetId)
            assetValuationDao?.deleteByAssetId(assetId)
            assetDao.deleteById(assetId)
        }
    }

    override suspend fun saveAsset(asset: AssetEntity): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            assetDao.insert(asset)
        }
    }

    override suspend fun updateAsset(asset: AssetEntity): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            assetDao.update(asset)
        }
    }

    override suspend fun updateAssetClass(assetId: String, newAssetClass: AssetClass): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            val existing = assetDao.getById(assetId) ?: return@runTransaction
            if (existing.assetClass == newAssetClass) return@runTransaction
            assetDao.update(
                existing.copy(
                    assetClass = newAssetClass,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            recalculateInternal(assetId)
        }
    }

    override suspend fun updateAssetDisplayName(assetId: String, newDisplayName: String): Unit = withContext(Dispatchers.IO) {
        val trimmed = newDisplayName.trim()
        require(trimmed.isNotBlank()) { "Display name must not be blank" }
        runTransaction {
            assetDao.updateDisplayName(assetId, trimmed)
        }
    }

    override suspend fun updateAssetNotes(assetId: String, notes: String?): Unit = withContext(Dispatchers.IO) {
        val clean = notes?.trim()?.takeIf(String::isNotBlank)
        runTransaction {
            assetDao.updateNotes(assetId, clean)
        }
    }

    override suspend fun confirmDraftTransaction(transactionId: String): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            val existing = transactionDao.getById(transactionId) ?: return@runTransaction
            if (existing.status == TransactionStatus.DRAFT) {
                transactionDao.update(
                    existing.copy(
                        status = TransactionStatus.CONFIRMED,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                recalculateInternal(existing.assetId)
            }
        }
    }

    override suspend fun updateAssetParameters(
        assetId: String,
        parameters: AssetParameters,
        currency: String?,
    ): Unit = withContext(Dispatchers.IO) {
        runTransaction {
            val existing = assetDao.getById(assetId) ?: return@runTransaction
            val encoded = AssetDetailsCodec.encode(parameters)
            val resolvedCurrency = currency?.trim()?.uppercase()?.takeIf { it.length == 3 } ?: existing.currency
            assetDao.update(
                existing.copy(
                    detailsJson = encoded,
                    currency = resolvedCurrency,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            recalculateInternal(assetId)
        }
    }

    override suspend fun recordAssetValuation(
        assetId: String,
        unitPrice: BigDecimal?,
        totalValue: BigDecimal?,
        previousClosePrice: BigDecimal?,
        valuationDate: LocalDate,
        source: String,
        notes: String?,
    ): Unit = withContext(Dispatchers.IO) {
        require(unitPrice != null || totalValue != null) {
            "Provide a unit price or total valuation."
        }
        require((unitPrice == null || unitPrice >= BigDecimal.ZERO) && (totalValue == null || totalValue >= BigDecimal.ZERO)) {
            "Valuation amounts must be non-negative."
        }
        runTransaction {
            val asset = assetDao.getById(assetId)
                ?: throw IllegalArgumentException("Asset not found.")
            val qty = asset.totalQuantity
            val resolvedUnitPrice = when {
                unitPrice != null -> unitPrice
                totalValue != null && qty > BigDecimal.ZERO ->
                    totalValue.divide(qty, 8, RoundingMode.HALF_UP)
                else -> totalValue
            }
            val resolvedTotalValue = when {
                totalValue != null -> totalValue.setScale(2, RoundingMode.HALF_UP)
                unitPrice != null && qty > BigDecimal.ZERO ->
                    unitPrice.multiply(qty).setScale(2, RoundingMode.HALF_UP)
                unitPrice != null -> unitPrice.setScale(2, RoundingMode.HALF_UP)
                else -> BigDecimal.ZERO
            }
            val now = System.currentTimeMillis()
            val cleanSource = source.trim().ifBlank { "MANUAL" }
            assetValuationDao?.insert(
                AssetValuationEntity(
                    assetId = assetId,
                    valuationDate = valuationDate,
                    unitPrice = resolvedUnitPrice,
                    previousClosePrice = previousClosePrice,
                    totalValue = resolvedTotalValue,
                    currency = asset.currency,
                    source = cleanSource,
                    notes = notes?.trim()?.takeIf(String::isNotBlank),
                    createdAt = now,
                ),
            )
            val latestExistingDate = assetValuationDao?.getByAssetIdOnce(assetId)
                ?.maxOfOrNull { it.valuationDate }
            if (latestExistingDate == null || !valuationDate.isBefore(latestExistingDate)) {
                assetDao.update(
                    asset.copy(
                        currentPrice = resolvedUnitPrice ?: resolvedTotalValue,
                        previousClosePrice = previousClosePrice ?: asset.previousClosePrice,
                        currentPriceUpdatedAt = now,
                        currentPriceSource = cleanSource,
                        updatedAt = now,
                    ),
                )
            }
        }
    }

    override suspend fun applyMarketQuotes(quotes: List<MarketQuote>): Unit = withContext(Dispatchers.IO) {
        val validQuotes = quotes.filter { it.unitPrice > BigDecimal.ZERO }
        if (validQuotes.isEmpty()) return@withContext
        runTransaction {
            val now = System.currentTimeMillis()
            for (quote in validQuotes) {
                val asset = assetDao.getById(quote.assetId) ?: continue
                val ts = quote.asOfTimestampMillis ?: now
                val valDate = quote.priceDate ?: LocalDate.now()
                val effQty = if (asset.totalQuantity > BigDecimal.ZERO) asset.totalQuantity else BigDecimal.ONE
                val totalVal = effQty.multiply(quote.unitPrice).setScale(2, RoundingMode.HALF_UP)
                val cleanSource = quote.source.trim().ifBlank { "MARKET" }
                val quoteCurrency = quote.currency.trim().uppercase().takeIf { it.length == 3 } ?: asset.currency
                // Never overwrite an active asset's ledger currency when it already tracks invested cost
                val resolvedCurrency = if (asset.totalInvested > BigDecimal.ZERO) asset.currency else quoteCurrency

                assetDao.update(
                    asset.copy(
                        currentPrice = quote.unitPrice,
                        previousClosePrice = quote.previousClosePrice ?: asset.previousClosePrice,
                        currentPriceUpdatedAt = ts,
                        currentPriceSource = cleanSource,
                        currency = resolvedCurrency,
                        updatedAt = now,
                    ),
                )
                // Deterministic daily key prevents intraday syncs from creating duplicate valuation rows
                val deterministicId = if (cleanSource.equals("MANUAL", ignoreCase = true)) {
                    UUID.randomUUID().toString()
                } else {
                    "mkt_${quote.assetId}_$valDate"
                }
                assetValuationDao?.insert(
                    AssetValuationEntity(
                        id = deterministicId,
                        assetId = quote.assetId,
                        valuationDate = valDate,
                        unitPrice = quote.unitPrice,
                        previousClosePrice = quote.previousClosePrice,
                        totalValue = totalVal,
                        currency = resolvedCurrency,
                        source = cleanSource,
                        createdAt = ts,
                    ),
                )
            }
        }
    }

    override suspend fun saveFxRate(
        fromCurrency: String,
        toCurrency: String,
        rate: BigDecimal,
        rateDate: LocalDate,
        source: String,
    ): Unit = withContext(Dispatchers.IO) {
        require(rate > BigDecimal.ZERO) { "FX rate must be positive." }
        val from = fromCurrency.trim().uppercase()
        val to = toCurrency.trim().uppercase()
        require(from.length == 3 && to.length == 3) { "Enter valid 3-letter ISO currency codes." }
        runTransaction {
            fxRateDao?.insert(
                FxRateEntity(
                    fromCurrency = from,
                    toCurrency = to,
                    rateDate = rateDate,
                    rate = rate,
                    source = source.trim().ifBlank { "MANUAL" },
                ),
            )
        }
    }

    override suspend fun recordManualTransaction(
        assetName: String,
        assetClass: AssetClass,
        type: TransactionType,
        tradeDate: LocalDate,
        quantity: BigDecimal,
        unitPrice: BigDecimal,
        netAmount: BigDecimal,
        fees: BigDecimal,
        taxes: BigDecimal,
        notes: String?,
        broker: String?,
        tickerOrIsin: String?,
        selectedAssetId: String?,
    ): TransactionEntity = recordManualTransactionWithDetails(
        assetName = assetName,
        assetClass = assetClass,
        type = type,
        tradeDate = tradeDate,
        quantity = quantity,
        unitPrice = unitPrice,
        netAmount = netAmount,
        fees = fees,
        taxes = taxes,
        notes = notes,
        broker = broker,
        tickerOrIsin = tickerOrIsin,
        selectedAssetId = selectedAssetId,
    )

    override suspend fun recordManualTransactionWithDetails(
        assetName: String,
        assetClass: AssetClass,
        type: TransactionType,
        tradeDate: LocalDate,
        quantity: BigDecimal,
        unitPrice: BigDecimal,
        netAmount: BigDecimal,
        fees: BigDecimal,
        taxes: BigDecimal,
        notes: String?,
        broker: String?,
        tickerOrIsin: String?,
        selectedAssetId: String?,
        currency: String,
        fxRate: BigDecimal?,
        detailsJson: String?,
        splitRatioOrAllocationFactor: BigDecimal?,
        transferLinkId: String?,
        originalAcquisitionDate: LocalDate?,
    ): TransactionEntity = withContext(Dispatchers.IO) {
        val cleanName = assetName.trim().replace(Regex("\\s+"), " ")
        require(cleanName.length >= 2 && cleanName.any { it.isLetterOrDigit() }) {
            "Enter a valid asset name (at least 2 characters)."
        }
        require(!tradeDate.isAfter(LocalDate.now())) {
            "Trade date cannot be in the future."
        }
        require(
            quantity >= BigDecimal.ZERO &&
                unitPrice >= BigDecimal.ZERO &&
                netAmount >= BigDecimal.ZERO &&
                fees >= BigDecimal.ZERO &&
                taxes >= BigDecimal.ZERO,
        ) {
            "Quantity, price, amount, fees, and taxes must be non-negative."
        }

        val resolvedCurrency = currency.trim().uppercase().takeIf { it.length == 3 } ?: "INR"
        val cleanDetailsJson = detailsJson?.trim()?.takeIf { it.startsWith("{") && it.endsWith("}") }

        val cleanIdentifier = tickerOrIsin?.trim()?.uppercase()?.takeIf(String::isNotBlank)
        if (cleanIdentifier != null) {
            val isIsinCandidate = cleanIdentifier.length == 12 && cleanIdentifier.take(2).all { it.isLetter() }
            if (isIsinCandidate) {
                require(AssetNameNormalizer.extractIsin(cleanIdentifier) != null) {
                    "Invalid ISIN format (expected 12 alphanumeric characters ending in a digit)."
                }
            } else {
                require(TICKER_REGEX.matches(cleanIdentifier)) {
                    "Ticker/Symbol must be 1–20 letters, digits, '.', '-', or '_' without spaces."
                }
            }
        }

        val cleanBroker = broker?.trim()?.replace(Regex("\\s+"), " ")?.takeIf(String::isNotBlank)
        val cleanNotes = notes?.trim()?.takeIf(String::isNotBlank)

        var createdTransaction: TransactionEntity? = null
        runTransaction {
            val existingAssets = assetDao.getAllOnce().toMutableList()

            val isin = cleanIdentifier?.let(AssetNameNormalizer::extractIsin)
                ?: AssetNameNormalizer.extractIsin(cleanName)
            val ticker = cleanIdentifier?.takeIf { AssetNameNormalizer.extractIsin(it) == null }

            val explicitAsset = selectedAssetId?.trim()?.takeIf(String::isNotBlank)?.let { id ->
                existingAssets.firstOrNull { it.id == id } ?: assetDao.getById(id)
            }

            if (explicitAsset != null) {
                validateIdentifierCompatibility(explicitAsset, isin, ticker)
            }

            // Deduplicate asset prioritizing explicit selection, then ISIN/Ticker/name match
            val matched = explicitAsset ?: AssetNameNormalizer.findMatchingAsset(
                rawName = cleanName,
                existingAssets = existingAssets,
                identifier = cleanIdentifier,
                isin = isin,
                ticker = ticker,
            )

            val resolvedAssetClass = matched?.assetClass ?: assetClass
            val isUnitized = resolvedAssetClass in UNITIZED_ASSET_CLASSES
            val validCorpActionFactor = splitRatioOrAllocationFactor?.takeIf { it > BigDecimal.ZERO }

            if (isUnitized && type in QUANTITY_REQUIRED_TYPES) {
                val hasValidCorpFactor = type in CORP_ACTION_TYPES && validCorpActionFactor != null
                require(quantity > BigDecimal.ZERO || hasValidCorpFactor) {
                    "Quantity must be greater than zero for ${type.name}."
                }
            } else if (!isUnitized && type in QUANTITY_REQUIRED_TYPES && type !in CORP_ACTION_TYPES) {
                require(netAmount > BigDecimal.ZERO || quantity > BigDecimal.ZERO) {
                    "Amount must be greater than zero for ${type.name}."
                }
            }
            if (type == TransactionType.BUY || type == TransactionType.SELL || type == TransactionType.REINVESTMENT) {
                require(unitPrice > BigDecimal.ZERO || netAmount > BigDecimal.ZERO) {
                    "Enter a positive price or total amount for ${type.name}."
                }
            }
            if (type in CASH_AMOUNT_REQUIRED_TYPES) {
                require(netAmount > BigDecimal.ZERO) {
                    "Amount must be greater than zero for ${type.name}."
                }
            }

            val resolvedNetAmount = if (netAmount > BigDecimal.ZERO) {
                netAmount
            } else if (quantity > BigDecimal.ZERO && unitPrice > BigDecimal.ZERO) {
                val baseGross = quantity.multiply(unitPrice)
                when (type) {
                    TransactionType.BUY, TransactionType.REINVESTMENT, TransactionType.TRANSFER_IN ->
                        baseGross.add(fees).add(taxes)
                    TransactionType.SELL, TransactionType.TRANSFER_OUT ->
                        baseGross.subtract(fees).subtract(taxes).max(BigDecimal.ZERO)
                    else -> baseGross
                }.setScale(2, RoundingMode.HALF_UP)
            } else {
                netAmount
            }

            val assetId = matched?.id ?: when {
                isin != null -> isin.uppercase()
                ticker != null -> ticker.uppercase()
                else -> AssetNameNormalizer.normalize(cleanName).ifBlank { UUID.randomUUID().toString() }
            }

            // Guard against selling or transferring out more units than held (strict for unitized assets)
            if (isUnitized && (type == TransactionType.SELL || type == TransactionType.TRANSFER_OUT || type == TransactionType.UNIT_DEDUCTION)) {
                if (matched == null) {
                    throw IllegalArgumentException(
                        "No existing holdings found for \"$cleanName\". Record a BUY before recording a ${type.name}.",
                    )
                }
                val assetTxns = transactionDao.getByAssetIdOnce(matched.id)
                val availableQty = if (assetTxns.isNotEmpty()) {
                    val txnsAsOfDate = assetTxns.filter { !it.tradeDate.isAfter(tradeDate) }
                    minOf(
                        matched.totalQuantity,
                        FifoCostBasisCalculator.calculate(matched, txnsAsOfDate).totalQuantity,
                    )
                } else {
                    matched.totalQuantity
                }
                if (availableQty < quantity) {
                    throw IllegalArgumentException(
                        "Insufficient holdings for ${matched.displayName}: available ${availableQty.stripTrailingZeros().toPlainString()} units on $tradeDate, attempted ${quantity.stripTrailingZeros().toPlainString()}.",
                    )
                }
            } else if (!isUnitized && (type == TransactionType.SELL || type == TransactionType.TRANSFER_OUT) && matched == null) {
                throw IllegalArgumentException(
                    "No existing holdings found for \"$cleanName\". Record an initial entry before recording a ${type.name}.",
                )
            }

            runCatching {
                database.accountDao()?.insert(
                    AccountEntity(
                        id = "default_account",
                        name = "Default Account",
                        type = AccountType.BROKER,
                        currency = resolvedCurrency,
                    ),
                )
            }

            if (matched == null && assetDao.getById(assetId) == null) {
                val idJson = AssetNameNormalizer.buildIdentifiersJson("{}", isin, ticker)
                val newAsset = AssetEntity(
                    id = assetId,
                    displayName = cleanName,
                    assetClass = resolvedAssetClass,
                    currency = resolvedCurrency,
                    totalQuantity = BigDecimal.ZERO,
                    totalInvested = BigDecimal.ZERO,
                    averageCost = BigDecimal.ZERO,
                    realizedPnL = BigDecimal.ZERO,
                    identifiersJson = idJson,
                    detailsJson = cleanDetailsJson ?: "{}",
                    status = AssetStatus.ACTIVE,
                )
                assetDao.insert(newAsset)
                existingAssets.add(newAsset)
            } else if (matched != null) {
                val curIds = matched.identifiersJson
                val mergedIds = if (isin != null || ticker != null) {
                    AssetNameNormalizer.buildIdentifiersJson(curIds, isin, ticker)
                } else {
                    curIds
                }
                val nextDetails = cleanDetailsJson?.takeIf { it != "{}" } ?: matched.detailsJson
                if (mergedIds != curIds || nextDetails != matched.detailsJson) {
                    assetDao.update(matched.copy(identifiersJson = mergedIds, detailsJson = nextDetails))
                }
            }

            val fingerprint = createTransactionFingerprint(
                assetId = assetId,
                isin = isin,
                ticker = ticker,
                assetName = cleanName,
                transactionType = type.name,
                quantity = quantity.toPlainString(),
                unitPrice = unitPrice.toPlainString(),
                netAmount = resolvedNetAmount.toPlainString(),
                date = tradeDate.toEpochDay(),
                broker = cleanBroker,
            )

            if (transactionDao.containsFingerprint(fingerprint)) {
                throw DuplicateTransactionException(
                    "A matching transaction already exists for $cleanName (${type.name} on $tradeDate via ${cleanBroker ?: "Default Broker"}).",
                )
            }

            @Suppress("USELESS_ELVIS")
            val existingAssetTxns = transactionDao.getByAssetIds(listOf(assetId)) ?: emptyList()
            val semanticDuplicate = existingAssetTxns.any { ex ->
                ex.type == type &&
                    ex.tradeDate == tradeDate &&
                    (ex.broker?.trim().orEmpty().equals(cleanBroker.orEmpty(), ignoreCase = true)) &&
                    ((ex.quantity ?: BigDecimal.ZERO).subtract(quantity).abs() <= QTY_DUPLICATE_TOLERANCE) &&
                    ex.netAmount.subtract(resolvedNetAmount).abs() <= AMOUNT_DUPLICATE_TOLERANCE
            }
            if (semanticDuplicate) {
                throw DuplicateTransactionException(
                    "A near-identical ${type.name} transaction for $cleanName on $tradeDate already exists.",
                )
            }

            val txnId = UUID.randomUUID().toString()
            val documentDao = runCatching { database.documentDao() }.getOrNull()
            val manualDocId: String? = if (documentDao != null) {
                val docId = "${MANUAL_DOCUMENT_PREFIX}${UUID.randomUUID()}"
                val qtyLabel = quantity.stripTrailingZeros().toPlainString()
                val netLabel = resolvedNetAmount.setScale(2, RoundingMode.HALF_UP).toPlainString()
                val previewSummary = buildString {
                    if (isUnitized && quantity > BigDecimal.ZERO) {
                        append("${type.name} $qtyLabel units • Net $resolvedCurrency $netLabel on $tradeDate")
                    } else {
                        append("${type.name} $resolvedCurrency $netLabel on $tradeDate")
                    }
                    if (cleanBroker != null) append(" • $cleanBroker")
                    if (cleanNotes != null) append("\n$cleanNotes")
                }
                val manualDoc = DocumentEntity(
                    id = docId,
                    fileName = "Manual: ${matched?.displayName ?: cleanName} (${type.name})",
                    localPath = "",
                    fileHash = "${MANUAL_DOCUMENT_PREFIX}$txnId",
                    fileSize = 0L,
                    importDate = System.currentTimeMillis(),
                    extractionStatus = ExtractionStatus.COMPLETED,
                    extractedText = previewSummary,
                    status = DocumentStatus.COMPLETED.name,
                    assetClass = resolvedAssetClass.name,
                    pageCount = 1,
                    processedPages = 1,
                )
                documentDao.insert(manualDoc)
                docId
            } else {
                null
            }

            val grossAmount = if (quantity > BigDecimal.ZERO && unitPrice > BigDecimal.ZERO) {
                quantity.multiply(unitPrice)
            } else {
                when (type) {
                    TransactionType.BUY, TransactionType.REINVESTMENT, TransactionType.TRANSFER_IN ->
                        resolvedNetAmount.subtract(fees).subtract(taxes).max(BigDecimal.ZERO)
                    TransactionType.SELL, TransactionType.TRANSFER_OUT ->
                        resolvedNetAmount.add(fees).add(taxes)
                    else -> resolvedNetAmount
                }
            }

            val resolvedHistoricalFx = if (fxRate != null && fxRate > BigDecimal.ZERO) {
                fxRate
            } else if (!resolvedCurrency.equals("INR", ignoreCase = true)) {
                val allFx = fxRateDao?.let { runCatching { it.getAllOnce() }.getOrNull() }.orEmpty()
                allFx.buildHistoricalFxRateMap("INR")[resolvedCurrency]?.floorEntry(tradeDate)?.value
            } else {
                null
            }

            val baseCurrencyAmount = resolvedHistoricalFx?.takeIf { it > BigDecimal.ZERO }?.let {
                resolvedNetAmount.multiply(it).setScale(2, RoundingMode.HALF_UP)
            }

            val transaction = TransactionEntity(
                id = txnId,
                accountId = "default_account",
                assetId = assetId,
                type = type,
                tradeDate = tradeDate,
                quantity = quantity,
                unitPrice = unitPrice,
                grossAmount = grossAmount,
                fees = fees,
                taxes = taxes,
                netAmount = resolvedNetAmount,
                currency = resolvedCurrency,
                fxRate = resolvedHistoricalFx?.takeIf { it > BigDecimal.ZERO },
                baseCurrencyAmount = baseCurrencyAmount,
                notes = cleanNotes,
                broker = cleanBroker,
                fingerprint = fingerprint,
                status = TransactionStatus.CONFIRMED,
                documentId = manualDocId,
                confidence = 1.0,
                splitRatioOrAllocationFactor = validCorpActionFactor,
                transferLinkId = transferLinkId?.trim()?.takeIf(String::isNotBlank),
                originalAcquisitionDate = originalAcquisitionDate,
            )

            transactionDao.insert(transaction)
            if (type == TransactionType.VALUATION && resolvedNetAmount > BigDecimal.ZERO) {
                assetValuationDao?.insert(
                    AssetValuationEntity(
                        assetId = assetId,
                        valuationDate = tradeDate,
                        unitPrice = unitPrice.takeIf { it > BigDecimal.ZERO },
                        totalValue = resolvedNetAmount.setScale(2, RoundingMode.HALF_UP),
                        currency = resolvedCurrency,
                        source = "MANUAL",
                        notes = cleanNotes,
                    ),
                )
            }
            recalculateInternal(assetId)
            createdTransaction = transaction
        }
        requireNotNull(createdTransaction) { "Failed to record manual transaction" }
    }

    private fun validateIdentifierCompatibility(
        existingAsset: AssetEntity,
        newIsin: String?,
        newTicker: String?,
    ) {
        val obj = runCatching { org.json.JSONObject(existingAsset.identifiersJson) }.getOrNull()
        val existingIsin = obj?.optString("isin")?.trim()?.takeIf(String::isNotBlank)
            ?: AssetNameNormalizer.extractIsin(existingAsset.id)
        val existingTicker = obj?.optString("ticker")?.trim()?.takeIf(String::isNotBlank)

        if (newIsin != null && existingIsin != null && !existingIsin.equals(newIsin, ignoreCase = true)) {
            throw IllegalArgumentException(
                "Entered ISIN ($newIsin) conflicts with existing asset ISIN ($existingIsin).",
            )
        }
        if (newTicker != null && existingTicker != null && !existingTicker.equals(newTicker, ignoreCase = true)) {
            throw IllegalArgumentException(
                "Entered ticker ($newTicker) conflicts with existing asset ticker ($existingTicker).",
            )
        }
    }

    private companion object {
        const val MANUAL_DOCUMENT_PREFIX = "manual_"
        val TICKER_REGEX = Regex("^[A-Z0-9._-]{1,20}$")
        val QTY_DUPLICATE_TOLERANCE = BigDecimal("0.0001")
        val AMOUNT_DUPLICATE_TOLERANCE = BigDecimal("0.05")
        val UNITIZED_ASSET_CLASSES = setOf(
            AssetClass.STOCK,
            AssetClass.MUTUAL_FUND,
            AssetClass.BOND,
            AssetClass.SGB,
            AssetClass.REIT_INVIT,
            AssetClass.ESOP_RSU,
            AssetClass.NPS,
            AssetClass.INSURANCE,
            AssetClass.CRYPTO,
            AssetClass.GOLD,
            AssetClass.COMMODITY,
        )
        val QUANTITY_REQUIRED_TYPES = setOf(
            TransactionType.BUY,
            TransactionType.SELL,
            TransactionType.REINVESTMENT,
            TransactionType.TRANSFER_IN,
            TransactionType.TRANSFER_OUT,
            TransactionType.BONUS,
            TransactionType.SPLIT,
            TransactionType.MERGER,
            TransactionType.UNIT_DEDUCTION,
        )
        val CORP_ACTION_TYPES = setOf(
            TransactionType.BONUS,
            TransactionType.SPLIT,
            TransactionType.MERGER,
        )
        val CASH_AMOUNT_REQUIRED_TYPES = setOf(
            TransactionType.DIVIDEND,
            TransactionType.INTEREST,
            TransactionType.FEE,
            TransactionType.TAX,
            TransactionType.CHARGE,
            TransactionType.VALUATION,
            TransactionType.RETURN_OF_CAPITAL,
            TransactionType.REPAYMENT,
        )
    }

    private suspend fun recalculateInternal(assetId: String): RecalculationResult =
        AssetLedgerSynchronizer.recalculateAndPersist(
            assetId = assetId,
            assetDao = assetDao,
            transactionDao = transactionDao,
            lotDao = lotDao,
            assetValuationDao = assetValuationDao,
        )
}
