package app.splayer.mobile

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID

data class SongItem(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Int,
    val albumArtist: String,
    val discNo: Int,
    val trackNo: Int,
    val cueStartMs: Int,
    val audioId: String,
    val hasArt: Boolean,
    val lyricUri: String,
    val isOnline: Boolean,
    val source: String,
    val pluginId: String,
    val sourceLabel: String,
    val remoteJson: String?,
    val externalLink: String,
    val hasCoverHint: Boolean,
    internal val raw: Any,
) {
    fun matches(query: String): Boolean = (raw as Song).matches(query.trim().lowercase(Locale.ROOT))
}

data class ChoiceItem(
    val source: String,
    val plugin: String,
    val name: String,
) {
    val key: String get() = "$plugin:$source"
    val description: String
        get() = when {
            plugin.isNotEmpty() -> "独立音源"
            source.startsWith("server.") -> "自建曲库"
            source == "wy" -> "公开音频 / 脚本"
            source == "tx" -> "分类搜索 / tx"
            source == "kg" -> "分类搜索 / kg"
            else -> "试听片段"
        }
}

data class PluginCapItem(
    val key: String,
    val name: String,
    val actions: List<String>,
    val qualities: List<String>,
)

data class PluginSettingItem(
    val key: String,
    val type: String,
    val label: String,
    val description: String,
    val placeholder: String,
    val defaultValue: Any?,
    val currentValue: Any?,
    val min: Double,
    val max: Double,
    val options: List<Pair<String, String>>,
)

data class PluginItem(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    val updateUrl: String,
    val updateLink: String,
    val newVersion: String,
    val updateLog: String,
    val active: Boolean,
    val network: Boolean,
    val state: String,
    val status: String,
    val capabilities: List<PluginCapItem>,
    val settings: List<PluginSettingItem>,
)

data class ServerItem(
    val id: String,
    val kind: String,
    val name: String,
    val base: String,
    val user: String,
)

data class CommentItem(
    val userName: String,
    val text: String,
    val likedCount: Int,
    val time: Long,
)

data class CommentsPage(
    val list: List<CommentItem>,
    val total: Int,
    val providerKey: String = "",
    val providerName: String = "",
)

data class PageResult(
    val items: List<SongItem>,
    val hasMore: Boolean,
    val note: String,
)

data class MarketItem(
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val updateUrl: String,
)

data class ParsedImport(
    val id: String,
    val name: String,
    val version: String,
    val existingName: String?,
    internal val raw: Any,
)

class LyricData(
    val rows: List<Lrc.Line>,
    val source: String,
    val format: String,
    val wordTimed: Boolean,
    val rawContent: String = "",
    val rawFormat: String = format,
    val fromCache: Boolean = false,
    val matchPlatform: String = "",
    val matchId: String = "",
) {
    fun indexAt(ms: Int): Int {
        val i = rows.binarySearchBy(ms) { it.start }
        return if (i >= 0) i else -i - 2
    }
}

data class StreamInfo(
    val url: String,
    val title: String,
    val headers: Map<String, String>,
)

data class LegacyDump(
    val songs: List<SongItem>,
    val mixes: List<Pair<String, List<String>>>,
    val likedIds: Set<String>,
    val lastPlayed: Map<String, Long>,
    val lyricOffsets: Map<String, Int>,
    val bookmarks: Map<String, Pair<Int, Long>>,
    val stats: Map<String, Pair<Int, Long>>,
)

data class StatEntry(
    val song: SongItem,
    val plays: Int,
    val listenedMs: Long,
)

data class EqBand(
    val index: Short,
    val centerHz: Int,
    val levelMb: Short,
    val minMb: Short,
    val maxMb: Short,
)

data class BrowseItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val cover: String,
    val kind: String,     // "album" | "artist" | "playlist" | "starred"
    val platform: String, // "wy" | "tx" | "kg" | "server.<id>"
    val editable: Boolean = false,
    val subscribed: Boolean = false,
    val specialType: Int = 0,
    val description: String = "",
    val privacy: Int = 0,
)

data class NeteaseAccountInfo(
    val userId: String,
    val nickname: String,
    val avatarUrl: String,
)

object CoreBridge {
    const val MARKET_URL = "https://raw.githubusercontent.com/SPlayer-Dev/plugins/registry/registry.json"
    val QUALITIES: List<String> = Online.QUALITIES.toList()
    val QUALITY_NAMES: List<String> = Online.NAMES.toList()
    val QUALITY_DETAILS: List<String> = listOf("hi-res", "lossless", "hq · 320k", "sq · 192k", "lq · 128k")
    val PLATFORMS: List<String> = SourceConfig.PLATFORMS.toList()
    val REGIONS: List<String> = SourceConfig.REGIONS.toList()

    internal fun Song.toItem(): SongItem = SongItem(
        id = id,
        uri = uri ?: "",
        title = title ?: "",
        artist = artist ?: "未知歌手",
        album = album ?: "未知专辑",
        durationMs = duration,
        albumArtist = albumArtist,
        discNo = discNo,
        trackNo = trackNo,
        cueStartMs = cueStartMs,
        audioId = Song.audioId(id),
        hasArt = art,
        lyricUri = lyric ?: "",
        isOnline = online(),
        source = source(),
        pluginId = plugin(),
        sourceLabel = sourceTitle(),
        remoteJson = remote?.toString(),
        externalLink = info()?.optString("link", "") ?: "",
        hasCoverHint = info()?.optString("cover", "")?.isNotEmpty() == true,
        raw = this,
    )

