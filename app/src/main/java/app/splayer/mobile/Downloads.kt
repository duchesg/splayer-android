package app.splayer.mobile

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class TransferState(val label: String) {
    Waiting("等待中"), Running("正在下载"), Paused("已暂停"), Failed("下载失败"), Done("已下载")
}
data class OfflineTask(
    val id: String,
    val state: TransferState,
    val bytes: Long = 0L,
    val total: Long = -1L,
    val error: String = "",
    val extension: String = "",
)

object Downloads {
    private const val KEY = "offline.tasks.v1"
    const val ROUTE = "@offline"
    private val items = MutableStateFlow<List<OfflineTask>>(emptyList())
    val tasks = items.asStateFlow()
    private var loaded = false
    internal fun file(lib: Library, id: String, partial: Boolean = false): File {
        val root = File(lib.filesDir, "offline")
        return File(root, UUID.nameUUIDFromBytes(id.toByteArray()).toString() + if (partial) ".part" else ".media")
    }
    private fun key(id: String) = "offline.validator." + id

    @Synchronized fun init(lib: Library) {
        if (loaded) return
        loaded = true
        val a = runCatching { JSONArray(lib.prefs.getString(KEY, "[]")) }.getOrNull() ?: return
        items.value = (0 until a.length()).mapNotNull { i ->
            val obj = a.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optString("id")
            if (!id.startsWith("online:")) return@mapNotNull null
            val media = file(lib, id)
            val part = file(lib, id, true)
            val state = when {
                media.isFile && media.length() > 0L -> TransferState.Done
                obj.optString("state") == "Failed" -> TransferState.Failed
                else -> TransferState.Paused
            }
            OfflineTask(id, state, if (state == TransferState.Done) media.length() else part.length(),
                obj.optLong("total", -1), obj.optString("error"), obj.optString("ext"))
        }.distinctBy { it.id }
    }

    private fun persist(lib: Library) {
        val json = JSONArray()
        items.value.forEach { task ->
            json.put(JSONObject().put("id", task.id).put("state", task.state.name)
                .put("total", task.total).put("error", task.error).put("ext", task.extension))
        }
        lib.prefs.edit().putString(KEY, json.toString()).apply()
    }
    @Synchronized internal fun set(lib: Library, item: OfflineTask, save: Boolean = true) {
        items.value = if (items.value.none { it.id == item.id }) items.value + item
            else items.value.map { if (it.id == item.id) item else it }
        if (save) persist(lib)
    }
    fun get(id: String) = items.value.firstOrNull { it.id == id }
    fun completed(lib: Library, id: String) =
        get(id)?.state == TransferState.Done && file(lib, id).isFile

    fun needsPlugin(song: SongItem) = song.source != "direct" && !song.source.startsWith("server.")
    fun supports(song: SongItem) = song.isOnline && song.source != "itunes"

    data class BatchResult(val started: Int, val skipped: Int, val blockedByPlugin: Boolean)

    fun startBatch(lib: Library, songs: List<SongItem>): BatchResult {
        var started = 0
        var skipped = 0
        var blockedByPlugin = false
        for (song in songs) {
            if (!supports(song)) {
                skipped++
                continue
            }
            if (needsPlugin(song) && !CoreBridge.getBool(lib, "offline.allowPlugin", false)) {
                blockedByPlugin = true
                skipped++
                continue
            }
            val err = start(lib, song)
            if (err == null) started++ else skipped++
        }
        return BatchResult(started, skipped, blockedByPlugin)
    }

