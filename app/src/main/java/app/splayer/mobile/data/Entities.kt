package app.splayer.mobile.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Int,
    val hasArt: Boolean,
    val lyricUri: String,
    val isOnline: Boolean,
    val source: String,
    val pluginId: String,
    val sourceLabel: String,
    val remoteJson: String?,
    val liked: Boolean,
    val lastPlayedAt: Long,
    val lyricOffsetMs: Int,
    val addedAt: Long,
    @androidx.room.ColumnInfo(defaultValue = "''") val albumArtist: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0") val discNo: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "0") val trackNo: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "-1") val cueStartMs: Int = -1,
)

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["name"], unique = true)],
)
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index(value = ["playlistId", "position"])],
)
data class PlaylistTrackEntity(
    val playlistId: String,
    val songId: String,
    val position: Int,
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val songId: String,
    val positionMs: Int,
    val markedAt: Long,
)

@Entity(tableName = "playback_stats")
data class PlaybackStatEntity(
    @PrimaryKey val songId: String,
    val playCount: Int,
    val listenedMs: Long,
    val updatedAt: Long,
)

@Entity(tableName = "migration_meta")
data class MigrationMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(
    tableName = "lyric_cache",
    primaryKeys = ["platform", "platformId"],
)
data class LyricCacheEntity(
    val platform: String,
    val platformId: String,
    val dataJson: String,
    val fetchedAt: Long,
)

@Entity(
    tableName = "lyric_ttml_cache",
    primaryKeys = ["platform", "id"],
)
data class LyricTtmlCacheEntity(
    val platform: String,
    val id: String,
    val content: String?,
    val fetchedAt: Long,
)

@Entity(tableName = "lyric_manual_match")
data class LyricManualMatchEntity(
    @PrimaryKey val trackKey: String,
    val platform: String,
    val platformId: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationMs: Int,
    val pickedAt: Long,
)
