package com.openfolio.core.data.local

import com.openfolio.core.utils.AssetNameNormalizer
import org.json.JSONObject

data class AssetIdentifiers(
    val isin: String? = null,
    val ticker: String? = null,
    val yahooSymbol: String? = null,
    val amfiSchemeCode: String? = null,
    val coingeckoId: String? = null,
    val exchange: String? = null,
) {
    val hasAnyMarketKey: Boolean
        get() = !yahooSymbol.isNullOrBlank() ||
            !amfiSchemeCode.isNullOrBlank() ||
            !coingeckoId.isNullOrBlank() ||
            !ticker.isNullOrBlank() ||
            !isin.isNullOrBlank()
}

/**
 * Dependency-free typed codec over [JSONObject] for `AssetEntity.identifiersJson`.
 * Preserves unknown keys during merges so user or future metadata is never dropped.
 */
object AssetIdentifiersCodec {

    fun decode(
        identifiersJson: String?,
        fallbackDisplayName: String? = null,
        fallbackAssetId: String? = null,
    ): AssetIdentifiers {
        val obj = runCatching {
            JSONObject(identifiersJson?.takeIf { it.isNotBlank() } ?: "{}")
        }.getOrNull() ?: JSONObject()

        val rawIsin = obj.optClean("isin")?.uppercase()
            ?: fallbackAssetId?.let(AssetNameNormalizer::extractIsin)
            ?: fallbackDisplayName?.let(AssetNameNormalizer::extractIsin)

        val rawTicker = (obj.optClean("ticker") ?: obj.optClean("tokenSymbol"))?.uppercase()

        return AssetIdentifiers(
            isin = rawIsin,
            ticker = rawTicker,
            yahooSymbol = obj.optClean("yahooSymbol")?.uppercase(),
            amfiSchemeCode = obj.optClean("amfiSchemeCode")?.filter(Char::isDigit)?.takeIf(String::isNotBlank),
            coingeckoId = obj.optClean("coingeckoId")?.lowercase(),
            exchange = obj.optClean("exchange")?.uppercase(),
        )
    }

    fun merge(
        existingJson: String?,
        isin: String? = null,
        ticker: String? = null,
        yahooSymbol: String? = null,
        amfiSchemeCode: String? = null,
        coingeckoId: String? = null,
        exchange: String? = null,
    ): String {
        val obj = runCatching {
            JSONObject(existingJson?.takeIf { it.isNotBlank() } ?: "{}")
        }.getOrDefault(JSONObject())

        isin?.trim()?.uppercase()?.takeIf(String::isNotBlank)?.let { obj.put("isin", it) }
        ticker?.trim()?.uppercase()?.takeIf(String::isNotBlank)?.let { obj.put("ticker", it) }
        yahooSymbol?.trim()?.uppercase()?.takeIf(String::isNotBlank)?.let { obj.put("yahooSymbol", it) }
        amfiSchemeCode?.trim()?.filter(Char::isDigit)?.takeIf(String::isNotBlank)?.let {
            obj.put("amfiSchemeCode", it)
        }
        coingeckoId?.trim()?.lowercase()?.takeIf(String::isNotBlank)?.let { obj.put("coingeckoId", it) }
        exchange?.trim()?.uppercase()?.takeIf(String::isNotBlank)?.let { obj.put("exchange", it) }

        return obj.toString()
    }

    fun update(
        existingJson: String?,
        transform: (AssetIdentifiers) -> AssetIdentifiers,
    ): String {
        val current = decode(existingJson)
        val next = transform(current)
        val obj = runCatching {
            JSONObject(existingJson?.takeIf { it.isNotBlank() } ?: "{}")
        }.getOrDefault(JSONObject())

        putOrRemove(obj, "isin", next.isin?.trim()?.uppercase())
        putOrRemove(obj, "ticker", next.ticker?.trim()?.uppercase())
        putOrRemove(obj, "yahooSymbol", next.yahooSymbol?.trim()?.uppercase())
        putOrRemove(obj, "amfiSchemeCode", next.amfiSchemeCode?.trim()?.filter(Char::isDigit))
        putOrRemove(obj, "coingeckoId", next.coingeckoId?.trim()?.lowercase())
        putOrRemove(obj, "exchange", next.exchange?.trim()?.uppercase())
        return obj.toString()
    }

    private fun putOrRemove(obj: JSONObject, key: String, value: String?) {
        val clean = value?.takeIf(String::isNotBlank)
        if (clean != null) {
            obj.put(key, clean)
        } else {
            obj.remove(key)
        }
    }

    private fun JSONObject.optClean(key: String): String? =
        optString(key, "").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}
