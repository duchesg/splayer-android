package app.splayer.mobile

import app.splayer.mobile.data.LyricCacheEntity
import app.splayer.mobile.data.LyricManualMatchEntity
import app.splayer.mobile.data.LyricTtmlCacheEntity
import app.splayer.mobile.data.SPlayerDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.StringJoiner
import java.util.concurrent.ConcurrentHashMap

/**
 * Online lyric candidate search, manual binding, Room-backed caching (positive 7d / negative 72h),
 * AMLL TTML DB lookup, and request deduplication.
 *
 * Privacy guarantee: never called automatically for local tracks; only runs for online tracks
 * or explicit user actions (search / preview / bind).
 */
internal object LyricOnline {
    val SOURCES = listOf("wy", "tx", "kg", "ttml")
    val SOURCE_LABELS = linkedMapOf(
        "wy" to "网易云",
        "tx" to "QQ 音乐",
        "kg" to "酷狗",
        "ttml" to "TTML",
    )
    const val PREF_ONLINE_TTML = "lyrics.onlineTtml"
    const val PREF_AUTO_TTML = "lyrics.autoTtml"

    private const val AMLL_API = "https://api.amll.dev/v1/lyrics"
    private const val POSITIVE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val NEGATIVE_TTL_MS = 72L * 60 * 60 * 1000

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inflightPayload = ConcurrentHashMap<String, CompletableDeferred<LyricPayload?>>()

    data class LyricPayload(
        val platform: String,
        val id: String,
        val format: String,
        val content: String,
        val translation: String = "",
        val romaji: String = "",
        val fromCache: Boolean = false,
    ) {
        fun toLrc(sourcePrefix: String = ""): Lrc? {
            if (content.isBlank()) return null
            val main = Lrc.parse(content)
            if (main.rows.isEmpty()) return null
            val label = SOURCE_LABELS[platform] ?: platform.uppercase()
            val fullSource = if (sourcePrefix.isNotEmpty()) "$sourcePrefix · $label" else label
            main.source = fullSource
            val paired = main.pair(translation, romaji)
            paired.rawText = main.rawText
            return paired
        }

        fun toLyricData(sourcePrefix: String = ""): LyricData? {
            val lrc = toLrc(sourcePrefix) ?: return null
            return LyricData(
                rows = lrc.rows,
                source = lrc.source,
                format = lrc.format,
                wordTimed = lrc.wordTimed,
                rawContent = lrc.rawText.ifEmpty { content },
                rawFormat = lrc.format,
                fromCache = fromCache,
                matchPlatform = platform,
                matchId = id,
            )
        }
    }

    data class ManualMatch(
        val trackKey: String,
        val platform: String,
        val platformId: String,
        val name: String,
        val artist: String,
        val album: String,
        val durationMs: Int,
        val pickedAt: Long,
    ) {
        fun label(): String = "${SOURCE_LABELS[platform] ?: platform.uppercase()} · $name"
    }

    data class CacheStats(val entries: Int, val bytes: Long)

    fun trackKey(song: SongItem): String {
        if (song.isOnline) {
            val rid = song.audioId.ifEmpty { song.id }
            return "online|${song.source}|${song.pluginId}|$rid"
        }
        val identity = LyricMatcher.buildTrackIdentity(song.title, song.artist, song.durationMs)
        return if (identity == "||0") "local|${song.id}" else identity
    }

    fun onlineTtmlEnabled(lib: Library): Boolean =
        lib.prefs.getBoolean(PREF_ONLINE_TTML, true)

    fun autoTtmlEnabled(lib: Library): Boolean =
        lib.prefs.getBoolean(PREF_AUTO_TTML, false) && onlineTtmlEnabled(lib)

    private fun dao(lib: Library) = SPlayerDatabase.get(lib).dao()

