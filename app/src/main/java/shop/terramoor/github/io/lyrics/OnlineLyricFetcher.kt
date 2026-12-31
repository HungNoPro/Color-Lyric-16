package shop.terramoor.github.io.lyrics

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.zip.Inflater
import kotlin.math.abs

internal object OnlineLyricFetcher {
    private const val TAG = "TerraMoorOnline"
    private const val CONNECT_TIMEOUT_MS = 3500
    private const val READ_TIMEOUT_MS = 5000
    private const val INITIAL_BUDGET_MS = 2200L
    private const val MAX_WAIT_MS = 6000L
    private const val UPGRADE_WAIT_MS = 6500L
    private const val MAX_DURATION_DIFF_MS = 6_000L
    private const val USER_AGENT = "ColorLyric-COS16/1.9 (Android)"
    private val KRC_KEY = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
    private val fetchPool = Executors.newCachedThreadPool()

    private data class PendingUpgrade(
        val cacheKey: String,
        val futures: List<Pair<String, Future<FetchedPayload?>>>,
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    private val pendingUpgrades = ConcurrentHashMap<String, PendingUpgrade>()

    data class FetchedPayload(
        val source: String,
        val payloadJson: String,
        val isTrueWordSync: Boolean = false,
        val durationDiffMs: Long = 0L,
        val upgradeKey: String? = null,
    )

    data class CacheStats(
        val fileCount: Int,
        val totalBytes: Long,
    )

    fun fetchLyrics(
        context: Context, title: String, artist: String?, durationMs: Long,
        sourceMode: String = "AUTO",
        forceRefresh: Boolean = false,
        enabledSourcesOverride: Set<String>? = null,
    ): FetchedPayload? {
        if (sourceMode == "EXTERNAL_ONLY") return null
        val rawTitle = title.trim()
        val cleanTitle = sanitizeTrackTitle(rawTitle)
        if (cleanTitle.isEmpty()) return null
        val rawArtist = artist?.trim().orEmpty()
        val localPrefs = context.getSharedPreferences("lyric_sources_prefs", Context.MODE_PRIVATE)
        val enabledSources = if (localPrefs.contains(shop.terramoor.github.io.settings.CapsuleSettings.ENABLED_LYRIC_SOURCES)) {
            shop.terramoor.github.io.settings.CapsuleSettings.decodePackageSet(
                localPrefs.getString(shop.terramoor.github.io.settings.CapsuleSettings.ENABLED_LYRIC_SOURCES, null),
            )
        } else {
            enabledSourcesOverride ?: shop.terramoor.github.io.settings.CapsuleSettings.DEFAULT_ENABLED_LYRIC_SOURCES
        }
        val cacheKey = sha256("lyrics_v9|$sourceMode|${enabledSources.sorted().joinToString(",")}|$cleanTitle|$rawArtist|${durationMs / 1000}")
        if (!forceRefresh) {
            readCache(context, cacheKey)?.let { cached ->
                val obj = try { JSONObject(cached) } catch (_: Exception) { null }
                if (obj != null && obj.has("payload")) {
                    val src = obj.optString("source", "cache")
                    val trueWord = if (obj.has("trueWordSync")) {
                        obj.optBoolean("trueWordSync", false)
                    } else {
                        val low = src.lowercase(Locale.ROOT)
                        low == "apple-music" || low == "better-lyrics" || low == "kugou-krc" || low.startsWith("lyricsplus")
                    }
                    return FetchedPayload(src, obj.getString("payload"), isTrueWordSync = trueWord)
                }
            }
        }

        val fetched = if (sourceMode == "AUTO") {
            fetchParallelAuto(rawTitle, cleanTitle, rawArtist, durationMs, cacheKey, enabledSources)
        } else {
            val providersByKey = mapOf<String, () -> FetchedPayload?>(
                "APPLE_MUSIC" to { tryAppleMusic(rawTitle, cleanTitle, rawArtist, durationMs) },
                "BETTER_LYRICS" to { tryBetterLyrics(rawTitle, cleanTitle, rawArtist, durationMs) },
                "YOUTUBE_MUSIC" to { tryYouTubeMusic(rawTitle, cleanTitle, rawArtist, durationMs) },
                "YOUTUBE_CAPTIONS" to { tryYouTubeCaptions(rawTitle, cleanTitle, rawArtist, durationMs) },
                "KUGOU" to { tryKugou(rawTitle, cleanTitle, rawArtist, durationMs) },
                "LRCLIB" to { tryLrclib(rawTitle, cleanTitle, rawArtist, durationMs) },
                "QQ_MUSIC" to { tryQqMusic(rawTitle, cleanTitle, rawArtist, durationMs) },
                "LYRICS_OVH" to { tryLyricsOvh(rawTitle, cleanTitle, rawArtist, durationMs) },
            )
            val orderedKeys = (listOf(sourceMode) + DEFAULT_ORDER_KEYS).distinct().filter { it == sourceMode || it in enabledSources }
            orderedKeys.firstNotNullOfOrNull { key -> providersByKey[key]?.invoke() }
        }

        if (fetched != null) {
            saveFetchedToCache(context, cacheKey, fetched)
        }
        return fetched
    }

    private fun saveFetchedToCache(context: Context, cacheKey: String, fetched: FetchedPayload) {
        val wrap = JSONObject()
            .put("source", fetched.source)
            .put("trueWordSync", fetched.isTrueWordSync)
            .put("payload", fetched.payloadJson)
        writeCache(context, cacheKey, wrap.toString())
    }

    /**
     * Stage 2 of progressive AUTO fetch: awaits already-running word-by-word providers for [upgradeKey]
     * without making duplicate HTTP requests, upgrades the cache, and returns the best WBW payload.
     */
    fun awaitWbwUpgrade(context: Context, upgradeKey: String): FetchedPayload? {
        val pending = pendingUpgrades.remove(upgradeKey) ?: return null
        val futures = pending.futures
        val results = arrayOfNulls<FetchedPayload>(futures.size)
        val done = BooleanArray(futures.size)
        val deadline = System.currentTimeMillis() + UPGRADE_WAIT_MS
        try {
            while (true) {
                var allDone = true
                for (i in futures.indices) {
                    if (!done[i] && futures[i].second.isDone) {
                        done[i] = true
                        results[i] = runCatching { futures[i].second.get() }.getOrNull()
                    }
                    if (!done[i]) allDone = false
                }
                // Return as soon as the highest-priority undecided prefix has a duration-matched WBW hit
                for (i in futures.indices) {
                    if (!done[i]) break
                    val r = results[i]
                    if (r != null && r.isTrueWordSync && r.durationDiffMs <= MAX_DURATION_DIFF_MS) {
                        saveFetchedToCache(context, pending.cacheKey, r)
                        return r
                    }
                }
                if (allDone || System.currentTimeMillis() >= deadline) break
                try {
                    Thread.sleep(40L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        } finally {
            futures.forEach { (_, f) -> if (!f.isDone) f.cancel(true) }
        }
        val bestWbw = results.withIndex()
            .mapNotNull { (idx, res) -> res?.takeIf { it.isTrueWordSync }?.let { idx to it } }
            .minWithOrNull(
                compareBy<Pair<Int, FetchedPayload>>(
                    { it.second.durationDiffMs > MAX_DURATION_DIFF_MS },
                    { it.first },
                    { it.second.durationDiffMs },
                ),
            )?.second
        if (bestWbw != null) {
            saveFetchedToCache(context, pending.cacheKey, bestWbw)
        }
        return bestWbw
    }

    fun cacheStats(context: Context): CacheStats {
        val dir = File(context.cacheDir, "online_lyrics_cache")
        if (!dir.exists()) return CacheStats(0, 0L)
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        return CacheStats(files.size, files.sumOf { it.length() })
    }

    fun pruneCache(context: Context, maxAgeDays: Int = 7, maxBytes: Long = 20L * 1024L * 1024L): Int {
        val dir = File(context.cacheDir, "online_lyrics_cache")
        if (!dir.exists()) return 0
        val files = dir.listFiles()?.filter { it.isFile }?.toMutableList() ?: return 0
        val cutoff = System.currentTimeMillis() - maxAgeDays * 86_400_000L
        var removed = 0
        val iter = files.iterator()
        while (iter.hasNext()) {
            val f = iter.next()
            if (f.lastModified() < cutoff) {
                if (f.delete()) removed++
                iter.remove()
            }
        }
        var total = files.sumOf { it.length() }
        if (total > maxBytes) {
            files.sortBy { it.lastModified() }
            for (f in files) {
                if (total <= maxBytes) break
                val len = f.length()
                if (f.delete()) {
                    removed++
                    total -= len
                }
            }
        }
        return removed
    }

    fun clearCache(context: Context): Int {
        val dir = File(context.cacheDir, "online_lyrics_cache")
        if (!dir.exists()) return 0
        var count = 0
        dir.listFiles()?.forEach { if (it.delete()) count++ }
        return count
    }

    fun translateLines(context: Context, lines: List<String>, targetLang: String = "vi"): List<String>? {
        if (lines.isEmpty()) return null
        if (targetLang == "vi" && looksVietnamese(lines)) {
            Log.i(TAG, "Skip translation: lyrics already Vietnamese")
            return null
        }

        val cacheKey = sha256("tr|$targetLang|" + lines.joinToString("\n"))
        readCache(context, cacheKey)?.let { cached ->
            try {
                val arr = JSONArray(cached)
                if (arr.length() == lines.size) {
                    return List(arr.length()) { arr.optString(it, "") }
                }
            } catch (_: Exception) {
            }
        }

        val result = MutableList(lines.size) { "" }
        val nonEmptyIndices = lines.indices.filter { lines[it].isNotBlank() }
        if (nonEmptyIndices.isEmpty()) return null

        // Batch lines in chunks (~1200 chars each) so Google Translate keeps 1-to-1 line alignment.
        var cursor = 0
        var anyTranslated = false
        while (cursor < nonEmptyIndices.size) {
            val batchIndices = ArrayList<Int>()
            val batchText = StringBuilder()
            while (cursor < nonEmptyIndices.size && batchIndices.size < 25) {
                val idx = nonEmptyIndices[cursor]
                val line = lines[idx].replace('\n', ' ').trim()
                if (batchText.length + line.length + 1 > 1200 && batchIndices.isNotEmpty()) break
                if (batchText.isNotEmpty()) batchText.append('\n')
                batchText.append(line)
                batchIndices.add(idx)
                cursor++
            }
            val translatedBatch = translateBlockGoogle(batchText.toString(), targetLang)
                ?: translateBlockEdge(batchText.toString(), targetLang)
                ?: continue
            val split = translatedBatch.split('\n')
            for (i in batchIndices.indices) {
                val tr = split.getOrNull(i)?.trim().orEmpty()
                if (tr.isNotEmpty()) {
                    result[batchIndices[i]] = tr
                    anyTranslated = true
                }
            }
        }

        if (!anyTranslated) return null
        val jsonArr = JSONArray()
        result.forEach { jsonArr.put(it) }
        writeCache(context, cacheKey, jsonArr.toString())
        return result
    }

    /**
     * Generates phonetic romanization (Pinyin, Romaji, Romaja, etc.) for lines containing
     * non-Latin scripts. Uses Google Translate `dt=rm` first (context-aware Kanji/Hanzi reading),
     * falling back to Android's built-in ICU Transliterator for offline / CN01 compatibility.
     */
    fun romanizeLines(context: Context, lines: List<String>): List<String>? {
        if (lines.isEmpty()) return null
        val targetIndices = lines.indices.filter { needsRomanization(lines[it]) }
        if (targetIndices.isEmpty()) {
            Log.i(TAG, "Skip romanization: lyrics are already Latin script")
            return null
        }

        val cacheKey = sha256("rm_v1|" + lines.joinToString("\n"))
        readCache(context, cacheKey)?.let { cached ->
            try {
                val arr = JSONArray(cached)
                if (arr.length() == lines.size) {
                    return List(arr.length()) { arr.optString(it, "") }
                }
            } catch (_: Exception) {
            }
        }

        val result = MutableList(lines.size) { "" }
        var cursor = 0
        var anyRomanized = false
        while (cursor < targetIndices.size) {
            val batchIndices = ArrayList<Int>()
            val batchLines = ArrayList<String>()
            var charBudget = 0
            while (cursor < targetIndices.size && batchIndices.size < 18) {
                val idx = targetIndices[cursor]
                val line = lines[idx].replace('\n', ' ').trim()
                if (charBudget + line.length + 5 > 900 && batchIndices.isNotEmpty()) break
                batchIndices.add(idx)
                batchLines.add(line)
                charBudget += line.length + 5
                cursor++
            }
            val romanizedBatch = romanizeBatchGoogle(batchLines)
                ?: batchLines.map { romanizeOfflineIcu(it) }
            for (i in batchIndices.indices) {
                val rm = romanizedBatch.getOrNull(i)?.trim().orEmpty()
                val orig = lines[batchIndices[i]].trim()
                if (rm.isNotEmpty() && !rm.equals(orig, ignoreCase = true)) {
                    result[batchIndices[i]] = rm
                    anyRomanized = true
                }
            }
        }

        if (!anyRomanized) return null
        val jsonArr = JSONArray()
        result.forEach { jsonArr.put(it) }
        writeCache(context, cacheKey, jsonArr.toString())
        return result
    }

    private fun needsRomanization(line: String): Boolean {
        if (line.isBlank()) return false
        for (ch in line) {
            val block = Character.UnicodeBlock.of(ch) ?: continue
            if (block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
                block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
                block == Character.UnicodeBlock.HIRAGANA ||
                block == Character.UnicodeBlock.KATAKANA ||
                block == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS ||
                block == Character.UnicodeBlock.HANGUL_SYLLABLES ||
                block == Character.UnicodeBlock.HANGUL_JAMO ||
                block == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO ||
                block == Character.UnicodeBlock.CYRILLIC ||
                block == Character.UnicodeBlock.THAI ||
                block == Character.UnicodeBlock.ARABIC ||
                block == Character.UnicodeBlock.DEVANAGARI ||
                block == Character.UnicodeBlock.GREEK ||
                block == Character.UnicodeBlock.HEBREW
            ) {
                return true
            }
        }
        return false
    }

    private fun romanizeBatchGoogle(batchLines: List<String>): List<String>? {
        if (batchLines.isEmpty()) return emptyList()
        val rawNl = fetchGoogleRomanization(batchLines.joinToString("\n")) ?: return null
        val nlSplit = rawNl.split('\n').map { it.trim() }
        if (nlSplit.size == batchLines.size) return nlSplit

        // Some scripts (notably Japanese) collapse '\n' into spaces in dt=rm; retry with neutral marker.
        if (batchLines.size > 1) {
            val rawMarked = fetchGoogleRomanization(batchLines.joinToString("\n§§§\n"))
            if (rawMarked != null) {
                val markedSplit = rawMarked.split(Regex("""\s*§{2,}\s*""")).map { it.trim() }
                if (markedSplit.size == batchLines.size) return markedSplit
            }
            // Last resort for small batches: request each line individually to guarantee 1-to-1 alignment
            val perLine = batchLines.map { line -> fetchGoogleRomanization(line)?.trim().orEmpty() }
            if (perLine.any { it.isNotEmpty() }) return perLine
        }
        return listOf(rawNl.trim())
    }

    private fun fetchGoogleRomanization(text: String): String? {
        return try {
            val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=rm")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            }
            try {
                val form = "q=${enc(text)}"
                conn.outputStream.use { it.write(form.toByteArray(StandardCharsets.UTF_8)) }
                if (conn.responseCode !in 200..299) {
                Log.w(TAG, "Google Translate HTTP ${conn.responseCode}")
                return null
            }
                val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val root = JSONArray(body)
                val segments = root.optJSONArray(0) ?: return null
                val out = StringBuilder()
                for (i in 0 until segments.length()) {
                    val seg = segments.optJSONArray(i) ?: continue
                    val rm = seg.optString(3)
                    if (!rm.isNullOrEmpty() && rm != "null") out.append(rm)
                }
                out.toString().takeIf { it.isNotBlank() }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Google Romanization failed: ${e.message}")
            null
        }
    }

    private val icuRomanizer: android.icu.text.Transliterator? by lazy {
        runCatching {
            android.icu.text.Transliterator.getInstance(
                "Han-Latin; Katakana-Latin; Hiragana-Latin; Hangul-Latin; Cyrillic-Latin; Thai-Latin; Any-Latin",
            )
        }.getOrNull()
    }

    private fun romanizeOfflineIcu(text: String): String {
        return runCatching {
            icuRomanizer?.transliterate(text)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        }.getOrDefault("")
    }

    /**
     * Queries all primary word-synced and line-synced sources concurrently (inspired by Square's
     * LyricsLibrary) and returns immediately as soon as the highest-priority true word-sync answer
     * arrives, falling back to the best synced line result within [PARALLEL_BUDGET_MS].
     */
    private val DEFAULT_ORDER_KEYS = listOf(
        "APPLE_MUSIC", "BETTER_LYRICS", "KUGOU", "LRCLIB", "QQ_MUSIC", "YOUTUBE_MUSIC", "LYRICS_OVH", "YOUTUBE_CAPTIONS",
    )

    private fun fetchParallelAuto(
        rawTitle: String, cleanTitle: String, artist: String, durationMs: Long,
        cacheKey: String,
        enabledSources: Set<String> = shop.terramoor.github.io.settings.CapsuleSettings.DEFAULT_ENABLED_LYRIC_SOURCES,
    ): FetchedPayload? {
        data class SourceTask(val key: String, val name: String, val wordCapable: Boolean, val fn: () -> FetchedPayload?)
        val tasks = listOf(
            SourceTask("APPLE_MUSIC", "lyricsplus", true) { tryLyricsPlus(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("APPLE_MUSIC", "lossless", true) { tryLossless(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("APPLE_MUSIC", "apple-paxsenix", true) { tryAppleMusicPaxsenix(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("BETTER_LYRICS", "better-lyrics", true) { tryBetterLyrics(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("KUGOU", "kugou", true) { tryKugou(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("LRCLIB", "lrclib", false) { tryLrclib(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("QQ_MUSIC", "qq-music", false) { tryQqMusic(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("YOUTUBE_MUSIC", "youtube-music", false) { tryYouTubeMusic(rawTitle, cleanTitle, artist, durationMs) },
            SourceTask("YOUTUBE_CAPTIONS", "youtube-captions", false) { tryYouTubeCaptions(rawTitle, cleanTitle, artist, durationMs) },
        ).filter { it.key in enabledSources }
        if (tasks.isEmpty()) return null
        // Clean up any stale pending upgrade entries older than 20s
        val nowStart = System.currentTimeMillis()
        pendingUpgrades.entries.removeIf { (_, v) ->
            if (nowStart - v.createdAtMs > 20_000L) {
                v.futures.forEach { (_, f) -> if (!f.isDone) f.cancel(true) }
                true
            } else false
        }

        val futures: List<Pair<SourceTask, Future<FetchedPayload?>>> = tasks.map { task ->
            task to fetchPool.submit(Callable {
                try {
                    task.fn()
                } catch (_: Throwable) {
                    null
                }
            })
        }
        val initialDeadline = nowStart + INITIAL_BUDGET_MS
        val maxDeadline = nowStart + MAX_WAIT_MS
        val results = arrayOfNulls<FetchedPayload>(futures.size)
        val done = BooleanArray(futures.size)
        var handoffToStage2 = false
        try {
            while (true) {
                var allDone = true
                var allWordCapableDone = true
                var anyResultReady = false
                for (i in futures.indices) {
                    if (!done[i] && futures[i].second.isDone) {
                        done[i] = true
                        results[i] = runCatching { futures[i].second.get() }.getOrNull()
                    }
                    if (!done[i]) {
                        allDone = false
                        if (futures[i].first.wordCapable) allWordCapableDone = false
                    }
                    if (results[i] != null) anyResultReady = true
                }
                // Fast immediate return as soon as the highest-priority WBW prefix finishes with a duration-matched WBW hit
                var earlierWordPending = false
                for (i in futures.indices) {
                    if (!done[i]) {
                        if (futures[i].first.wordCapable) earlierWordPending = true
                        continue
                    }
                    val r = results[i]
                    if (!earlierWordPending && r != null && r.isTrueWordSync && r.durationDiffMs <= MAX_DURATION_DIFF_MS) {
                        return r
                    }
                }
                val now = System.currentTimeMillis()
                // If all WBW sources finished and we already have a good line-sync result, return immediately
                if (allWordCapableDone && results.any { it != null && it.durationDiffMs <= MAX_DURATION_DIFF_MS }) {
                    break
                }
                // After initial budget (2.2s): if any result is ready, return it now (and keep WBW futures alive for Stage 2 upgrade if not WBW yet!)
                if (anyResultReady && now >= initialDeadline) {
                    break
                }
                if (allDone || now >= maxDeadline) break
                try {
                    Thread.sleep(30L)
                } catch (_: InterruptedException) {
                    break
                }
            }

            // Pick best available result so far
            val best = results.withIndex()
                .mapNotNull { (idx, res) -> res?.let { idx to it } }
                .minWithOrNull(
                    compareBy<Pair<Int, FetchedPayload>>(
                        { it.second.durationDiffMs > MAX_DURATION_DIFF_MS },
                        { !it.second.isTrueWordSync },
                        { it.first },
                        { it.second.durationDiffMs },
                    ),
                )?.second

            if (best != null) {
                // If best so far is NOT true word-by-word and WBW providers are still running, hand them off to Stage 2
                if (!best.isTrueWordSync) {
                    val remainingWbw = futures.indices
                        .filter { !done[it] && futures[it].first.wordCapable }
                        .map { futures[it].first.name to futures[it].second }
                    if (remainingWbw.isNotEmpty()) {
                        pendingUpgrades.remove(cacheKey)?.futures?.forEach { (_, f) -> if (!f.isDone) f.cancel(true) }
                        pendingUpgrades[cacheKey] = PendingUpgrade(cacheKey, remainingWbw)
                        handoffToStage2 = true
                        // Cancel only non-WBW unfinished futures; keep remainingWbw alive!
                        for (i in futures.indices) {
                            if (!done[i] && !futures[i].first.wordCapable) {
                                futures[i].second.cancel(true)
                            }
                        }
                        return best.copy(upgradeKey = cacheKey)
                    }
                }
                return best
            }
        } finally {
            if (!handoffToStage2) {
                futures.forEach { (_, f) -> if (!f.isDone) f.cancel(true) }
            }
        }
        return tryLyricsOvh(rawTitle, cleanTitle, artist, durationMs)
    }

    // 0. Apple Music word-by-word (LyricsPlus v2 primary -> Lossless TTML -> iTunes + Paxsenix fallback)
    private fun tryAppleMusic(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        var lineFallback: FetchedPayload? = null
        tryLyricsPlus(rawTitle, cleanTitle, artist, durationMs)?.let { res ->
            if (res.isTrueWordSync) return res
            lineFallback = res
        }
        tryLossless(rawTitle, cleanTitle, artist, durationMs)?.let { res ->
            if (res.isTrueWordSync) return res
            if (lineFallback == null) lineFallback = res
        }
        return tryAppleMusicPaxsenix(rawTitle, cleanTitle, artist, durationMs) ?: lineFallback
    }

    private fun tryAppleMusicPaxsenix(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val term = if (primaryArtist.isNotBlank()) "$cleanTitle $primaryArtist" else cleanTitle
            val searchUrl = "https://itunes.apple.com/search?term=${enc(term)}&entity=song&limit=6"
            val searchBody = httpGet(searchUrl) ?: return null
            val results = JSONObject(searchBody).optJSONArray("results") ?: return null
            var bestId: Long? = null
            var bestScore = Long.MAX_VALUE
            var bestDrift = 0L
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val id = item.optLong("trackId", 0L)
                if (id <= 0L) continue
                val tName = item.optString("trackName")
                val aName = item.optString("artistName")
                val itemDurMs = item.optLong("trackTimeMillis", 0L)
                val drift = if (durationMs > 0L && itemDurMs > 0L) abs(itemDurMs - durationMs) else 0L
                if (durationMs > 0L && itemDurMs > 0L && drift > MAX_DURATION_DIFF_MS) continue
                val titleMatch = tName.contains(cleanTitle, ignoreCase = true)
                val artistMatch = primaryArtist.isBlank() || aName.contains(primaryArtist, ignoreCase = true)
                val penalty = (if (titleMatch) 0L else 20_000L) + (if (artistMatch) 0L else 10_000L)
                val score = penalty + drift
                if (score < bestScore) {
                    bestScore = score
                    bestDrift = drift
                    bestId = id
                }
            }
            val trackId = bestId ?: return null
            val lyricBody = httpGet("https://lyrics.paxsenix.org/apple-music/lyrics?id=$trackId") ?: return null
            val obj = JSONObject(lyricBody)
            val ttml = obj.optString("ttml").takeIf { it.isNotBlank() }
                ?: obj.optString("ttmlContent").takeIf { it.isNotBlank() }
            if (ttml != null) {
                val lrc = ttmlToEnhancedLrc(ttml)
                if (lrc.isNotBlank()) {
                    val hasWords = lrc.contains(ANGLE_TS_REGEX)
                    val payload = JSONObject()
                        .put("songName", rawTitle)
                        .put("artist", artist)
                        .put("lyric", lrc)
                        .put("ttml", ttml)
                        .toString()
                    Log.i(TAG, "Fetched TTML word-sync lyrics from Apple Music Paxsenix (id=$trackId, drift=${bestDrift}ms, word=$hasWords)")
                    return FetchedPayload("apple-music", payload, isTrueWordSync = hasWords, durationDiffMs = bestDrift)
                }
            }
            val contentArr = obj.optJSONArray("content")
            if (contentArr != null && contentArr.length() > 0) {
                val elrcFromContent = paxsenixContentToEnhancedLrc(contentArr)
                if (elrcFromContent.isNotBlank()) {
                    val hasWords = elrcFromContent.contains(ANGLE_TS_REGEX)
                    Log.i(TAG, "Fetched word-sync JSON lyrics from Apple Music Paxsenix (id=$trackId, drift=${bestDrift}ms, word=$hasWords)")
                    return FetchedPayload("apple-music", buildLrcPayload(rawTitle, artist, elrcFromContent, durationMs), isTrueWordSync = hasWords, durationDiffMs = bestDrift)
                }
            }
            val elrc = obj.optString("elrc").takeIf { it.isNotBlank() }
                ?: obj.optString("lrc").takeIf { it.isNotBlank() }
            if (elrc != null) {
                val hasWords = elrc.contains(ANGLE_TS_REGEX)
                Log.i(TAG, "Fetched LRC lyrics from Apple Music Paxsenix (id=$trackId, drift=${bestDrift}ms, word=$hasWords)")
                return FetchedPayload("apple-music", buildLrcPayload(rawTitle, artist, elrc, durationMs), isTrueWordSync = hasWords, durationDiffMs = bestDrift)
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Apple Music Paxsenix failed: ${e.message}")
            null
        }
    }

    // 0b. Lossless / binimum.org Apple Music TTML archive (fast, duration-matched, word-sync prioritized)
    private fun tryLossless(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val sb = StringBuilder("https://lyrics-api.binimum.org/?track=${enc(cleanTitle)}")
            if (primaryArtist.isNotBlank()) sb.append("&artist=${enc(primaryArtist)}")
            if (durationMs > 0L) sb.append("&duration=${durationMs / 1000L}")
            val searchBody = httpGetWithHeaders(
                sb.toString(),
                mapOf(
                    "Referer" to "https://lossless.wtf/",
                    "Origin" to "https://lossless.wtf",
                    "Accept" to "application/json",
                ),
            ) ?: return null
            val results = JSONObject(searchBody).optJSONArray("results") ?: return null
            var bestUrl: String? = null
            var bestScore = Long.MAX_VALUE
            var bestDrift = 0L
            var bestIsWord = false
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val url = item.optString("lyricsUrl")
                if (!url.startsWith("http")) continue
                val isWord = item.optString("timing_type").equals("word", ignoreCase = true)
                val itemDurMs = item.optLong("duration", 0L) * 1000L
                val drift = if (durationMs > 0L && itemDurMs > 0L) abs(itemDurMs - durationMs) else 0L
                if (durationMs > 0L && itemDurMs > 0L && drift > MAX_DURATION_DIFF_MS) continue
                val score = (if (isWord) 0L else 1_000_000L) + drift
                if (score < bestScore) {
                    bestScore = score
                    bestDrift = drift
                    bestUrl = url
                    bestIsWord = isWord
                }
            }
            val ttmlUrl = bestUrl ?: return null
            val ttml = httpGetWithHeaders(
                ttmlUrl,
                mapOf(
                    "Referer" to "https://lossless.wtf/",
                    "Origin" to "https://lossless.wtf",
                    "Accept" to "application/ttml+xml, application/xml, text/plain",
                ),
            ) ?: return null
            val lrc = ttmlToEnhancedLrc(ttml)
            if (lrc.isBlank()) return null
            val hasWordTags = lrc.contains(Regex("""<\d{1,4}:\d{2}(?:[.:]\d{1,3})?>"""))
            val payload = if (hasWordTags) {
                JSONObject()
                    .put("songName", rawTitle)
                    .put("artist", artist)
                    .put("lyric", lrc)
                    .put("ttml", ttml)
                    .toString()
            } else {
                buildLrcPayload(rawTitle, artist, lrc, durationMs)
            }
            Log.i(TAG, "Fetched TTML from Lossless (word=${bestIsWord || hasWordTags}, drift=${bestDrift}ms, len=${lrc.length})")
            FetchedPayload("apple-music", payload, isTrueWordSync = bestIsWord || hasWordTags, durationDiffMs = bestDrift)
        } catch (e: Exception) {
            Log.w(TAG, "Lossless failed: ${e.message}")
            null
        }
    }

    // 1. Better Lyrics (Apple Music TTML word-by-word)
    private fun tryBetterLyrics(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val candidates = listOf(artist, primaryArtist).distinct().filter { it.isNotBlank() } + listOf("")
            for (candArtist in candidates) {
                val sb = StringBuilder("https://lyrics-api.boidu.dev/getLyrics?s=${enc(cleanTitle)}&a=${enc(candArtist)}")
                if (durationMs > 0L) sb.append("&d=${durationMs / 1000L}")
                val body = httpGet(sb.toString()) ?: continue
                val json = JSONObject(body)
                val ttml = json.optString("ttml").takeIf { it.isNotBlank() } ?: continue
                val lrc = ttmlToEnhancedLrc(ttml)
                if (lrc.isBlank()) continue
                val hasWordTags = lrc.contains(Regex("""<\d{1,4}:\d{2}(?:[.:]\d{1,3})?>"""))
                val payload = JSONObject()
                    .put("songName", rawTitle)
                    .put("artist", artist)
                    .put("lyric", lrc)
                    .put("ttml", ttml)
                    .toString()
                Log.i(TAG, "Fetched TTML word-sync lyrics from Better Lyrics (${lrc.length} chars)")
                return FetchedPayload("better-lyrics", payload, isTrueWordSync = hasWordTags)
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Better Lyrics failed: ${e.message}")
            null
        }
    }

    private data class YtmCandidate(
        val videoId: String,
        val title: String,
        val subtitle: String,
        val durationMs: Long,
    )

    // 1b. YouTube Music InnerTube (ANDROID_MUSIC timed lyrics: LyricFind + Musixmatch, no auth)
    private fun tryYouTubeMusic(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val query = if (primaryArtist.isNotBlank()) "$cleanTitle $primaryArtist" else cleanTitle
            val webCtx = JSONObject().put(
                "client",
                JSONObject()
                    .put("clientName", "WEB_REMIX")
                    .put("clientVersion", "1.20250101.01.00")
                    .put("hl", "en")
                    .put("gl", "US"),
            )
            val webHeaders = mapOf(
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Origin" to "https://music.youtube.com",
                "Referer" to "https://music.youtube.com/",
            )
            val searchPayload = JSONObject()
                .put("context", webCtx)
                .put("query", query)
                .put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV") // Songs filter (audio tracks)
                .toString()
            val searchBody = httpPostJson(
                "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                searchPayload,
                webHeaders,
            ) ?: return null

            val candidates = ArrayList<YtmCandidate>()
            collectYtmSongCandidates(JSONObject(searchBody), candidates, 8)
            if (candidates.isEmpty()) return null

            val normQueryTitle = normalizeForMatch(cleanTitle)
            val normRawTitle = normalizeForMatch(rawTitle)
            val normArtist = normalizeForMatch(primaryArtist)
            val variantKeywords = listOf(
                "remix", "live", "acoustic", "cover", "karaoke", "instrumental",
                "sped up", "speed up", "slowed", "reverb", "nightcore", "vocal", "extended", "mashup",
            )
            val queryHasVariant = variantKeywords.filter { it in normRawTitle }.toSet()
            val ytmMaxDriftMs = 2_500L

            var bestCandidate: YtmCandidate? = null
            var bestScore = Long.MAX_VALUE
            var bestDrift = 0L
            for ((idx, cand) in candidates.withIndex()) {
                val candTitleNorm = normalizeForMatch(cand.title)
                val candSubNorm = normalizeForMatch(cand.subtitle)
                val candFullNorm = "$candTitleNorm $candSubNorm"

                // Reject variant mismatches (e.g., remix/live/acoustic/cover when original was requested)
                val unexpectedVariant = variantKeywords.any { kw -> kw !in queryHasVariant && kw in candTitleNorm }
                if (unexpectedVariant) continue

                // Require reasonable title match so we never pull a different track of similar length
                val titleMatches = normQueryTitle.isEmpty() ||
                    candTitleNorm.contains(normQueryTitle) ||
                    normQueryTitle.contains(candTitleNorm) ||
                    tokenOverlapRatio(normQueryTitle, candTitleNorm) >= 0.55f
                if (!titleMatches) continue

                // Enforce tight duration window (<= 2.5s) whenever track duration is known
                val drift = if (durationMs > 0L && cand.durationMs > 0L) {
                    abs(cand.durationMs - durationMs)
                } else if (durationMs > 0L) {
                    continue
                } else {
                    idx * 1_500L
                }
                if (durationMs > 0L && drift > ytmMaxDriftMs) continue

                val artistMatches = normArtist.isEmpty() ||
                    candFullNorm.contains(normArtist) ||
                    tokenOverlapRatio(normArtist, candSubNorm) >= 0.5f
                val exactTitleBonus = if (candTitleNorm == normQueryTitle) 0L else 1_200L
                val artistPenalty = if (artistMatches) 0L else 8_000L
                val score = artistPenalty + exactTitleBonus + drift + idx * 150L
                if (score < bestScore) {
                    bestScore = score
                    bestDrift = drift
                    bestCandidate = cand
                }
            }
            val selected = bestCandidate ?: return null
            val videoId = selected.videoId

            val nextPayload = JSONObject()
                .put("context", webCtx)
                .put("videoId", videoId)
                .toString()
            val nextBody = httpPostJson(
                "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
                nextPayload,
                webHeaders,
            ) ?: return null
            val browseId = Regex(""""browseId"\s*:\s*"(MPLYt_[^"]+)"""").find(nextBody)?.groupValues?.get(1)
                ?: return null

            val andCtx = JSONObject().put(
                "client",
                JSONObject()
                    .put("clientName", "ANDROID_MUSIC")
                    .put("clientVersion", "7.29.52")
                    .put("androidSdkVersion", 34)
                    .put("osName", "Android")
                    .put("osVersion", "14")
                    .put("hl", "en")
                    .put("gl", "US"),
            )
            val andHeaders = mapOf(
                "User-Agent" to "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14) gzip",
                "X-YouTube-Client-Name" to "21",
                "X-YouTube-Client-Version" to "7.29.52",
            )
            val browsePayload = JSONObject()
                .put("context", andCtx)
                .put("browseId", browseId)
                .toString()
            val browseBody = httpPostJson(
                "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                browsePayload,
                andHeaders,
            ) ?: return null

            val timedArr = findJsonArrayByKey(JSONObject(browseBody), "timedLyricsData") ?: return null
            if (timedArr.length() == 0) return null

            val parsedLines = ArrayList<Pair<Long, String>>(timedArr.length())
            var overflowCount = 0
            for (i in 0 until timedArr.length()) {
                val item = timedArr.optJSONObject(i) ?: continue
                val text = item.optString("lyricLine").trim()
                if (text.isEmpty() || text.all { it == '♪' || it == '♫' || it.isWhitespace() }) continue
                val startMs = item.optJSONObject("cueRange")
                    ?.optString("startTimeMilliseconds")
                    ?.toLongOrNull()
                    ?.takeIf { it >= 0L }
                    ?: continue
                if (durationMs > 0L && startMs > durationMs + 2_500L) {
                    overflowCount++
                    continue
                }
                parsedLines.add(startMs to text)
            }
            if (parsedLines.isEmpty()) return null
            // Reject lyrics whose timing heavily overshoots track duration (wrong edit/version)
            if (durationMs > 0L && overflowCount > maxOf(2, parsedLines.size / 8)) return null

            parsedLines.sortBy { it.first }
            val lrcBuilder = StringBuilder()
            for ((startMs, text) in parsedLines) {
                lrcBuilder.append(formatLrcTime(startMs)).append(text).append('\n')
            }

            val srcMsg = Regex(""""sourceMessage"\s*:\s*"([^"]+)"""").find(browseBody)
                ?.groupValues?.get(1)?.lowercase(Locale.ROOT).orEmpty()
            val sourceTag = when {
                srcMsg.contains("lyricfind") -> "ytmusic-lyricfind"
                srcMsg.contains("musixmatch") -> "ytmusic-musixmatch"
                else -> "youtube-music"
            }
            Log.i(TAG, "Fetched synced lyrics from YouTube Music ($sourceTag, vid=$videoId, title=${selected.title}, lines=${parsedLines.size}, drift=${bestDrift}ms)")
            FetchedPayload(
                source = sourceTag,
                payloadJson = buildLrcPayload(rawTitle, artist, lrcBuilder.toString(), durationMs),
                isTrueWordSync = false,
                durationDiffMs = bestDrift,
            )
        } catch (e: Exception) {
            Log.w(TAG, "YouTube Music failed: ${e.message}")
            null
        }
    }

    // 1c. YouTube Auto Captions Fallback (ANDROID InnerTube player + timedtext format=3 / xml / json3)
    private fun tryYouTubeCaptions(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val baseQuery = if (rawTitle.isNotBlank()) rawTitle else cleanTitle
            val query = if (primaryArtist.isNotBlank() && !baseQuery.contains(primaryArtist, ignoreCase = true)) {
                "$baseQuery $primaryArtist"
            } else {
                baseQuery
            }
            val webCtx = JSONObject().put(
                "client",
                JSONObject()
                    .put("clientName", "WEB")
                    .put("clientVersion", "2.20250101.00.00")
                    .put("hl", "en")
                    .put("gl", "US"),
            )
            val webHeaders = mapOf(
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/",
            )
            val searchPayload = JSONObject()
                .put("context", webCtx)
                .put("query", query)
                .toString()
            val searchBody = httpPostJson(
                "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
                searchPayload,
                webHeaders,
            ) ?: return null

            val videoId = pickBestYouTubeVideoId(searchBody, durationMs) ?: return null

            val androidUa = "com.google.android.youtube/20.10.38 (Linux; U; Android 15) gzip"
            val androidCtx = JSONObject().put(
                "client",
                JSONObject()
                    .put("clientName", "ANDROID")
                    .put("clientVersion", "20.10.38")
                    .put("androidSdkVersion", 35)
                    .put("hl", "en")
                    .put("gl", "US"),
            )
            val playerPayload = JSONObject()
                .put("context", androidCtx)
                .put("videoId", videoId)
                .toString()
            val playerBody = httpPostJson(
                "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                playerPayload,
                mapOf("User-Agent" to androidUa),
            ) ?: return null

            val tracks = JSONObject(playerBody)
                .optJSONObject("captions")
                ?.optJSONObject("playerCaptionsTracklistRenderer")
                ?.optJSONArray("captionTracks")
                ?: return null
            if (tracks.length() == 0) return null

            var chosenUrl: String? = null
            for (i in 0 until tracks.length()) {
                val t = tracks.optJSONObject(i) ?: continue
                val url = t.optString("baseUrl").trim()
                if (url.isEmpty()) continue
                if (chosenUrl == null) chosenUrl = url
                if (t.optString("kind") != "asr") {
                    chosenUrl = url
                    break
                }
            }
            val baseUrl = chosenUrl ?: return null
            val rawCaptions = httpGet(baseUrl) ?: return null
            val lrc = parseYouTubeCaptionsToLrc(rawCaptions, durationMs) ?: return null
            Log.i(TAG, "Fetched YouTube captions (vid=$videoId)")
            FetchedPayload(
                source = "youtube-captions",
                payloadJson = buildLrcPayload(rawTitle, artist, lrc, durationMs),
                isTrueWordSync = false,
            )
        } catch (e: Exception) {
            Log.w(TAG, "YouTube Captions failed: ${e.message}")
            null
        }
    }

    private fun pickBestYouTubeVideoId(searchBody: String, targetDurationMs: Long): String? {
        val pattern = Regex(""""videoRenderer":\{"videoId":"([A-Za-z0-9_-]{11})"""")
        val matches = pattern.findAll(searchBody).take(8).toList()
        if (matches.isEmpty()) return null
        if (targetDurationMs <= 0L) return matches.first().groupValues[1]

        var bestId = matches.first().groupValues[1]
        var bestDrift = Long.MAX_VALUE
        for (m in matches) {
            val vid = m.groupValues[1]
            val sliceEnd = minOf(searchBody.length, m.range.last + 2500)
            val slice = searchBody.substring(m.range.first, sliceEnd)
            val lenMatch = Regex(""""lengthText":\{[^}]*"simpleText":"(\d+:\d+(?::\d+)?)"""").find(slice)
            val durMs = lenMatch?.groupValues?.get(1)?.let { parseColonDurationMs(it) } ?: -1L
            if (durMs > 0L) {
                val drift = abs(durMs - targetDurationMs)
                if (drift < bestDrift) {
                    bestDrift = drift
                    bestId = vid
                }
            }
        }
        return bestId
    }

    private fun parseColonDurationMs(text: String): Long {
        val parts = text.split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> -1L
        }
    }

    private fun parseYouTubeCaptionsToLrc(raw: String, durationMs: Long): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsedLines = ArrayList<Pair<Long, String>>()

        if (trimmed.startsWith("{")) {
            val events = JSONObject(trimmed).optJSONArray("events") ?: return null
            for (i in 0 until events.length()) {
                val ev = events.optJSONObject(i) ?: continue
                val startMs = ev.optLong("tStartMs", -1L)
                if (startMs < 0L) continue
                val segs = ev.optJSONArray("segs") ?: continue
                val sb = StringBuilder()
                for (j in 0 until segs.length()) {
                    sb.append(segs.optJSONObject(j)?.optString("utf8").orEmpty())
                }
                val line = cleanCaptionLine(sb.toString())
                if (line.isNotEmpty()) parsedLines.add(startMs to line)
            }
        } else if (trimmed.contains("<p ")) {
            val pRegex = Regex("""<p\b[^>]*\bt="(\d+)"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
            val tagRegex = Regex("""<[^>]+>""")
            for (m in pRegex.findAll(trimmed)) {
                val startMs = m.groupValues[1].toLongOrNull() ?: continue
                val inner = m.groupValues[2].replace(tagRegex, "")
                val line = cleanCaptionLine(unescapeXmlEntities(inner))
                if (line.isNotEmpty()) parsedLines.add(startMs to line)
            }
        } else {
            val tRegex = Regex("""<text\b[^>]*\bstart="([\d.]+)"[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL)
            val tagRegex = Regex("""<[^>]+>""")
            for (m in tRegex.findAll(trimmed)) {
                val startSec = m.groupValues[1].toDoubleOrNull() ?: continue
                val startMs = (startSec * 1000.0).toLong()
                val inner = m.groupValues[2].replace(tagRegex, "")
                val line = cleanCaptionLine(unescapeXmlEntities(inner))
                if (line.isNotEmpty()) parsedLines.add(startMs to line)
            }
        }

        if (parsedLines.isEmpty()) return null
        val filtered = if (durationMs > 0L) {
            parsedLines.filter { it.first <= durationMs + 5_000L }
        } else {
            parsedLines
        }
        if (filtered.isEmpty()) return null

        val sorted = filtered.sortedBy { it.first }
        val lrcBuilder = StringBuilder()
        for ((startMs, text) in sorted) {
            lrcBuilder.append(formatLrcTime(startMs)).append(text).append('\n')
        }
        return lrcBuilder.toString()
    }

    private fun cleanCaptionLine(raw: String): String {
        val collapsed = raw.replace('\n', ' ').replace('\r', ' ').replace(Regex("""\s+"""), " ").trim()
        if (collapsed.isEmpty()) return ""
        if (collapsed.all { it == '♪' || it == '♫' || it.isWhitespace() }) return ""
        return collapsed
    }

    private fun unescapeXmlEntities(text: String): String = text
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")

    private fun normalizeForMatch(s: String): String {
        val decomposed = java.text.Normalizer.normalize(s.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun tokenOverlapRatio(a: String, b: String): Float {
        val ta = a.split(' ').filter { it.length >= 2 }.toSet()
        val tb = b.split(' ').filter { it.length >= 2 }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0f
        val common = ta.count { it in tb }
        return common.toFloat() / minOf(ta.size, tb.size).toFloat()
    }

    private fun collectYtmSongCandidates(node: Any?, out: MutableList<YtmCandidate>, maxCount: Int) {
        if (node == null || out.size >= maxCount) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                if (renderer != null) {
                    val raw = renderer.toString()
                    val vid = Regex(""""videoId"\s*:\s*"([a-zA-Z0-9_-]{11})"""").find(raw)?.groupValues?.get(1)
                    if (vid != null && out.none { it.videoId == vid }) {
                        val flexCols = renderer.optJSONArray("flexColumns")
                        val title = extractRunsText(
                            flexCols?.optJSONObject(0)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text"),
                        )
                        val subtitle = extractRunsText(
                            flexCols?.optJSONObject(1)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text"),
                        )
                        val durMatch = Regex("""(?:^|\s)(\d{1,2}):(\d{2})(?:\s|$)""").find(subtitle)
                            ?: Regex(""""text"\s*:\s*"(\d{1,2}):(\d{2})"""").find(raw)
                        val durMs = if (durMatch != null) {
                            val min = durMatch.groupValues[1].toLongOrNull() ?: 0L
                            val sec = durMatch.groupValues[2].toLongOrNull() ?: 0L
                            (min * 60L + sec) * 1000L
                        } else 0L
                        out.add(YtmCandidate(vid, title, subtitle, durMs))
                        if (out.size >= maxCount) return
                    }
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < maxCount) {
                    collectYtmSongCandidates(node.opt(keys.next()), out, maxCount)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= maxCount) break
                    collectYtmSongCandidates(node.opt(i), out, maxCount)
                }
            }
        }
    }

    private fun extractRunsText(textObj: JSONObject?): String {
        val runs = textObj?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            val t = runs.optJSONObject(i)?.optString("text").orEmpty()
            if (t.isNotEmpty()) sb.append(t)
        }
        return sb.toString().trim()
    }

    private fun findJsonArrayByKey(node: Any?, targetKey: String): JSONArray? {
        when (node) {
            is JSONObject -> {
                val direct = node.optJSONArray(targetKey)
                if (direct != null) return direct
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findJsonArrayByKey(node.opt(keys.next()), targetKey)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findJsonArrayByKey(node.opt(i), targetKey)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun httpPostJson(urlStr: String, jsonBody: String, headers: Map<String, String>): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(StandardCharsets.UTF_8)) }
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    // 2. LRCLIB (synced LRC)
    private fun tryLrclib(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        try {
            val sb = StringBuilder("https://lrclib.net/api/get?track_name=${enc(cleanTitle)}")
            if (artist.isNotBlank()) sb.append("&artist_name=${enc(artist)}")
            if (durationMs > 0L) sb.append("&duration=${durationMs / 1000}")
            httpGet(sb.toString())?.let { body ->
                val json = JSONObject(body)
                val synced = json.optString("syncedLyrics").takeIf { it.isNotBlank() }
                if (synced != null) {
                    val payload = buildLrcPayload(rawTitle, artist, synced, durationMs)
                    Log.i(TAG, "Fetched synced lyrics from LRCLIB /get")
                    return FetchedPayload("lrclib", payload)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB /get failed: ${e.message}")
        }

        return try {
            val q = if (artist.isNotBlank()) "$cleanTitle $artist" else cleanTitle
            val body = httpGet("https://lrclib.net/api/search?q=${enc(q)}") ?: return null
            val arr = JSONArray(body)
            var bestSynced: String? = null
            var bestSyncedDrift = Long.MAX_VALUE
            var bestPlain: String? = null
            for (i in 0 until minOf(arr.length(), 10)) {
                val item = arr.optJSONObject(i) ?: continue
                val itemDurMs = (item.optDouble("duration", 0.0) * 1000.0).toLong()
                val drift = if (durationMs > 0L && itemDurMs > 0L) abs(itemDurMs - durationMs) else 0L
                val synced = item.optString("syncedLyrics").takeIf { it.isNotBlank() }
                if (synced != null) {
                    if (durationMs <= 0L || itemDurMs <= 0L || drift <= MAX_DURATION_DIFF_MS) {
                        if (drift < bestSyncedDrift) {
                            bestSyncedDrift = drift
                            bestSynced = synced
                        }
                    } else if (bestSynced == null) {
                        bestSyncedDrift = drift
                        bestSynced = synced
                    }
                }
                if (bestPlain == null) {
                    bestPlain = item.optString("plainLyrics").takeIf { it.isNotBlank() }
                }
            }
            val lrc = bestSynced ?: bestPlain?.let { plainToSyntheticLrc(it, durationMs) } ?: return null
            val finalDrift = if (bestSynced != null && bestSyncedDrift < Long.MAX_VALUE) bestSyncedDrift else 10_000L
            Log.i(TAG, "Fetched lyrics from LRCLIB /search (synced=${bestSynced != null}, drift=${finalDrift}ms)")
            FetchedPayload("lrclib", buildLrcPayload(rawTitle, artist, lrc, durationMs), durationDiffMs = finalDrift)
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB /search failed: ${e.message}")
            null
        }
    }

    // 3. Kugou (prefers decrypted KRC true word-by-word, falls back to LRC)
    private fun tryKugou(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val kw = if (primaryArtist.isNotBlank()) "$primaryArtist - $cleanTitle" else cleanTitle
            val dur = if (durationMs > 0L) durationMs else 240_000L
            val searchUrl = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${enc(kw)}&duration=$dur"
            val searchBody = httpGet(searchUrl) ?: return null
            val candidates = JSONObject(searchBody).optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            var best: JSONObject? = null
            var minDrift = Long.MAX_VALUE
            for (i in 0 until candidates.length()) {
                val c = candidates.optJSONObject(i) ?: continue
                if (c.optString("id").isBlank() || c.optString("accesskey").isBlank()) continue
                val cDur = c.optLong("duration", 0L)
                val drift = if (durationMs > 0L && cDur > 0L) abs(cDur - durationMs) else 0L
                if (durationMs > 0L && cDur > 0L && drift > 4_000L) continue
                if (drift < minDrift) {
                    minDrift = drift
                    best = c
                }
            }
            val chosen = best ?: return null
            val id = chosen.optString("id")
            val accesskey = chosen.optString("accesskey")

            // Try KRC (true word-by-word) first
            val krcUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=${enc(id)}&accesskey=${enc(accesskey)}&fmt=krc&charset=utf8"
            httpGet(krcUrl)?.let { dlBody ->
                val contentB64 = JSONObject(dlBody).optString("content")
                if (contentB64.isNotBlank()) {
                    val decrypted = decryptKrc(Base64.decode(contentB64, Base64.DEFAULT))
                    val elrc = decrypted?.let { krcToEnhancedLrc(it, cleanTitle) }
                    if (!elrc.isNullOrBlank()) {
                        Log.i(TAG, "Fetched KRC word-sync lyrics from Kugou (${elrc.length} chars)")
                        return FetchedPayload("kugou-krc", buildLrcPayload(rawTitle, artist, elrc, durationMs), isTrueWordSync = true)
                    }
                }
            }

            // Fallback to plain LRC
            val dlUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=${enc(id)}&accesskey=${enc(accesskey)}&fmt=lrc&charset=utf8"
            val dlBody = httpGet(dlUrl) ?: return null
            val contentB64 = JSONObject(dlBody).optString("content")
            if (contentB64.isBlank()) return null
            val lrc = String(Base64.decode(contentB64, Base64.DEFAULT), StandardCharsets.UTF_8)
                .removePrefix("\uFEFF")
            if (lrc.isBlank()) return null
            Log.i(TAG, "Fetched LRC lyrics from Kugou (${lrc.length} chars)")
            FetchedPayload("kugou", buildLrcPayload(rawTitle, artist, lrc, durationMs))
        } catch (e: Exception) {
            Log.w(TAG, "Kugou failed: ${e.message}")
            null
        }
    }

    private fun decryptKrc(raw: ByteArray): String? {
        if (raw.size <= 4 || String(raw, 0, 4, StandardCharsets.US_ASCII) != "krc1") return null
        val body = ByteArray(raw.size - 4) { i -> (raw[i + 4].toInt() xor KRC_KEY[i % KRC_KEY.size]).toByte() }
        val inflater = Inflater()
        return try {
            inflater.setInput(body)
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buf, 0, n)
            }
            out.toString("UTF-8")
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun krcToEnhancedLrc(krc: String, cleanTitle: String): String {
        val lineRe = Regex("""^\[(\d+),(\d+)]""")
        val wordRe = Regex("""<(\d+),(\d+),\d+>([^<]*)""")
        val out = StringBuilder()
        var started = false
        for (rawLine in krc.lineSequence()) {
            val head = lineRe.find(rawLine) ?: continue
            val lineStart = head.groupValues[1].toLongOrNull() ?: continue
            val lineDur = head.groupValues[2].toLongOrNull() ?: 0L
            val pieces = wordRe.findAll(rawLine.substring(head.range.last + 1)).toList()
            if (pieces.isEmpty()) continue
            val fullText = pieces.joinToString("") { it.groupValues[3] }.trim()
            if (fullText.isEmpty()) continue
            if (!started) {
                val isCredit = fullText.contains('：') || fullText.contains(':') ||
                    (fullText.startsWith(cleanTitle, ignoreCase = true) && fullText.contains(" - "))
                if (isCredit) continue
                started = true
            }
            val row = StringBuilder()
            var lastEnd = lineStart
            for (j in pieces.indices) {
                val m = pieces[j]
                val off = m.groupValues[1].toLongOrNull() ?: continue
                val dur = m.groupValues[2].toLongOrNull() ?: 0L
                val tok = m.groupValues[3]
                if (tok.isEmpty()) continue
                val wStart = lineStart + off
                val wEnd = wStart + dur
                row.append(formatAngleTime(wStart)).append(tok)
                val nextOff = pieces.getOrNull(j + 1)?.groupValues?.get(1)?.toLongOrNull()
                if (nextOff != null && wEnd + 60L < lineStart + nextOff) {
                    row.append(formatAngleTime(wEnd))
                }
                if (wEnd > lastEnd) lastEnd = wEnd
            }
            if (row.isNotEmpty()) {
                val finalEnd = maxOf(lineStart + lineDur, lastEnd)
                out.append(formatLrcTime(lineStart)).append(row)
                if (finalEnd > lineStart) out.append(formatAngleTime(finalEnd))
                out.append('\n')
            }
        }
        return out.toString()
    }

    // 3b. QQ Music (synced LRC, fast & unblocked in Mainland China)
    private fun tryQqMusic(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        return try {
            val primaryArtist = primaryArtistName(artist)
            val kw = if (primaryArtist.isNotBlank()) "$cleanTitle $primaryArtist" else cleanTitle
            val headers = mapOf("Referer" to "https://y.qq.com/")
            val searchUrl = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w=${enc(kw)}&p=1&n=5&format=json"
            val searchBody = httpGetWithHeaders(searchUrl, headers) ?: return null
            val list = JSONObject(searchBody)
                .optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("list")
                ?: return null
            if (list.length() == 0) return null

            var bestMid: String? = null
            var bestDrift = Long.MAX_VALUE
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val mid = item.optString("songmid").takeIf { it.isNotBlank() } ?: continue
                val durMs = item.optLong("interval", 0L) * 1000L
                val diff = if (durationMs > 0L && durMs > 0L) abs(durMs - durationMs) else i * 3_000L
                if (durationMs > 0L && durMs > 0L && diff > MAX_DURATION_DIFF_MS) continue
                if (diff < bestDrift) {
                    bestDrift = diff
                    bestMid = mid
                }
            }
            val mid = bestMid ?: return null
            val lrcUrl = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${enc(mid)}&format=json&nobase64=1"
            val lrcBody = httpGetWithHeaders(lrcUrl, headers) ?: return null
            val rawLrc = JSONObject(lrcBody).optString("lyric")
            val lrc = decodeNumericEntities(decodeXmlEntities(rawLrc))
            if (!lrc.contains("[") || !lrc.contains("]")) return null
            Log.i(TAG, "Fetched LRC lyrics from QQ Music (mid=$mid, drift=${bestDrift}ms, ${lrc.length} chars)")
            FetchedPayload("qq-music", buildLrcPayload(rawTitle, artist, lrc, durationMs), durationDiffMs = bestDrift)
        } catch (e: Exception) {
            Log.w(TAG, "QQ Music failed: ${e.message}")
            null
        }
    }

    private fun decodeNumericEntities(s: String): String =
        Regex("""&#(\d+);""").replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }

    // 4. lyrics.ovh (plain text fallback)
    private fun tryLyricsOvh(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        if (artist.isBlank()) return null
        return try {
            val url = "https://api.lyrics.ovh/v1/${encPath(artist)}/${encPath(cleanTitle)}"
            val body = httpGet(url) ?: return null
            val plain = JSONObject(body).optString("lyrics").takeIf { it.isNotBlank() } ?: return null
            val lrc = plainToSyntheticLrc(plain, durationMs)
            if (lrc.isBlank()) return null
            Log.i(TAG, "Fetched plain lyrics from lyrics.ovh")
            FetchedPayload("lyrics.ovh", buildLrcPayload(rawTitle, artist, lrc, durationMs))
        } catch (e: Exception) {
            Log.w(TAG, "lyrics.ovh failed: ${e.message}")
            null
        }
    }

    private fun translateBlockGoogle(text: String, targetLang: String): String? {
        val endpoints = listOf(
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=${enc(targetLang)}&dt=t",
            "https://translate.google.com/translate_a/single?client=gtx&sl=auto&tl=${enc(targetLang)}&dt=t",
            "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=auto&tl=${enc(targetLang)}&dt=t",
        )
        for (endpoint in endpoints) {
            val res = try {
                val url = URL(endpoint)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doOutput = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                }
                val form = "q=${enc(text)}"
                conn.outputStream.use { it.write(form.toByteArray(StandardCharsets.UTF_8)) }
                if (conn.responseCode !in 200..299) {
                    Log.w(TAG, "Google Translate HTTP ${conn.responseCode} ($endpoint)")
                    null
                } else {
                    val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                    val root = JSONArray(body)
                    val segments = root.optJSONArray(0)
                    if (segments == null) {
                        null
                    } else {
                        val out = StringBuilder()
                        for (i in 0 until segments.length()) {
                            val seg = segments.optJSONArray(i) ?: continue
                            val piece = seg.optString(0)
                            if (!piece.isNullOrEmpty() && piece != "null") out.append(piece)
                        }
                        out.toString().takeIf { it.isNotBlank() }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Google Translate failed: ${e.message}")
                null
            }
            if (res != null) return res
        }
        return null
    }

    @Volatile
    private var cachedEdgeToken: String? = null
    @Volatile
    private var cachedEdgeTokenExpMs: Long = 0L

    private fun fetchEdgeTranslateToken(): String? {
        val now = System.currentTimeMillis()
        cachedEdgeToken?.takeIf { now < cachedEdgeTokenExpMs }?.let { return it }
        return try {
            val body = httpGet("https://edge.microsoft.com/translate/auth")?.trim()?.takeIf { it.isNotEmpty() }
                ?: return null
            cachedEdgeToken = body
            cachedEdgeTokenExpMs = now + 8L * 60_000L
            body
        } catch (e: Exception) {
            Log.w(TAG, "Edge Translate auth failed: ${e.message}")
            null
        }
    }

    private fun translateBlockEdge(text: String, targetLang: String): String? {
        return try {
            val token = fetchEdgeTranslateToken() ?: return null
            val edgeLang = when (targetLang.lowercase(Locale.ROOT)) {
                "zh-cn", "zh_cn", "zh" -> "zh-Hans"
                "zh-tw", "zh_tw", "zh-hk" -> "zh-Hant"
                "in" -> "id"
                "iw" -> "he"
                "tl" -> "fil"
                "no" -> "nb"
                else -> targetLang
            }
            val url = URL("https://api-edge.cognitive.microsofttranslator.com/translate?from=&to=${enc(edgeLang)}&api-version=3.0&includeSentenceLength=false")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            val payload = JSONArray().put(JSONObject().put("Text", text)).toString()
            conn.outputStream.use { it.write(payload.toByteArray(StandardCharsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                if (conn.responseCode == 401 || conn.responseCode == 403) cachedEdgeTokenExpMs = 0L
                return null
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val arr = JSONArray(body)
            val translations = arr.optJSONObject(0)?.optJSONArray("translations") ?: return null
            translations.optJSONObject(0)?.optString("text")?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "Edge Translate failed: ${e.message}")
            null
        }
    }

    private fun tryLyricsPlus(rawTitle: String, cleanTitle: String, artist: String, durationMs: Long): FetchedPayload? {
        val primaryArtist = primaryArtistName(artist)
        val durSec = (durationMs / 1000L).takeIf { it > 0L }
        val attempts = buildList {
            if (artist.isNotBlank()) add(artist to durSec)
            if (primaryArtist.isNotBlank() && (primaryArtist != artist || durSec != null)) add(primaryArtist to null)
            if (artist.isBlank()) add("" to durSec)
        }.distinct()

        for ((candArtist, candDur) in attempts) {
            try {
                val sb = StringBuilder("https://lyricsplus.prjktla.my.id/v2/lyrics/get?title=${enc(cleanTitle)}")
                if (candArtist.isNotBlank()) sb.append("&artist=${enc(candArtist)}")
                if (candDur != null) sb.append("&duration=$candDur")
                sb.append("&source=apple,lyricsplus,musixmatch-word,spotify")
                val body = httpGet(sb.toString()) ?: continue
                val json = JSONObject(body)
                val lyricsArr = json.optJSONArray("lyrics") ?: continue
                if (lyricsArr.length() == 0) continue
                val elrc = lyricsPlusV2ToEnhancedLrc(lyricsArr)
                if (elrc.isBlank()) continue
                val upstreamSrc = json.optJSONObject("metadata")?.optString("source").orEmpty().lowercase(Locale.ROOT)
                val sourceTag = when {
                    upstreamSrc.contains("apple") -> "apple-music"
                    upstreamSrc.isNotBlank() -> "lyricsplus-$upstreamSrc"
                    else -> "lyricsplus"
                }
                val payload = buildLrcPayload(rawTitle, artist, elrc, durationMs)
                val isWord = json.optString("type").equals("Word", ignoreCase = true) ||
                    elrc.contains(Regex("""<\d{1,4}:\d{2}(?:[.:]\d{1,3})?>"""))
                Log.i(TAG, "Fetched word-sync lyrics from LyricsPlus ($sourceTag, word=$isWord, lines=${lyricsArr.length()})")
                return FetchedPayload(sourceTag, payload, isTrueWordSync = isWord)
            } catch (e: Exception) {
                Log.w(TAG, "LyricsPlus failed ($candArtist): ${e.message}")
            }
        }
        return null
    }

    private fun lyricsPlusV2ToEnhancedLrc(lyrics: JSONArray): String {
        val out = StringBuilder()
        for (i in 0 until lyrics.length()) {
            val lineObj = lyrics.optJSONObject(i) ?: continue
            val lineStart = lineObj.optLong("time", -1L)
            if (lineStart < 0L) continue
            val lineDur = lineObj.optLong("duration", 0L).coerceAtLeast(0L)
            val lineEnd = lineStart + lineDur
            val syllabus = lineObj.optJSONArray("syllabus")
            if (syllabus != null && syllabus.length() > 0) {
                data class Syl(val start: Long, val end: Long, val text: String)
                val items = ArrayList<Syl>(syllabus.length())
                for (j in 0 until syllabus.length()) {
                    val s = syllabus.optJSONObject(j) ?: continue
                    if (s.optBoolean("isBackground", false)) continue
                    val wText = s.optString("text")
                    if (wText.isEmpty()) continue
                    val wStart = s.optLong("time", -1L)
                    if (wStart < 0L) continue
                    val wDur = s.optLong("duration", 0L).coerceAtLeast(0L)
                    items += Syl(wStart, wStart + wDur, wText)
                }
                if (items.isNotEmpty()) {
                    val rowStart = minOf(lineStart, items.first().start)
                    val row = StringBuilder()
                    var lastEnd = rowStart
                    for (j in items.indices) {
                        val cur = items[j]
                        row.append(formatAngleTime(cur.start)).append(cur.text)
                        val nextStart = items.getOrNull(j + 1)?.start
                        if (cur.end > cur.start && nextStart != null && cur.end + 60L < nextStart) {
                            row.append(formatAngleTime(cur.end))
                        }
                        if (cur.end > lastEnd) lastEnd = cur.end
                    }
                    val finalEnd = maxOf(lineEnd, lastEnd)
                    out.append(formatLrcTime(rowStart)).append(row)
                    if (finalEnd > rowStart) out.append(formatAngleTime(finalEnd))
                    out.append('\n')
                    continue
                }
            }
            val plain = lineObj.optString("text").trim()
            if (plain.isNotEmpty()) {
                out.append(formatLrcTime(lineStart)).append(plain).append('\n')
            }
        }
        return out.toString()
    }

    private fun paxsenixContentToEnhancedLrc(content: JSONArray): String {
        val out = StringBuilder()
        for (i in 0 until content.length()) {
            val lineObj = content.optJSONObject(i) ?: continue
            val lineStart = lineObj.optLong("timestamp", -1L)
            if (lineStart < 0L) continue
            val lineEnd = lineObj.optLong("endtime", -1L)
            val syllables = lineObj.optJSONArray("text")
            if (syllables != null && syllables.length() > 0) {
                val row = StringBuilder()
                var lastEnd = -1L
                for (j in 0 until syllables.length()) {
                    val syl = syllables.optJSONObject(j) ?: continue
                    val wordText = syl.optString("text")
                    if (wordText.isEmpty()) continue
                    val ts = syl.optLong("timestamp", lineStart)
                    val end = syl.optLong("endtime", -1L)
                    val part = syl.optBoolean("part", false)
                    row.append(formatAngleTime(ts)).append(wordText)
                    if (!part && j < syllables.length() - 1 && !wordText.endsWith(" ")) {
                        row.append(' ')
                    }
                    if (end > lastEnd) lastEnd = end
                }
                if (row.isNotEmpty()) {
                    val finalEnd = if (lineEnd > lineStart) lineEnd else lastEnd
                    out.append(formatLrcTime(lineStart)).append(row)
                    if (finalEnd > lineStart) out.append(formatAngleTime(finalEnd))
                    out.append('\n')
                }
            } else {
                val plain = lineObj.optString("text").trim()
                if (plain.isNotEmpty()) {
                    out.append(formatLrcTime(lineStart)).append(plain).append('\n')
                }
            }
        }
        return out.toString()
    }

    private fun ttmlToEnhancedLrc(ttml: String): String {
        val pRegex = Regex(
            """<p\b([^>]*)>(.*?)</p>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val beginAttr = Regex("""\bbegin="([^"]+)"""", RegexOption.IGNORE_CASE)
        val endAttr = Regex("""\bend="([^"]+)"""", RegexOption.IGNORE_CASE)
        val auxSpanRegex = Regex(
            """<span\b[^>]*\b(?:[a-zA-Z0-9_-]+:)?role="(?:x-bg|x-translation|x-roman|translation|romanization|background)"[^>]*>.*?</span>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val spanRegex = Regex(
            """<span\b([^>]*)>(.*?)</span>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val tagRegex = Regex("""<[^>]+>""")
        val out = StringBuilder()

        for (match in pRegex.findAll(ttml)) {
            val pAttrs = match.groupValues[1]
            val pStart = beginAttr.find(pAttrs)?.groupValues?.get(1)?.let(::parseTtmlTimeMs) ?: continue
            val pEnd = endAttr.find(pAttrs)?.groupValues?.get(1)?.let(::parseTtmlTimeMs)
            val inner = auxSpanRegex.replace(match.groupValues[2], "")

            // Extract word-level <span begin="..." end="..."> directly into Enhanced LRC
            val spanMatches = spanRegex.findAll(inner).toList()
            val row = StringBuilder()
            var wordCount = 0
            var lastWordEnd = pStart
            if (spanMatches.isNotEmpty()) {
                var cursor = 0
                for (sm in spanMatches) {
                    val gap = decodeXmlEntities(tagRegex.replace(inner.substring(cursor, sm.range.first), ""))
                    if (gap.isNotEmpty() && wordCount > 0) {
                        row.append(if (gap.all { it.isWhitespace() }) " " else gap)
                    }
                    cursor = sm.range.last + 1
                    val sAttrs = sm.groupValues[1]
                    val sStart = beginAttr.find(sAttrs)?.groupValues?.get(1)?.let(::parseTtmlTimeMs)
                    val sEnd = endAttr.find(sAttrs)?.groupValues?.get(1)?.let(::parseTtmlTimeMs)
                    val sText = decodeXmlEntities(tagRegex.replace(sm.groupValues[2], ""))
                    if (sText.isNotEmpty()) {
                        if (sStart != null) {
                            val clampedStart = maxOf(pStart, sStart)
                            row.append(formatAngleTime(clampedStart)).append(sText)
                            wordCount++
                            if (sEnd != null && sEnd > lastWordEnd) lastWordEnd = sEnd
                        } else {
                            row.append(sText)
                        }
                    }
                }
                val tail = decodeXmlEntities(tagRegex.replace(inner.substring(cursor), "")).trimEnd()
                if (tail.isNotEmpty()) row.append(tail)
            }

            if (wordCount > 0) {
                val finalEnd = maxOf(pEnd ?: 0L, lastWordEnd)
                out.append(formatLrcTime(pStart)).append(row.toString().trim())
                if (finalEnd > pStart) out.append(formatAngleTime(finalEnd))
                out.append('\n')
            } else {
                val text = decodeXmlEntities(tagRegex.replace(inner, "")).replace(Regex("\\s+"), " ").trim()
                if (text.isEmpty()) continue
                out.append(formatLrcTime(pStart)).append(text).append('\n')
            }
        }
        return out.toString()
    }

    private fun parseTtmlTimeMs(raw: String): Long? {
        val v = raw.trim()
        if (v.endsWith("s") && !v.endsWith("ms")) {
            return (v.dropLast(1).toDoubleOrNull()?.times(1000.0))?.toLong()
        }
        val parts = v.split(':')
        return when (parts.size) {
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val s = parts[1].toDoubleOrNull() ?: return null
                (m * 60_000L) + (s * 1000.0).toLong()
            }
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val s = parts[2].toDoubleOrNull() ?: return null
                (h * 3_600_000L) + (m * 60_000L) + (s * 1000.0).toLong()
            }
            else -> v.toDoubleOrNull()?.times(1000.0)?.toLong()
        }
    }

    private fun plainToSyntheticLrc(plain: String, durationMs: Long): String {
        val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ""
        val total = if (durationMs > 15_000L) durationMs - 4_000L else lines.size * 3_500L
        val step = (total / lines.size).coerceAtLeast(1_500L)
        val out = StringBuilder()
        lines.forEachIndexed { idx, line ->
            out.append(formatLrcTime(idx * step)).append(line).append('\n')
        }
        return out.toString()
    }

    private fun formatLrcTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val min = safe / 60_000L
        val sec = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "[%02d:%02d.%03d]", min, sec, millis)
    }

    private fun formatAngleTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val min = safe / 60_000L
        val sec = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "<%02d:%02d.%03d>", min, sec, millis)
    }

    private fun decodeXmlEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")

    fun applyInterpolationMode(
        payloadJson: String,
        isTrueWordSync: Boolean,
        interpolateWords: Boolean,
        durationMs: Long = 0L,
    ): String {
        if (isTrueWordSync) return payloadJson
        return runCatching {
            val obj = JSONObject(payloadJson)
            val lrc = obj.optString("lyric").ifBlank { obj.optString("rawLyric") }
            if (lrc.isBlank()) return payloadJson
            val plain = ANGLE_TS_REGEX.replace(lrc, "")
            val updated = if (interpolateWords) {
                synthesizeWordTimingLrc(plain, durationMs, syllableWeighted = true)
            } else {
                synthesizeWordTimingLrc(plain, durationMs, syllableWeighted = false)
            }
            if (updated == obj.optString("lyric")) payloadJson else obj.put("lyric", updated).toString()
        }.getOrDefault(payloadJson)
    }

    private val ANGLE_TS_REGEX = Regex("""<\d{1,4}:\d{2}(?:[.:]\d{1,3})?>""")

    private fun buildLrcPayload(title: String, artist: String, lrc: String, durationMs: Long): String {
        val enhanced = if (lrc.contains(ANGLE_TS_REGEX)) lrc
            else synthesizeWordTimingLrc(lrc, durationMs, syllableWeighted = false)
        return JSONObject()
            .put("songName", title)
            .put("artist", artist)
            .put("lyric", enhanced)
            .toString()
    }

    /** Estimates per-word timestamps: uniform by character length when [syllableWeighted] is false, or syllable/punctuation weighted when true. */
    private fun synthesizeWordTimingLrc(lrc: String, durationMs: Long, syllableWeighted: Boolean): String {
        val lineTagRegex = Regex("""^((?:\[\d{1,4}:\d{2}(?:[.:]\d{1,3})?])+)(.*)$""")
        val singleTagRegex = Regex("""\[(\d{1,4}):(\d{2})(?:[.:](\d{1,3}))?]""")
        data class Entry(val startMs: Long, val text: String)
        val entries = ArrayList<Entry>()
        for (rawLine in lrc.lineSequence()) {
            val trimmed = rawLine.trim()
            val m = lineTagRegex.matchEntire(trimmed) ?: continue
            val text = m.groupValues[2].trim()
            for (tag in singleTagRegex.findAll(m.groupValues[1])) {
                val min = tag.groupValues[1].toLongOrNull() ?: continue
                val sec = tag.groupValues[2].toLongOrNull() ?: continue
                if (sec >= 60L) continue
                val ms = tag.groupValues[3].padEnd(3, '0').toLongOrNull() ?: 0L
                entries += Entry((min * 60L + sec) * 1000L + ms, text)
            }
        }
        if (entries.isEmpty()) return lrc
        entries.sortBy { it.startMs }
        val wordTokenRegex = Regex("""\S+\s*""")

        // Estimate the track's own median singing pace (ms/syllable) for adaptive interpolation.
        val medianMsPerSyl = if (syllableWeighted) {
            val paceSamples = ArrayList<Double>()
            for (i in entries.indices) {
                val e = entries[i]
                if (e.text.isEmpty()) continue
                val nextStart = entries.getOrNull(i + 1)?.startMs ?: continue
                val rawSpan = nextStart - e.startMs
                if (rawSpan !in 400L..9_000L) continue
                val toks = tokenizeLine(e.text, wordTokenRegex)
                val syls = toks.sumOf(::tokenSyllables)
                if (syls >= 3.0) paceSamples += rawSpan.toDouble() / syls
            }
            if (paceSamples.size >= 4) {
                paceSamples.sort()
                val mid = paceSamples.size / 2
                val med = if (paceSamples.size % 2 == 1) paceSamples[mid]
                else (paceSamples[mid - 1] + paceSamples[mid]) * 0.5
                med.coerceIn(130.0, 520.0)
            } else 280.0
        } else 280.0

        val out = StringBuilder()
        for (i in entries.indices) {
            val e = entries[i]
            if (e.text.isEmpty()) {
                out.append(formatLrcTime(e.startMs)).append('\n')
                continue
            }
            val nextStart = entries.getOrNull(i + 1)?.startMs
            val fallbackDur = (e.text.length * 140L).coerceIn(1_800L, 6_500L)
            val rawSpan = when {
                nextStart != null && nextStart > e.startMs -> nextStart - e.startMs
                durationMs > e.startMs -> (durationMs - e.startMs).coerceAtMost(fallbackDur)
                else -> fallbackDur
            }
            val tokens = tokenizeLine(e.text, wordTokenRegex)
            val span = if (syllableWeighted) {
                val syls = tokens.sumOf(::tokenSyllables).coerceAtLeast(1.0)
                val estSingSpan = (syls * medianMsPerSyl * 1.25).toLong()
                minOf((rawSpan * 0.80).toLong(), estSingSpan).coerceAtLeast(350L)
            } else {
                val maxReasonable = (e.text.length * 220L).coerceIn(2_500L, 8_500L)
                rawSpan.coerceAtMost(maxReasonable).coerceAtLeast(350L)
            }
            if (tokens.size <= 1) {
                out.append(formatLrcTime(e.startMs))
                    .append(formatAngleTime(e.startMs)).append(e.text)
                    .append(formatAngleTime(e.startMs + span)).append('\n')
                continue
            }
            if (!syllableWeighted) {
                val totalWeight = tokens.sumOf { it.trim().length.coerceAtLeast(1) }.toDouble()
                var acc = 0.0
                out.append(formatLrcTime(e.startMs))
                for (tok in tokens) {
                    val wStart = e.startMs + (span * (acc / totalWeight)).toLong()
                    out.append(formatAngleTime(wStart)).append(tok)
                    acc += tok.trim().length.coerceAtLeast(1)
                }
                out.append(formatAngleTime(e.startMs + span)).append('\n')
                continue
            }
            val speechWeights = DoubleArray(tokens.size) { idx ->
                val charW = tokens[idx].trim().length.coerceAtLeast(1).toDouble()
                val sylW = tokenSyllables(tokens[idx])
                sylW * 0.75 + (charW * 0.35) * 0.25
            }
            val pauseWeights = DoubleArray(tokens.size) { idx ->
                if (idx == tokens.lastIndex) 0.0 else trailingPauseWeight(tokens[idx])
            }
            var totalWeight = 0.0
            for (idx in tokens.indices) totalWeight += speechWeights[idx] + pauseWeights[idx]
            if (totalWeight <= 0.0) totalWeight = tokens.size.toDouble()

            var acc = 0.0
            out.append(formatLrcTime(e.startMs))
            for (idx in tokens.indices) {
                val wStart = e.startMs + (span * (acc / totalWeight)).toLong()
                out.append(formatAngleTime(wStart)).append(tokens[idx])
                acc += speechWeights[idx]
                if (pauseWeights[idx] > 0.0) {
                    val wEnd = e.startMs + (span * (acc / totalWeight)).toLong()
                    if (wEnd > wStart + 40L) out.append(formatAngleTime(wEnd))
                    acc += pauseWeights[idx]
                }
            }
            out.append(formatAngleTime(e.startMs + span)).append('\n')
        }
        return out.toString()
    }

    private fun tokenizeLine(text: String, wordTokenRegex: Regex): List<String> {
        val words = wordTokenRegex.findAll(text).map { it.value }.toList()
        return if (words.size == 1 && text.length >= 3 && text.any { it.code > 0x2E80 }) {
            text.map { it.toString() }
        } else words
    }

    private fun tokenSyllables(token: String): Double {
        val core = token.trim().trimEnd(',', '.', '!', '?', ';', ':', '、', '，', '。', '！', '？', '—', '…', '"', '\'', ')')
        if (core.isEmpty()) return 0.4
        if (core.any { it.code > 0x2E80 }) {
            return core.length.toDouble().coerceAtLeast(1.0)
        }
        val lower = core.lowercase(Locale.ROOT)
        var vowelGroups = 0
        var prevVowel = false
        for (ch in lower) {
            val isVowel = ch in "aeiouyăâêôơưáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ"
            if (isVowel && !prevVowel) vowelGroups++
            prevVowel = isVowel
        }
        return vowelGroups.coerceAtLeast(1).toDouble()
    }

    private fun trailingPauseWeight(token: String): Double {
        val t = token.trim()
        if (t.isEmpty()) return 0.0
        return when (t.last()) {
            ',', '、', '，', ';' -> 0.15
            '.', '!', '?', '。', '！', '？', '—', '…' -> 0.27
            else -> 0.0
        }
    }

    private fun primaryArtistName(artist: String): String {
        val trimmed = artist.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.split(Regex("""\s*(?:,|&|feat\.|ft\.| x |×|/)\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim().orEmpty()
    }

    private fun looksVietnamese(lines: List<String>): Boolean {
        val sample = lines.take(12).joinToString(" ")
        val viChars = "ăâđêôơưĂÂĐÊÔƠƯáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ"
        val hits = sample.count { it in viChars }
        return hits >= 4
    }

    private fun httpGet(urlStr: String): String? = httpGetWithHeaders(urlStr, emptyMap())

    private fun httpGetWithHeaders(urlStr: String, extraHeaders: Map<String, String>): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun sanitizeTrackTitle(raw: String): String {
        var s = raw.trim()
        // Strip YouTube / MV suffixes like "| Official Lofi Lyrics", "(Official Video)", "[MV]"
        s = s.substringBefore("|").trim()
        s = s.replace(Regex("""\s*[\(\[](?:official|lyrics?|mv|audio|video|hd|4k|lofi|remix|live|feat\.|ft\.)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
        // If format is "Song Name - Artist1 x Artist2", keep "Song Name"
        if (s.contains(" - ")) {
            val left = s.substringBefore(" - ").trim()
            if (left.length >= 2) s = left
        }
        return s.trim()
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun encPath(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun cacheFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, "online_lyrics_cache")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$key.json")
    }

    private fun readCache(context: Context, key: String): String? = try {
        val f = cacheFile(context, key)
        if (f.exists() && f.length() > 0L) f.readText(StandardCharsets.UTF_8) else null
    } catch (_: Exception) {
        null
    }

    private fun writeCache(context: Context, key: String, content: String) {
        try {
            cacheFile(context, key).writeText(content, StandardCharsets.UTF_8)
        } catch (_: Exception) {
        }
    }
}