    fun start(lib: Library, song: SongItem): String? {
        if (!supports(song)) return "该来源只提供试听"
        if (needsPlugin(song) && !CoreBridge.getBool(lib, "offline.allowPlugin", false))
            return "请在下载与缓存中确认允许使用脚本下载"
        if (synchronized(locks) { song.id in removing }) return "请稍后重试"
        val prior = get(song.id)
        if (prior?.state == TransferState.Running || prior?.state == TransferState.Waiting) return "任务已在队列中"
        if (completed(lib, song.id)) return "歌曲已下载"
        CoreBridge.retain(lib, listOf(song))
        set(lib, (prior ?: OfflineTask(song.id, TransferState.Waiting)).copy(state = TransferState.Waiting, error = ""))
        return try {
            ContextCompat.startForegroundService(lib, Intent(lib, TransferService::class.java))
            null
        } catch (_: Exception) {
            set(lib, get(song.id)!!.copy(state = TransferState.Paused))
            "请在应用前台重新开始下载"
        }
    }
    fun pause(lib: Library, id: String) {
        val entry = get(id) ?: return
        if (entry.state == TransferState.Running || entry.state == TransferState.Waiting)
            set(lib, entry.copy(state = TransferState.Paused))
    }
    fun remove(lib: Library, id: String) {
        val entry = get(id) ?: return
        if (entry.state in listOf(TransferState.Running, TransferState.Waiting)) return
        // Serialize with the writer. A just-paused transfer may still be closing its socket.
        set(lib, entry.copy(state = TransferState.Paused, error = "正在移除"))
        synchronized(locks) { removing.add(id) }
        io.execute {
            val ok = listOf(file(lib, id),file(lib, id, true)).all { !it.exists() || it.delete() }
            lib.ui.post {
                synchronized(locks) { removing.remove(id) }
                if (ok) {
                    lib.prefs.edit().remove(key(id)).apply()
                    items.value = items.value.filterNot { it.id == id }
                    persist(lib)
                } else set(lib, entry.copy(error = "移除失败，请重试"))
            }
        }
    }
    internal val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    internal val dispatcher = io.asCoroutineDispatcher()
    private val locks = Any()
    private val removing = mutableSetOf<String>()
    private fun validExtension(file: File, song: SongItem): String {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.absolutePath)
            val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes" || duration <= 0L ||
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
                throw Net.Issue("未识别为完整音频")
            if (song.durationMs > 60000 && duration + 10000 < song.durationMs)
                throw Net.Issue("返回的可能是试听片段，未保存")
            return when (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)) {
                "audio/mpeg" -> "mp3"
                "audio/flac" -> "flac"
                "audio/wav", "audio/x-wav" -> "wav"
                "audio/mp4", "video/mp4", "audio/mp4a-latm" -> "m4a"
                "audio/ogg", "application/ogg" -> "ogg"
                "audio/aac" -> "aac"
                else -> "audio"
            }
        } catch (e: Net.Issue) { throw e }
        catch (_: Exception) { throw Net.Issue("未识别为完整音频") }
        finally { reader.release() }
    }

    internal suspend fun transfer(lib: Library, song: SongItem, routes: List<String>, active: OfflineTask,
                                  notify: (Long, Long) -> Unit): String {
        val id = song.id
        val part = file(lib, id, true)
        part.parentFile?.mkdirs()
        var error = "请先启用支持此歌曲的音源脚本"
        val job = currentCoroutineContext().job
        fun stopped() = !job.isActive || get(id)?.state != TransferState.Running ||
            synchronized(locks) { id in removing }
        val quality = lib.net.downloadQuality()
        for (route in routes) {
            if (stopped()) throw CancellationException()
            try {
                if (needsPlugin(song) && (route.isEmpty() || !CoreBridge.getBool(lib, "offline.allowPlugin", false))) continue
                val stream = lib.net.resolve(song.raw as Song, route, quality)
                if (route.isNotEmpty() && !CoreBridge.getBool(lib, "offline.allowPlugin", false)) throw Net.Issue("脚本下载已关闭")
                if (stream.trial) throw Net.Issue("音源仅提供试听片段")
                if (android.net.Uri.parse(stream.url).path.orEmpty().endsWith(".m3u8", true))
                    throw Net.Issue("不支持保存直播或分段播放列表")
                val identity = MediaStorage.key(route + "|" + stream.url)
                val value = lib.prefs.getString(key(id), "").orEmpty()
                val validator = if (value.startsWith(identity + "|")) value.substringAfter('|') else ""
                AudioTransfer.receive(stream, route.isNotEmpty(), part, validator, object : AudioTransfer.Listener {
                    override fun stopped() = !job.isActive || get(id)?.state != TransferState.Running
                    override fun progress(done: Long, total: Long) {
                        lib.ui.post {
                            if (!stopped()) {
                                set(lib, active.copy(bytes = done, total = total), false)
                                notify(done, total)
                            }
                        }
                    }
                    override fun validator(value: String) {
                        lib.prefs.edit().putString(key(id), identity + "|" + value).apply()
                    }
                })
                if (stopped()) throw CancellationException()
                val ext = try { validExtension(part, song) }
                catch (e: Exception) {
                    part.delete()
                    lib.prefs.edit().remove(key(id)).apply()
                    throw e
                }
                if (stopped()) throw CancellationException()
                if (!part.renameTo(file(lib, id))) throw Net.Issue("保存下载文件失败")
                lib.prefs.edit().remove(key(id)).apply()
                return ext
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = CoreBridge.netError(e) }
        }
        throw Net.Issue(error)
    }
}

// One foreground worker, started by an explicit user action. No login or resolved URL in notifications.
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lib get() = application as Library
    private var worker: Job? = null
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null
    private fun card(done: Long, total: Long): Notification {
        val notification = Notification.Builder(this, "splayer_transfers")
            .setContentTitle("SPlayer · 正在下载音乐")
            .setContentText(if (total > 0) MediaStorage.size(done) + " / " + MediaStorage.size(total) else MediaStorage.size(done))
            .setContentIntent(PendingIntent.getActivity(this, 19, Intent(this, MainActivity::class.java)
                .putExtra("openTransfers", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setSmallIcon(R.drawable.ic_download).setOnlyAlertOnce(true).setOngoing(true)
            .setProgress(100, if (total > 0) (done * 100 / total).toInt() else 0, total <= 0)
        return notification.build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel("splayer_transfers", "下载进度", NotificationManager.IMPORTANCE_LOW))
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1099, card(0,-1), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1099, card(0,-1))
        if (worker?.isActive != true) worker = scope.launch {
            while (isActive) {
                val next = Downloads.tasks.value.firstOrNull { it.state == TransferState.Waiting } ?: break
                val active = next.copy(state = TransferState.Running)
                Downloads.set(lib, active)
                try {
                    val song = CoreBridge.findSong(lib, active.id) ?: throw Net.Issue("曲目已移出曲库")
                    val routes = lib.net.route(song.raw as Song, true)
                    val ext = withContext(Downloads.dispatcher) {
                        Downloads.transfer(lib, song, routes, active) { done, total ->
                            notifications.notify(1099, card(done, total))
                        }
                    }
                    val size = Downloads.file(lib, active.id).length()
                    Downloads.set(lib, active.copy(bytes = size, total = size, state = TransferState.Done, extension = ext))
                } catch (e: Exception) {
                    val entry = Downloads.get(active.id)
                    if (isActive && entry?.state == TransferState.Running)
                        Downloads.set(lib, entry.copy(state = TransferState.Failed, error = CoreBridge.netError(e)))
                }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(lastStart)
        }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }
    override fun onDestroy() {
        scope.cancel()
        Downloads.tasks.value.forEach { Downloads.pause(lib, it.id) }
        super.onDestroy()
    }
}