    fun qualityName(code: String): String = Online.qualityName(code)
    fun platformLabel(code: String): String = Online.label(code)
    fun formatTime(ms: Int): String = Loop.time(ms)
    fun formatDurationLong(ms: Long): String {
        val min = ms / 60000L
        if (min == 0L) return "${ms / 1000L} 秒"
        val hrs = min / 60L
        return if (hrs > 0L) "${hrs} 小时 ${min % 60L} 分钟" else "${min} 分钟"
    }
    fun formatDb(mb: Int): String = String.format(Locale.ROOT, "%+.1f dB", mb / 100.0)
    fun netError(e: Throwable): String = Net.error(e)
    fun https(url: String): String = Net.https(url)
    fun cuePosition(markMs: Int, leadSec: Int): Int = Loop.cue(markMs, leadSec)

    fun dumpLegacy(lib: Library): LegacyDump {
        val prefs = lib.prefs
        val list = lib.snapshotSongs().map { it.toItem() }
        val liked = HashSet<String>()
        val last = HashMap<String, Long>()
        val offsets = HashMap<String, Int>()
        val marks = HashMap<String, Pair<Int, Long>>()
        val stats = HashMap<String, Pair<Int, Long>>()
        for (s in list) {
            if (prefs.getBoolean("liked:${s.id}", false)) liked.add(s.id)
            val lp = prefs.getLong("last:${s.id}", 0L)
            if (lp > 0L) last[s.id] = lp
            val off = prefs.getInt("offset:${s.id}", 0)
            if (off != 0) offsets[s.id] = off
            val m = prefs.getInt("mark:${s.id}", -1)
            if (m >= 0) marks[s.id] = m to prefs.getLong("marked:${s.id}", 0L)
            val plays = prefs.getInt("plays:${s.id}", 0)
            val ms = prefs.getLong("listened:${s.id}", 0L)
            if (plays > 0 || ms > 0L) stats[s.id] = plays to ms
        }
        val mixes = synchronized(lib.mixes) {
            lib.mixes.names.entries.map { it.key to it.value.toList() }
        }
        return LegacyDump(list, mixes, liked, last, offsets, marks, stats)
    }

    fun isReady(lib: Library): Boolean = lib.ready
    fun isScanning(lib: Library): Boolean = lib.scanning
    fun scanProgress(lib: Library): String = lib.progress ?: ""
    fun setLibraryListener(lib: Library, listener: (() -> Unit)?) {
        lib.changed = if (listener != null) Runnable { listener() } else null
    }
    fun setDataMutatedListener(lib: Library, listener: (() -> Unit)?) {
        lib.onDataMutated = if (listener != null) Runnable { listener() } else null
    }
    fun setSourcesListener(lib: Library, listener: (() -> Unit)?) {
        lib.net.scripts.listener = if (listener != null) Runnable { listener() } else null
    }
    fun bootSources(lib: Library) = lib.net.scripts.boot()

    fun songs(lib: Library): List<SongItem> = lib.snapshotSongs().map { it.toItem() }
    fun findSong(lib: Library, id: String): SongItem? = lib.songs[id]?.toItem()
    private fun SongItem.asSong(): Song = raw as Song
    private fun ParsedImport.asImport(): Sources.Import = raw as Sources.Import

    fun localQueue(lib: Library, song: SongItem): List<SongItem> = lib.localQueue(song.asSong()).map { it.toItem() }
    fun retain(lib: Library, items: Collection<SongItem>) {
        val count = lib.songs.size
        lib.retain(items.map { it.asSong() })
        if (count != lib.songs.size) lib.notifyDataMutated()
    }
    fun forgetSong(lib: Library, song: SongItem) {
        lib.forget(song.asSong())
        lib.notifyDataMutated()
    }

    fun isLiked(lib: Library, id: String): Boolean = lib.prefs.getBoolean("liked:$id", false)
    fun flipLike(lib: Library, song: SongItem): Boolean {
        lib.flipLike(song.asSong())
        lib.notifyDataMutated(song.id)
        val liked = isLiked(lib, song.id)
        LastfmAuth.loveAsync(lib, song, liked)
        if (NeteaseAuth.syncLikeEnabled(lib) && song.isOnline && song.source == "wy" && song.pluginId.isEmpty()) {
            val wyId = wySongId(song)
            if (wyId.isNotEmpty()) {
                lib.network.execute {
                    runCatching { NeteaseAuth.likeSong(lib, wyId, liked) }
                }
            }
        }
        app.splayer.mobile.player.PlaybackHub.refreshExternalUi()
        return liked
    }
    fun wySongId(song: SongItem): String {
        if (!song.isOnline || song.source != "wy" || song.pluginId.isNotEmpty()) return ""
        val rawId = song.asSong().info()?.optString("id", "").orEmpty()
        return if (rawId.matches(Regex("\\d{1,19}"))) rawId else ""
    }
    fun setLikedBatch(lib: Library, songs: List<SongItem>, liked: Boolean): Int {
        if (songs.isEmpty()) return 0
        lib.retain(songs.map { it.asSong() })
        val ed = lib.prefs.edit()
        var changed = 0
        for (s in songs) {
            if (isLiked(lib, s.id) != liked) {
                ed.putBoolean("liked:${s.id}", liked)
                changed++
            }
        }
        ed.apply()
        if (changed > 0) lib.notifyDataMutated()
        return changed
    }
    fun lastPlayed(lib: Library, id: String): Long = lib.prefs.getLong("last:$id", 0L)
    fun setLastPlayed(lib: Library, id: String, ts: Long) {
        lib.prefs.edit().putLong("last:$id", ts).apply()
        lib.notifyDataMutated(id)
    }
    fun clearHistory(lib: Library) {
        val edit = lib.prefs.edit()
        for (s in lib.snapshotSongs()) edit.remove("last:${s.id}")
        edit.apply()
        lib.notifyDataMutated()
    }

