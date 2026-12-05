package com.openfolio.core.data.remote.market

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AmfiSchemeQuote(
    val schemeCode: String,
    val isinPrimary: String?,
    val isinReinvestment: String?,
    val schemeName: String,
    val nav: BigDecimal,
    val navDate: LocalDate,
)

data class AmfiNavIndex(
    val fetchedAtMillis: Long,
    val latestNavDate: LocalDate?,
    val bySchemeCode: Map<String, AmfiSchemeQuote>,
    val byIsin: Map<String, AmfiSchemeQuote>,
    val allSchemes: List<AmfiSchemeQuote>,
) {
    fun search(query: String, limit: Int = 25): List<AmfiSchemeQuote> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return allSchemes.take(limit)
        return allSchemes.asSequence()
            .filter { entry ->
                val haystack = "${entry.schemeName} ${entry.schemeCode} ${entry.isinPrimary.orEmpty()} ${entry.isinReinvestment.orEmpty()}".lowercase()
                tokens.all { token -> haystack.contains(token) }
            }
            .take(limit)
            .toList()
    }
}

/**
 * Streaming parser & disk cache for AMFI's official daily `NAVAll.txt` feed.
 *
 * Privacy advantage: fetches the complete public AMFI catalog in a single request without
 * transmitting any user scheme codes, ISINs, or holdings.
 */
