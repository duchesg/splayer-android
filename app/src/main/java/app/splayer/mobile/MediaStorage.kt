package app.splayer.mobile

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.security.MessageDigest
import java.util.Locale

@androidx.annotation.OptIn(UnstableApi::class)
internal object MediaStorage {
    private const val MB = 1024L * 1024
    private const val COVER_CAP = 64L * MB
    const val PREF_AUDIO_CAP_MB = "cache.audioCapMb"
    val AUDIO_CAP_OPTIONS_MB = listOf(128, 256, 512, 1024)
    @Volatile private var audio: SimpleCache? = null
    @Volatile private var localCovers: Set<String> = emptySet()
    @Volatile private var lastSweep = 0L
    private val jpg = Regex("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.jpg")

    fun audioCapMb(lib: Library): Int {
        val raw = lib.prefs.getInt(PREF_AUDIO_CAP_MB, 256)
        return if (raw in AUDIO_CAP_OPTIONS_MB) raw else 256
    }

    fun setAudioCapMb(lib: Library, mb: Int) {
        val chosen = if (mb in AUDIO_CAP_OPTIONS_MB) mb else 256
        lib.prefs.edit().putInt(PREF_AUDIO_CAP_MB, chosen).apply()
        val capBytes = chosen.toLong() * MB
        val store = audio ?: return
        lib.io.execute {
            runCatching {
                if (store.cacheSpace > capBytes) {
                    val entries = store.keys.mapNotNull { key ->
                        val spans = store.getCachedSpans(key)
                        val oldest = spans.minOfOrNull { it.lastTouchTimestamp } ?: Long.MAX_VALUE
                        key to oldest
                    }.sortedBy { it.second }
                    for ((k, _) in entries) {
                        if (store.cacheSpace <= capBytes) break
                        store.removeResource(k)
                    }
                }
            }
        }
    }

    // Called on the library executor, never the UI thread.
    fun prepare(lib: Library) {
        runCatching {
            val store = SimpleCache(File(lib.cacheDir, "streams-v1"),
                LeastRecentlyUsedCacheEvictor(audioCapMb(lib).toLong() * MB), StandaloneDatabaseProvider(lib))
            store.checkInitialization()
            audio = store
        }
    }
    @JvmStatic fun updateLocalCovers(lib: Library) {
        localCovers = lib.snapshotSongs().asSequence().filter { !it.online() }
            .map { lib.artFile(it.id).name }.toSet()
    }
    @JvmStatic fun trimLater(lib: Library) {
        val time = android.os.SystemClock.elapsedRealtime()
        if (lastSweep != 0L && time - lastSweep < 20000L) return
        lastSweep = time
        lib.io.execute { runCatching { trim(lib, false) } }
    }
    private const val HEX = "0123456789abcdef"
    fun key(url: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return buildString(64) {
            for (b in bytes) {
                append(HEX[(b.toInt() ushr 4) and 15])
                append(HEX[b.toInt() and 15])
            }
        }
    }

    fun playback(lib: Library, upstream: DataSource.Factory): DataSource.Factory {
        val cache = audio ?: return upstream
        if (!lib.prefs.getBoolean("cache.stream", true)) return upstream
        return CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory { data -> key(data.uri.toString()) }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
    private fun images(lib: Library): List<File> {
        val protected = localCovers
        return lib.filesDir.listFiles().orEmpty().filter { it.name.matches(jpg) && it.name !in protected && it.isFile }
    }
    @Synchronized private fun trim(lib: Library, all: Boolean) {
        if (lib.scanning || !lib.ready || lib.storageMode == "数据保护") return
        val covers = images(lib)
        var usage = covers.sumOf { it.length() }
        if (!all && usage <= COVER_CAP) return
        for (file in covers.sortedBy { it.lastModified() }) {
            if ((!all && usage <= COVER_CAP) || lib.scanning) break
            val bytes = file.length()
            if (file.name !in localCovers && file.delete()) usage -= bytes
        }
    }
    data class Space(val audio: Long, val art: Long, val offline: Long)
    fun usage(lib: Library): Space = Space(audio?.cacheSpace ?: 0L,
        images(lib).sumOf { it.length() }, File(lib.filesDir,"offline").listFiles().orEmpty().sumOf { it.length() })

    fun clear(lib: Library) {
        check(!lib.scanning && lib.ready)
        val cache = audio
        if (cache != null) for (id in cache.keys.toList()) cache.removeResource(id)
        trim(lib, true)
        lib.clearMemoryCovers()
    }
    fun size(value: Long): String = when {
        value >= MB * 1024 -> String.format(Locale.ROOT, "%.2f GB", value / (1024f * MB))
        value >= MB -> String.format(Locale.ROOT, "%.1f MB", value.toFloat() / MB)
        value >= 1024L -> (value / 1024L).toString() + " KB"
        else -> value.toString() + " B"
    }
}
