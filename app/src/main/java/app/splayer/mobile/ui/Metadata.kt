package app.splayer.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.splayer.mobile.*

@Composable
internal fun MetadataContent(lib: Library, vm: AppViewModel, song: SongItem) {
    var title by rememberSaveable(song.id) { mutableStateOf(song.title) }
    var artist by rememberSaveable(song.id) { mutableStateOf(song.artist) }
    var album by rememberSaveable(song.id) { mutableStateOf(song.album) }
    var owner by rememberSaveable(song.id) { mutableStateOf(song.albumArtist) }
    var track by rememberSaveable(song.id) { mutableStateOf(song.trackNo.takeIf { it > 0 }?.toString().orEmpty()) }
    var disc by rememberSaveable(song.id) { mutableStateOf(song.discNo.takeIf { it > 0 }?.toString().orEmpty()) }
    val focus = LocalFocusManager.current
    val change = LocalTags(title.trim(), artist.trim().ifEmpty { "未知歌手" }, album.trim().ifEmpty { "未知专辑" },
        owner.trim(), track.toIntOrNull() ?: 0, disc.toIntOrNull() ?: 0)
    fun save(tags: LocalTags?) {
        focus.clearFocus()
        if (LibraryTags.update(lib, song.id, tags)) {
            lib.message(if (tags == null) "已恢复扫描信息" else "曲目信息已保存")
            vm.closeSheet()
        } else lib.message("曲库正忙，请稍后再试")
    }
    SheetHeader("编辑曲目信息") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("只在本机曲库中修改。重新扫描后会保留编辑，原音频和 CUE 文件保持不变。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TagField("歌名", title) { title = it }
        TagField("歌手", artist) { artist = it }
        TagField("专辑", album) { album = it }
        TagField("专辑歌手", owner) { owner = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TagField("音轨号", track, Modifier.weight(1f), true) { track = it }
            TagField("碟号", disc, Modifier.weight(1f), true) { disc = it }
        }
        if (!change.valid()) Text("请填写歌名，每个文本字段最多 512 个字符。", color = MaterialTheme.colorScheme.error)
        Button(onClick = { save(change) }, enabled = change.valid(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("保存曲目信息")
        }
        if (LibraryTags.hasEdit(lib, song.id)) TextButton(onClick = {
            vm.openDialog(ActiveDialog.Confirm("恢复扫描信息？", "清除此曲的本机修改，恢复最近一次扫描到的信息。", "恢复") { save(null) })
        }, modifier = Modifier.fillMaxWidth()) { Text("恢复扫描信息") }
    }
}

@Composable
private fun TagField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(),
                     number: Boolean = false, onValue: (String) -> Unit) {
    OutlinedTextField(value, {
        if (number) { if (it.length <= 4 && it.all { c -> c in '0'..'9' }) onValue(it) }
        else if (it.length <= 512 || it.length < value.length) onValue(it)
    }, modifier = modifier, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text))
}
