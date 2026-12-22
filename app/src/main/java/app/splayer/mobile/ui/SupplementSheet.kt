package app.splayer.mobile.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import app.splayer.mobile.*
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SupplementContent(lib: Library, original: SongItem, vm: AppViewModel) {
    val providers = remember(original.id) { ScriptExtras.providers(lib) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var provider by remember { mutableStateOf<ScriptExtras.Provider?>(null) }
    var query by remember { mutableStateOf(LyricMatcher.buildSearchKeyword(original.title, original.artist).take(120)) }
    var matches by remember { mutableStateOf(emptyList<ScriptExtras.Match>()) }
    var selected by remember { mutableStateOf<SongItem?>(null) }
    var preview by remember { mutableStateOf<ScriptExtras.Preview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var hasLyrics by remember { mutableStateOf(ScriptExtras.has(lib, original.id, false)) }
    var hasCover by remember { mutableStateOf(ScriptExtras.has(lib, original.id, true)) }

    fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = ""
        keyboard?.hide()
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = CoreBridge.netError(e) }
            finally { busy = false }
        }
    }

    fun save(cover: Boolean, snapshot: ScriptExtras.Preview?) = runAction {
        ScriptExtras.apply(lib, original, cover, snapshot)
        if (cover) hasCover = snapshot != null else hasLyrics = snapshot != null
        if (PlaybackHub.state.value.current?.id == original.id) {
            if (cover) PlaybackHub.reloadArtwork() else PlaybackHub.reloadLyrics()
        }
        status = (if (snapshot == null) "已还原" else "已应用") + (if (cover) "封面" else "歌词")
    }

    SheetHeader("用脚本补充信息") { vm.closeSheet() }
    val chosen = provider
    val track = selected
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SheetNote(original.title + " · " + original.artist + "\n点选脚本后会发送搜索词。应用后保存在本机，原播放音源保持不变。")
            if (hasLyrics || hasCover) {
                Row(Modifier.padding(horizontal = 12.dp)) {
                    if (hasLyrics) TextButton(enabled = !busy, onClick = { save(false, null) }) { Text("还原歌词") }
                    if (hasCover) TextButton(enabled = !busy, onClick = { save(true, null) }) { Text("还原封面") }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotBlank()) SheetNote(status)
        }
        if (chosen == null) {
            if (providers.isEmpty()) item {
                SheetNote("暂无可用脚本。请启用支持搜索及歌词、封面或评论的脚本，并允许其联网。")
                SheetActionRow(R.drawable.ic_puzzle, "音源管理") { vm.openSheet(ActiveSheet.Plugins) }
            } else {
                item {
                    OutlinedTextField(query, { query = it.take(120) }, enabled = !busy, singleLine = true,
                        label = { Text("搜索词") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                    SheetNote("点选一个音源开始搜索")
                }
                items(providers) { p ->
                    val actions = listOfNotNull(if (p.lyric) "歌词" else null, if (p.picture) "封面" else null,
                        if (p.comments) "评论" else null)
                    SheetActionRow(R.drawable.ic_puzzle, p.channel.name, actions.joinToString(" · ")) {
                        if (query.isBlank()) status = "请输入搜索词"
                        else runAction {
                            matches = ScriptExtras.search(lib, original, p, query.trim())
                            if (matches.isEmpty()) status = "没有候选，请修改搜索词" else provider = p
                        }
                    }
                }
            }
        } else {
            item {
                TextButton(enabled = !busy, modifier = Modifier.padding(horizontal = 12.dp), onClick = {
                    if (track == null) provider = null else { selected = null; preview = null }
                    status = ""
                }) { Text(if (track == null) "重新选择音源" else "返回候选列表") }
                SheetNote(chosen.channel.name)
            }
            if (track == null) {
                items(matches, key = { it.song.id }) { match ->
                    val candidate = match.song
                    val time = if (candidate.durationMs > 0) " · " + CoreBridge.formatTime(candidate.durationMs) else ""
                    SheetActionRow(if (match.best) R.drawable.ic_circle_check else R.drawable.ic_music_2,
                        candidate.title, (if (match.best) "推荐 · " else "") + candidate.artist + time) {
                        runAction {
                            preview = ScriptExtras.preview(lib, chosen, candidate)
                            selected = candidate
                        }
                    }
                }
            } else item {
                val value = preview
                SheetNote(track.title + " · " + track.artist)
                value?.bitmap?.let { image ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(image.asImageBitmap(), "候选封面", Modifier.size(124.dp))
                        TextButton(enabled = !busy, onClick = { save(true, value) }) { Text("应用此封面") }
                    }
                }
                if (value?.json != null) {
                    SheetNote(value.lines.joinToString("\n"))
                    FilledTonalButton(enabled = !busy, modifier = Modifier.padding(horizontal = 20.dp),
                        onClick = { save(false, value) }) { Text("应用此歌词") }
                }
                if (!value?.notice.isNullOrBlank()) SheetNote(value?.notice.orEmpty())
                if (chosen.comments) SheetActionRow(R.drawable.ic_quote, "查看此版本评论", chosen.channel.name) {
                    if (!busy && chosen in ScriptExtras.providers(lib)) vm.openComments(track, true, 1)
                    else status = "请重新选择可用的音源"
                }
            }
        }
    }
}
