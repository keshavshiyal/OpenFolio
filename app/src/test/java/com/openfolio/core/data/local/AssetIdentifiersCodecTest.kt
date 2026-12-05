package com.openfolio.core.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetIdentifiersCodecTest {

    @Test
    fun decodeExtractsStructuredIdsAndFallbackIsin() {
        val decoded = AssetIdentifiersCodec.decode(
            identifiersJson = """{"ticker":"reliance","yahooSymbol":"reliance.ns","amfiSchemeCode":"122639","coingeckoId":"BITCOIN","exchange":"nse"}""",
            fallbackDisplayName = "Reliance INE002A01018",
        )

        assertEquals("INE002A01018", decoded.isin)
        assertEquals("RELIANCE", decoded.ticker)
        assertEquals("RELIANCE.NS", decoded.yahooSymbol)
        assertEquals("122639", decoded.amfiSchemeCode)
        assertEquals("bitcoin", decoded.coingeckoId)
        assertEquals("NSE", decoded.exchange)
        assertTrue(decoded.hasAnyMarketKey)
    }

    @Test
    fun mergePreservesExistingKeysAndNormalizesNewFields() {
        val merged = AssetIdentifiersCodec.merge(
            existingJson = """{"isin":"INF879O01027","customNote":"keep-me"}""",
            amfiSchemeCode = "122639",
        )

        val decoded = AssetIdentifiersCodec.decode(merged)
        assertEquals("INF879O01027", decoded.isin)
        assertEquals("122639", decoded.amfiSchemeCode)
        assertTrue(merged.contains("keep-me"))
    }

    @Test
    fun updateCanClearExplicitlyRemovedIdentifiers() {
        val updated = AssetIdentifiersCodec.update(
            existingJson = """{"ticker":"BTC","coingeckoId":"bitcoin"}""",
        ) { current ->
            current.copy(coingeckoId = null)
        }

        val decoded = AssetIdentifiersCodec.decode(updated)
        assertEquals("BTC", decoded.ticker)
        assertNull(decoded.coingeckoId)
        assertFalse(updated.contains("bitcoin"))
    }
}
