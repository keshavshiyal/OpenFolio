package com.openfolio.core.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.util.UUID

@Entity(tableName = "asset")
data class AssetEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val assetClass: AssetClass,
    val displayName: String,
    val currency: String = "INR",
    val totalQuantity: BigDecimal = BigDecimal.ZERO,
    val totalInvested: BigDecimal = BigDecimal.ZERO,
    val averageCost: BigDecimal = BigDecimal.ZERO,
    val realizedPnL: BigDecimal = BigDecimal.ZERO,
    val currentPrice: BigDecimal? = null,
    val previousClosePrice: BigDecimal? = null,
    val currentPriceUpdatedAt: Long? = null,
    val currentPriceSource: String? = null,
    val identifiersJson: String = "{}",
    val detailsJson: String = "{}",
    @ColumnInfo(defaultValue = "NULL") val notes: String? = null,
    val status: AssetStatus = AssetStatus.ACTIVE,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
