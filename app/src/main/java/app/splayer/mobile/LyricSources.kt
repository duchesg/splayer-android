package app.splayer.mobile

import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** No network lookup from local metadata. Read only files selected through the system picker. */
internal object LyricSources {
    val formats = listOf("ttml","lys","qrc","krc","yrc","lrc","ass","srt")
    val labels = linkedMapOf("side" to "同名文件", "repo" to "本地歌词库", "tag" to "内嵌歌词", "net" to "在线歌词")
    const val ROOT = "lyrics.root"
    @Volatile private var catalog: Pair<String, Map<String, List<FileRef>>>? = null
    private data class FileRef(val format: String, val uri: String)

    fun order(lib: Library, byFormat: Boolean): List<String> {
        val choices = if (byFormat) formats else labels.keys.toList()
        val value = lib.prefs.getString(if (byFormat) "lyrics.formats" else "lyrics.order", "").orEmpty()
        return (value.split(',').filter { it in choices } + choices).distinct()
    }
    @JvmStatic fun sidecar(ext: String) = ext in formats
    @JvmStatic fun select(lib: Library, json: String): String {
        val a = JSONArray(json)
        for (format in order(lib, true)) for (i in 0 until a.length()) {
            val row = a.getJSONArray(i)
            if (row.getString(0) == format) return row.getString(1)
        }
        return ""
    }
    fun saveOrder(lib: Library, byFormat: Boolean, value: List<String>) {
        lib.prefs.edit().putString(if (byFormat) "lyrics.formats" else "lyrics.order", value.joinToString(",")).apply()
    }
    fun manual(lib: Library, id: String) = lib.prefs.getBoolean("manual:$id", false)
    fun unpin(lib: Library, id: String) {
        val s = lib.songs[id] ?: return
        val choices = lib.prefs.getString("sidecars:$id", "[]") ?: "[]"
        s.lyric = runCatching { select(lib, choices) }.getOrNull().orEmpty()
            .ifEmpty { lib.prefs.getString("previousLyric:$id", "").orEmpty() }
        lib.prefs.edit().remove("manual:$id").remove("previousLyric:$id").apply()
        lib.save()
        lib.notifyUI()
    }
    fun setFolder(lib: Library, folder: Uri?) {
        if (folder != null) lib.grant(folder)
        lib.prefs.edit().putString(ROOT, folder?.toString()).apply()
        catalog = null
    }

