package app.splayer.mobile.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface SPlayerDao {
    @Query("SELECT * FROM songs ORDER BY addedAt, id")
    suspend fun songsInOrder(): List<SongEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId, position")
    suspend fun playlistTracks(): List<PlaylistTrackEntity>

    @Query("SELECT * FROM bookmarks")
    suspend fun bookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM playback_stats")
    suspend fun stats(): List<PlaybackStatEntity>

    @Query("UPDATE songs SET liked=:liked, lastPlayedAt=:last, lyricOffsetMs=:offset WHERE id=:id")
    suspend fun setState(id: String, liked: Boolean, last: Long, offset: Int): Int

    @Query("DELETE FROM bookmarks WHERE songId=:id")
    suspend fun deleteBookmark(id: String)

    @Query("DELETE FROM playback_stats WHERE songId=:id")
    suspend fun deleteStat(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongs(items: List<SongEntity>)

    @Query("SELECT COUNT(*) FROM songs")
    suspend fun songCount(): Int

    @Query("DELETE FROM songs")
    suspend fun clearSongs()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(items: List<PlaylistEntity>)

    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getPlaylists(): List<PlaylistEntity>

    @Query("DELETE FROM playlists")
    suspend fun clearPlaylists()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistTracks(items: List<PlaylistTrackEntity>)

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearPlaylistTracks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmarks(items: List<BookmarkEntity>)

    @Query("SELECT COUNT(*) FROM bookmarks")
    suspend fun bookmarkCount(): Int

    @Query("DELETE FROM bookmarks")
    suspend fun clearBookmarks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStats(items: List<PlaybackStatEntity>)

    @Query("DELETE FROM playback_stats")
    suspend fun clearStats()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(entry: MigrationMetaEntity)

    @Query("SELECT value FROM migration_meta WHERE `key` = :key LIMIT 1")
    suspend fun getMeta(key: String): String?

    @Query("SELECT * FROM lyric_cache WHERE platform = :platform AND platformId = :platformId LIMIT 1")
    suspend fun getLyricCache(platform: String, platformId: String): LyricCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLyricCache(entry: LyricCacheEntity)

    @Query("DELETE FROM lyric_cache")
    suspend fun clearLyricCache()

    @Query("SELECT COUNT(*) FROM lyric_cache")
    suspend fun lyricCacheCount(): Int

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(dataJson AS BLOB))), 0) FROM lyric_cache")
    suspend fun lyricCacheBytes(): Long

    @Query("SELECT * FROM lyric_ttml_cache WHERE platform = :platform AND id = :id LIMIT 1")
    suspend fun getTtmlCache(platform: String, id: String): LyricTtmlCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putTtmlCache(entry: LyricTtmlCacheEntity)

    @Query("DELETE FROM lyric_ttml_cache")
    suspend fun clearTtmlCache()

    @Query("SELECT COUNT(*) FROM lyric_ttml_cache")
    suspend fun ttmlCacheCount(): Int

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(COALESCE(content, '') AS BLOB))), 0) FROM lyric_ttml_cache")
    suspend fun ttmlCacheBytes(): Long

    @Query("SELECT * FROM lyric_manual_match WHERE trackKey = :trackKey LIMIT 1")
    suspend fun getManualMatch(trackKey: String): LyricManualMatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putManualMatch(entry: LyricManualMatchEntity)

    @Query("DELETE FROM lyric_manual_match WHERE trackKey = :trackKey")
    suspend fun deleteManualMatch(trackKey: String)

    @Transaction
    suspend fun replaceSnapshot(
        songs: List<SongEntity>,
        playlists: List<PlaylistEntity>,
        tracks: List<PlaylistTrackEntity>,
        bookmarks: List<BookmarkEntity>,
        stats: List<PlaybackStatEntity>,
    ) {
        clearSongs()
        clearPlaylists()
        clearPlaylistTracks()
        clearBookmarks()
        clearStats()
        if (songs.isNotEmpty()) upsertSongs(songs)
        if (playlists.isNotEmpty()) upsertPlaylists(playlists)
        if (tracks.isNotEmpty()) upsertPlaylistTracks(tracks)
        if (bookmarks.isNotEmpty()) upsertBookmarks(bookmarks)
        if (stats.isNotEmpty()) upsertStats(stats)
    }
}
