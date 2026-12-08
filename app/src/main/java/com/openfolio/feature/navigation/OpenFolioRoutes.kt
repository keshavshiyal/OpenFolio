package com.openfolio.feature.navigation

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Canonical navigation route patterns and URL-safe path segment encoders.
 */
object OpenFolioRoutes {
    const val REVIEW_ROUTE = "review/{documentId}?page={page}"
    const val ASSET_DETAIL_ROUTE = "asset_detail/{assetId}"
    const val HELP_ROUTE = "help"

    fun encodeSegment(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")

    fun assetDetail(assetId: String): String = "asset_detail/${encodeSegment(assetId)}"

    fun review(documentId: String, page: Int? = null): String {
        val base = "review/${encodeSegment(documentId)}"
        return if (page != null && page > 0) "$base?page=$page" else base
    }
}