    private fun normalized(value: String) = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    @Synchronized private fun index(lib: Library, root: String): Map<String,List<FileRef>> {
        catalog?.takeIf { it.first == root }?.let { return it.second }
        val result = hashMapOf<String, MutableList<FileRef>>()
        val tree = Uri.parse(root)
        val dirs = ArrayDeque<String>()
        val visited = hashSetOf<String>()
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        dirs.add(DocumentsContract.getTreeDocumentId(tree))
        var count = 0
        while (dirs.isNotEmpty() && visited.size < 512 && count < 20000) {
            if (lib.prefs.getString(ROOT, "") != root) return emptyMap()
            val parent = dirs.removeFirst()
            if (!visited.add(parent)) continue
            val dir = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            lib.contentResolver.query(dir, columns, null, null, null)?.use { c ->
                while (c.moveToNext() && count < 20000) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith('.')) continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (dirs.size < 512) dirs.add(id)
                        continue
                    }
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext !in formats) continue
                    val key = normalized(name.substringBeforeLast('.'))
                    if (key.isEmpty()) continue
                    val path = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    result.getOrPut(key) { arrayListOf() }.add(FileRef(ext,path.toString()))
                    count++
                }
            }
        }
        catalog = root to result
        return result
    }

    fun refresh(lib: Library): Int {
        catalog = null
        val root = lib.prefs.getString(ROOT, "").orEmpty()
        return if (root.isBlank()) 0 else index(lib,root).values.sumOf { it.size }
    }

    private fun candidates(lib: Library, song: SongItem, repo: Boolean): List<String> {
        val files = mutableListOf<FileRef>()
        if (repo) {
            val root = lib.prefs.getString(ROOT, "").orEmpty()
            if (root.isBlank()) return emptyList()
            val all = index(lib, root)
            val names = mutableListOf<String>()
            if (song.source == "wy" && song.pluginId.isEmpty()) {
                val number = (song.raw as Song).info()?.optString("id").orEmpty()
                if (number.matches(Regex("[1-9][0-9]{0,18}"))) names.addAll(listOf("netease"+number, "wy"+number,number))
            }
            names.add(song.artist + song.title)
            names.add(song.title + song.artist)
            if (!song.isOnline && song.cueStartMs < 0)
                names.add(lib.name(Uri.parse(song.uri)).substringBeforeLast('.'))
            names.add(song.title)
            for (key in names.map(::normalized).distinct()) {
                val matches = all[key].orEmpty().groupBy { it.format }
                for (format in order(lib,true)) matches[format]?.singleOrNull()?.let { files.add(it) }
            }
        } else {
            val a = JSONArray(lib.prefs.getString("sidecars:" + song.id,"[]"))
            for (i in 0 until a.length()) {
                val item = a.getJSONArray(i)
                files.add(FileRef(item.getString(0),item.getString(1)))
            }
            val rank = order(lib,true)
            files.sortBy { rank.indexOf(it.format) }
            val fallback = if (manual(lib,song.id)) lib.prefs.getString("previousLyric:" + song.id,"").orEmpty() else song.lyricUri
            if (fallback.isNotEmpty()) files.add(FileRef("",fallback))
        }
        return files.map { it.uri }.distinct()
    }
    private fun file(lib: Library, uri: String, label: String): Lrc? = runCatching {
        Lrc.read(lib.contentResolver.openInputStream(Uri.parse(uri))).also { it.source=label }
    }.getOrNull()

    suspend fun load(lib: Library, song: SongItem): LyricData? {
        fun result(value: Lrc?, whole: Boolean): LyricData? {
            val raw = value ?: return null
            val parsed = if (whole) raw.clip(song.cueStartMs,song.durationMs) else raw
            if (parsed.rows.isEmpty()) return null
            val isClipped = whole && song.cueStartMs >= 0 && song.durationMs > 0
            return LyricData(
                rows = parsed.rows,
                source = parsed.source,
                format = parsed.format,
                wordTimed = parsed.wordTimed,
                rawContent = if (isClipped) "" else parsed.rawText,
                rawFormat = parsed.format,
            )
        }
        // Keep user-pinned local lyric file strictly preserved unless explicitly unpinned/replaced.
        if (manual(lib,song.id) && song.lyricUri.isNotEmpty()) {
            result(file(lib,song.lyricUri,"手动关联"),false)?.let { return it }
        }
        if (song.isOnline) result(ScriptExtras.lyrics(lib, song.id), false)?.let { return it }
        // Check user-confirmed online manual match (survives cache clears; never auto-queries unbound local tracks).
        LyricOnline.loadManual(lib, song)?.let { return it }
        for (kind in order(lib,false)) {
            currentCoroutineContext().ensureActive()
            val label = labels.getValue(kind)
            when (kind) {
                "side", "repo" -> {
                    val paths = runCatching { candidates(lib,song,kind=="repo") }.getOrNull().orEmpty()
                    for (uri in paths) {
                        currentCoroutineContext().ensureActive()
                        result(file(lib,uri,label),kind=="side")?.let { return it }
                    }
                }
                "tag" -> if (!song.isOnline) {
                    val tag = runCatching {
                        EmbeddedLyrics.read(lib.contentResolver.openInputStream(Uri.parse(song.uri)))?.also { it.source=label }
                    }.getOrNull()
                    result(tag,true)?.let { return it }
                }
                "net" -> if (song.isOnline) {
                    LyricOnline.loadOnlineCached(lib, song)?.let { return it }
                }
            }
        }
        return null
    }
}