    suspend fun getManualMatch(lib: Library, song: SongItem): ManualMatch? = withContext(Dispatchers.IO) {
        val row = runCatching { dao(lib).getManualMatch(trackKey(song)) }.getOrNull() ?: return@withContext null
        ManualMatch(
            trackKey = row.trackKey,
            platform = row.platform,
            platformId = row.platformId,
            name = row.name,
            artist = row.artist,
            album = row.album,
            durationMs = row.durationMs,
            pickedAt = row.pickedAt,
        )
    }

    suspend fun setManualMatch(lib: Library, song: SongItem, cand: LyricMatcher.Candidate) = withContext(Dispatchers.IO) {
        dao(lib).putManualMatch(
            LyricManualMatchEntity(
                trackKey = trackKey(song),
                platform = cand.platform,
                platformId = cand.id,
                name = cand.name,
                artist = cand.artist,
                album = cand.album,
                durationMs = cand.durationMs,
                pickedAt = System.currentTimeMillis(),
            ),
        )
        if (ScriptExtras.eligible(song) && ScriptExtras.has(lib, song.id, false)) {
            withContext(Dispatchers.Main) { ScriptExtras.apply(lib, song, false, null) }
        }
        // If user explicitly confirms an online match on a song that had a pinned local file,
        // release the local file pin without deleting the file itself.
        if (LyricSources.manual(lib, song.id)) {
            LyricSources.unpin(lib, song.id)
        }
    }

    suspend fun clearManualMatch(lib: Library, song: SongItem) = withContext(Dispatchers.IO) {
        dao(lib).deleteManualMatch(trackKey(song))
    }

    suspend fun cacheStats(lib: Library): CacheStats = withContext(Dispatchers.IO) {
        runCatching {
            val d = dao(lib)
            val count = d.lyricCacheCount() + d.ttmlCacheCount()
            val bytes = d.lyricCacheBytes() + d.ttmlCacheBytes()
            CacheStats(count, bytes)
        }.getOrDefault(CacheStats(0, 0L))
    }

    suspend fun clearCache(lib: Library) = withContext(Dispatchers.IO) {
        val d = dao(lib)
        d.clearLyricCache()
        d.clearTtmlCache()
    }

    private suspend fun readCachedPayload(lib: Library, platform: String, id: String): Pair<LyricPayload, Boolean>? {
        val row = runCatching { dao(lib).getLyricCache(platform, id) }.getOrNull() ?: return null
        return runCatching {
            val o = JSONObject(row.dataJson)
            val content = o.optString("content", "")
            if (content.isBlank()) return null
            val payload = LyricPayload(
                platform = platform,
                id = id,
                format = o.optString("format", "LRC"),
                content = content,
                translation = o.optString("translation", ""),
                romaji = o.optString("romaji", ""),
                fromCache = true,
            )
            val fresh = System.currentTimeMillis() - row.fetchedAt < POSITIVE_TTL_MS
            payload to fresh
        }.getOrNull()
    }

    private suspend fun writeCachedPayload(lib: Library, payload: LyricPayload) {
        val json = JSONObject()
            .put("format", payload.format)
            .put("content", payload.content)
            .put("translation", payload.translation)
            .put("romaji", payload.romaji)
            .toString()
        runCatching {
            dao(lib).putLyricCache(LyricCacheEntity(payload.platform, payload.id, json, System.currentTimeMillis()))
        }
    }

    private suspend fun readTtmlCache(lib: Library, scope: String, id: String): Pair<String?, Boolean>? {
        val row = runCatching { dao(lib).getTtmlCache(scope, id) }.getOrNull() ?: return null
        val ttl = if (row.content == null) NEGATIVE_TTL_MS else POSITIVE_TTL_MS
        val fresh = System.currentTimeMillis() - row.fetchedAt < ttl
        return row.content to fresh
    }

    private suspend fun writeTtmlCache(lib: Library, scope: String, id: String, content: String?) {
        runCatching {
            dao(lib).putTtmlCache(LyricTtmlCacheEntity(scope, id, content, System.currentTimeMillis()))
        }
    }

