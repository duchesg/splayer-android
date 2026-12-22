package app.splayer.mobile

import android.util.Log
import app.splayer.mobile.data.LegacyMigrator
import app.splayer.mobile.data.SPlayerDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException

/** Main-thread changes are captured before going to the same serial writer as folder scans. */
internal object LibraryStore {
    private const val REV = "library.revision.v2"
    private var revision = 0L
    private var posted = false
    private var pendingFull = false
    private var pendingFile = false
    private val changes = linkedSetOf<String>()
    @Volatile private var needsRebuild = false
    @Volatile private var needsBackup = false

    private fun decode(t: LegacyMigrator.Tables) = t.songs.map { row ->
        Song(row.id, row.uri, row.title, row.artist, row.album, row.durationMs, row.hasArt, row.lyricUri).apply {
            albumArtist = row.albumArtist
            discNo = row.discNo
            trackNo = row.trackNo
            cueStartMs = row.cueStartMs
            remote = row.remoteJson?.let { JSONObject(it) }
            check(online() == row.isOnline)
        }
    }

    private fun restoreState(lib: Library, t: LegacyMigrator.Tables) {
        val byList = t.tracks.groupBy { it.playlistId }
        val marks = t.marks.associateBy { it.songId }
        val stats = t.stats.associateBy { it.songId }
        val prefs = lib.prefs
        val edit = prefs.edit()
        // Preferences are a synchronous lookup cache and backward-compatible recovery copy.
        fun updateInt(key: String, value: Int, absent: Int = 0) {
            if (prefs.getInt(key, absent) != value) edit.putInt(key, value)
        }
        fun updateLong(key: String, value: Long) {
            if (prefs.getLong(key, 0L) != value) edit.putLong(key, value)
        }
        for (s in t.songs) {
            val id = s.id
            if (prefs.getBoolean("liked:$id", false) != s.liked) edit.putBoolean("liked:$id", s.liked)
            updateLong("last:$id", s.lastPlayedAt)
            updateInt("offset:$id", s.lyricOffsetMs)
            updateInt("mark:$id", marks[id]?.positionMs ?: -1, -1)
            updateLong("marked:$id", marks[id]?.markedAt ?: 0L)
            updateInt("plays:$id", stats[id]?.playCount ?: 0)
            updateLong("listened:$id", stats[id]?.listenedMs ?: 0L)
        }
        edit.apply()
        synchronized(lib.mixes) {
            lib.mixes.names.clear()
            lib.mixes.ids.clear()
            t.lists.forEach { list ->
                lib.mixes.ids[list.name] = list.id
                lib.mixes.names[list.name] = byList[list.id].orEmpty().mapTo(arrayListOf()) { it.songId }
            }
        }
    }

    @JvmStatic fun open(lib: Library) {
        val rev = lib.prefs.getLong(REV, 0L)
        val room = runCatching {
            val db = SPlayerDatabase.get(lib)
            runBlocking { LegacyMigrator.read(db, rev) }?.let { it to decode(it) }
        }.getOrNull()
        val songs = room?.second ?: try {
            val json = JSONArray(String(lib.file.readFully(), Charsets.UTF_8))
            List(json.length()) { Song(json.getJSONObject(it)) }
        } catch (e: Exception) {
            val rescued = runCatching {
                runBlocking { LegacyMigrator.read(SPlayerDatabase.get(lib), rev, true) }?.let { decode(it) }
            }.getOrNull()
            if (rescued == null && (e !is FileNotFoundException || rev > 0L)) {
                lib.message("无法读取曲库，已保留原数据，请检查存储后重启")
                lib.storageMode = "数据保护"
            }
            rescued.orEmpty()
        }
        lib.ui.post {
            revision = rev
            if (room != null) restoreState(lib, room.first)
            for (song in songs) lib.songs[song.id] = song
            Downloads.init(lib)
            MediaStorage.updateLocalCovers(lib)
            lib.ready = true
            lib.io.execute {
                MediaStorage.prepare(lib)
                MediaStorage.trimLater(lib)
            }
            if (lib.storageMode != "数据保护") {
                lib.storageMode = if (room == null) "迁移中" else "Room"
                if (room == null) request(lib, true)
            }
            lib.notifyUI()
        }
    }

    @JvmStatic @JvmOverloads fun request(lib: Library, writeFile: Boolean, id: String? = null) {
        if (!lib.ready || lib.storageMode == "数据保护") return
        if (id == null) pendingFull = true else changes.add(id)
        pendingFile = pendingFile || writeFile
        if (posted) return
        posted = true
        val previous = revision
        revision++
        val rev = revision
        // An interrupted or failed write cannot make an older database look current.
        lib.prefs.edit().putLong(REV, rev).apply()
        lib.ui.post {
            val full = pendingFull || needsRebuild || needsBackup
            val file = pendingFile || needsBackup
            val dump = if (full) CoreBridge.dumpLegacy(lib) else null
            val ids = dump?.mixes?.associate { it.first to lib.mixes.idFor(it.first) }.orEmpty()
            val delta = if (full) emptyList() else changes.mapNotNull { id ->
                val s = lib.songs[id] ?: return@mapNotNull null
                LegacyMigrator.State(id, lib.liked(s), lib.last(s), CoreBridge.lyricOffset(lib, id),
                    lib.mark(s), lib.markedAt(s), lib.prefs.getInt("plays:$id", 0), lib.prefs.getLong("listened:$id", 0L))
            }
            posted = false
            pendingFile = false
            pendingFull = false
            changes.clear()
            lib.io.execute {
                if (file && dump != null) {
                    needsBackup = !runCatching {
                        val data = JSONArray()
                        dump.songs.forEach { data.put((it.raw as Song).json().put("lyric", it.lyricUri)) }
                        val stream = lib.file.startWrite()
                        try {
                            stream.write(data.toString().toByteArray())
                            lib.file.finishWrite(stream)
                        } catch (e: Exception) {
                            lib.file.failWrite(stream)
                            throw e
                        }
                    }.isSuccess
                }
                try {
                    val db = SPlayerDatabase.get(lib)
                    runBlocking {
                        if (dump == null) LegacyMigrator.update(db, previous, rev, delta)
                        else LegacyMigrator.replace(db, rev, dump, ids)
                    }
                    needsRebuild = false
                    lib.storageMode = if (needsBackup) "Room · 副本待更新" else "Room"
                    if (needsBackup) lib.message("曲库已保存，兼容副本写入失败，请检查空间")
                } catch (e: Exception) {
                    if (!needsRebuild) lib.message(if (needsBackup) "曲库保存失败，请检查存储空间" else "数据库暂不可用，已切换到兼容曲库")
                    Log.w("LibraryStore", "Room write failed: " + e.javaClass.simpleName)
                    needsRebuild = true
                    lib.storageMode = "兼容曲库"
                }
            }
        }
    }
}
