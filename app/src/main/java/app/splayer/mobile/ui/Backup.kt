package app.splayer.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.splayer.mobile.Library
import app.splayer.mobile.LibraryBackup
import app.splayer.mobile.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun BackupContent(lib: Library, vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<LibraryBackup.Preview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun runTask(error: String, block: suspend () -> String) {
        pending = null
        busy = true
        status = ""
        scope.launch {
            try { status = block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = error }
            catch (_: StackOverflowError) { status = "文件结构过于复杂，已停止导入" }
            finally { busy = false }
        }
    }
    val write = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runTask("导出失败，请检查目标位置、可用空间和备份大小。") {
            LibraryBackup.export(lib, uri)
            "已保存曲库备份"
        }
    }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask("读取失败，请选择此应用导出的曲库备份，文件须在 8 MB 以内。") {
            pending = LibraryBackup.preview(lib, uri)
            ""
        }
    }
    fun pick(action: () -> Unit) {
        if (busy) return
        if (!LibraryBackup.ready(lib)) { status = "请等待曲库载入或扫描完成"; return }
        runCatching { action() }.onFailure { status = "未找到文件选择器" }
    }

    SheetHeader("曲库备份与恢复") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetNote("保存本机歌单、喜欢、书签、播放统计、歌词偏移和曲目信息修改。备份为明文 JSON，请妥善保管。")
        SheetNote("不含音频、脚本、登录凭据或服务器配置。换机时请先扫描音乐文件夹，网易云曲目可按编号恢复，其他来源需先添加相同曲目。")
        SheetActionRow(R.drawable.ic_save, "导出曲库备份", "JSON") {
            pick { write.launch("SPlayer-Library-" + android.text.format.DateFormat.format("yyyyMMdd", System.currentTimeMillis()) + ".json") }
        }
        SheetActionRow(R.drawable.ic_folder_open, "选择备份文件", "先预览") {
            pick { read.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp))
        if (status.isNotEmpty()) SheetNote(status)
        pending?.let { preview ->
            SheetDivider()
            SheetNote(preview.summary)
            SheetNote("同名歌单只追加缺少的歌曲。保留较新的书签、较大的播放统计和现有曲目编辑。")
            Button(onClick = {
                status = if (LibraryBackup.merge(lib, preview)) "已合并曲库。" + preview.summary
                    else "曲库已变化，请重新选择备份文件"
                pending = null
            }, enabled = preview.entries.isNotEmpty() || preview.lists.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 48.dp)) { Text("确认合并") }
            TextButton(onClick = { pending = null }, modifier = Modifier.fillMaxWidth()) { Text("取消") }
        }
    }
}
