package app.splayer.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.*
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import kotlinx.coroutines.*

@Composable
internal fun StorageContent(lib: Library, vm: AppViewModel, requestNotify: () -> Unit) {
    val tasks by Downloads.tasks.collectAsState()
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<MediaStorage.Space?>(null) }
    var lyricCache by remember { mutableStateOf<LyricOnline.CacheStats?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var allowScript by remember { mutableStateOf(CoreBridge.getBool(lib, "offline.allowPlugin", false)) }
    var streamCache by remember { mutableStateOf(CoreBridge.getBool(lib, "cache.stream", true)) }
    var cacheCapMb by remember { mutableIntStateOf(MediaStorage.audioCapMb(lib)) }
    var exporting by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(generation, tasks.map { it.state }) {
        stats = withContext(Dispatchers.IO) { MediaStorage.usage(lib) }
        lyricCache = LyricOnline.cacheStats(lib)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id = exporting
        if (uri != null && id.isNotEmpty()) scope.launch {
            saving = true
            message = "正在导出音频…"
            message = try {
                withContext(Dispatchers.IO) {
                    Downloads.file(lib, id).inputStream().use { input ->
                        checkNotNull(lib.contentResolver.openOutputStream(uri, "wt")).use { input.copyTo(it) }
                    }
                }
                "已导出音频"
            } catch (_: Exception) { "导出失败，请检查可用空间和目标位置" }
            saving = false
        }
    }
    fun start(song: SongItem) {
        requestNotify()
        message = Downloads.start(lib, song) ?: ""
    }
    SheetHeader("下载与缓存") { vm.closeSheet() }
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            val offline = stats?.let { MediaStorage.size(it.offline) } ?: "…"
            Text("离线歌曲 · " + tasks.count { it.state == TransferState.Done } + " 首 · " + offline,
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
            if (message.isNotEmpty()) SheetNote(message)
            if (tasks.isEmpty()) SheetNote("打开在线歌曲的更多选项，点「下载到本机」。可保存有权下载的 HTTPS 单曲和自建曲库音频。")
        }
        items(tasks, key = { it.id }) { task ->
            val song = CoreBridge.findSong(lib, task.id)
            val done = task.state == TransferState.Done
            val busy = task.state == TransferState.Running || task.state == TransferState.Waiting
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(song?.title ?: "曲目已移出曲库", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    val progress = if (task.total > 0 && !done) " / " + MediaStorage.size(task.total) else ""
                    Text(task.state.label + " · " + MediaStorage.size(task.bytes) + progress,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (task.error.isNotEmpty()) Text(task.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (busy && task.total > 0) LinearProgressIndicator(progress = { (task.bytes.toFloat()/task.total).coerceIn(0f,1f) })
                    else if (busy) LinearProgressIndicator()
                }
                if (busy) IconButton(onClick = { Downloads.pause(lib, task.id) }) {
                    Icon(painterResource(R.drawable.ic_pause), "暂停下载")
                } else {
                    if (done) {
                        if (song != null) IconButton(onClick = {
                            requestNotify()
                            val offline = tasks.filter { it.state == TransferState.Done }.mapNotNull { CoreBridge.findSong(lib, it.id) }
                            PlaybackHub.open(lib, song, offline)
                            vm.closeSheet()
                            vm.setExpanded(true)
                        }) { Icon(painterResource(R.drawable.ic_play), "播放离线歌曲") }
                        IconButton(enabled = !saving, onClick = {
                            exporting = task.id
                            val name = song?.let { it.artist + " - " + it.title } ?: "SPlayer"
                            val safe = name.map { if (it in "/\\:*?<>|\"" || it.code < 32) '_' else it }.joinToString("").take(72)
                            runCatching { export.launch(safe + "." + task.extension.ifBlank { "audio" }) }
                                .onFailure { message = "未找到系统文件选择器" }
                        }) { Icon(painterResource(R.drawable.ic_save), "导出音频") }
                    } else if (song != null) IconButton(onClick = { start(song) }) {
                        Icon(painterResource(R.drawable.ic_refresh_cw), "继续下载")
                    }
                    IconButton(enabled = !saving, onClick = {
                        vm.openDialog(ActiveDialog.Confirm("移除下载？", "移除本机的下载文件和任务，保留原曲目与书签。", "移除") {
                            Downloads.remove(lib, task.id)
                        })
                    }) { Icon(painterResource(R.drawable.ic_trash_2), "移除下载") }
                }
            }
        }
        item {
            SheetDivider()
            SheetActionRow(R.drawable.ic_puzzle, "允许脚本下载", if (allowScript) "已开启" else "已关闭", selected = allowScript) {
                allowScript = !allowScript
                CoreBridge.setBool(lib, "offline.allowPlugin", allowScript)
            }
            val quality = CoreBridge.getString(lib, "downloadQuality", "")
            SheetActionRow(R.drawable.ic_audio_lines, "脚本下载音质",
                if (quality.isEmpty()) "跟随播放" else CoreBridge.qualityName(quality)) {
                vm.openSheet(ActiveSheet.DownloadQuality)
            }
            SheetNote("只保存你有权下载的歌曲。开启后，已启用且获准联网的音源脚本可用于下载歌曲。仅试听和分段直播不支持下载。")
            SheetDivider()
            SheetActionRow(R.drawable.ic_database, "音频缓存", if (streamCache) (if (cacheCapMb >= 1024) "1 GB" else "${cacheCapMb} MB") else "已关闭", selected = streamCache) {
                streamCache = !streamCache
                CoreBridge.setBool(lib, "cache.stream", streamCache)
            }
            if (streamCache) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MediaStorage.AUDIO_CAP_OPTIONS_MB.forEach { mb ->
                        FilterChip(
                            selected = cacheCapMb == mb,
                            onClick = {
                                cacheCapMb = mb
                                MediaStorage.setAudioCapMb(lib, mb)
                                generation++
                                message = "音频缓存上限已设为 " + (if (mb >= 1024) "1 GB" else "$mb MB")
                            },
                            label = { Text(if (mb >= 1024) "1 GB" else "${mb}M") },
                        )
                    }
                }
            }
            val audio = stats?.let { MediaStorage.size(it.audio) } ?: "…"
            val cover = stats?.let { MediaStorage.size(it.art) } ?: "…"
            SheetNote("临时音频 " + audio + "，在线封面 " + cover + "。封面上限 64 MB，空间不足时优先清理最久未使用的缓存。")
            val lc = lyricCache
            SheetActionRow(
                R.drawable.ic_type,
                "清理歌词缓存",
                if (lc != null) "${lc.entries} 条 · ${MediaStorage.size(lc.bytes)}" else "…",
            ) {
                vm.openDialog(ActiveDialog.Confirm("清理歌词缓存？", "删除已缓存的在线歌词和 TTML，保留手动绑定、本地歌词文件、歌单和书签。", "清理") {
                    scope.launch {
                        LyricOnline.clearCache(lib)
                        generation++
                        message = "已清理歌词缓存"
                        lib.message(message)
                    }
                })
            }
            SheetActionRow(R.drawable.ic_trash_2, "清理临时缓存", destructive = true) {
                vm.openDialog(ActiveDialog.Confirm("清理临时缓存？", "删除临时音频和在线封面，保留本地歌曲、离线下载和书签。", "清理") {
                    scope.launch {
                        message = runCatching { withContext(Dispatchers.IO) { MediaStorage.clear(lib) } }.fold(
                            { "已清理临时缓存" }, { "暂时无法清理，请等待扫描或播放结束" })
                        generation++
                        lib.message(message)
                    }
                })
            }
            SheetNote("曲库存储 · " + lib.storageMode)
        }
    }
}
