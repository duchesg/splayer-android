package app.splayer.mobile

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Separate from settings export. No raw URIs, account state, arbitrary song JSON or script config. */
internal object LibraryBackup {
    private const val TYPE = "splayer-android-library"
    private const val LIMIT = 8 * 1024 * 1024
    private val hash = Regex("[0-9a-f]{64}")
    private val wyId = Regex("[1-9][0-9]{0,18}")

    private fun fingerprint(lib: Library, song: Song): String {
        if (song.online()) return ""
        val base = LibraryTags.original(lib, song)
        val tuple = JSONArray().put(base.title).put(base.artist).put(base.album)
            .put(song.duration).put(song.cueStartMs)
        return MediaStorage.key(tuple.toString())
    }

    fun ready(lib: Library) = lib.ready && !lib.scanning && lib.storageMode != "数据保护"

    suspend fun export(lib: Library, uri: Uri) {
        check(ready(lib))
        val data = CoreBridge.dumpLegacy(lib)
        withContext(Dispatchers.IO) {
            val keys = data.songs.associate { it.id to MediaStorage.key(it.id) }
            require(keys.size <= 30000 && data.mixes.size <= 2000)
            val songs = JSONArray()
            for (s in data.songs) {
                val song = s.raw as Song
                val id = s.id
                val row = JSONObject().put("key", keys.getValue(id))
                if (!s.isOnline) {
                    row.put("local", fingerprint(lib, song))
                    if (LibraryTags.hasEdit(lib, id)) row.put("tags", LocalTags(song).json())
                } else if (s.source == "wy" && s.pluginId.isEmpty()) {
                    val number = song.info()?.optString("id").orEmpty()
                    if (number.matches(wyId) && s.title.isNotBlank()) {
                        row.put("wy", number).put("name", s.title.take(512)).put("artist", s.artist.take(512))
                            .put("album", s.album.take(512)).put("duration", s.durationMs)
                    }
                }
                if (id in data.likedIds) row.put("liked", true)
                data.lastPlayed[id]?.let { row.put("last", it) }
                data.lyricOffsets[id]?.let { row.put("offset", it) }
                data.bookmarks[id]?.let { row.put("mark", it.first).put("marked", it.second) }
                data.stats[id]?.let { row.put("plays", it.first).put("listened", it.second) }
                songs.put(row)
            }
            val lists = JSONArray()
            var entries = 0
            for ((name, ids) in data.mixes) {
                val refs = ids.mapNotNull { keys[it] }.distinct()
                entries += refs.size
                require(entries <= 100000 && name.isNotBlank() && name.length <= 512)
                lists.put(JSONObject().put("name", name).put("keys", JSONArray(refs)))
            }
            val bytes = JSONObject().put("type", TYPE).put("version", 1).put("exportedAt", System.currentTimeMillis())
                .put("songs", songs).put("playlists", lists).toString().toByteArray()
            require(bytes.size <= LIMIT)
            checkNotNull(lib.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        }
    }

    data class Entry(val id: String, val row: JSONObject, val added: Song?, val tags: LocalTags?)
    data class Preview(val entries: List<Entry>, val lists: Map<String, List<String>>, val skipped: Int,
                       val skippedLists: Int, val before: List<Song>) {
        val summary: String get() {
            val wy = entries.count { it.added != null }
            val marks = entries.count { it.row.has("mark") }
            return "匹配 " + (entries.size - wy) + " 首，新增网易云曲目 " + wy + " 首，可合并 " +
                lists.size + " 个歌单和 " + marks + " 个书签。跳过未匹配的 " + skipped + " 首和 " + skippedLists + " 个歌单。"
        }
    }

    private fun fromWy(row: JSONObject, key: String): Song? {
        val number = row.optString("wy")
        if (!number.matches(wyId)) return null
        val info = JSONObject().put("id", number).put("name", row.getString("name").take(512))
            .put("singer", row.optString("artist").take(512)).put("album", row.optString("album").take(512))
            .put("durationMs", row.optInt("duration").coerceAtLeast(0))
        val song = Song.online("wy", "", "网易云", info)
        require(MediaStorage.key(song.id) == key)
        return song
    }

    suspend fun preview(lib: Library, uri: Uri): Preview {
        check(ready(lib))
        val existing = lib.snapshotSongs()
        return withContext(Dispatchers.IO) {
            val bytes = Net.read(lib.contentResolver.openInputStream(uri), LIMIT)
            val obj = JSONObject(String(bytes, Charsets.UTF_8))
            require(obj.getString("type") == TYPE && obj.getInt("version") == 1)
            val rows = obj.getJSONArray("songs")
            val mixes = obj.getJSONArray("playlists")
            require(rows.length() <= 30000 && mixes.length() <= 2000)
            val exact = existing.associateBy { MediaStorage.key(it.id) }
            val local = existing.filterNot { it.online() }.groupBy { fingerprint(lib, it) }
            val records = linkedMapOf<String, JSONObject>()
            val counts = hashMapOf<String, Int>()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val key = row.getString("key")
                require(key.matches(hash) && records.put(key, row) == null)
                if (row.has("local")) {
                    val sig = row.getString("local")
                    require(sig.matches(hash))
                    counts[sig] = (counts[sig] ?: 0) + 1
                }
            }
            val entries = linkedMapOf<String, Entry>()
            val reserved = records.keys.mapNotNullTo(hashSetOf()) { exact[it]?.id }
            for ((key, row) in records) {
                val sig = row.optString("local", "")
                val match = exact[key] ?: local[sig]?.singleOrNull()?.takeIf {
                    counts[sig] == 1 && it.id !in reserved
                }
                val add = if (match == null) fromWy(row, key) else null
                val song = match ?: add ?: continue
                val tags = row.optJSONObject("tags")?.let { LocalTags(it) }
                require(tags == null || (!song.online() && tags.valid()))
                entries[key] = Entry(song.id, row, add, tags)
            }
            val lists = linkedMapOf<String, List<String>>()
            var refs = 0
            val names = mutableSetOf<String>()
            for (i in 0 until mixes.length()) {
                val playlist = mixes.getJSONObject(i)
                val name = playlist.getString("name").trim()
                val keys = playlist.getJSONArray("keys")
                refs += keys.length()
                require(refs <= 100000 && name.length in 1..512 && names.add(name))
                val ids = List(keys.length()) { index ->
                    val key = keys.getString(index)
                    require(key in records)
                    entries[key]?.id
                }.filterNotNull().distinct()
                if (ids.isNotEmpty() || keys.length() == 0) lists[name] = ids
            }
            Preview(entries.values.toList(), lists, records.size - entries.size, mixes.length() - lists.size, existing)
        }
    }

