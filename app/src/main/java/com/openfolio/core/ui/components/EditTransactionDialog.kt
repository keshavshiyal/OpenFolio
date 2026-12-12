package com.openfolio.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.ui.theme.LocalOpenFolioColors
import com.openfolio.core.utils.DateParser
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Shared dialog for editing committed or draft transaction fields with automatic gross recalculation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTransactionDialog(
    transaction: TransactionEntity,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit,
) {
    val colors = LocalOpenFolioColors.current
    val currencySymbol = currencySymbolFor(transaction.currency)
    var selectedType by rememberSaveable(transaction.id) { mutableStateOf(transaction.type) }
    var typeDropdownExpanded by rememberSaveable(transaction.id) { mutableStateOf(false) }

    var tradeDateText by rememberSaveable(transaction.id) { mutableStateOf(transaction.tradeDate.toString()) }
    var quantityText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.quantity?.stripTrailingZeros()?.toPlainString() ?: "")
    }
    var unitPriceText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.unitPrice?.stripTrailingZeros()?.toPlainString() ?: "")
    }
    var netAmountText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.netAmount.stripTrailingZeros().toPlainString())
    }
    var feesText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.fees?.stripTrailingZeros()?.toPlainString() ?: "0")
    }
    var taxesText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.taxes?.stripTrailingZeros()?.toPlainString() ?: "0")
    }
    var splitFactorText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.splitRatioOrAllocationFactor?.stripTrailingZeros()?.toPlainString().orEmpty())
    }
    var transferLinkIdText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.transferLinkId.orEmpty())
    }
    var origAcqDateText by rememberSaveable(transaction.id) {
        mutableStateOf(transaction.originalAcquisitionDate?.toString().orEmpty())
    }
    var brokerText by rememberSaveable(transaction.id) { mutableStateOf(transaction.broker.orEmpty()) }

    fun recomputeEditNet(
        qText: String = quantityText,
        pText: String = unitPriceText,
        fText: String = feesText,
        tText: String = taxesText,
        txType: TransactionType = selectedType,
    ) {
        val qty = qText.toBigDecimalOrNull() ?: return
        val price = pText.toBigDecimalOrNull() ?: return
        if (qty <= BigDecimal.ZERO || price <= BigDecimal.ZERO) return
        val fees = fText.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val taxes = tText.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val gross = qty.multiply(price)
        val computedNet = when (txType) {
            TransactionType.BUY, TransactionType.REINVESTMENT, TransactionType.TRANSFER_IN ->
                gross.add(fees).add(taxes)
            TransactionType.SELL, TransactionType.TRANSFER_OUT ->
                gross.subtract(fees).subtract(taxes).max(BigDecimal.ZERO)
            else -> gross
        }
        netAmountText = computedNet.setScale(2, RoundingMode.HALF_UP).toPlainString()
    }
    var notesText by rememberSaveable(transaction.id) { mutableStateOf(transaction.notes ?: "") }
    var errorMessage by rememberSaveable(transaction.id) { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        focusedBorderColor = colors.brand,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.content,
        unfocusedTextColor = colors.content,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit Transaction",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.content,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.lossGlyph,
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = typeDropdownExpanded,
                    onExpandedChange = { typeDropdownExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedType.name.replace("_", " "),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Transaction Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                        shape = RoundedCornerShape(8.dp),
                        colors = fieldColors,
                    )

                    ExposedDropdownMenu(
                        expanded = typeDropdownExpanded,
                        onDismissRequest = { typeDropdownExpanded = false },
                        modifier = Modifier.background(colors.surface),
                    ) {
                        TransactionType.entries.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.name.replace("_", " "), color = colors.content) },
                                onClick = {
                                    selectedType = type
                                    typeDropdownExpanded = false
                                },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = tradeDateText,
                    onValueChange = { tradeDateText = it },
                    label = { Text("Trade Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { newQty ->
                        quantityText = newQty
                        recomputeEditNet(qText = newQty)
                    },
                    label = { Text("Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                OutlinedTextField(
                    value = unitPriceText,
                    onValueChange = { newPrice ->
                        unitPriceText = newPrice
                        recomputeEditNet(pText = newPrice)
                    },
                    label = { Text("Unit Price ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                OutlinedTextField(
                    value = netAmountText,
                    onValueChange = { netAmountText = it },
                    label = { Text("Net Total Amount ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                OutlinedTextField(
                    value = feesText,
                    onValueChange = { newFees ->
                        feesText = newFees
                        recomputeEditNet(fText = newFees)
                    },
                    label = { Text("Fees ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                OutlinedTextField(
                    value = taxesText,
                    onValueChange = { newTaxes ->
                        taxesText = newTaxes
                        recomputeEditNet(tText = newTaxes)
                    },
                    label = { Text("Taxes ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                if (selectedType in setOf(TransactionType.SPLIT, TransactionType.BONUS, TransactionType.MERGER)) {
                    OutlinedTextField(
                        value = splitFactorText,
                        onValueChange = { splitFactorText = it },
                        label = { Text("Split / Bonus / Allocation Factor") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = fieldColors,
                    )
                }

                if (selectedType == TransactionType.TRANSFER_IN || selectedType == TransactionType.TRANSFER_OUT) {
                    OutlinedTextField(
                        value = transferLinkIdText,
                        onValueChange = { transferLinkIdText = it },
                        label = { Text("Transfer Link ID (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = fieldColors,
                    )
                    if (selectedType == TransactionType.TRANSFER_IN) {
                        OutlinedTextField(
                            value = origAcqDateText,
                            onValueChange = { origAcqDateText = it },
                            label = { Text("Original Acquisition Date (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = fieldColors,
                        )
                    }
                }

                OutlinedTextField(
                    value = brokerText,
                    onValueChange = { brokerText = it },
                    label = { Text("Broker / Institution (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )

                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Notes / Reference (Optional)") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = fieldColors,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedDate = DateParser.parseToLocalDate(tradeDateText.trim())
                    if (parsedDate == null) {
                        errorMessage = "Invalid date format. Use YYYY-MM-DD or DD-MM-YYYY."
                        return@Button
                    }

                    val cleanQty = quantityText.trim().takeIf(String::isNotBlank)?.toBigDecimalOrNull()
                        ?: BigDecimal.ZERO
                    if (cleanQty < BigDecimal.ZERO) {
                        errorMessage = "Quantity must be non-negative."
                        return@Button
                    }

                    val cleanPrice = unitPriceText.trim().takeIf(String::isNotBlank)?.toBigDecimalOrNull()
                        ?: BigDecimal.ZERO
                    if (cleanPrice < BigDecimal.ZERO) {
                        errorMessage = "Unit Price must be non-negative."
                        return@Button
                    }

                    val cleanNetAmount = netAmountText.trim().toBigDecimalOrNull()
                    if (cleanNetAmount == null || cleanNetAmount < BigDecimal.ZERO) {
                        errorMessage = "Net Amount must be a non-negative number."
                        return@Button
                    }

                    val cleanFees = feesText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val cleanTaxes = taxesText.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val cleanFactor = splitFactorText.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
                    val cleanOrigAcqDate = origAcqDateText.trim().takeIf(String::isNotBlank)?.let {
                        DateParser.parseToLocalDate(it)
                    }

                    val updatedTxn = transaction.copy(
                        type = selectedType,
                        tradeDate = parsedDate,
                        quantity = cleanQty,
                        unitPrice = cleanPrice,
                        grossAmount = cleanQty.multiply(cleanPrice),
                        fees = cleanFees,
                        taxes = cleanTaxes,
                        netAmount = cleanNetAmount,
                        broker = brokerText.trim().ifEmpty { null },
                        notes = notesText.trim().ifEmpty { null },
                        splitRatioOrAllocationFactor = cleanFactor,
                        transferLinkId = transferLinkIdText.trim().ifEmpty { null },
                        originalAcquisitionDate = cleanOrigAcqDate,
                        isIncomplete = false,
                        updatedAt = System.currentTimeMillis(),
                    )
                    onSave(updatedTxn)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brand,
                    contentColor = colors.onAccent,
                ),
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.muted)
            }
        },
        containerColor = colors.surface,
    )
}
