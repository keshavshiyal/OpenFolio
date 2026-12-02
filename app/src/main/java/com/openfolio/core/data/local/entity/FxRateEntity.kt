package com.openfolio.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

@Entity(
    tableName = "fx_rate",
    indices = [
        Index(value = ["fromCurrency", "toCurrency", "rateDate"], unique = true),
    ],
)
data class FxRateEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val fromCurrency: String,
    val toCurrency: String,
    val rateDate: LocalDate,
    val rate: BigDecimal,
    val source: String = "MANUAL",
    val createdAt: Long = System.currentTimeMillis(),
)
