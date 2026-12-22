package app.splayer.mobile

import android.content.SharedPreferences
import org.json.JSONObject

/** A library override never writes to the source document. The original follows rescans. */
internal data class LocalTags(val title: String, val artist: String, val album: String,
    val albumArtist: String, val track: Int, val disc: Int) {
    constructor(s: Song) : this(s.title, s.artist, s.album, s.albumArtist, s.trackNo, s.discNo)
    constructor(o: JSONObject) : this(o.getString("title"), o.getString("artist"), o.getString("album"),
        o.getString("albumArtist"), o.getInt("track"), o.getInt("disc"))
    fun valid() = listOf(title, artist, album, albumArtist).all { it.length <= 512 && it.none(Char::isISOControl) } &&
        title.isNotBlank() && artist.isNotBlank() && album.isNotBlank() && track in 0..9999 && disc in 0..9999
    fun json(): JSONObject = JSONObject().put("title", title).put("artist", artist).put("album", album)
        .put("albumArtist", albumArtist).put("track", track).put("disc", disc)
    fun applyTo(s: Song): Song {
        require(!s.online())
        return Song(s.id, s.uri, title, artist, album, s.duration, s.art, s.lyric).also {
            it.albumArtist = albumArtist
            it.trackNo = track
            it.discNo = disc
            it.cueStartMs = s.cueStartMs
        }
    }
}

internal object LibraryTags {
    private fun state(lib: Library, id: String) = lib.prefs.getString("tags:$id", null)?.let {
        runCatching { JSONObject(it) }.getOrNull()
    }
    fun hasEdit(lib: Library, id: String) = lib.prefs.contains("tags:$id")
    fun original(lib: Library, s: Song) = state(lib, s.id)?.optJSONObject("base")?.let { LocalTags(it) } ?: LocalTags(s)

    fun set(edit: SharedPreferences.Editor, song: Song, base: LocalTags, change: LocalTags?) {
        if (change == null || change == base) edit.remove("tags:" + song.id)
        else edit.putString("tags:" + song.id, JSONObject().put("base", base.json()).put("edit", change.json()).toString())
    }
    @JvmStatic fun scanned(lib: Library, song: Song, edit: SharedPreferences.Editor): Song {
        val change = state(lib, song.id)?.optJSONObject("edit")?.let { LocalTags(it) } ?: return song
        set(edit, song, LocalTags(song), change)
        return change.applyTo(song)
    }
    fun update(lib: Library, id: String, change: LocalTags?): Boolean {
        val song = lib.songs[id] ?: return false
        if (song.online() || lib.scanning || !lib.ready || lib.storageMode == "数据保护" || change?.valid() == false) return false
        val base = original(lib, song)
        val edit = lib.prefs.edit()
        set(edit, song, base, change)
        edit.apply()
        lib.songs[id] = (change ?: base).applyTo(song)
        lib.save()
        lib.notifyUI()
        return true
    }
}
