package com.openfolio.core.data.remote.ai

import com.openfolio.core.data.local.entity.DraftTransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.core.utils.AssetNameNormalizer
import com.openfolio.core.utils.DateParser
import com.openfolio.core.utils.FinancialNumberParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class AiHttpPostResult(
    val statusCode: Int,
    val body: String,
)

internal class AiApiHttpException(
    val statusCode: Int,
    message: String,
) : IOException(message)

internal data class ParsedAiResponse(
    val drafts: List<DraftTransactionEntity>,
    val wasTruncated: Boolean,
    val carryOverContext: AiCarryOverContext = AiCarryOverContext(),
)

/**
 * Shared prompt builder, HTTP POST executor, retry/backoff policy, and JSON/salvage parser
 * used across BYOK AI extraction providers ([GeminiAiProvider], [GrokAiProvider]).
 */
internal object AiExtractionCodec {
    const val HTTP_CONNECT_TIMEOUT_MS = 30_000
    const val HTTP_READ_TIMEOUT_MS = 180_000
    const val MAX_RETRY_ATTEMPTS = 4
    const val INITIAL_RETRY_DELAY_MS = 2_000L
    const val MAX_RETRY_DELAY_MS = 30_000L
    private val RETRYABLE_HTTP_STATUS_CODES = setOf(429, 500, 502, 503, 504)
    private val ALLOWED_ASSET_CLASSES = setOf(
        "STOCK", "MUTUAL_FUND", "BOND", "SGB", "FD", "HOUSE", "LAND", "VEHICLE", "GOLD", "CRYPTO", "CASH", "OTHER",
    )

    fun buildBatchPrompt(
        rawText: String,
        priorContext: AiCarryOverContext?,
    ): String {
        val prefix = priorContext?.toPromptPrefix().orEmpty()
        return if (prefix.isNotBlank()) {
            "$prefix\n\n$rawText"
        } else {
            rawText
        }
    }

    suspend fun executeHttpPost(
        endpointUrl: String,
        headers: Map<String, String>,
        requestBody: String,
    ): AiHttpPostResult = withContext(Dispatchers.IO) {
        val connection = (URL(endpointUrl).openConnection() as HttpURLConnection)
        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { connection.disconnect() }
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            connection.requestMethod = "POST"
            connection.connectTimeout = HTTP_CONNECT_TIMEOUT_MS
            connection.readTimeout = HTTP_READ_TIMEOUT_MS
            connection.doInput = true
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }

            connection.outputStream.use { out ->
                out.write(requestBody.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            currentCoroutineContext().ensureActive()
            AiHttpPostResult(statusCode = statusCode, body = body)
        } catch (ioe: IOException) {
            currentCoroutineContext().ensureActive()
            throw ioe
        } finally {
            cancelHandle?.dispose()
            runCatching { connection.disconnect() }
        }
    }

