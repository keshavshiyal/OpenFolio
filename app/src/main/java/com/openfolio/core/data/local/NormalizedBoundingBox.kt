package com.openfolio.core.data.local

import com.openfolio.core.data.local.entity.DraftTransactionEntity
import java.math.BigDecimal
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Page-normalized bounding rectangle (0f..1f relative to page width and height).
 */
data class NormalizedBoundingBox(
    val page: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun toJson(): String = JSONObject()
        .put("page", page)
        .put("left", left.toDouble())
        .put("top", top.toDouble())
        .put("right", right.toDouble())
        .put("bottom", bottom.toDouble())
        .toString()

    companion object {
        fun fromJson(raw: String?): NormalizedBoundingBox? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val page = obj.optInt("page", 0).takeIf { it > 0 } ?: return null
                val l = obj.optDouble("left", 0.0).toFloat().coerceIn(0f, 1f)
                val t = obj.optDouble("top", 0.0).toFloat().coerceIn(0f, 1f)
                val r = obj.optDouble("right", 0.0).toFloat().coerceIn(0f, 1f)
                val b = obj.optDouble("bottom", 0.0).toFloat().coerceIn(0f, 1f)
                if (r <= l || b <= t) return null
                NormalizedBoundingBox(page = page, left = l, top = t, right = r, bottom = b)
            }.getOrNull()
        }
    }
}

data class PageLineBox(
    val page: Int,
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun toBox(): NormalizedBoundingBox = NormalizedBoundingBox(page, left, top, right, bottom)

    fun toJsonObject(): JSONObject = JSONObject()
        .put("p", page)
        .put("t", text)
        .put("l", left.toDouble())
        .put("tY", top.toDouble())
        .put("r", right.toDouble())
        .put("b", bottom.toDouble())

    companion object {
        fun fromJsonArray(rawJson: String): List<PageLineBox> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            val out = ArrayList<PageLineBox>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val page = obj.optInt("p", 0).takeIf { it > 0 } ?: continue
                val text = obj.optString("t", "").trim()
                if (text.isBlank()) continue
                val l = obj.optDouble("l", 0.0).toFloat().coerceIn(0f, 1f)
                val t = obj.optDouble("tY", 0.0).toFloat().coerceIn(0f, 1f)
                val r = obj.optDouble("r", 0.0).toFloat().coerceIn(0f, 1f)
                val b = obj.optDouble("b", 0.0).toFloat().coerceIn(0f, 1f)
                if (r > l && b > t) {
                    out.add(PageLineBox(page, text, l, t, r, b))
                }
            }
            return out
        }
    }
}

/**
 * Matches extracted draft transactions back to source page coordinates stored in `.bounds`
 * so the split-view preview highlights the exact line/row on the source statement.
 */
object BoundingBoxMatcher {
    fun resolveDraftLocation(
        draft: DraftTransactionEntity,
        boundsByPage: Map<Int, List<PageLineBox>>,
    ): Pair<Int?, NormalizedBoundingBox?> {
        if (boundsByPage.isEmpty()) return draft.sourcePage to null

        val nameTokens = draft.assetName
            .lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .take(5)

        val amountToken = numericTokenVariants(draft.netAmount)
        val priceToken = numericTokenVariants(draft.price)
        val qtyToken = numericTokenVariants(draft.quantity)
        val idTokens = listOfNotNull(draft.isin, draft.ticker)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 2 }

        val candidatePages = if (draft.sourcePage != null && draft.sourcePage in boundsByPage) {
            listOf(draft.sourcePage)
        } else {
            boundsByPage.keys.sorted()
        }

        var bestScore = 0
        var bestLine: PageLineBox? = null

        for (page in candidatePages) {
            val lines = boundsByPage[page].orEmpty()
            for (line in lines) {
                val lower = line.text.lowercase(Locale.ROOT)
                val compact = lower.replace(",", "").replace(" ", "")
                var score = 0

                if (idTokens.any { lower.contains(it) }) score += 6
                val matchedNameTokens = nameTokens.count { lower.contains(it) }
                score += matchedNameTokens * 2

                if (amountToken.any { compact.contains(it) }) score += 5
                if (priceToken.any { compact.contains(it) }) score += 3
                if (qtyToken.any { compact.contains(it) }) score += 2

                if (score > bestScore && score >= 4) {
                    bestScore = score
                    bestLine = line
                }
            }
        }

        val resolvedPage = bestLine?.page ?: draft.sourcePage
        return resolvedPage to bestLine?.toBox()
    }

    private fun numericTokenVariants(raw: String): List<String> {
        val bd = raw.replace(",", "").trim().toBigDecimalOrNull() ?: return emptyList()
        if (bd.compareTo(BigDecimal.ZERO) == 0) return emptyList()
        return listOf(
            bd.stripTrailingZeros().toPlainString().lowercase(Locale.ROOT),
            bd.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString().lowercase(Locale.ROOT),
        ).distinct().filter { it.length >= 2 }
    }
}
