package com.openfolio.feature.navigation

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OpenFolioRoutesTest {

    @Test
    fun assetDetailRouteEncodesUriReservedCharactersSafely() {
        val rawId = "HDFC/MF?plan=direct#growth%20"
        val route = OpenFolioRoutes.assetDetail(rawId)
        val segment = route.removePrefix("asset_detail/")

        assertFalse(segment.contains("/"))
        assertFalse(segment.contains("?"))
        assertFalse(segment.contains("#"))
        assertFalse(segment.contains(" "))
        assertEquals(rawId, URLDecoder.decode(segment, StandardCharsets.UTF_8.name()))
    }

    @Test
    fun reviewRouteEncodesUriReservedCharactersSafely() {
        val rawDocId = "doc/2026/01?v=2#part1"
        val route = OpenFolioRoutes.review(rawDocId)
        val segment = route.removePrefix("review/")

        assertFalse(segment.contains("/"))
        assertFalse(segment.contains("?"))
        assertFalse(segment.contains("#"))
        assertEquals(rawDocId, URLDecoder.decode(segment, StandardCharsets.UTF_8.name()))
    }

    @Test
    fun reviewRouteIncludesPositivePageQueryParamAndOmitsNullOrZero() {
        assertEquals("review/doc-1", OpenFolioRoutes.review("doc-1"))
        assertEquals("review/doc-1", OpenFolioRoutes.review("doc-1", page = 0))
        assertEquals("review/doc-1?page=4", OpenFolioRoutes.review("doc-1", page = 4))
        assertEquals("help", OpenFolioRoutes.HELP_ROUTE)
    }
}