    suspend fun <T> executeWithRetry(
        maxAttempts: Int = MAX_RETRY_ATTEMPTS,
        initialDelayMs: Long = INITIAL_RETRY_DELAY_MS,
        maxDelayMs: Long = MAX_RETRY_DELAY_MS,
        delayFn: suspend (Long) -> Unit,
        block: suspend () -> T,
    ): T {
        var delayMillis = initialDelayMs
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (error: Throwable) {
                lastError = error
                if (attempt == maxAttempts || !isRetryableError(error)) {
                    throw error
                }
                delayFn(delayMillis.coerceAtMost(maxDelayMs))
                delayMillis = (delayMillis * 2).coerceAtMost(maxDelayMs)
            }
        }
        throw lastError ?: IllegalStateException("Retry attempts exhausted.")
    }

    fun isRetryableError(error: Throwable): Boolean {
        val chain = generateSequence(error) { it.cause }.toList()
        if (chain.any { it is IllegalArgumentException || it is JSONException }) {
            return false
        }
        return chain.any { t ->
            if (t is AiApiHttpException) {
                return@any t.statusCode in RETRYABLE_HTTP_STATUS_CODES
            }
            if (t is SocketTimeoutException || t is TimeoutException) {
                return@any true
            }
            val msg = t.message.orEmpty().lowercase()
            val cls = t::class.java.simpleName.lowercase()
            if (
                msg.contains("api key") ||
                msg.contains("401") ||
                msg.contains("403") ||
                msg.contains("400") ||
                msg.contains("404")
            ) {
                return@any false
            }
            msg.contains("429") ||
                msg.contains("resource_exhausted") ||
                msg.contains("resource exhausted") ||
                msg.contains("too many requests") ||
                msg.contains("rate limit") ||
                msg.contains("500") ||
                msg.contains("502") ||
                msg.contains("503") ||
                msg.contains("504") ||
                msg.contains("service unavailable") ||
                msg.contains("timeout") ||
                msg.contains("timed out") ||
                cls.contains("quota") ||
                cls.contains("timeout")
        }
    }

    fun parseJsonResponseWithMetadata(
        responseText: String,
        documentId: String,
    ): ParsedAiResponse {
        var cleaned = responseText.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val firstBrace = cleaned.indexOf('{')
        val firstBracket = cleaned.indexOf('[')
        val isObjectWrapper = firstBrace >= 0 && (firstBracket < 0 || firstBrace < firstBracket)

        if (isObjectWrapper) {
            if (firstBrace > 0) {
                cleaned = cleaned.substring(firstBrace).trim()
            }
            return try {
                val root = JSONObject(cleaned)
                val txArray = root.optJSONArray("transactions") ?: JSONArray()
                val objects = buildList(txArray.length()) {
                    for (i in 0 until txArray.length()) {
                        txArray.optJSONObject(i)?.let(::add)
                    }
                }
                val drafts = mapJsonObjectsToDrafts(objects, documentId)
                val ctxObj = root.optJSONObject("carryOverContext")
                ParsedAiResponse(
                    drafts = drafts,
                    wasTruncated = false,
                    carryOverContext = parseCarryOverContext(ctxObj, drafts),
                )
            } catch (jsonEx: JSONException) {
                val txKeyIdx = cleaned.indexOf("\"transactions\"")
                val arrStart = if (txKeyIdx >= 0) cleaned.indexOf('[', txKeyIdx) else cleaned.indexOf('[')
                if (arrStart < 0) {
                    throw jsonEx
                }
                val arraySection = cleaned.substring(arrStart)
                val salvagedObjects = salvageCompleteJsonObjects(arraySection)
                if (salvagedObjects.isEmpty() && !arraySection.trimStart().startsWith("[")) {
                    throw jsonEx
                }
                val drafts = mapJsonObjectsToDrafts(salvagedObjects, documentId)
                ParsedAiResponse(
                    drafts = drafts,
                    wasTruncated = true,
                    carryOverContext = parseCarryOverContext(null, drafts),
                )
            }
        }

        if (firstBracket > 0) {
            cleaned = cleaned.substring(firstBracket).trim()
        }

        return try {
            val jsonArray = JSONArray(cleaned)
            val objects = buildList(jsonArray.length()) {
                for (i in 0 until jsonArray.length()) {
                    jsonArray.optJSONObject(i)?.let(::add)
                }
            }
            val drafts = mapJsonObjectsToDrafts(objects, documentId)
            ParsedAiResponse(
                drafts = drafts,
                wasTruncated = false,
                carryOverContext = parseCarryOverContext(null, drafts),
            )
        } catch (jsonEx: JSONException) {
            val salvagedObjects = salvageCompleteJsonObjects(cleaned)
            val looksLikeArray = cleaned.startsWith("[")
            if (salvagedObjects.isEmpty() && !looksLikeArray) {
                throw jsonEx
            }
            val drafts = mapJsonObjectsToDrafts(salvagedObjects, documentId)
            ParsedAiResponse(
                drafts = drafts,
                wasTruncated = true,
                carryOverContext = parseCarryOverContext(null, drafts),
            )
        }
    }

    private fun parseCarryOverContext(
        ctxObj: JSONObject?,
        drafts: List<DraftTransactionEntity>,
    ): AiCarryOverContext {
        if (ctxObj != null) {
            val headersArray = ctxObj.optJSONArray("activeColumnHeaders")
            val headers = buildList {
                if (headersArray != null) {
                    for (i in 0 until headersArray.length()) {
                        val header = headersArray.optString(i, "").trim()
                        if (header.isNotEmpty()) add(header)
                    }
                }
            }
            return AiCarryOverContext(
                activeAmc = ctxObj.optString("activeAmc", "").trim(),
                activeScheme = ctxObj.optString("activeScheme", "").trim(),
                activeIsin = ctxObj.optString("activeIsin", "").trim(),
                activeFolio = ctxObj.optString("activeFolio", "").trim(),
                activeBroker = ctxObj.optString("activeBroker", "").trim(),
                activeAssetClass = ctxObj.optString("activeAssetClass", "").trim().uppercase(),
                activeAccountId = ctxObj.optString("activeAccountId", "").trim(),
                activeColumnHeaders = headers,
                incompleteTailText = ctxObj.optString("incompleteTailText", "").trim(),
            )
        }
        val last = drafts.lastOrNull() ?: return AiCarryOverContext()
        return AiCarryOverContext(
            activeScheme = last.assetName,
            activeIsin = last.isin.orEmpty(),
            activeBroker = last.broker.orEmpty(),
            activeAssetClass = last.assetClass,
        )
    }

    private fun salvageCompleteJsonObjects(raw: String): List<JSONObject> {
        val salvaged = mutableListOf<JSONObject>()
        var inString = false
        var escapeNext = false
        var braceDepth = 0
        var bracketDepth = 0
        var objectStart = -1

        for (i in raw.indices) {
            val ch = raw[i]
            if (escapeNext) {
                escapeNext = false
                continue
            }
            if (inString) {
                when (ch) {
                    '\\' -> escapeNext = true
                    '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '[' -> {
                    if (braceDepth == 0) {
                        bracketDepth++
                    }
                }
                ']' -> {
                    if (braceDepth == 0) {
                        if (bracketDepth > 0) {
                            bracketDepth--
                        }
                        if (bracketDepth == 0) {
                            break
                        }
                    }
                }
                '{' -> {
                    if (braceDepth == 0) {
                        objectStart = i
                    }
                    braceDepth++
                }
                '}' -> {
                    if (braceDepth > 0) {
                        braceDepth--
                        if (braceDepth == 0 && objectStart >= 0) {
                            val objectText = raw.substring(objectStart, i + 1)
                            runCatching { JSONObject(objectText) }.getOrNull()?.let(salvaged::add)
                            objectStart = -1
                        }
                    }
                }
            }
        }
        return salvaged
    }

    private fun mapJsonObjectsToDrafts(
        objects: List<JSONObject>,
        documentId: String,
    ): List<DraftTransactionEntity> {
        val transactions = mutableListOf<DraftTransactionEntity>()
        for (obj in objects) {
            val assetName = obj.optString("assetName", "").trim()
            if (assetName.isBlank()) continue

            val rawAssetClass = obj.optString("assetClass", "STOCK").trim().uppercase()
            val assetClass = if (rawAssetClass in ALLOWED_ASSET_CLASSES) rawAssetClass else "STOCK"

            val (normalizedType, recognizedType) = TransactionType.normalizeOrOther(
                obj.optString("transactionType", "BUY"),
            )
            val (quantity, qtyValid) = extractJsonNumber(obj, "quantity", "1")
            val (price, priceValid) = extractJsonNumber(obj, "price", "0")
            val (netAmount, netValid) = extractJsonNumber(obj, "netAmount", "0")
            val tradeDateStr = obj.optString("tradeDate", "").trim()
            val rawConfidence = obj.optInt("confidence", 85).coerceIn(0, 100)
            val confidence = if (recognizedType && qtyValid && priceValid && netValid) {
                rawConfidence
            } else {
                minOf(rawConfidence, 65)
            }

            val broker = obj.optString("broker", "").trim().takeIf(String::isNotBlank)
            val rawIsin = obj.optString("isin", "").trim().takeIf(String::isNotBlank)
            val ticker = obj.optString("ticker", "").trim().uppercase().takeIf(String::isNotBlank)
            val isin = rawIsin?.let(AssetNameNormalizer::extractIsin) ?: AssetNameNormalizer.extractIsin(assetName)
            val sourcePage = obj.optInt("sourcePage", 0).takeIf { it > 0 }

            val tradeDateMillis = parseTradeDate(tradeDateStr)

            transactions.add(
                DraftTransactionEntity(
                    id = UUID.randomUUID().toString(),
                    documentId = documentId,
                    assetName = assetName,
                    transactionType = normalizedType.name,
                    quantity = quantity,
                    price = price,
                    netAmount = netAmount,
                    confidence = confidence,
                    isAccepted = false,
                    isManual = false,
                    tradeDate = tradeDateMillis,
                    assetClass = assetClass,
                    broker = broker,
                    isin = isin,
                    ticker = ticker,
                    sourcePage = sourcePage,
                ),
            )
        }
        return transactions
    }

    private fun extractJsonNumber(obj: JSONObject, key: String, default: String): Pair<String, Boolean> {
        if (obj.isNull(key)) return default to true
        val stringValue = when (val raw = obj.opt(key)) {
            null -> return default to true
            is String -> raw.trim().ifBlank { return default to true }
            is Number -> raw.toString().trim().ifBlank { return default to true }
            else -> raw.toString().trim().ifBlank { return default to true }
        }
        val parsed = FinancialNumberParser.parseOrNull(stringValue)
        return if (parsed != null) {
            parsed.toPlainString() to true
        } else {
            default to false
        }
    }

    fun parseTradeDate(tradeDateStr: String): Long? =
        DateParser.parseToEpochMilli(tradeDateStr)

    fun buildSystemPrompt(today: String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)): String =
        """
        You are an expert financial parser. Extract all transactions and holdings from the provided text exhaustively. Return ONLY a valid JSON object without markdown formatting like ```json.

        CRITICAL: If the provided text does not contain financial transactions, stock holdings, or bank statements (e.g., it is a random letter, invoice, or unrelated document), you MUST return: {"transactions": [], "carryOverContext": {"activeAmc": "", "activeScheme": "", "activeIsin": "", "activeFolio": "", "activeBroker": "", "activeAssetClass": "", "activeAccountId": "", "activeColumnHeaders": [], "incompleteTailText": ""}}.

        Output JSON schema:
        {
          "transactions": [ ... ],
          "carryOverContext": {
            "activeAmc": "Active Mutual Fund / AMC / Issuer name at end of these pages (or empty)",
            "activeScheme": "Active MF scheme, stock, bond, FD, or asset name at end of these pages (or empty)",
            "activeIsin": "Active 12-char ISIN at end of these pages (or empty)",
            "activeFolio": "Leave empty (do not extract personal folio numbers)",
            "activeBroker": "Active Broker / Depository name (or empty)",
            "activeAssetClass": "Active assetClass at end of these pages (or empty)",
            "activeAccountId": "Leave empty (do not extract personal account or demat numbers)",
            "activeColumnHeaders": ["Column1", "Column2"],
            "incompleteTailText": "Any incomplete split transaction row or trailing header cut off at the bottom of the last page, else empty"
          }
        }

        Cross-page and multi-batch continuation rules:
        1. If a CARRY-OVER CONTEXT FROM PREVIOUS PAGES block is prepended, inherit activeAmc, activeScheme, activeIsin, activeFolio, activeBroker, activeAssetClass, activeAccountId, and activeColumnHeaders for leading rows until a new header supersedes them.
        2. If incompleteTailText or Trailing Lines from Previous Page are provided and the top of the first page below completes a split transaction row (e.g., date/asset on previous page and quantity/price/amount on the first page here, or multi-line wrapped narration across pages), merge them into ONE complete transaction.
        3. Do NOT re-emit any transaction listed under Already Extracted Boundary Rows unless it lacked numbers/date on the previous page and is only now completed here.
        4. If the final transaction at the very bottom of the last page in this batch is cut off mid-row (missing amounts, quantity, or date), do NOT emit an incomplete zero-amount draft; instead copy its exact trailing lines into carryOverContext.incompleteTailText so the next batch completes it.

        Each transaction object inside "transactions" MUST include:
        - assetName (string): Full name or trading symbol of the asset/security.
        - assetClass (string): Category of asset. Allowed values: STOCK, MUTUAL_FUND, BOND, SGB, FD, HOUSE, LAND, VEHICLE, GOLD, CRYPTO, CASH, OTHER. Default to STOCK if uncertain.
        - transactionType (string): BUY, SELL, DIVIDEND, INTEREST, FEE, TAX, CHARGE, TRANSFER_IN, TRANSFER_OUT, SPLIT, or BONUS. For holdings statements, use BUY.
        - quantity (string): Numeric quantity of shares/units as a string (e.g., "10", "144.8"). Never output floating point approximations or scientific notation.
        - price (string): Price per share/unit or average cost basis as a string.
        - netAmount (string): Total transaction amount or current/invested value as a string.
        - tradeDate (string): Transaction date in YYYY-MM-DD format. The tradeDate field is mandatory in the JSON schema. You MUST gracefully strip any time component (e.g., "12-03-2025 14:30:00" -> "2025-03-12"). If you are processing a Holdings Statement (which lacks transaction dates), you must use the current date ($today) in YYYY-MM-DD format.
        - isin (string, optional): 12-character International Securities Identification Number starting with two letters (e.g., "INE002A01018", "INF209K01157"). Extract aggressively wherever present in the text, scheme name, or security details.
        - ticker (string, optional): Trading symbol or ticker (e.g., "RELIANCE", "INFY", "HDFCBANK"). Extract aggressively wherever present.
        - broker (string, optional): Broker, financial institution, or depository where the transaction was executed (e.g., "Zerodha", "Groww", "HDFC Bank", "CAMS", "KFintech", "ICICI Direct").
        - sourcePage (integer, optional): The page number (N) from the "--- PAGE N ---" header where this transaction appears.
        - confidence (integer 0-100): Assign a confidence score of 95-100 if you clearly find the asset name, quantity, and price. Assign 80-94 if one field is missing. Assign below 80 only if the data is ambiguous.
        """.trimIndent()
}