@Singleton
class AmfiNavIndexStore internal constructor(
    private val cacheFile: File,
    private val httpClient: MarketHttpClient,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        httpClient: MarketHttpClient,
    ) : this(
        cacheFile = File(File(context.filesDir, "market_cache"), "amfi_nav_index.tsv"),
        httpClient = httpClient,
    )

    private val mutex = Mutex()

    @Volatile
    private var memoryIndex: AmfiNavIndex? = null

    suspend fun getOrRefreshIndex(forceRefresh: Boolean = false): Result<AmfiNavIndex> = mutex.withLock {
        val nowMillis = nowMillisProvider()
        val cached = memoryIndex ?: loadFromDisk()
        if (cached != null && memoryIndex == null) {
            memoryIndex = cached
        }

        if (!forceRefresh && cached != null && isCacheFreshForNavCycle(cached.fetchedAtMillis, nowMillis)) {
            return Result.success(cached)
        }

        return try {
            val entries = mutableListOf<AmfiSchemeQuote>()
            val statusCode = httpClient.streamLines(AMFI_NAV_ALL_URL) { line ->
                parseNavAllLine(line)?.let(entries::add)
            }
            if (statusCode in 200..299 && entries.isNotEmpty()) {
                val index = buildIndex(entries, nowMillis)
                saveToDisk(index)
                memoryIndex = index
                Result.success(index)
            } else if (cached != null) {
                Result.success(cached)
            } else {
                Result.failure(IllegalStateException("AMFI feed returned HTTP $statusCode with ${entries.size} schemes."))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (cached != null) {
                Result.success(cached)
            } else {
                Result.failure(t)
            }
        }
    }

    suspend fun searchCachedSchemes(query: String, limit: Int = 25): List<AmfiSchemeQuote> {
        val current = memoryIndex ?: mutex.withLock {
            memoryIndex ?: loadFromDisk()?.also { memoryIndex = it }
        }
        val resolved = current ?: getOrRefreshIndex(forceRefresh = false).getOrNull() ?: return emptyList()
        return resolved.search(query, limit)
    }

    internal fun buildIndex(entries: List<AmfiSchemeQuote>, fetchedAtMillis: Long): AmfiNavIndex {
        val byCode = HashMap<String, AmfiSchemeQuote>(entries.size * 2)
        val byIsin = HashMap<String, AmfiSchemeQuote>(entries.size * 2)
        var maxDate: LocalDate? = null

        for (entry in entries) {
            byCode[entry.schemeCode] = entry
            entry.isinPrimary?.let { byIsin[it] = entry }
            entry.isinReinvestment?.let { byIsin.putIfAbsent(it, entry) }
            if (maxDate == null || entry.navDate.isAfter(maxDate)) {
                maxDate = entry.navDate
            }
        }
        return AmfiNavIndex(
            fetchedAtMillis = fetchedAtMillis,
            latestNavDate = maxDate,
            bySchemeCode = byCode,
            byIsin = byIsin,
            allSchemes = entries,
        )
    }

    private suspend fun loadFromDisk(): AmfiNavIndex? = withContext(Dispatchers.IO) {
        if (!cacheFile.exists() || cacheFile.length() == 0L) return@withContext null
        runCatching {
            BufferedReader(InputStreamReader(FileInputStream(cacheFile), StandardCharsets.UTF_8)).use { reader ->
                val header = reader.readLine() ?: return@runCatching null
                if (!header.startsWith(HEADER_PREFIX)) return@runCatching null
                val fetchedAt = header.removePrefix(HEADER_PREFIX).trim().toLongOrNull() ?: 0L
                val entries = mutableListOf<AmfiSchemeQuote>()
                var line = reader.readLine()
                while (line != null) {
                    parseTsvLine(line)?.let(entries::add)
                    line = reader.readLine()
                }
                if (entries.isEmpty()) null else buildIndex(entries, fetchedAt)
            }
        }.getOrNull()
    }

    private suspend fun saveToDisk(index: AmfiNavIndex) = withContext(Dispatchers.IO) {
        runCatching {
            cacheFile.parentFile?.mkdirs()
            val tmpFile = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            BufferedWriter(OutputStreamWriter(FileOutputStream(tmpFile), StandardCharsets.UTF_8)).use { writer ->
                writer.write("$HEADER_PREFIX${index.fetchedAtMillis}\n")
                for (entry in index.allSchemes) {
                    val cleanName = entry.schemeName.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
                    writer.write(
                        "${entry.schemeCode}\t${entry.isinPrimary.orEmpty()}\t${entry.isinReinvestment.orEmpty()}\t$cleanName\t${entry.nav.toPlainString()}\t${entry.navDate}\n",
                    )
                }
            }
            if (cacheFile.exists()) cacheFile.delete()
            tmpFile.renameTo(cacheFile)
        }
    }

    companion object {
        const val AMFI_NAV_ALL_URL = "https://www.amfiindia.com/spages/NAVAll.txt"
        private const val HEADER_PREFIX = "#FETCHED_AT="
        private val IST_ZONE = ZoneId.of("Asia/Kolkata")
        private val AMFI_PUBLISH_CUTOFF = LocalTime.of(21, 30)
        private val AMFI_DATE_FORMAT = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH)
        private val ISIN_REGEX = Regex("^IN[A-Z0-9]{10}$")

        /**
         * Determines whether the cached AMFI index is still current for the latest daily AMFI
         * publication window (weekdays after 21:30 IST).
         */
        internal fun isCacheFreshForNavCycle(fetchedAtMillis: Long, nowMillis: Long): Boolean {
            if (fetchedAtMillis <= 0L || nowMillis < fetchedAtMillis) return false
            val nowIst = Instant.ofEpochMilli(nowMillis).atZone(IST_ZONE)
            val fetchedIst = Instant.ofEpochMilli(fetchedAtMillis).atZone(IST_ZONE)
            val todayPublishBoundary = nowIst.toLocalDate().atTime(AMFI_PUBLISH_CUTOFF).atZone(IST_ZONE)
            val latestBoundary = if (!nowIst.isBefore(todayPublishBoundary)) {
                todayPublishBoundary
            } else {
                todayPublishBoundary.minusDays(1)
            }
            // If fetched after the latest 21:30 IST publish cycle, or within 6 hours on weekends, it's fresh
            val ageMillis = nowMillis - fetchedAtMillis
            return !fetchedIst.isBefore(latestBoundary) || ageMillis < 6 * 3_600_000L
        }

        internal fun parseNavAllLine(line: String): AmfiSchemeQuote? {
            if (line.isBlank() || !line.contains(';')) return null
            val parts = line.split(';')
            if (parts.size < 6) return null
            val code = parts[0].trim()
            if (code.isEmpty() || !code.all(Char::isDigit)) return null

            val isin1 = normalizeIsin(parts[1])
            val isin2 = normalizeIsin(parts[2])
            val name = parts[3].trim().takeIf(String::isNotBlank) ?: return null
            val navStr = parts[4].trim().replace(",", "")
            val nav = navStr.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } ?: return null
            val date = runCatching { LocalDate.parse(parts[5].trim(), AMFI_DATE_FORMAT) }.getOrNull()
                ?: return null

            return AmfiSchemeQuote(
                schemeCode = code,
                isinPrimary = isin1,
                isinReinvestment = isin2,
                schemeName = name,
                nav = nav,
                navDate = date,
            )
        }

        private fun parseTsvLine(line: String): AmfiSchemeQuote? {
            val parts = line.split('\t')
            if (parts.size < 6) return null
            val nav = parts[4].toBigDecimalOrNull() ?: return null
            val date = runCatching { LocalDate.parse(parts[5]) }.getOrNull() ?: return null
            return AmfiSchemeQuote(
                schemeCode = parts[0],
                isinPrimary = parts[1].takeIf(String::isNotBlank),
                isinReinvestment = parts[2].takeIf(String::isNotBlank),
                schemeName = parts[3],
                nav = nav,
                navDate = date,
            )
        }

        private fun normalizeIsin(raw: String): String? {
            val token = raw.trim().uppercase()
            return token.takeIf { ISIN_REGEX.matches(it) }
        }
    }
}