    fun markOf(lib: Library, id: String): Int = lib.prefs.getInt("mark:$id", -1)
    fun markedAt(lib: Library, id: String): Long = lib.prefs.getLong("marked:$id", 0L)
    fun setMark(lib: Library, song: SongItem, ms: Int) {
        if (ms >= 0) lib.retain(listOf(song.asSong()))
        lib.mark(song.asSong(), ms)
        lib.notifyDataMutated(song.id)
    }
    fun leadSeconds(lib: Library): Int = lib.prefs.getInt("lead", 0)
    fun setLeadSeconds(lib: Library, sec: Int) {
        lib.prefs.edit().putInt("lead", sec).apply()
    }

    fun lyricSize(lib: Library): Int = lib.prefs.getInt("lyricSize", 22)
    fun setLyricSize(lib: Library, sp: Int) {
        lib.prefs.edit().putInt("lyricSize", sp).apply()
    }
    fun lyricOffset(lib: Library, songId: String): Int = lib.prefs.getInt("offset:$songId", 0)
    fun setLyricOffset(lib: Library, songId: String, ms: Int) {
        lib.prefs.edit().putInt("offset:$songId", ms.coerceIn(-30000, 30000)).apply()
        lib.notifyDataMutated(songId)
    }

    fun folders(lib: Library): List<String> = lib.folders().toList()
    fun addFolder(lib: Library, uri: Uri) = lib.folder(uri)
    fun removeFolder(lib: Library, uriStr: String) {
        val set = lib.folders()
        set.remove(uriStr)
        lib.prefs.edit().putStringSet("roots", set).apply()
    }
    fun refreshFolders(lib: Library) = lib.refresh()
    fun scanFiles(lib: Library, uris: List<Uri>) = lib.scan(uris, false)

    fun documentName(lib: Library, uri: Uri): String = runCatching { lib.name(uri) }.getOrNull().orEmpty()

    fun attachManualLyric(lib: Library, songId: String, uri: Uri, onResult: (String, Boolean) -> Unit) {
        lib.grant(uri)
        lib.io.execute {
            try {
                val lrc = Lrc.read(lib.contentResolver.openInputStream(uri))
                if (lrc.lines.isEmpty()) {
                    val ext = lib.name(uri).substringAfterLast('.', "").lowercase()
                    val message = if (ext == "krc" || ext == "qrc")
                        "无法读取此文件，当前支持带时间的明文 KRC 和 QRC 歌词"
                    else "未读到同步时间，请选择带时间的歌词文件"
                    lib.ui.post { onResult(message, false) }
                    return@execute
                }
                lib.ui.post {
                    val s = lib.songs[songId] ?: return@post
                    if (!LyricSources.manual(lib,songId)) lib.prefs.edit().putString("previousLyric:$songId",s.lyric).apply()
                    s.lyric = uri.toString()
                    lib.prefs.edit().putBoolean("manual:$songId", true).apply()
                    lib.save()
                    lib.notifyDataMutated()
                    lib.notifyUI()
                    onResult("已关联 " + lrc.format + " · " + lrc.rows.size + " 行", true)
                }
            } catch (_: Exception) {
                lib.ui.post { onResult("无法读取该歌词文件", false) }
            }
        }
    }

    // Mixes / playlists
    fun playlistNames(lib: Library): List<Pair<String, Int>> = synchronized(lib.mixes) {
        lib.mixes.names.entries.map { it.key to lib.mixes.songs(it.key).size }
    }
    fun playlistSongs(lib: Library, name: String): List<SongItem> = synchronized(lib.mixes) {
        lib.mixes.songs(name).map { it.toItem() }
    }
    fun hasPlaylist(lib: Library, name: String): Boolean = synchronized(lib.mixes) {
        lib.mixes.names.containsKey(name)
    }
    fun addToPlaylist(lib: Library, name: String, tracks: List<SongItem>): Int {
        val count = synchronized(lib.mixes) {
            lib.mixes.add(name, tracks.map { it.asSong() })
        }
        lib.notifyDataMutated()
        return count
    }
    fun renamePlaylist(lib: Library, oldName: String, newName: String): Boolean {
        val ok = synchronized(lib.mixes) {
            if (newName.isEmpty() || newName.length > 48 || lib.mixes.names.containsKey(newName)) return@synchronized false
            if (!lib.mixes.names.containsKey(oldName)) return@synchronized false
            val updated = lib.mixes.names.entries.associateTo(linkedMapOf()) {
                (if (it.key == oldName) newName else it.key) to it.value
            }
            lib.mixes.ids[newName] = lib.mixes.idFor(oldName)
            lib.mixes.names.clear()
            lib.mixes.names.putAll(updated)
            lib.mixes.persist()
            true
        }
        if (ok) lib.notifyDataMutated()
        return ok
    }
    fun deletePlaylist(lib: Library, name: String) {
        synchronized(lib.mixes) {
            lib.mixes.names.remove(name)
            lib.mixes.persist()
        }
        lib.notifyDataMutated()
    }
    fun orderedLists(lib: Library) = synchronized(lib.mixes) {
        lib.mixes.names.keys.associateBy { lib.mixes.idFor(it) }
    }

