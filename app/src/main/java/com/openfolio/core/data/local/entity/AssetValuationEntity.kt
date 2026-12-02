package com.openfolio.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

@Entity(
    tableName = "asset_valuation",
    foreignKeys = [
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["assetId"]),
        Index(value = ["valuationDate"]),
    ],
)
data class AssetValuationEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val assetId: String,
    val valuationDate: LocalDate,
    val unitPrice: BigDecimal? = null,
    val previousClosePrice: BigDecimal? = null,
    val totalValue: BigDecimal,
    val currency: String = "INR",
    val source: String = "MANUAL",
    val notes: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)