    suspend fun searchCandidates(
        lib: Library,
        platform: String,
        keyword: String,
        song: SongItem,
    ): List<LyricMatcher.Candidate> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return@withContext emptyList()
        val raw = when (platform) {
            "wy" -> searchWy(kw)
            "tx" -> searchTx(kw)
            "kg" -> searchKg(kw)
            "ttml" -> if (!onlineTtmlEnabled(lib)) throw Net.Issue("在线 TTML 词库已关闭") else searchAmll(kw, song)
            else -> emptyList()
        }
        val autoIds = buildSet {
            if (song.isOnline && song.pluginId.isEmpty() && song.source == platform) {
                val info = (song.raw as Song).info()
                info?.optString("id")?.takeIf { it.isNotEmpty() }?.let { add(it) }
                info?.optString("songmid")?.takeIf { it.isNotEmpty() }?.let { add(it) }
                info?.optString("hash")?.takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }
        LyricMatcher.annotate(raw, song.title, song.artist, song.album, song.durationMs, autoIds)
    }

    private fun searchWy(keyword: String): List<LyricMatcher.Candidate> {
        val res = Net.get(
            Online.WY + "api/search/get/web?s=" + Net.enc(keyword) + "&type=1&offset=0&limit=20",
            Online.WY,
        )
        if (res.optInt("code", 200) != 200) throw Net.Issue("网易云当前拒绝了搜索请求")
        val rows = res.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val out = ArrayList<LyricMatcher.Candidate>(rows.length())
        for (i in 0 until rows.length()) {
            val o = rows.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isEmpty()) continue
            val artists = o.optJSONArray("artists")
            val sj = StringJoiner(" / ")
            if (artists != null) {
                for (j in 0 until artists.length()) {
                    artists.optJSONObject(j)?.optString("name")?.takeIf { it.isNotEmpty() }?.let { sj.add(it) }
                }
            }
            val alb = o.optJSONObject("album")?.optString("name", "").orEmpty()
            out.add(LyricMatcher.Candidate("wy", id, o.optString("name"), sj.toString(), alb, o.optInt("duration", 0)))
        }
        return out
    }

    private fun searchTx(keyword: String): List<LyricMatcher.Candidate> {
        return try {
            val page = Catalog.searchQqSongs(keyword, 1, 25)
            page.items.map { s ->
                val mid = s.info()?.optString("id").orEmpty()
                LyricMatcher.Candidate("tx", mid, s.title, s.artist, s.album, s.duration)
            }
        } catch (_: Exception) {
            val res = Net.get(
                "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?key=" + Net.enc(keyword) +
                    "&format=json&platform=yqq.json&inCharset=utf8&outCharset=utf-8",
                Online.QQ,
            )
            val rows = res.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("itemlist") ?: return emptyList()
            val out = ArrayList<LyricMatcher.Candidate>(rows.length())
            for (i in 0 until rows.length()) {
                val o = rows.optJSONObject(i) ?: continue
                val mid = o.optString("mid")
                if (mid.isEmpty()) continue
                out.add(
                    LyricMatcher.Candidate(
                        "tx",
                        mid,
                        o.optString("name"),
                        o.optString("singer"),
                        o.optString("albumname", ""),
                        0,
                    ),
                )
            }
            out
        }
    }

    private fun searchKg(keyword: String): List<LyricMatcher.Candidate> {
        val root = Net.get(
            "https://songsearch.kugou.com/song_search_v2?keyword=" + Net.enc(keyword) + "&page=1&pagesize=25",
            "https://www.kugou.com/",
        )
        val rows = root.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
        val out = ArrayList<LyricMatcher.Candidate>(rows.length())
        for (i in 0 until rows.length()) {
            val o = rows.optJSONObject(i) ?: continue
            val hash = o.optString("FileHash")
            if (hash.isEmpty()) continue
            out.add(
                LyricMatcher.Candidate(
                    "kg",
                    hash,
                    Online.clean(o.optString("SongName")),
                    Online.clean(o.optString("SingerName")),
                    Online.clean(o.optString("AlbumName")),
                    o.optInt("Duration", 0) * 1000,
                ),
            )
        }
        return out
    }

    private fun searchAmll(keyword: String, song: SongItem): List<LyricMatcher.Candidate> {
        val q = LyricMatcher.getTtmlSearchText(keyword, song.title, song.artist)
        val headers = Net.obj("User-Agent", "SPlayer-Next/0.3.0-alpha.8 (Android)")
        val res = Net.fetch("$AMLL_API/search?q=" + Net.enc(q) + "&pageSize=30", headers, null, 8000, 2 * Net.MB, false, false)
        if (res.code < 200 || res.code >= 300) throw Net.Issue("AMLL TTML 服务返回 HTTP ${res.code}")
        val items = res.json().optJSONObject("data")?.optJSONArray("items") ?: return emptyList()
        val targetTitle = LyricMatcher.normalize(song.title)
        val out = ArrayList<LyricMatcher.Candidate>(items.length())
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val id = it.optString("id")
            if (id.isEmpty()) continue
            val musicNames = it.optJSONArray("musicNames") ?: JSONArray()
            var pickedName = ""
            for (j in 0 until musicNames.length()) {
                val n = musicNames.optString(j)
                if (pickedName.isEmpty()) pickedName = n
                if (targetTitle.isNotEmpty() && LyricMatcher.normalize(n) == targetTitle) {
                    pickedName = n
                    break
                }
            }
            val artistNames = it.optJSONArray("artistNames") ?: JSONArray()
            val sj = StringJoiner(" / ")
            for (j in 0 until artistNames.length()) {
                artistNames.optString(j).takeIf { it.isNotEmpty() }?.let { sj.add(it) }
            }
            val album = it.optJSONArray("albumNames")?.optString(0, "").orEmpty()
            out.add(LyricMatcher.Candidate("ttml", id, pickedName, sj.toString(), album, 0))
        }
        return out
    }

    /** Deduplicated cached fetch for a specific (platform, id) candidate. */
    suspend fun fetchPayload(
        lib: Library,
        platform: String,
        id: String,
        name: String = "",
        artist: String = "",
        durationMs: Int = 0,
    ): LyricPayload? {
        if (id.isBlank()) return null
        val key = "$platform:$id"
        inflightPayload[key]?.let { return it.await() }
        val deferred = CompletableDeferred<LyricPayload?>()
        val existing = inflightPayload.putIfAbsent(key, deferred)
        if (existing != null) return existing.await()

        bgScope.launch {
            try {
                val result = fetchPayloadInternal(lib, platform, id, name, artist, durationMs)
                deferred.complete(result)
            } catch (_: Exception) {
                deferred.complete(null)
            } finally {
                inflightPayload.remove(key, deferred)
            }
        }
        return deferred.await()
    }

    private suspend fun fetchPayloadInternal(
        lib: Library,
        platform: String,
        id: String,
        name: String,
        artist: String,
        durationMs: Int,
    ): LyricPayload? {
        if (platform == "ttml") {
            if (!onlineTtmlEnabled(lib)) return null
            val cached = readTtmlCache(lib, "amll", id)
            if (cached != null && cached.second) {
                val body = cached.first ?: return null
                return LyricPayload("ttml", id, "TTML", body, fromCache = true)
            }
            return try {
                val headers = Net.obj("User-Agent", "SPlayer-Next/0.3.0-alpha.8 (Android)")
                val res = Net.fetch("$AMLL_API/get?id=" + Net.enc(id), headers, null, 8000, 2 * Net.MB, false, false)
                if (res.code == 404) {
                    writeTtmlCache(lib, "amll", id, null)
                    null
                } else if (res.code in 200..299) {
                    val body = res.json().optJSONObject("data")?.optString("lyrics", "").orEmpty()
                    if (body.isBlank()) {
                        writeTtmlCache(lib, "amll", id, null)
                        null
                    } else {
                        writeTtmlCache(lib, "amll", id, body)
                        LyricPayload("ttml", id, "TTML", body, fromCache = false)
                    }
                } else {
                    cached?.first?.let { LyricPayload("ttml", id, "TTML", it, fromCache = true) }
                }
            } catch (_: Exception) {
                cached?.first?.let { LyricPayload("ttml", id, "TTML", it, fromCache = true) }
            }
        }

        val cached = readCachedPayload(lib, platform, id)
        if (cached != null && cached.second) return cached.first

        val fresh = runCatching {
            when (platform) {
                "wy" -> fetchWyPayload(id)
                "tx" -> fetchTxPayload(id)
                "kg" -> fetchKgPayload(id, name, artist, durationMs)
                else -> null
            }
        }.getOrNull()

        if (fresh != null) {
            writeCachedPayload(lib, fresh)
            return fresh
        }
        return cached?.first
    }

    private fun fetchWyPayload(id: String): LyricPayload? {
        val encId = Net.enc(id)
        val data = runCatching {
            Net.get(Online.WY + "api/song/lyric/v1?id=$encId&cp=false&tv=0&lv=0&rv=0&kv=0&yv=0&ytv=0&yrv=0", Online.WY)
        }.getOrNull() ?: runCatching {
            Net.get(Online.WY + "api/song/lyric?id=$encId&lv=-1&kv=-1&tv=-1&rv=-1", Online.WY)
        }.getOrNull() ?: return null
        if (data.optInt("code", 200) != 200) return null
        val yrc = Online.part(data, "yrc")
        val lrc = Online.part(data, "lrc", "lyric")
        val content = yrc.ifEmpty { lrc }
        if (content.isBlank()) return null
        val paired = yrc.isNotEmpty()
        val trans = Online.part(data, if (paired) "ytlrc" else "tlyric", "tlyric")
        val roma = Online.part(data, if (paired) "yromalrc" else "romalrc", "romalrc")
        val fmt = if (paired) "YRC" else "LRC"
        return LyricPayload("wy", id, fmt, content, trans, roma, fromCache = false)
    }

    private fun fetchTxPayload(mid: String): LyricPayload? {
        val data = Catalog.qqLyricByMid(mid) ?: return null
        val content = Online.part(data, "lyric")
        if (content.isBlank()) return null
        val trans = Online.part(data, "tlyric")
        return LyricPayload("tx", mid, "LRC", content, trans, "", fromCache = false)
    }

    private fun fetchKgPayload(hash: String, name: String, artist: String, durationMs: Int): LyricPayload? {
        val data = Catalog.kugouLyricByHash(hash, name, artist, durationMs) ?: return null
        val content = Online.part(data, "lyric")
        if (content.isBlank()) return null
        return LyricPayload("kg", hash, "LRC", content, "", "", fromCache = false)
    }

    private suspend fun fetchTtmlOverlayForOnline(lib: Library, platform: String, ids: List<String>): String? {
        if (!autoTtmlEnabled(lib)) return null
        val paramName = if (platform == "wy") "ncmMusicId" else "qqMusicId"
        for (id in ids) {
            if (id.isBlank()) continue
            val cached = readTtmlCache(lib, platform, id)
            if (cached != null && cached.second) {
                if (cached.first != null) return cached.first
                continue
            }
            val result = runCatching {
                val headers = Net.obj("User-Agent", "SPlayer-Next/0.3.0-alpha.8 (Android)")
                val res = Net.fetch("$AMLL_API/get?$paramName=" + Net.enc(id), headers, null, 7000, 2 * Net.MB, false, false)
                if (res.code == 404) {
                    writeTtmlCache(lib, platform, id, null)
                    null
                } else if (res.code in 200..299) {
                    val body = res.json().optJSONObject("data")?.optString("lyrics", "").orEmpty()
                    if (body.isBlank()) {
                        writeTtmlCache(lib, platform, id, null)
                        null
                    } else {
                        writeTtmlCache(lib, platform, id, body)
                        body
                    }
                } else {
                    cached?.first
                }
            }.getOrElse { cached?.first }
            if (!result.isNullOrBlank()) return result
        }
        return null
    }

    /** Load user-confirmed online manual match if present (never auto-queries unbound local songs). */
    suspend fun loadManual(lib: Library, song: SongItem): LyricData? {
        val match = getManualMatch(lib, song) ?: return null
        val payload = fetchPayload(lib, match.platform, match.platformId, match.name, match.artist, match.durationMs)
            ?: return null
        return payload.toLyricData(sourcePrefix = "手动匹配")
    }

    /** Cached online lyric fetch used for online songs inside LyricSources. */
    suspend fun loadOnlineCached(lib: Library, song: SongItem): LyricData? {
        if (!song.isOnline) return null
        if (!lib.prefs.getBoolean("netLyric", true)) return null
        val raw = song.raw as Song
        val preferPlugin = lib.prefs.getBoolean("preferPluginLyric", false)

        // Optional AMLL TTML upgrade by exact platform ID (only when user enabled autoTtml).
        if (song.pluginId.isEmpty() && (song.source == "wy" || song.source == "tx") && !preferPlugin) {
            val info = raw.info()
            val ids = if (song.source == "wy") {
                listOfNotNull(info?.optString("id")?.takeIf { it.isNotEmpty() })
            } else {
                listOfNotNull(
                    info?.optString("songmid")?.takeIf { it.isNotEmpty() },
                    info?.optString("id")?.takeIf { it.isNotEmpty() },
                    info?.optString("numericId")?.takeIf { it.isNotEmpty() },
                ).distinct()
            }
            val ttml = fetchTtmlOverlayForOnline(lib, song.source, ids)
            if (!ttml.isNullOrBlank()) {
                val parsed = Lrc.parse(ttml)
                if (parsed.rows.isNotEmpty()) {
                    return LyricData(
                        rows = parsed.rows,
                        source = "AMLL TTML",
                        format = parsed.format,
                        wordTimed = parsed.wordTimed,
                        rawContent = parsed.rawText.ifEmpty { ttml },
                        rawFormat = parsed.format,
                        fromCache = false,
                        matchPlatform = "ttml",
                        matchId = ids.firstOrNull().orEmpty(),
                    )
                }
            }
        }

        // Fast Room cache lookup for native wy / tx / kg songs when plugin isn't preferred.
        if (song.pluginId.isEmpty() && !preferPlugin && song.source in listOf("wy", "tx", "kg")) {
            val info = raw.info()
            val rid = when (song.source) {
                "kg" -> info?.optString("hash").orEmpty().ifEmpty { info?.optString("id").orEmpty() }
                "tx" -> info?.optString("songmid").orEmpty().ifEmpty { info?.optString("id").orEmpty() }
                else -> info?.optString("id").orEmpty()
            }
            if (rid.isNotEmpty()) {
                val payload = fetchPayload(lib, song.source, rid, song.title, song.artist, song.durationMs)
                payload?.toLyricData()?.let { return it }
            }
        }

        // Delegate to existing Online.lyrics (handles scripts, fallback, self-hosted servers).
        val fallback = runCatching { lib.net.lyrics(raw) }.getOrNull() ?: return null
        if (fallback.rows.isEmpty()) return null
        return LyricData(
            rows = fallback.rows,
            source = fallback.source,
            format = fallback.format,
            wordTimed = fallback.wordTimed,
            rawContent = fallback.rawText,
            rawFormat = fallback.format,
        )
    }
}
