package app.splayer.mobile.data

import androidx.room.withTransaction
import app.splayer.mobile.LegacyDump

/** Books and playlists are committed together. The revision is never advanced on rollback. */
object LegacyMigrator {
    const val REVISION = "index_revision_v2"
    private const val SIZE = "index_count_v2"

    data class Tables(
        val songs: List<SongEntity>,
        val lists: List<PlaylistEntity>,
        val tracks: List<PlaylistTrackEntity>,
        val marks: List<BookmarkEntity>,
        val stats: List<PlaybackStatEntity>,
    )

    suspend fun read(db: SPlayerDatabase, revision: Long, recovery: Boolean = false): Tables? = db.withTransaction {
        val dao = db.dao()
        // alpha.5 mirrored only some edits. Import the old files once before trusting that mirror.
        if (!recovery && (revision <= 0 || dao.getMeta(REVISION) != revision.toString())) return@withTransaction null
        val songs = dao.songsInOrder()
        if (!recovery) check(dao.getMeta(SIZE) == songs.size.toString())
        if (recovery && songs.isEmpty()) return@withTransaction null
        Tables(songs, dao.getPlaylists(), dao.playlistTracks(), dao.bookmarks(), dao.stats())
    }

    suspend fun replace(db: SPlayerDatabase, revision: Long, dump: LegacyDump, ids: Map<String, String>) {
        val now = System.currentTimeMillis()
        val songs = dump.songs.mapIndexed { i, s ->
            SongEntity(s.id, s.uri, s.title, s.artist, s.album, s.durationMs, s.hasArt, s.lyricUri,
                s.isOnline, s.source, s.pluginId, s.sourceLabel, s.remoteJson, s.id in dump.likedIds,
                dump.lastPlayed[s.id] ?: 0, dump.lyricOffsets[s.id] ?: 0, i.toLong(),
                s.albumArtist, s.discNo, s.trackNo, s.cueStartMs)
        }
        val tracks = mutableListOf<PlaylistTrackEntity>()
        val playlists = dump.mixes.mapIndexed { i, (name, entries) ->
            val id = ids.getValue(name)
            entries.distinct().forEachIndexed { n, song -> tracks.add(PlaylistTrackEntity(id, song, n)) }
            PlaylistEntity(id, name, i, now, now)
        }
        val marks = dump.bookmarks.map { (id, mark) -> BookmarkEntity(id, mark.first, mark.second) }
        val stats = dump.stats.map { (id, stat) -> PlaybackStatEntity(id, stat.first, stat.second, now) }
        db.withTransaction {
            val dao = db.dao()
            dao.replaceSnapshot(songs, playlists, tracks, marks, stats)
            check(dao.songCount() == songs.size && dao.bookmarkCount() == marks.size)
            check(dao.getPlaylists().size == playlists.size && dao.playlistTracks().size == tracks.size)
            dao.putMeta(MigrationMetaEntity(SIZE, songs.size.toString()))
            dao.putMeta(MigrationMetaEntity(REVISION, revision.toString()))
        }
    }

    data class State(
        val id: String, val liked: Boolean, val last: Long, val offset: Int,
        val mark: Int, val markedAt: Long, val plays: Int, val listened: Long,
    )

    suspend fun update(db: SPlayerDatabase, previous: Long, revision: Long, changes: List<State>) {
        db.withTransaction {
            val dao = db.dao()
            check(dao.getMeta(REVISION) == previous.toString())
            for (v in changes) {
                check(dao.setState(v.id, v.liked, v.last, v.offset) == 1)
                if (v.mark < 0) dao.deleteBookmark(v.id)
                else dao.upsertBookmarks(listOf(BookmarkEntity(v.id, v.mark, v.markedAt)))
                if (v.plays == 0 && v.listened == 0L) dao.deleteStat(v.id)
                else dao.upsertStats(listOf(PlaybackStatEntity(v.id, v.plays, v.listened, System.currentTimeMillis())))
            }
            dao.putMeta(MigrationMetaEntity(REVISION, revision.toString()))
        }
    }
}
