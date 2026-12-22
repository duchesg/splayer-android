package app.splayer.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.splayer.mobile.Library
import app.splayer.mobile.LyricSources
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import kotlinx.coroutines.*

@Composable
internal fun LyricOrderContent(lib: Library, vm: AppViewModel) {
    var hasFolder by remember { mutableStateOf(lib.getSharedPreferences("local",0).contains(LyricSources.ROOT)) }
    var byFormat by remember { mutableStateOf(false) }
    var sources by remember { mutableStateOf(LyricSources.order(lib,false)) }
    var formats by remember { mutableStateOf(LyricSources.order(lib,true)) }
    var status by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun refresh() {
        scanning=true
        status="正在索引歌词文件…"
        scope.launch {
            try {
                val count=withContext(Dispatchers.IO) { LyricSources.refresh(lib) }
                status="已索引 " + count + " 个歌词文件"
                PlaybackHub.reloadLyrics()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status="文件夹不可用，请重新授权" }
            finally { scanning=false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder!=null) {
            LyricSources.setFolder(lib,folder)
            hasFolder=true
            refresh()
        }
    }
    SheetHeader("歌词来源与格式") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetActionRow(R.drawable.ic_folder_open,"本地歌词库",if (hasFolder) "更换文件夹" else "选择文件夹") {
            if (!scanning) runCatching { picker.launch(null) }.onFailure { status="未找到系统文件选择器" }
        }
        if (hasFolder) Row(Modifier.padding(horizontal=14.dp)) {
            TextButton(onClick={ refresh() },enabled=!scanning) { Text("重新索引") }
            TextButton(onClick={
                LyricSources.setFolder(lib,null)
                hasFolder=false
                status="已断开，保留文件夹中的歌词"
                PlaybackHub.reloadLyrics()
            },enabled=!scanning) { Text("断开文件夹") }
        }
        if (status.isNotBlank()) SheetNote(status)
        SheetNote("按「歌手 - 歌名」或歌名匹配，网易云歌曲也可用歌曲编号命名。手动关联的歌词始终优先。")
        SheetDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            FilterChip(selected=!byFormat,onClick={byFormat=false},label={Text("来源顺序")})
            FilterChip(selected=byFormat,onClick={byFormat=true},label={Text("文件格式")})
        }
        SheetNote(if (byFormat) "同一首歌有多个文件时，从上往下尝试。支持明文歌词。" else "从上往下查找，失败后自动尝试下一项。本地歌曲仅使用本机来源。")
        val order = if (byFormat) formats else sources
        order.forEachIndexed { i,id ->
            val title = LyricSources.labels[id] ?: id.uppercase()
            fun move(target: Int) {
                val updated = order.toMutableList()
                updated.add(target,updated.removeAt(i))
                if (byFormat) formats=updated else sources=updated
                LyricSources.saveOrder(lib,byFormat,updated)
                PlaybackHub.reloadLyrics()
            }
            Row(Modifier.fillMaxWidth().padding(start=22.dp,end=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Text((i+1).toString(),color=MaterialTheme.colorScheme.primary,modifier=Modifier.width(30.dp))
                Text(title,modifier=Modifier.weight(1f))
                IconButton(onClick={move(i-1)},enabled=i>0) { Icon(painterResource(R.drawable.ic_arrow_up),"上移"+title) }
                IconButton(onClick={move(i+1)},enabled=i<order.lastIndex) { Icon(painterResource(R.drawable.ic_arrow_down),"下移"+title) }
            }
        }
        TextButton(modifier=Modifier.padding(horizontal=12.dp),onClick={
            val defaults = if (byFormat) LyricSources.formats else LyricSources.labels.keys.toList()
            if (byFormat) formats=defaults else sources=defaults
            LyricSources.saveOrder(lib,byFormat,defaults)
            PlaybackHub.reloadLyrics()
        }) { Text("恢复当前列表默认顺序") }
    }
}