    fun reorderPlaylist(lib: Library, name: String?, was: List<String>, next: List<String>): Boolean {
        if (was.size != next.size || next.toSet().size != was.size || next.toSet() != was.toSet()) return false
        synchronized(lib.mixes) {
            if (name == null) {
                val byId = orderedLists(lib)
                if (byId.keys.toList() != was) return false
                val entries = next.map { byId.getValue(it) }.associateWith { lib.mixes.names.getValue(it) }
                lib.mixes.names.clear()
                lib.mixes.names.putAll(entries)
            } else {
                val ids = lib.mixes.names[name] ?: return false
                if (ids != was) return false
                ids.clear()
                ids.addAll(next)
            }
            lib.mixes.persist()
        }
        lib.notifyDataMutated()
        return true
    }

    fun moveSongToTopInPlaylist(lib: Library, name: String, songId: String) {
        synchronized(lib.mixes) {
            val ids = lib.mixes.names[name] ?: return@synchronized
            ids.remove(songId)
            ids.add(0, songId)
            lib.mixes.persist()
        }
        lib.notifyDataMutated()
    }
    fun removeSongFromPlaylist(lib: Library, name: String, songId: String) {
        synchronized(lib.mixes) {
            val ids = lib.mixes.names[name] ?: return@synchronized
            ids.remove(songId)
            lib.mixes.persist()
        }
        lib.notifyDataMutated()
    }
    fun removeSongsFromPlaylist(lib: Library, name: String, songIds: Collection<String>): Int {
        val removed = synchronized(lib.mixes) { lib.mixes.removeAll(name, songIds) }
        if (removed > 0) lib.notifyDataMutated()
        return removed
    }
    fun playlistDescription(lib: Library, name: String): String = synchronized(lib.mixes) {
        lib.mixes.description(name)
    }
    fun setPlaylistDescription(lib: Library, name: String, desc: String) {
        synchronized(lib.mixes) { lib.mixes.setDescription(name, desc) }
        lib.notifyDataMutated()
    }

    // Stats
    // Background readers supply their immutable UI snapshot instead of reading the live song map.
    @JvmOverloads
    fun stats(lib: Library, songs: List<SongItem> = CoreBridge.songs(lib)): List<StatEntry> {
        val prefs = lib.prefs
        return songs.mapNotNull { s ->
            val p = prefs.getInt("plays:${s.id}", 0)
            val l = prefs.getLong("listened:${s.id}", 0L)
            if (p == 0 && l == 0L) null else StatEntry(s, p, l)
        }.sortedByDescending { it.listenedMs }
    }
    fun addPlayCount(lib: Library, songId: String) {
        val k = "plays:$songId"
        lib.prefs.edit().putInt(k, lib.prefs.getInt(k, 0) + 1).apply()
        LibraryStore.request(lib, false, songId)
    }
    fun addListenedMs(lib: Library, songId: String, delta: Long) {
        if (delta <= 0L) return
        val k = "listened:$songId"
        lib.prefs.edit().putLong(k, lib.prefs.getLong(k, 0L) + delta).apply()
        LibraryStore.request(lib, false, songId)
    }
    fun clearStats(lib: Library) {
        val edit = lib.prefs.edit()
        for (s in lib.snapshotSongs()) edit.remove("listened:${s.id}").remove("plays:${s.id}")
        edit.apply()
        lib.notifyDataMutated()
    }

