package app.splayer.mobile

import android.graphics.Bitmap
import android.util.AtomicFile
import androidx.compose.runtime.mutableIntStateOf
import app.splayer.mobile.CoreBridge.toItem
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Manually selected, offline snapshots. No new playback routes or background matching. */
internal object ScriptExtras {
    data class Provider(val channel: ChoiceItem, val lyric: Boolean, val picture: Boolean, val comments: Boolean)
    data class Match(val song: SongItem, val best: Boolean)
    data class Preview(val json: String?, val lines: List<String>, val bitmap: Bitmap?, val notice: String)
    val artVersion = mutableIntStateOf(0)

    fun eligible(song: SongItem) = song.isOnline && song.source != "direct" && !song.source.startsWith("server.")

    fun providers(lib: Library): List<Provider> = lib.net.choices().mapNotNull { choice ->
        if (choice.plugin.isEmpty()) return@mapNotNull null
        val p = lib.net.scripts.find(choice.plugin) ?: return@mapNotNull null
        if (!p.active || !p.network() || choice.source.startsWith("server.")) return@mapNotNull null
        val lyric = p.supports(choice.source, "musicLyric") && lib.net.option("netLyric", true)
        val picture = p.supports(choice.source, "musicPic") && lib.net.option("netCover", true)
        val comments = p.supports(choice.source, "musicComment")
        if (!lyric && !picture && !comments) return@mapNotNull null
        Provider(ChoiceItem(choice.source, p.id, choice.name), lyric, picture, comments)
    }

    private fun requireActive(lib: Library, provider: Provider) {
        if (provider !in providers(lib)) throw Net.Issue("音源或权限已变化，请重新选择")
    }

    suspend fun search(lib: Library, original: SongItem, provider: Provider, query: String) = withContext(Dispatchers.IO) {
        require(eligible(original))
        requireActive(lib, provider)
        val choice = provider.channel
        val matches = lib.net.search(Online.Choice(choice.source, choice.plugin, choice.name), query, 1)
            .items.distinctBy { it.id }.map { it.toItem() }
        requireActive(lib, provider)
        val candidates = matches.map { LyricMatcher.Candidate(it.source, it.id, it.title, it.artist, it.album, it.durationMs) }
        val best = LyricMatcher.pickBestCandidate(candidates, original.title, original.artist, original.album, original.durationMs)
        matches.map { Match(it, it.id == best?.id) }.sortedByDescending { it.best }
    }

    suspend fun preview(lib: Library, provider: Provider, candidate: SongItem) = withContext(Dispatchers.IO) {
        require(candidate.pluginId == provider.channel.plugin && candidate.source == provider.channel.source)
        requireActive(lib, provider)
        val song = candidate.raw as Song
        val notice = mutableListOf<String>()
        var snapshot: String? = null
        var lines = emptyList<String>()
        if (provider.lyric) {
            val data = runCatching { lib.net.fromSource(song, "musicLyric") }.getOrNull()
            if (data != null) {
                // Persist only the recognised lyric fields, never raw script context, URLs or options.
                val clean = JSONObject()
                for (key in listOf("ttml","awlyric","lys","qrc","krc","yrc","lyric","lrc","content",
                    "ytlrc","tlyric","translation","yromalrc","romalrc","rlyric","romaji")) {
                    Online.part(data, key).takeIf { it.isNotBlank() }?.let { clean.put(key, it) }
                }
                clean.put("label", "脚本 · " + provider.channel.name.take(80))
                val text = clean.toString()
                if (text.toByteArray().size <= 2 * 1024 * 1024) {
                    val parsed = Online.parsedLyrics(clean, clean.getString("label"))
                    if (parsed != null) {
                        snapshot = text
                        lines = parsed.rows.take(4).map { it.text.take(100) }
                    }
                }
            }
            if (snapshot == null) notice.add("未取得可用歌词")
        }
        requireActive(lib, provider)
        val bitmap = if (provider.picture) {
            lib.net.getArt(song, true)
            android.graphics.BitmapFactory.decodeFile(lib.artFile(song.id).path).also {
                if (it == null) notice.add("未取得可用封面")
            }
        } else null
        requireActive(lib, provider)
        Preview(snapshot, lines, bitmap, notice.joinToString(" · "))
    }

    private fun file(lib: Library, id: String, cover: Boolean) =
        File(File(lib.filesDir, "manual-extras"), lib.artFile(id).nameWithoutExtension + if (cover) ".jpg" else ".json")

    @JvmStatic fun artwork(lib: Library, id: String): File = file(lib, id, true)
    fun has(lib: Library, id: String, cover: Boolean) = file(lib, id, cover).isFile
    fun lyrics(lib: Library, id: String): Lrc? = runCatching {
        val source = file(lib, id, false)
        if (!source.isFile || source.length() > 2 * 1024 * 1024) return null
        val data = JSONObject(AtomicFile(source).readFully().toString(Charsets.UTF_8))
        Online.parsedLyrics(data, data.optString("label", "脚本歌词"))
    }.getOrNull()

    private fun write(out: AtomicFile, block: (FileOutputStream) -> Unit) {
        val stream = out.startWrite()
        try {
            block(stream)
            out.finishWrite(stream)
        } catch (e: Exception) {
            out.failWrite(stream)
            throw e
        }
    }

    suspend fun apply(lib: Library, original: SongItem, cover: Boolean, preview: Preview?) {
        require(eligible(original))
        withContext(Dispatchers.IO) {
            val out = AtomicFile(file(lib, original.id, cover))
            when {
                preview == null -> out.delete()
                cover -> write(out) { check(preview.bitmap?.compress(Bitmap.CompressFormat.JPEG, 92, it) == true) }
                LyricSources.manual(lib, original.id) -> throw Net.Issue("请先解除当前手动关联的歌词文件")
                else -> write(out) { it.write(requireNotNull(preview.json).toByteArray()) }
            }
        }
        if (cover) {
            lib.onlineCover(original.raw as Song)
            artVersion.intValue++
        }
        lib.notifyUI()
    }
}
