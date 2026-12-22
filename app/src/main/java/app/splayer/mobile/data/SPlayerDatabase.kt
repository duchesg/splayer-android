package app.splayer.mobile.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        BookmarkEntity::class,
        PlaybackStatEntity::class,
        MigrationMetaEntity::class,
        LyricCacheEntity::class,
        LyricTtmlCacheEntity::class,
        LyricManualMatchEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class SPlayerDatabase : RoomDatabase() {
    abstract fun dao(): SPlayerDao

    companion object {
        val migration1to2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN albumArtist TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE songs ADD COLUMN discNo INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE songs ADD COLUMN trackNo INTEGER NOT NULL DEFAULT 0")
            }
        }

        val migration2to3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN cueStartMs INTEGER NOT NULL DEFAULT -1")
            }
        }

        val migration3to4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS lyric_cache (platform TEXT NOT NULL, platformId TEXT NOT NULL, dataJson TEXT NOT NULL, fetchedAt INTEGER NOT NULL, PRIMARY KEY(platform, platformId))")
                db.execSQL("CREATE TABLE IF NOT EXISTS lyric_ttml_cache (platform TEXT NOT NULL, id TEXT NOT NULL, content TEXT, fetchedAt INTEGER NOT NULL, PRIMARY KEY(platform, id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS lyric_manual_match (trackKey TEXT NOT NULL, platform TEXT NOT NULL, platformId TEXT NOT NULL, name TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, durationMs INTEGER NOT NULL, pickedAt INTEGER NOT NULL, PRIMARY KEY(trackKey))")
            }
        }

        @Volatile
        private var instance: SPlayerDatabase? = null

        fun get(context: Context): SPlayerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SPlayerDatabase::class.java,
                    "splayer_next.db",
                ).addMigrations(migration1to2, migration2to3, migration3to4).build().also { instance = it }
            }
        }
    }
}