    // Apply against the live preferences, so listening during preview cannot roll back newer state.
    fun merge(lib: Library, plan: Preview): Boolean {
        if (!ready(lib) || lib.snapshotSongs() != plan.before) return false
        val p = lib.prefs
        val edit = p.edit()
        val now = System.currentTimeMillis()
        for ((id, row, added, tags) in plan.entries) {
            val s = lib.songs[id] ?: added ?: continue
            lib.songs[id] = s
            if (tags != null && !LibraryTags.hasEdit(lib, id)) {
                LibraryTags.set(edit, s, LocalTags(s), tags)
                lib.songs[id] = tags.applyTo(s)
            }
            if (row.optBoolean("liked")) edit.putBoolean("liked:$id", true)
            val whenMarked = row.optLong("marked").coerceIn(0L, now)
            val mark = row.optInt("mark", -1)
            if (mark >= 0 && (s.duration <= 0 || mark < s.duration) &&
                (lib.mark(s) < 0 || whenMarked > lib.markedAt(s))) {
                edit.putInt("mark:$id", mark).putLong("marked:$id", whenMarked)
            }
            val offset = row.optInt("offset")
            if (offset in -30000..30000 && offset != 0 && CoreBridge.lyricOffset(lib, id) == 0)
                edit.putInt("offset:$id", offset)
            val last = row.optLong("last").coerceIn(0L, now)
            if (last > lib.last(s)) edit.putLong("last:$id", last)
            val plays = row.optInt("plays")
            val listened = row.optLong("listened")
            if (plays in 1..100000000 && plays > p.getInt("plays:$id", 0)) edit.putInt("plays:$id", plays)
            if (listened in 1L..now && listened > p.getLong("listened:$id", 0L)) edit.putLong("listened:$id", listened)
        }
        edit.apply()
        synchronized(lib.mixes) {
            for ((name, ids) in plan.lists) {
                val old = lib.mixes.names.getOrPut(name) { arrayListOf() }
                val seen = old.toHashSet()
                for (id in ids) if (seen.add(id)) old.add(id)
            }
            lib.mixes.persist()
        }
        lib.save()
        lib.notifyUI()
        return true
    }
}