    // Queue persistence compatible with 0.2.x
    fun saveQueue(lib: Library, orderIds: List<String>, queueIds: List<String>) {
        lib.prefs.edit()
            .putString("orderedIds", JSONArray(orderIds).toString())
            .putString("queueIds", JSONArray(queueIds).toString())
            .apply()
    }
    fun readQueue(lib: Library, key: String): List<SongItem> {
        val out = ArrayList<SongItem>()
        val seen = HashSet<String>()
        try {
            val arr = JSONArray(lib.prefs.getString(key, "[]"))
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                val s = lib.songs[id]
                if (s != null && seen.add(id)) out.add(s.toItem())
            }
        } catch (_: Exception) {}
        return out
    }
    fun currentSavedId(lib: Library): String = lib.prefs.getString("current", "") ?: ""
    fun savedPosition(lib: Library): Int = lib.prefs.getInt("position", 0).coerceAtLeast(0)
    fun saveCurrentPosition(lib: Library, songId: String, posMs: Int) {
        lib.prefs.edit().putString("current", songId).putInt("position", posMs.coerceAtLeast(0)).apply()
    }
    fun clearSavedPlayback(lib: Library) {
        lib.prefs.edit().remove("current").remove("position").remove("queueIds").remove("orderedIds").apply()
    }
    fun getBool(lib: Library, key: String, default: Boolean): Boolean = lib.prefs.getBoolean(key, default)
    fun setBool(lib: Library, key: String, value: Boolean) { lib.prefs.edit().putBoolean(key, value).apply() }
    fun getInt(lib: Library, key: String, default: Int): Int = lib.prefs.getInt(key, default)
    fun setInt(lib: Library, key: String, value: Int) { lib.prefs.edit().putInt(key, value).apply() }
    fun getFloat(lib: Library, key: String, default: Float): Float = lib.prefs.getFloat(key, default)
    fun setFloat(lib: Library, key: String, value: Float) { lib.prefs.edit().putFloat(key, value).apply() }
    fun getString(lib: Library, key: String, default: String): String = lib.prefs.getString(key, default) ?: default
    fun setString(lib: Library, key: String, value: String) { lib.prefs.edit().putString(key, value).apply() }
    fun removePref(lib: Library, key: String) { lib.prefs.edit().remove(key).apply() }

    // Online routing & search
    fun choices(lib: Library): List<ChoiceItem> = lib.net.choices().map { ChoiceItem(it.source, it.plugin, it.name) }
    fun publicSongLink(song: SongItem): String? {
        if (!song.isOnline || song.pluginId.isNotEmpty()) return null
        val id = song.asSong().info()?.optString("id") ?: return null
        return when {
            song.source == "wy" && id.matches(Regex("\\d{1,19}")) -> "https://music.163.com/song?id=" + id
            song.source == "tx" && id.matches(Regex("[0-9a-zA-Z]{1,48}")) -> "https://y.qq.com/n/ryqq/songDetail/" + id
            song.source == "kg" && id.matches(Regex("[0-9a-fA-F]{32}")) -> "https://www.kugou.com/song/#hash=" + id
            else -> null
        }
    }

    fun selectedQuality(lib: Library): String = lib.net.quality()
    fun routes(lib: Library, song: SongItem): List<String> {
        val sources = lib.net.route(song.asSong())
        return if (Downloads.completed(lib, song.id)) listOf(Downloads.ROUTE) + sources else sources
    }
    fun qualityRoutes(lib: Library, song: SongItem, desired: String): List<String> =
        lib.net.qualityRoutes(song.asSong(), desired)

    fun qualityStream(lib: Library, song: SongItem, pluginId: String, desired: String): StreamInfo {
        val stream = lib.net.resolve(song.asSong(), pluginId, desired)
        if (stream.trial) throw Net.Issue("所选音质只提供试听")
        return StreamInfo(stream.url, stream.title, HashMap(stream.headers))
    }

    fun resolveStream(lib: Library, song: SongItem, pluginId: String): StreamInfo {
        if (pluginId == Downloads.ROUTE) {
            val file = Downloads.file(lib, song.id)
            if (!file.isFile) throw Net.Issue("离线音频不可用")
            return StreamInfo(Uri.fromFile(file).toString(), "离线下载", emptyMap())
        }
        val st = lib.net.resolve(song.asSong(), pluginId)
        return StreamInfo(st.url, st.title, HashMap(st.headers))
    }

    suspend fun search(lib: Library, choice: ChoiceItem, query: String, page: Int): PageResult = withContext(Dispatchers.IO) {
        val res = lib.net.search(Online.Choice(choice.source, choice.plugin, choice.name), query, page)
        val merged = res.items.map { s -> Song.preferCatalog(lib.songs[s.id], s).toItem() }
        PageResult(merged, res.more, res.note ?: "")
    }

    suspend fun loadPlaylistLink(lib: Library, raw: String): PageResult = withContext(Dispatchers.IO) {
        val cookie = NeteaseAuth.optionalCookie(lib)
        val res = Catalog.playlist(raw, cookie)
        PageResult(res.items.map { s -> (lib.songs[s.id] ?: s).toItem() }, false, res.note ?: "")
    }

    fun wyCharts(): List<BrowseItem> = Catalog.wyCharts().map {
        BrowseItem(it.id, it.title, it.subtitle, it.cover, it.kind, it.platform)
    }

    data class BrowseResults(val items: List<BrowseItem>, val more: Boolean)

    suspend fun searchEntities(platform: String, keyword: String, kind: String, page: Int): BrowseResults = withContext(Dispatchers.IO) {
        val results = PublicCatalog.search(platform, keyword, kind, page)
        BrowseResults(results.map { BrowseItem(it.id, it.title, it.subtitle, it.cover, it.kind, it.platform) }, results.more)
    }

    suspend fun loadDetail(lib: Library, item: BrowseItem, page: Int = 1): PageResult = withContext(Dispatchers.IO) {
        val res = if (item.platform == "wy") {
            when (item.kind) {
                "album" -> Catalog.wyAlbum(item.id)
                "artist" -> Catalog.wyArtist(item.id)
                else -> Catalog.playlist(item.id, NeteaseAuth.optionalCookie(lib))
            }
        } else {
            PublicCatalog.detail(Catalog.BrowseEntry(item.id, item.title, item.subtitle, item.cover, item.kind, item.platform), page)
        }
        PageResult(res.items.map { s -> Song.preferCatalog(lib.songs[s.id], s).toItem() }, res.more, res.note.orEmpty())
    }

    // NetEase opt-in account
    fun hasNeteaseSession(lib: Library) = lib.prefs.contains(NeteaseAuth.PREF_KEY)

    fun neteaseAccount(lib: Library): NeteaseAccountInfo? {
        val acc = NeteaseAuth.current(lib) ?: return null
        return NeteaseAccountInfo(acc.userId, acc.nickname, acc.avatarUrl)
    }

    fun neteaseScrobbleEnabled(lib: Library): Boolean = NeteaseAuth.scrobbleEnabled(lib)
    fun setNeteaseScrobbleEnabled(lib: Library, enabled: Boolean) {
        lib.prefs.edit().putBoolean(NeteaseAuth.PREF_SCROBBLE, enabled).apply()
    }
    fun neteaseSyncLikeEnabled(lib: Library): Boolean = NeteaseAuth.syncLikeEnabled(lib)
    fun setNeteaseSyncLikeEnabled(lib: Library, enabled: Boolean) = NeteaseAuth.setSyncLikeEnabled(lib, enabled)

    suspend fun neteaseLoginCookie(lib: Library, raw: String) {
        val account = withContext(Dispatchers.IO) { NeteaseAuth.verifyWebSession(raw) }
        // A dismissed login cancels the caller before a validated session can be saved.
        NeteaseAuth.saveSession(lib, account)
    }

    fun neteaseLogout(lib: Library) = NeteaseAuth.logout(lib)

    suspend fun neteaseDaily(lib: Library): PageResult = withContext(Dispatchers.IO) {
        val res = NeteaseAuth.dailyRecommend(lib)
        PageResult(res.items.map { s -> (lib.songs[s.id] ?: s).toItem() }, false, res.note ?: "每日推荐")
    }

    suspend fun neteasePersonalFm(lib: Library, owner: String, initial: Boolean = false): PageResult = withContext(Dispatchers.IO) {
        val res = NeteaseAuth.personalFm(lib, owner, initial)
        PageResult(res.items.map { s -> (lib.songs[s.id] ?: s).toItem() }, false, res.note ?: "私人 FM")
    }

    fun neteaseFmTrashAsync(lib: Library, owner: String, song: SongItem, playedSec: Int) {
        val wyId = wySongId(song)
        if (owner.isEmpty() || wyId.isEmpty()) return
        lib.network.execute {
            runCatching { NeteaseAuth.fmTrash(lib, owner, wyId, playedSec) }
        }
    }

    suspend fun neteaseIntelligenceList(lib: Library, seedSongId: String, playlistId: String = "", count: Int = 20): PageResult = withContext(Dispatchers.IO) {
        val res = NeteaseAuth.intelligenceList(lib, seedSongId, playlistId, count)
        PageResult(res.items.map { s -> (lib.songs[s.id] ?: s).toItem() }, false, res.note ?: "心动模式")
    }

    fun fmMode(lib: Library): String = NeteaseAuth.fmMode(lib)
    fun fmSubMode(lib: Library): String = NeteaseAuth.fmSubMode(lib)
    fun setFmMode(lib: Library, mode: String, subMode: String) = NeteaseAuth.setFmMode(lib, mode, subMode)

    suspend fun neteaseUserPlaylists(lib: Library): List<BrowseItem> = withContext(Dispatchers.IO) {
        NeteaseAuth.userPlaylists(lib).map {
            BrowseItem(it.id, it.title, it.subtitle, it.cover, it.kind, it.platform,
                it.editable, it.subscribed, it.specialType, it.description, it.privacy)
        }
    }

    suspend fun neteaseCreatePlaylist(lib: Library, name: String, privacy: Int): BrowseItem = withContext(Dispatchers.IO) {
        val it = NeteaseAuth.createPlaylist(lib, name, privacy)
        BrowseItem(it.id, it.title, it.subtitle, it.cover, it.kind, it.platform,
            it.editable, it.subscribed, it.specialType, it.description, it.privacy)
    }

    suspend fun neteaseDeletePlaylist(lib: Library, playlistId: String) = withContext(Dispatchers.IO) {
        NeteaseAuth.deletePlaylist(lib, playlistId)
    }

    suspend fun neteaseRenamePlaylist(lib: Library, playlistId: String, newName: String) = withContext(Dispatchers.IO) {
        NeteaseAuth.renamePlaylist(lib, playlistId, newName)
    }

    suspend fun neteaseUpdatePlaylistDesc(lib: Library, playlistId: String, desc: String) = withContext(Dispatchers.IO) {
        NeteaseAuth.updatePlaylistDesc(lib, playlistId, desc)
    }

    suspend fun neteaseManipulatePlaylistTracks(lib: Library, op: String, playlistId: String, trackIds: List<String>): String = withContext(Dispatchers.IO) {
        NeteaseAuth.manipulatePlaylistTracks(lib, op, playlistId, trackIds)
    }

    suspend fun neteaseSubscribePlaylist(lib: Library, playlistId: String, subscribe: Boolean) = withContext(Dispatchers.IO) {
        NeteaseAuth.subscribePlaylist(lib, playlistId, subscribe)
    }

    suspend fun neteaseSyncLikesFromCloud(lib: Library): Int = withContext(Dispatchers.IO) {
        val likedPid = NeteaseAuth.likedPlaylistId(lib)
        val acc = NeteaseAuth.current(lib) ?: throw Net.Issue("请先登录网易云账号")
        val page = Catalog.playlist(likedPid, acc.cookieHeader())
        val items = page.items.map { s -> Song.preferCatalog(lib.songs[s.id], s).toItem() }
        setLikedBatch(lib, items, true)
    }

    fun pluginLogs(lib: Library, pluginId: String): List<String> =
        lib.net.scripts.find(pluginId)?.snapshotLogs() ?: emptyList()

    // Self-hosted browsing & scrobbling
    suspend fun browseServer(lib: Library, serverId: String, kind: String): List<BrowseItem> = withContext(Dispatchers.IO) {
        val list = when (kind) {
            "artist" -> lib.net.servers.browseArtists(serverId)
            "album" -> lib.net.servers.browseAlbums(serverId)
            else -> lib.net.servers.browsePlaylists(serverId)
        }
        list.map { BrowseItem(it.id, it.title, it.subtitle, it.cover, it.kind, it.platform) }
    }

    suspend fun browseServerSongs(lib: Library, serverId: String, kind: String, targetId: String): PageResult = withContext(Dispatchers.IO) {
        val res = lib.net.servers.browseSongs(serverId, kind, targetId)
        PageResult(res.items.map { s -> (lib.songs[s.id] ?: s).toItem() }, false, res.note ?: "")
    }

    fun reportScrobbleAsync(lib: Library, song: SongItem, submission: Boolean) {
        lib.network.execute {
            LastfmAuth.report(lib, song, submission)
            if (!song.isOnline) return@execute
            if (song.source.startsWith("server.")) {
                lib.net.servers.scrobble(song.asSong(), submission)
            } else if (submission && song.source == "wy" && song.pluginId.isEmpty()) {
                val id = song.asSong().info()?.optString("id", "") ?: ""
                NeteaseAuth.scrobble(lib, id, (song.durationMs / 1000).coerceAtLeast(30))
            }
        }
    }

    suspend fun loadDirectUrl(lib: Library, url: String): PageResult = withContext(Dispatchers.IO) {
        val res = lib.net.direct(url)
        PageResult(res.items.map { s -> (lib.songs[s.id] ?: s).toItem() }, false, res.note ?: "")
    }

    fun hasComments(lib: Library, song: SongItem): Boolean = Catalog.hasComments(lib.net, song.asSong())

    fun commentProviders(lib: Library, song: SongItem): List<Pair<String, String>> =
        Catalog.commentProviders(lib.net, song.asSong()).map { it[0] to it[1] }

    suspend fun comments(lib: Library, song: SongItem, hot: Boolean, page: Int, provider: String = "auto"): CommentsPage = withContext(Dispatchers.IO) {
        val res = Catalog.comments(lib.net, song.asSong(), hot, page, provider)
        val arr = res.optJSONArray("list")
        val list = ArrayList<CommentItem>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    CommentItem(
                        userName = o.optString("userName", "听众"),
                        text = o.optString("text", ""),
                        likedCount = o.optInt("likedCount", 0),
                        time = o.optLong("time", 0L),
                    ),
                )
            }
        }
        CommentsPage(
            list = list,
            total = res.optInt("total", list.size),
            providerKey = res.optString("providerKey", ""),
            providerName = res.optString("providerName", ""),
        )
    }

    // Artwork & lyrics
    suspend fun loadArtwork(lib: Library, song: SongItem, large: Boolean, fetchOnline: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        if (fetchOnline && song.isOnline && !ScriptExtras.has(lib, song.id, true)) lib.net.getArt(song.asSong(), large)
        if (large) lib.cover(song.asSong()) else lib.thumbnail(song.asSong())
    }

    fun fallbackArtBitmap(song: SongItem, sizePx: Int = 256): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val d = Artwork(if (song.album == "未知专辑" || song.album.isEmpty()) song.title else song.album)
        d.setBounds(0, 0, sizePx, sizePx)
        d.draw(canvas)
        return bmp
    }

    fun fallbackToneColor(song: SongItem): Int {
        val d = Artwork(if (song.album == "未知专辑" || song.album.isEmpty()) song.title else song.album)
        return d.pal[0]
    }

    fun bitmapToJpegBytes(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return out.toByteArray()
    }

    suspend fun loadLyrics(lib: Library, song: SongItem): LyricData? = withContext(Dispatchers.IO) {
        LyricSources.load(lib, song)
    }

    // Plugins / Sources
    private fun Sources.Plugin.toItem(): PluginItem {
        val caps = ArrayList<PluginCapItem>()
        val it = capabilities.keys()
        while (it.hasNext()) {
            val k = it.next()
            val obj = capabilities.optJSONObject(k) ?: continue
            caps.add(
                PluginCapItem(
                    key = k,
                    name = obj.optString("name", k),
                    actions = Servers.jsonList(obj.optJSONArray("actions")),
                    qualities = Servers.jsonList(obj.optJSONArray("qualities")),
                ),
            )
        }
        val opts = options()
        val sets = ArrayList<PluginSettingItem>()
        for (i in 0 until settings.length()) {
            val f = settings.optJSONObject(i) ?: continue
            val k = f.optString("key")
            if (k.isEmpty() || k.length > 128) continue
            val choices = ArrayList<Pair<String, String>>()
            val arr = f.optJSONArray("options")
            if (arr != null) {
                for (j in 0 until arr.length().coerceAtMost(100)) {
                    val o = arr.optJSONObject(j) ?: continue
                    val v = o.optString("value")
                    choices.add(v to o.optString("label", v))
                }
            }
            val def = f.opt("default")
            val cur = if (opts.has(k)) opts.opt(k) else def
            sets.add(
                PluginSettingItem(
                    key = k,
                    type = f.optString("type"),
                    label = f.optString("label", k),
                    description = f.optString("description", ""),
                    placeholder = f.optString("placeholder", ""),
                    defaultValue = def,
                    currentValue = cur,
                    min = f.optDouble("min", -Double.MAX_VALUE),
                    max = f.optDouble("max", Double.MAX_VALUE),
                    options = choices,
                ),
            )
        }
        return PluginItem(
            id = id,
            name = name(),
            author = meta.optString("author", ""),
            version = version(),
            description = meta.optString("description", ""),
            updateUrl = meta.optString("updateUrl", ""),
            updateLink = update,
            newVersion = newVersion,
            updateLog = updateLog,
            active = active,
            network = network(),
            state = state,
            status = status(),
            capabilities = caps,
            settings = sets,
        )
    }

    fun plugins(lib: Library): List<PluginItem> = lib.net.scripts.list.map { it.toItem() }
    fun pluginSupports(lib: Library, id: String, platform: String): Boolean =
        lib.net.scripts.find(id)?.supports(platform, "musicUrl") == true
    fun enablePlugin(lib: Library, id: String) {
        val p = lib.net.scripts.find(id) ?: return
        lib.net.scripts.enable(p)
    }
    fun stopPlugin(lib: Library, id: String) {
        val p = lib.net.scripts.find(id) ?: return
        lib.net.scripts.stop(p)
    }
    fun setPluginNetwork(lib: Library, id: String, allowed: Boolean) {
        val p = lib.net.scripts.find(id) ?: return
        val wasActive = p.active
        if (wasActive) lib.net.scripts.stop(p)
        lib.net.scripts.db.edit().putBoolean("$id#network", allowed).apply()
        if (wasActive) lib.net.scripts.enable(p)
    }
    fun setPluginSetting(lib: Library, id: String, key: String, value: Any) {
        val p = lib.net.scripts.find(id) ?: return
        lib.net.scripts.setting(p, key, value)
    }
    fun movePlugin(lib: Library, id: String, delta: Int) {
        val p = lib.net.scripts.find(id) ?: return
        lib.net.scripts.move(p, delta)
    }
    fun deletePlugin(lib: Library, id: String) {
        val p = lib.net.scripts.find(id) ?: return
        lib.net.scripts.delete(p)
    }

    suspend fun parsePluginUri(lib: Library, uri: Uri): ParsedImport = withContext(Dispatchers.IO) {
        val bytes = Net.read(lib.contentResolver.openInputStream(uri), Sources.MAX)
        val parsed = Sources.parse(bytes)
        val id = parsed.meta.optString("id")
        val old = lib.net.scripts.find(id)
        ParsedImport(id, parsed.meta.optString("name", id), parsed.meta.optString("version", "0.0.0"), old?.name(), parsed)
    }

    suspend fun parsePluginUrl(lib: Library, url: String): ParsedImport = withContext(Dispatchers.IO) {
        val bytes = Net.fetch(url, null, null, 14000, Sources.MAX, false, false).bytes
        val parsed = Sources.parse(bytes)
        val id = parsed.meta.optString("id")
        val old = lib.net.scripts.find(id)
        ParsedImport(id, parsed.meta.optString("name", id), parsed.meta.optString("version", "0.0.0"), old?.name(), parsed)
    }

    fun installPlugin(lib: Library, imp: ParsedImport, onDone: () -> Unit) {
        lib.net.scripts.install(imp.asImport(), Runnable { onDone() })
    }

    suspend fun loadMarket(lib: Library): List<MarketItem> = withContext(Dispatchers.IO) {
        val arr = Net.get(MARKET_URL, null).getJSONArray("plugins")
        val out = ArrayList<MarketItem>()
        for (i in 0 until arr.length().coerceAtMost(120)) {
            val row = arr.optJSONObject(i) ?: continue
            val u = row.optString("updateUrl")
            if (!u.startsWith("https://")) continue
            out.add(
                MarketItem(
                    name = row.optString("name"),
                    version = row.optString("version"),
                    description = row.optString("description"),
                    author = row.optString("author"),
                    updateUrl = u,
                ),
            )
        }
        out
    }

    // Source config backup/restore
    suspend fun exportSourceConfig(lib: Library, uri: Uri) = withContext(Dispatchers.IO) {
        val bytes = SourceConfig.snapshot(lib.net).toString(2).toByteArray(Charsets.UTF_8)
        val out: OutputStream = lib.contentResolver.openOutputStream(uri, "wt")
            ?: throw Net.Issue("无法写入所选位置")
        out.use { it.write(bytes) }
    }

    suspend fun readSourceConfig(lib: Library, uri: Uri): Pair<String, Int> = withContext(Dispatchers.IO) {
        val input: InputStream = lib.contentResolver.openInputStream(uri)
            ?: throw Net.Issue("无法读取所选文件")
        val text = String(Net.read(input, 128 * 1024), Charsets.UTF_8)
        val parsed = SourceConfig.parse(text)
        text to SourceConfig.matching(lib.net, parsed).size
    }

    fun applySourceConfig(lib: Library, jsonText: String) {
        SourceConfig.apply(lib.net, SourceConfig.parse(jsonText))
    }

    // Self-hosted servers
    fun servers(lib: Library): List<ServerItem> = lib.net.servers.list().map {
        ServerItem(it.id, it.kind, it.name, it.base, it.user)
    }

    suspend fun connectServer(
        lib: Library,
        id: String?,
        kind: String,
        name: String,
        url: String,
        user: String,
        password: String,
    ) = withContext(Dispatchers.IO) {
        lib.net.servers.connect(id, kind, name, url, user, password)
    }

    fun removeServer(lib: Library, id: String) {
        val target = lib.net.servers.list().firstOrNull { it.id == id } ?: return
        lib.net.servers.remove(target)
    }

    fun readAssetText(lib: Library, assetName: String): String =
        lib.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }

    // Equalizer wrapper (keeps ToneControls package-private)
    class EqHandle internal constructor(private val tone: ToneControls) {
        fun isOn(): Boolean = tone.on()
        fun attachSession(sessionId: Int): Boolean = tone.attachSession(sessionId)
        fun setBand(band: Short, levelMb: Short) = tone.set(band, levelMb)
        fun reset() {
            val eq = tone.eq ?: return
            val count = eq.numberOfBands.toInt().coerceAtMost(32)
            for (i in 0 until count) tone.set(i.toShort(), 0)
        }
        fun bands(): List<EqBand> {
            val eq = tone.eq ?: return emptyList()
            return try {
                val range = eq.bandLevelRange
                val count = eq.numberOfBands.toInt().coerceAtMost(32)
                (0 until count).map { i ->
                    val b = i.toShort()
                    EqBand(b, eq.getCenterFreq(b) / 1000, eq.getBandLevel(b), range[0], range[1])
                }
            } catch (_: RuntimeException) {
                emptyList()
            }
        }
        fun close() = tone.close()
    }

    fun createEq(lib: Library): EqHandle = EqHandle(ToneControls(lib.prefs))
}
