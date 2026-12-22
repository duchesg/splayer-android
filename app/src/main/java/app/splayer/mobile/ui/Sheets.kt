package app.splayer.mobile.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.BrowseItem
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.EqPresets
import app.splayer.mobile.player.NORM_AUTO
import app.splayer.mobile.player.NORM_OFF
import app.splayer.mobile.player.NORM_REPLAYGAIN
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHost(
    lib: Library,
    ui: AppUiState,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
    onPickFolder: () -> Unit,
    onPickFiles: () -> Unit,
    onPickScripts: () -> Unit,
    onPickLyrics: (SongItem) -> Unit,
    onExportProfile: () -> Unit,
    onImportProfile: () -> Unit,
    onRequestNotify: () -> Unit,
) {
    val sheet = ui.sheet
    if (sheet == ActiveSheet.None) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp

    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = {
            if (sheet is ActiveSheet.BrowseList && sheet.detail != null) {
                vm.returnToResults(sheet)
                scope.launch { sheetState.show() }
            } else vm.closeSheet()
        },
        sheetState = sheetState,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.statusBarsPadding(),
    ) {
        // M3 wraps the dragHandle slot in a tooltip. Keep dragging on the sheet itself.
        Box(
            modifier = Modifier.align(Alignment.CenterHorizontally)
                .size(width = 64.dp, height = 40.dp)
                .clickable { vm.closeSheet() }
                .semantics {
                    contentDescription = "关闭面板"
                    dismiss { vm.closeSheet(); true }
                },
            contentAlignment = Alignment.Center,
        ) {
            Spacer(Modifier.size(34.dp, 4.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = .65f), RoundedCornerShape(2.dp)))
        }
        // Only animate a change of panel, never a search result or a live progress update.
        val panel = sheet.javaClass
        val reveal = remember(panel) { Animatable(0f) }
        LaunchedEffect(panel) { reveal.animateTo(1f, tween(180)) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = reveal.value
                    translationY = (1f - reveal.value) * 10.dp.toPx()
                }
                .heightIn(max = maxSheetHeight)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            when (sheet) {
                ActiveSheet.None -> Unit
                ActiveSheet.Settings -> SettingsSheetContent(lib, ui, playback, vm)
                ActiveSheet.Theme -> ThemeSheetContent(ui, vm)
                ActiveSheet.OnlineSettings -> OnlineSettingsContent(lib, ui, vm)
                ActiveSheet.Quality -> QualitySheetContent(ui, vm)
                is ActiveSheet.PlaybackHelp -> PlaybackHelpContent(sheet.song, ui, playback, vm)
                ActiveSheet.PerPlatform -> PerPlatformContent(lib, ui, vm)
                is ActiveSheet.PlatformPicker -> PlatformPickerContent(lib, sheet.platform, ui, vm)
                ActiveSheet.Region -> RegionSheetContent(ui, vm)
                ActiveSheet.ProfileBackup -> ProfileBackupContent(vm, onExportProfile, onImportProfile)
                ActiveSheet.Plugins -> PluginsSheetContent(ui, vm, onPickScripts)
                is ActiveSheet.PluginDetail -> PluginDetailContent(lib, sheet.pluginId, ui, vm)
                is ActiveSheet.PluginParams -> PluginParamsContent(lib, sheet.pluginId, ui, vm)
                is ActiveSheet.PluginLogs -> PluginLogsContent(lib, sheet.pluginId, vm)
                ActiveSheet.Market -> MarketSheetContent(ui, vm)
                ActiveSheet.Servers -> ServersSheetContent(lib, ui, vm)
                ActiveSheet.NeteaseAccount -> NeteaseAccountContent(lib, ui, vm, onRequestNotify)
                is ActiveSheet.BrowseList -> BrowseListContent(sheet, vm, lib, playback.current?.id, onRequestNotify)
                ActiveSheet.Channel -> ChannelSheetContent(ui, vm)
                ActiveSheet.OpenLink -> OpenLinkContent(vm)
                ActiveSheet.Imports -> ImportsContent(ui, lib, onPickFolder, onPickFiles, vm)
                ActiveSheet.LyricOrder -> LyricOrderContent(lib, vm)
                ActiveSheet.Storage -> StorageContent(lib, vm, onRequestNotify)
                ActiveSheet.DownloadQuality -> DownloadQualityContent(lib, vm)
                is ActiveSheet.EditTags -> MetadataContent(lib, vm, sheet.song)
                ActiveSheet.Backup -> BackupContent(lib, vm)
                ActiveSheet.Folders -> FoldersContent(lib, ui, onPickFolder, vm)
                ActiveSheet.Sort -> SortContent(ui, vm)
                ActiveSheet.Playlists -> PlaylistsContent(lib, ui, vm)
                is ActiveSheet.EditPlaylist -> EditPlaylistContent(lib, sheet.name, playback, vm)
                is ActiveSheet.AddToPlaylist -> AddToPlaylistContent(lib, sheet.tracks, ui, vm)
                is ActiveSheet.Arrange -> ArrangeContent(lib, sheet, ui, playback, vm)
                ActiveSheet.Queue -> QueueContent(lib, playback, vm, onRequestNotify)
                is ActiveSheet.Supplements -> SupplementContent(lib, sheet.song, vm)
                is ActiveSheet.SongOptions -> SongOptionsContent(lib, sheet.song, sheet.cloudPlaylist, sheet.browseParent, ui, playback, vm, onPickLyrics, onRequestNotify)
                is ActiveSheet.Bookmark -> BookmarkContent(lib, sheet.song, playback, vm, onRequestNotify)
                ActiveSheet.PreRoll -> PreRollContent(ui, vm)
                ActiveSheet.Loop -> LoopContent(playback, vm)
                ActiveSheet.Speed -> SpeedContent(playback, vm)
                ActiveSheet.Sleep -> SleepContent(playback, vm)
                is ActiveSheet.LyricPrefs -> LyricPrefsContent(lib, sheet.song, ui, vm, onPickLyrics)
                is ActiveSheet.LyricMatch -> LyricMatchContent(lib, sheet.song, playback, vm)
                is ActiveSheet.LyricExport -> LyricExportContent(lib, sheet.song, playback, vm)
                is ActiveSheet.CopyLyrics -> CopyLyricsContent(lib, sheet.song, playback, vm)
                ActiveSheet.AudioInfo -> AudioInfoContent(playback, vm)
                ActiveSheet.PlayerTools -> PlayerToolsContent(playback, ui, vm)
                ActiveSheet.DeviceAdapt -> DeviceAdaptContent(lib, ui, vm)
                ActiveSheet.FmMode -> FmModeContent(lib, vm, onRequestNotify)
                ActiveSheet.Lastfm -> LastfmContent(lib, ui, vm)
                ActiveSheet.UpdateCheck -> UpdateCheckContent(vm)
                ActiveSheet.Equalizer -> EqualizerContent(playback, vm)
                ActiveSheet.AudioEngine -> AudioEngineContent(lib, ui, playback, vm)
                ActiveSheet.Stats -> StatsContent(lib, vm)
                ActiveSheet.Help -> HelpContent(vm)
                ActiveSheet.About -> AboutContent(vm)
                is ActiveSheet.License -> LicenseContent(lib, sheet.asset, sheet.title, vm)
                is ActiveSheet.Comments -> CommentsContent(lib, sheet, vm)
            }
        }
    }
}

@Composable
private fun ScrollBody(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        content()
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    SheetSectionHeader(title)
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(vertical = 2.dp),
    ) { content() }
}

@Composable
private fun SettingsSheetContent(lib: Library, ui: AppUiState, playback: PlaybackSnapshot, vm: AppViewModel) {
    val themeNames = listOf("跟随系统", "浅色", "深色")
    SheetHeader("设置") { vm.closeSheet() }
    ScrollBody {
        SettingsSection("音源与网络") {
            SheetActionRow(R.drawable.ic_puzzle, "音源管理", "${ui.plugins.size} 个") { vm.openSheet(ActiveSheet.Plugins) }
            SheetActionRow(R.drawable.ic_globe, "在线音源设置", CoreBridge.qualityName(ui.quality)) { vm.openSheet(ActiveSheet.OnlineSettings) }
            SheetActionRow(R.drawable.ic_server, "自建曲库", "${ui.servers.size} 个") { vm.openSheet(ActiveSheet.Servers) }
            SheetActionRow(R.drawable.ic_radio, "Last.fm 记录", if (app.splayer.mobile.LastfmAuth.current(lib) != null) "已连接" else null) { vm.openSheet(ActiveSheet.Lastfm) }
        }
        SettingsSection("曲库与存储") {
            SheetActionRow(R.drawable.ic_list_music, "我的歌单", "${ui.playlistNames.size} 个") { vm.openSheet(ActiveSheet.Playlists) }
            SheetActionRow(R.drawable.ic_folders, "音乐文件夹", "${ui.folders.size} 个") { vm.openSheet(ActiveSheet.Folders) }
            SheetActionRow(R.drawable.ic_download, "下载与缓存") { vm.openSheet(ActiveSheet.Storage) }
            SheetActionRow(R.drawable.ic_save, "曲库备份与恢复", "歌单和书签") { vm.openSheet(ActiveSheet.Backup) }
            SheetActionRow(R.drawable.ic_chart_no_axes_column, "听歌统计") { vm.openSheet(ActiveSheet.Stats) }
        }
        SettingsSection("外观与播放") {
            SheetActionRow(R.drawable.ic_sun, "外观与主题", themeNames.getOrElse(ui.themeMode) { "跟随系统" }) { vm.openSheet(ActiveSheet.Theme) }
            SheetActionRow(R.drawable.ic_smartphone, "系统与设备适配") { vm.openSheet(ActiveSheet.DeviceAdapt) }
            SheetActionRow(R.drawable.ic_type, "歌词设置") { vm.openSheet(ActiveSheet.LyricPrefs(playback.current)) }
            SheetActionRow(R.drawable.ic_audio_lines, "播放与音效引擎", if (playback.crossfadeSec > 0) "交叉 ${playback.crossfadeSec}s" else if (playback.gaplessEnabled) "无缝" else null) { vm.openSheet(ActiveSheet.AudioEngine) }
            SheetActionRow(R.drawable.ic_audio_waveform, "10 段均衡器", if (playback.eqEnabled) (EqPresets.byId(playback.eqPresetId)?.label ?: "自定义") else "已关闭") { vm.openSheet(ActiveSheet.Equalizer) }
            SheetActionRow(R.drawable.ic_bookmark, "跳回书签时提前", "${ui.leadSeconds} 秒") { vm.openSheet(ActiveSheet.PreRoll) }
            if (playback.current != null) SheetActionRow(R.drawable.ic_timer, "定时暂停") { vm.openSheet(ActiveSheet.Sleep) }
        }
        SettingsSection("其他") {
            SheetActionRow(R.drawable.ic_circle_help, "手势与使用方法") { vm.openSheet(ActiveSheet.Help) }
            SheetActionRow(R.drawable.ic_refresh_cw, "检查更新") { vm.openSheet(ActiveSheet.UpdateCheck) }
            SheetActionRow(R.drawable.ic_info, "关于 SPlayer Next", "0.5.1") { vm.openSheet(ActiveSheet.About) }
        }
    }
}

@Composable
private fun ThemeSheetContent(ui: AppUiState, vm: AppViewModel) {
    val modes = listOf(
        Triple(0, R.drawable.ic_smartphone, "跟随系统"),
        Triple(1, R.drawable.ic_sun, "浅色"),
        Triple(2, R.drawable.ic_moon, "深色"),
    )
    SheetHeader("外观与主题") { vm.openSheet(ActiveSheet.Settings) }
    ScrollBody {
        modes.forEach { (id, icon, label) ->
            SheetActionRow(icon, label, selected = ui.themeMode == id) { vm.setThemeMode(id) }
        }
        SheetDivider()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SheetActionRow(
                if (ui.dynamicColor) R.drawable.ic_circle_check else R.drawable.ic_settings_2,
                "Material You 动态取色",
                if (ui.dynamicColor) "已开启" else "已关闭",
                selected = ui.dynamicColor,
            ) { vm.setDynamicColor(!ui.dynamicColor) }
        }
        SheetActionRow(
            if (ui.amoledBlack) R.drawable.ic_circle_check else R.drawable.ic_moon,
            "AMOLED 纯黑背景",
            if (ui.amoledBlack) "已开启" else "已关闭",
            selected = ui.amoledBlack,
        ) { vm.setAmoledBlack(!ui.amoledBlack) }
        SheetNote("动态取色使用系统壁纸主题色（Android 12+）。关闭后使用 SPlayer 默认绯红 MD3 色板。")
    }
}

@Composable
internal fun OptionToggleRow(lib: Library, revision: Int, label: String, key: String, default: Boolean, vm: AppViewModel) {
    val on = remember(revision, key) { CoreBridge.getBool(lib, key, default) }
    SheetActionRow(
        if (on) R.drawable.ic_circle_check else R.drawable.ic_settings_2,
        label,
        if (on) "已开启" else "已关闭",
        selected = on,
    ) { vm.toggleOnlineOption(key, default) }
}

@Composable
private fun OnlineSettingsContent(lib: Library, ui: AppUiState, vm: AppViewModel) {
    SheetHeader("在线音源设置") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(R.drawable.ic_puzzle, "音源管理", "${ui.plugins.size} 个") { vm.openSheet(ActiveSheet.Plugins) }
        SheetActionRow(R.drawable.ic_user_round, "网易云账号与云歌单", CoreBridge.neteaseAccount(lib)?.nickname ?: "未登录") { vm.openSheet(ActiveSheet.NeteaseAccount) }
        SheetActionRow(R.drawable.ic_server, "自建曲库", "${ui.servers.size} 个") { vm.openSheet(ActiveSheet.Servers) }
        SheetActionRow(R.drawable.ic_audio_lines, "脚本首选音质", CoreBridge.qualityName(ui.quality)) { vm.openSheet(ActiveSheet.Quality) }
        SheetActionRow(R.drawable.ic_list_ordered, "各平台首选脚本") { vm.openSheet(ActiveSheet.PerPlatform) }
        SheetActionRow(R.drawable.ic_save, "备份与恢复音源设置") { vm.openSheet(ActiveSheet.ProfileBackup) }
        SheetActionRow(R.drawable.ic_cloud, "试听地区", ui.itunesCountry) { vm.openSheet(ActiveSheet.Region) }
        SheetDivider()
        OptionToggleRow(lib, ui.dataVersion, "优先使用脚本播放", "pluginsFirst", false, vm)
        OptionToggleRow(lib, ui.dataVersion, "允许网易云公开音频", "nativeSource", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "允许 QQ 音乐和酷狗公开音频", "catalogAudio", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "失败后尝试下一个音源", "fallback", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "允许选择较低音质", "qualityDown", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "加载在线封面", "netCover", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "加载在线歌词", "netLyric", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "优先使用脚本逐字歌词", "preferPluginLyric", false, vm)
        OptionToggleRow(lib, ui.dataVersion, "显示歌词翻译", "translate", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "显示歌词音译", "romanize", false, vm)
        SheetNote("公开音频以平台实际提供的音质为准。独立曲库始终使用所属脚本。")
    }
}

@Composable
private fun DownloadQualityContent(lib: Library, vm: AppViewModel) {
    val selected = CoreBridge.getString(lib, "downloadQuality", "")
    fun choose(code: String) {
        CoreBridge.setString(lib, "downloadQuality", code)
        vm.openSheet(ActiveSheet.Storage)
    }
    SheetHeader("脚本下载音质") { vm.openSheet(ActiveSheet.Storage) }
    ScrollBody {
        SheetNote("新开始或继续的下载将采用所选音质。脚本不支持时沿用音源设置中的降级规则。已下载的歌曲保持原样。")
        SheetActionRow(R.drawable.ic_music_2, "跟随播放音质", CoreBridge.qualityName(CoreBridge.selectedQuality(lib)),
            selected = selected.isEmpty()) { choose("") }
        CoreBridge.QUALITIES.forEachIndexed { idx, code ->
            SheetActionRow(if (selected == code) R.drawable.ic_circle_check else R.drawable.ic_audio_lines,
                CoreBridge.QUALITY_NAMES[idx], CoreBridge.QUALITY_DETAILS[idx], selected = selected == code) { choose(code) }
        }
    }
}

@Composable
private fun PlaybackHelpContent(song: SongItem, ui: AppUiState, playback: PlaybackSnapshot, vm: AppViewModel) {
    val context = LocalContext.current
    val link = CoreBridge.publicSongLink(song)
    SheetHeader("播放选项") { vm.closeSheet() }
    ScrollBody {
        SheetNote(song.title + " · " + song.artist)
        if (playback.current?.id == song.id && playback.failure.isNotEmpty()) {
            SheetNote(playback.failure)
            SheetActionRow(R.drawable.ic_refresh_cw, "重试原曲", song.sourceLabel) {
                vm.closeSheet()
                PlaybackHub.reloadCurrent(true)
            }
        }
        if (link != null) {
            SheetActionRow(R.drawable.ic_link, "在平台查看原曲", song.sourceLabel) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    .onFailure { vm.showMessage("未找到可打开链接的应用") }
            }
        }
        SheetDivider()
        SheetNote("点选曲库搜索同名歌曲，歌手或版本可能不同。")
        ui.choices.filter { it.plugin.isEmpty() && it.source in setOf("tx", "kg", "wy", "itunes") }
            .sortedByDescending { it.source == song.source }
            .forEach { choice ->
                SheetActionRow(R.drawable.ic_search, "搜索其他版本", choice.name) {
                    vm.setOnlineQuery(song.title)
                    vm.chooseChannel(choice, autoSearch = true)
                }
            }
        SheetActionRow(R.drawable.ic_settings_2, "在线音源设置") { vm.openSheet(ActiveSheet.OnlineSettings) }
    }
}

@Composable
private fun QualitySheetContent(ui: AppUiState, vm: AppViewModel) {
    SheetHeader("首选播放音质") { vm.closeSheet() }
    ScrollBody {
        SheetNote("切换在线音质会保留进度和暂停状态。音质由脚本报告，离线文件不受影响。")
        SheetActionRow(R.drawable.ic_puzzle, "各平台首选脚本") { vm.openSheet(ActiveSheet.PerPlatform) }
        CoreBridge.QUALITIES.forEachIndexed { idx, code ->
            val on = ui.quality == code
            SheetActionRow(
                if (on) R.drawable.ic_circle_check else R.drawable.ic_audio_lines,
                CoreBridge.QUALITY_NAMES[idx],
                CoreBridge.QUALITY_DETAILS[idx],
                selected = on,
            ) {
                vm.setQuality(code)
                vm.closeSheet()
            }
        }
    }
}

@Composable
private fun PerPlatformContent(lib: Library, ui: AppUiState, vm: AppViewModel) {
    SheetHeader("各平台首选脚本") { vm.openSheet(ActiveSheet.OnlineSettings) }
    ScrollBody {
        CoreBridge.PLATFORMS.forEach { code ->
            val id = CoreBridge.getString(lib, "priority.$code", "")
            val name = ui.plugins.firstOrNull { it.id == id }?.name
            SheetActionRow(R.drawable.ic_music_2, CoreBridge.platformLabel(code), name ?: "跟随排序", selected = name != null) {
                vm.openSheet(ActiveSheet.PlatformPicker(code))
            }
        }
        SheetNote("停用的首选脚本会被自动跳过。")
    }
}

@Composable
private fun PlatformPickerContent(lib: Library, platform: String, ui: AppUiState, vm: AppViewModel) {
    val key = "priority.$platform"
    val curId = CoreBridge.getString(lib, key, "")
    SheetHeader("${CoreBridge.platformLabel(platform)} · 首选脚本") { vm.openSheet(ActiveSheet.PerPlatform) }
    ScrollBody {
        SheetActionRow(R.drawable.ic_list_ordered, "跟随音源排序", selected = curId.isEmpty()) {
            CoreBridge.removePref(lib, key)
            vm.openSheet(ActiveSheet.PerPlatform)
        }
        ui.plugins.filter { CoreBridge.pluginSupports(lib, it.id, platform) }.forEach { p ->
            SheetActionRow(R.drawable.ic_puzzle, p.name, if (p.active) "已启用" else "已停用", selected = curId == p.id) {
                CoreBridge.setString(lib, key, p.id)
                vm.openSheet(ActiveSheet.PerPlatform)
            }
        }
    }
}

@Composable
private fun RegionSheetContent(ui: AppUiState, vm: AppViewModel) {
    SheetHeader("Apple 试听地区") { vm.openSheet(ActiveSheet.OnlineSettings) }
    ScrollBody {
        CoreBridge.REGIONS.forEach { region ->
            SheetActionRow(R.drawable.ic_globe, region, if (ui.itunesCountry == region) "当前" else null, selected = ui.itunesCountry == region) {
                vm.setRegion(region)
                vm.openSheet(ActiveSheet.OnlineSettings)
            }
        }
    }
}

@Composable
private fun ProfileBackupContent(vm: AppViewModel, onExport: () -> Unit, onImport: () -> Unit) {
    SheetHeader("备份与恢复音源设置") { vm.openSheet(ActiveSheet.OnlineSettings) }
    ScrollBody {
        SheetActionRow(R.drawable.ic_save, "导出设置文件") { vm.closeSheet(); onExport() }
        SheetActionRow(R.drawable.ic_folder_open, "从文件恢复") { vm.closeSheet(); onImport() }
        SheetNote("保存播放和下载音质、平台偏好、脚本标识及顺序、试听地区、封面和歌词开关。不包含脚本内容、参数、联网授权、启用状态或服务器账号。")
    }
}

@Composable
private fun PluginsSheetContent(ui: AppUiState, vm: AppViewModel, onPickScripts: () -> Unit) {
    SheetHeader("音源管理") { vm.closeSheet() }
    ScrollBody {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(onClick = { vm.closeSheet(); onPickScripts() }, modifier = Modifier.weight(1f)) {
                Icon(painterResource(R.drawable.ic_file_code), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("本地导入")
            }
            FilledTonalButton(onClick = {
                vm.closeSheet()
                vm.openDialog(ActiveDialog.TextPrompt("从 HTTPS 导入脚本", "https://", "", "继续", isUrl = true) { u ->
                    if (!u.startsWith("https://")) vm.showMessage("请填写以 https:// 开头的地址")
                    else vm.importPluginUrl(u)
                })
            }, modifier = Modifier.weight(1f)) {
                Icon(painterResource(R.drawable.ic_link), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("链接导入")
            }
        }
        SheetActionRow(R.drawable.ic_cloud_download, "浏览官方插件目录") { vm.loadMarket() }
        SheetActionRow(R.drawable.ic_settings_2, "播放与音源设置", CoreBridge.qualityName(ui.quality)) { vm.openSheet(ActiveSheet.OnlineSettings) }
        SheetDivider()
        if (ui.plugins.isEmpty()) {
            SheetNote("支持 SPlayer 音源与 LX 播放地址脚本。导入后默认停用，只导入你信任的脚本。")
        } else {
            ui.plugins.forEachIndexed { idx, p ->
                Surface(
                    onClick = { vm.openSheet(ActiveSheet.PluginDetail(p.id)) },
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${idx + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.status, style = MaterialTheme.typography.bodyMedium, color = if (p.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                        if (idx > 0) {
                            IconButton(onClick = { CoreBridge.movePlugin(vm.lib, p.id, -1); vm.refreshSources() }, modifier = Modifier.size(48.dp)) {
                                Icon(painterResource(R.drawable.ic_arrow_up), "提高优先级", modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = {
                            if (p.active) {
                                CoreBridge.stopPlugin(vm.lib, p.id)
                                vm.refreshSources()
                            } else {
                                vm.openDialog(ActiveDialog.Confirm(
                                    "启用「${p.name}」？",
                                    "此脚本可以处理搜索词和歌曲信息并提供媒体地址。" + if (p.network) "联网权限已开启。" else "联网权限当前关闭。",
                                    "启用",
                                ) {
                                    CoreBridge.enablePlugin(vm.lib, p.id)
                                    vm.refreshSources()
                                })
                            }
                        }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                painterResource(if (p.active) R.drawable.ic_circle_check else R.drawable.ic_power),
                                if (p.active) "停用" else "启用",
                                tint = if (p.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginDetailContent(lib: Library, pluginId: String, ui: AppUiState, vm: AppViewModel) {
    val p = ui.plugins.firstOrNull { it.id == pluginId } ?: run { vm.openSheet(ActiveSheet.Plugins); return }
    SheetHeader(p.name) { vm.openSheet(ActiveSheet.Plugins) }
    ScrollBody {
        val headerText = buildString {
            if (p.author.isNotEmpty()) append("${p.author} · ")
            append(p.version)
            append("\n${p.status}")
            if (p.description.isNotEmpty()) append("\n${p.description}")
        }
        SheetNote(headerText)
        SheetActionRow(R.drawable.ic_power, if (p.active) "停用音源" else "启用音源", selected = p.active) {
            if (p.active) {
                CoreBridge.stopPlugin(lib, p.id)
                vm.refreshSources()
            } else {
                vm.openDialog(ActiveDialog.Confirm(
                    "启用「${p.name}」？",
                    "请仅运行可信脚本。",
                    "启用",
                ) {
                    CoreBridge.enablePlugin(lib, p.id)
                    vm.refreshSources()
                })
            }
        }
        SheetActionRow(R.drawable.ic_shield, "允许脚本联网", if (p.network) "已开启" else "已关闭", selected = p.network) {
            if (p.network) {
                CoreBridge.setPluginNetwork(lib, p.id, false)
                vm.refreshSources()
            } else {
                vm.openDialog(ActiveDialog.Confirm(
                    "允许脚本发起网络请求？",
                    "此脚本将能使用 HTTPS 收发数据，启用中的脚本会重新载入。",
                    "允许",
                ) {
                    CoreBridge.setPluginNetwork(lib, p.id, true)
                    vm.refreshSources()
                })
            }
        }
        if (p.settings.isNotEmpty()) SheetActionRow(R.drawable.ic_settings_2, "脚本参数", "${p.settings.size} 项") { vm.openSheet(ActiveSheet.PluginParams(p.id)) }
        SheetActionRow(R.drawable.ic_text, "运行日志", "${CoreBridge.pluginLogs(lib, p.id).size} 条") { vm.openSheet(ActiveSheet.PluginLogs(p.id)) }
        val idx = ui.plugins.indexOfFirst { it.id == p.id }
        if (idx > 0) SheetActionRow(R.drawable.ic_arrow_up, "置于最前") { CoreBridge.movePlugin(lib, p.id, -10000); vm.refreshSources(); vm.openSheet(ActiveSheet.Plugins) }
        if (idx >= 0 && idx + 1 < ui.plugins.size) SheetActionRow(R.drawable.ic_arrow_down, "降低优先级") { CoreBridge.movePlugin(lib, p.id, 1); vm.refreshSources(); vm.openSheet(ActiveSheet.Plugins) }
        if (p.updateLink.isNotEmpty() || p.updateUrl.startsWith("https://")) {
            val url = p.updateLink.ifEmpty { p.updateUrl }
            val msg = if (p.updateLog.isEmpty()) url else "${p.updateLog}\n\n$url"
            SheetActionRow(R.drawable.ic_cloud_download, if (p.updateLink.isEmpty()) "从作者地址检查更新" else "检查新版 ${p.newVersion}") {
                vm.openDialog(ActiveDialog.Confirm("访问更新地址？", msg, "继续") { vm.importPluginUrl(url) })
            }
        }
        p.capabilities.forEach { cap ->
            val labels = cap.actions.mapNotNull {
                when (it) {
                    "musicSearch" -> "搜索"
                    "musicUrl" -> "播放"
                    "musicLyric" -> "歌词"
                    "musicPic" -> "封面"
                    "musicComment" -> "评论"
                    else -> null
                }
            }
            SheetNote("${cap.name} · ${cap.key}\n${labels.joinToString(" / ")}\n${cap.qualities.joinToString(" · ")}")
        }
        SheetDivider()
        SheetActionRow(R.drawable.ic_trash_2, "卸载此脚本", destructive = true) {
            vm.openDialog(ActiveDialog.Confirm("卸载脚本？", "会删除此脚本的配置和私有数据。来自该脚本的书签和歌曲记录保留。", "卸载") {
                CoreBridge.deletePlugin(lib, p.id)
                vm.refreshSources()
                vm.openSheet(ActiveSheet.Plugins)
            })
        }
    }
}

@Composable
private fun PluginParamsContent(lib: Library, pluginId: String, ui: AppUiState, vm: AppViewModel) {
    val p = ui.plugins.firstOrNull { it.id == pluginId } ?: run { vm.openSheet(ActiveSheet.Plugins); return }
    SheetHeader("脚本参数") { vm.openSheet(ActiveSheet.PluginDetail(pluginId)) }
    ScrollBody {
        p.settings.forEach { field ->
            val curStr = field.currentValue?.toString() ?: ""
            val shown = when (field.type) {
                "switch" -> if (field.currentValue == true) "开启" else "关闭"
                "text" -> if (curStr.isNotEmpty()) "已设置" else ""
                "select" -> field.options.firstOrNull { it.first == curStr }?.second ?: curStr
                else -> curStr
            }
            SheetActionRow(R.drawable.ic_settings_2, field.label, shown, selected = field.currentValue == true) {
                when (field.type) {
                    "switch" -> {
                        CoreBridge.setPluginSetting(lib, p.id, field.key, field.currentValue != true)
                        vm.refreshSources()
                    }
                    "select" -> {
                        val opts = field.options.map { it.second }.joinToString(" / ")
                        vm.openDialog(ActiveDialog.TextPrompt(field.label, opts, curStr, "保存") { value ->
                            val matched = field.options.firstOrNull { it.first == value || it.second == value }?.first ?: value
                            CoreBridge.setPluginSetting(lib, p.id, field.key, matched)
                            vm.refreshSources()
                        })
                    }
                    else -> {
                        val isNum = field.type == "number"
                        vm.openDialog(ActiveDialog.TextPrompt(field.label, field.placeholder, curStr, "保存", isNumber = isNum) { value ->
                            if (value.length > 4096) { vm.showMessage("内容过长"); return@TextPrompt }
                            if (!isNum) {
                                CoreBridge.setPluginSetting(lib, p.id, field.key, value)
                                vm.refreshSources()
                            } else {
                                val parsed = value.toDoubleOrNull()
                                if (parsed == null || !parsed.isFinite()) vm.showMessage("请输入有效数字")
                                else {
                                    CoreBridge.setPluginSetting(lib, p.id, field.key, parsed.coerceIn(field.min, field.max))
                                    vm.refreshSources()
                                }
                            }
                        })
                    }
                }
            }
            if (field.description.isNotEmpty()) SheetNote(field.description)
        }
    }
}

@Composable
private fun MarketSheetContent(ui: AppUiState, vm: AppViewModel) {
    SheetHeader("官方插件目录") { vm.openSheet(ActiveSheet.Plugins) }
    if (ui.marketLoading) {
        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (ui.marketError.isNotEmpty()) {
        SheetNote(ui.marketError)
        return
    }
    ScrollBody {
        SheetNote("目录内包含第三方作品。本版支持音源脚本，部分控制或加密接口将在后续版本完善。")
        ui.marketItems.forEach { item ->
            SheetActionRow(R.drawable.ic_puzzle, item.name, item.version) {
                vm.openDialog(ActiveDialog.Confirm(item.name, "${item.description}\n\n${item.author}\n${item.updateUrl}", "获取脚本") {
                    vm.importPluginUrl(item.updateUrl)
                })
            }
        }
    }
}

@Composable
private fun PluginLogsContent(lib: Library, pluginId: String, vm: AppViewModel) {
    val logs = remember(pluginId) { CoreBridge.pluginLogs(lib, pluginId) }
    SheetHeader("运行日志") { vm.openSheet(ActiveSheet.PluginDetail(pluginId)) }
    ScrollBody {
        if (logs.isEmpty()) SheetNote("暂无日志。启用脚本后，生命周期事件与 splayer.log 输出会显示在这里。")
        else SheetNote(logs.joinToString("\n"))
    }
}

@Composable
private fun NeteaseAccountContent(lib: Library, ui: AppUiState, vm: AppViewModel, onRequestNotify: () -> Unit) {
    var loginMethod by remember { mutableStateOf<String?>(null) }
    if (loginMethod != null) NeteaseLoginDialog(lib, phone = loginMethod == "phone", onClose = { loginMethod = null }, onSuccess = {
        loginMethod = null
        PlaybackHub.leaveFm()
        vm.refreshSources()
        vm.showMessage("已登录网易云")
    })
    val acc = remember(ui.dataVersion) { CoreBridge.neteaseAccount(lib) }
    val scrobble = remember(ui.dataVersion) { CoreBridge.neteaseScrobbleEnabled(lib) }
    val syncLike = remember(ui.dataVersion) { CoreBridge.neteaseSyncLikeEnabled(lib) }
    SheetHeader("网易云账号") { vm.closeSheet() }
    ScrollBody {
        if (acc == null) {
            SheetNote("在网易云官方网页完成登录后，点「完成登录」。登录状态会加密保存在本机，脚本和设置备份无法读取。")
            SheetActionRow(R.drawable.ic_smartphone, "手机号等方式登录", "网易云官网") { loginMethod = "phone" }
            SheetActionRow(R.drawable.ic_monitor, "扫码登录", "用另一台设备") { loginMethod = "qr" }
            SheetActionRow(R.drawable.ic_radio, "私人 FM", "访客试听") { onRequestNotify(); vm.loadNeteaseFm() }
            SheetNote("访客可试听公开推荐。登录后可收听个性推荐、心动模式、查看每日推荐和管理云歌单。")
            SheetDivider()
            SheetActionRow(R.drawable.ic_chart_no_axes_column, "浏览公开排行榜") { vm.openWyCharts() }
        } else {
            SheetNote("已登录：${acc.nickname}（UID ${acc.userId}）")
            SheetActionRow(R.drawable.ic_sun, "每日推荐") { vm.loadNeteaseDaily() }
            SheetActionRow(R.drawable.ic_heart_fill, "心动模式", "基于「我喜欢的音乐」智能推荐") { onRequestNotify(); vm.loadNeteaseIntelligence() }
            SheetActionRow(R.drawable.ic_radio, "私人 FM") { onRequestNotify(); vm.loadNeteaseFm() }
            SheetActionRow(R.drawable.ic_settings_2, "私人 FM 模式与场景", CoreBridge.fmMode(lib)) { vm.openSheet(ActiveSheet.FmMode) }
            SheetActionRow(R.drawable.ic_list_music, "我的云歌单", "可新建、改名、增删歌曲") { vm.loadNeteasePlaylists() }
            SheetActionRow(R.drawable.ic_cloud_download, "从网易云拉取喜欢列表", "合并到本地喜欢，保留现有记录") { vm.syncLikesFromNetease() }
            SheetActionRow(
                if (syncLike) R.drawable.ic_heart_fill else R.drawable.ic_heart,
                "同步红心到网易云",
                if (syncLike) "已开启（仅网易云单曲）" else "已关闭",
                selected = syncLike,
            ) {
                CoreBridge.setNeteaseSyncLikeEnabled(lib, !syncLike)
                vm.refreshSources()
            }
            SheetActionRow(
                if (scrobble) R.drawable.ic_circle_check else R.drawable.ic_history,
                "听歌打卡 (Scrobble)",
                if (scrobble) "已开启" else "已关闭",
                selected = scrobble,
            ) {
                CoreBridge.setNeteaseScrobbleEnabled(lib, !scrobble)
                vm.refreshSources()
            }
            SheetDivider()
            SheetActionRow(R.drawable.ic_power, "退出登录", destructive = true) { vm.logoutNetease() }
        }
    }
}

@Composable
private fun BrowseListContent(
    sheet: ActiveSheet.BrowseList, vm: AppViewModel, lib: Library, currentId: String?, onRequestNotify: () -> Unit,
) {
    val entry = sheet.detail
    val loggedIn = remember(sheet) { CoreBridge.neteaseAccount(lib) != null }
    val results = rememberLazyListState()
    val tracks = androidx.compose.runtime.key(entry?.id) { rememberLazyListState() }
    val empty = if (entry == null) sheet.items.isEmpty() else sheet.tracks.isEmpty()
    val isUserCloudList = entry == null && sheet.kind == "user_playlist"
    val isWyPlaylist = entry != null && entry.platform == "wy" && entry.kind == "playlist"
    SheetHeader(entry?.title ?: sheet.title) { vm.closeSheet() }
    if (isUserCloudList && loggedIn) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = {
                    vm.openDialog(ActiveDialog.TextPrompt("新建云歌单", "输入歌单名称（公开）", "", "创建") { name ->
                        if (name.isEmpty() || name.length > 40) vm.showMessage("请输入 1 至 40 个字")
                        else vm.createNeteasePlaylist(name, 0)
                    })
                },
                label = { Text("新建公开") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_plus), null, Modifier.size(16.dp)) },
            )
            AssistChip(
                onClick = {
                    vm.openDialog(ActiveDialog.TextPrompt("新建私密云歌单", "输入歌单名称（仅自己可见）", "", "创建") { name ->
                        if (name.isEmpty() || name.length > 40) vm.showMessage("请输入 1 至 40 个字")
                        else vm.createNeteasePlaylist(name, 10)
                    })
                },
                label = { Text("新建私密") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(16.dp)) },
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.loadNeteasePlaylists() }, modifier = Modifier.size(40.dp)) {
                Icon(painterResource(R.drawable.ic_refresh_cw), "刷新云歌单", modifier = Modifier.size(19.dp))
            }
        }
    }
    if (entry != null) {
        if (isWyPlaylist) {
            val badge = when {
                entry.specialType == 5 -> "云端 · 我喜欢的音乐"
                entry.editable && entry.privacy == 10 -> "云端 · 私密歌单"
                entry.editable -> "云端 · 我创建的"
                entry.subscribed -> "云端 · 已收藏"
                else -> "云端 · 公开歌单"
            }
            Text(
                badge + if (entry.description.isNotBlank()) "\n" + entry.description else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.returnToResults(sheet) }) { Text("返回列表") }
            Spacer(Modifier.weight(1f))
            if (sheet.tracks.isNotEmpty()) {
                IconButton(onClick = { vm.openSheet(ActiveSheet.AddToPlaylist(sheet.tracks)) }) {
                    Icon(painterResource(R.drawable.ic_list_music), "将已加载的歌曲加入歌单")
                }
                FilledTonalButton(onClick = {
                    onRequestNotify()
                    PlaybackHub.open(lib, sheet.tracks.first(), sheet.tracks, 0)
                    vm.closeSheet()
                }) { Text("播放 " + sheet.tracks.size + " 首") }
            }
        }
        if (isWyPlaylist && loggedIn) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (entry.specialType == 5 && entry.editable) {
                    AssistChip(
                        onClick = {
                            onRequestNotify()
                            val seed = sheet.tracks.firstOrNull()?.let { CoreBridge.wySongId(it) }.orEmpty()
                            vm.loadNeteaseIntelligence(seed, entry.id)
                        },
                        label = { Text("心动模式") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_heart_fill), null, Modifier.size(16.dp)) },
                    )
                }
                AssistChip(
                    onClick = { vm.refreshCloudPlaylist(sheet, entry) },
                    label = { Text("刷新") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_refresh_cw), null, Modifier.size(16.dp)) },
                )
                if (entry.editable) {
                    AssistChip(
                        onClick = {
                            vm.openDialog(ActiveDialog.TextPrompt("重命名云歌单", "歌单名称", entry.title, "保存") { next ->
                                if (next.isEmpty() || next.length > 40) vm.showMessage("请输入 1 至 40 个字")
                                else if (next != entry.title) vm.renameNeteasePlaylist(sheet, entry, next)
                            })
                        },
                        label = { Text("重命名") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_pencil_line), null, Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = {
                            vm.openDialog(ActiveDialog.TextPrompt("编辑云歌单简介", "输入简介（留空清空）", entry.description, "保存") { desc ->
                                vm.updateNeteasePlaylistDesc(sheet, entry, desc)
                            })
                        },
                        label = { Text("简介") },
                    )
                    if (entry.specialType != 5) {
                        AssistChip(
                            onClick = {
                                vm.openDialog(ActiveDialog.Confirm("删除云歌单「${entry.title}」？", "此操作会同步删除网易云上的该歌单，本地音乐不受影响。", "删除") {
                                    vm.deleteNeteasePlaylist(entry)
                                })
                            },
                            label = { Text("删除") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_trash_2), null, Modifier.size(16.dp)) },
                        )
                    }
                } else {
                    AssistChip(
                        onClick = { vm.toggleSubscribeNeteasePlaylist(sheet, entry) },
                        label = { Text(if (entry.subscribed) "取消收藏" else "收藏歌单") },
                        leadingIcon = { Icon(painterResource(if (entry.subscribed) R.drawable.ic_heart_fill else R.drawable.ic_heart), null, Modifier.size(16.dp)) },
                    )
                }
            }
        }
    }
    LazyColumn(modifier = Modifier.fillMaxWidth(), state = if (entry == null) results else tracks) {
        if (entry == null) {
            items(sheet.items) { item ->
                val icon = when (item.kind) {
                    "artist" -> R.drawable.ic_user_round
                    "album" -> R.drawable.ic_album
                    else -> R.drawable.ic_list_music
                }
                SheetActionRow(icon, item.title, item.subtitle.ifEmpty { null }) {
                    if (sheet.keyword.isEmpty() && sheet.kind != "user_playlist") vm.openBrowseEntry(item)
                    else if (sheet.kind == "user_playlist") vm.refreshCloudPlaylist(sheet, item)
                    else vm.nextBrowsePage(sheet, item)
                }
            }
        } else {
            if (sheet.note.isNotBlank()) item { SheetNote(sheet.note) }
            items(sheet.tracks, key = { it.id }) { song ->
                SongRow(lib, song, currentId == song.id,
                    if (song.durationMs > 0) CoreBridge.formatTime(song.durationMs) else "", false,
                    onClick = {
                        onRequestNotify()
                        PlaybackHub.open(lib, song, sheet.tracks, 0)
                        vm.closeSheet()
                        vm.setExpanded(true)
                    },
                    onMore = {
                        vm.openSheet(ActiveSheet.SongOptions(
                            song,
                            cloudPlaylist = if (isWyPlaylist && entry.editable) entry else null,
                            browseParent = if (isWyPlaylist && entry.editable) sheet else null,
                        ))
                    })
            }
        }
        item {
            when {
                sheet.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                sheet.error.isNotEmpty() -> Column {
                    SheetNote(sheet.error)
                    if (sheet.keyword.isNotEmpty()) TextButton(onClick = { vm.nextBrowsePage(sheet) }) { Text("重试") }
                }
                empty -> SheetNote("暂无内容")
                if (entry == null) sheet.more else sheet.moreTracks -> {
                    LaunchedEffect(sheet.page, sheet.trackPage) { vm.nextBrowsePage(sheet) }
                    TextButton(onClick = { vm.nextBrowsePage(sheet) }) { Text("加载更多") }
                }
            }
        }
    }
}

@Composable
private fun ServersSheetContent(lib: Library, ui: AppUiState, vm: AppViewModel) {
    SheetHeader("自建曲库") { vm.closeSheet() }
    ScrollBody {
        ui.servers.forEach { s ->
            SheetActionRow(R.drawable.ic_server, s.name, s.kind) {
                vm.chooseChannel(app.splayer.mobile.ChoiceItem("server.${s.id}", "", s.name))
            }
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { vm.browseServer(s.id, s.name, "artist") }) { Text("歌手") }
                TextButton(onClick = { vm.browseServer(s.id, s.name, "album") }) { Text("专辑") }
                TextButton(onClick = { vm.browseServer(s.id, s.name, "playlist") }) { Text("歌单") }
                TextButton(onClick = { vm.browseServer(s.id, s.name, "starred") }) { Text("收藏") }
                TextButton(onClick = { vm.openDialog(ActiveDialog.ServerForm(s.kind, s)) }) { Text("编辑") }
                TextButton(onClick = {
                    vm.openDialog(ActiveDialog.Confirm("移除连接？", "本机保存的凭据会被移除，服务器内容保留。", "移除") {
                        CoreBridge.removeServer(lib, s.id)
                        vm.refreshSources()
                    })
                }) { Text("移除", color = MaterialTheme.colorScheme.error) }
            }
        }
        SheetDivider()
        listOf("Subsonic" to "含 Navidrome", "Jellyfin" to null, "Emby" to null).forEach { (kind, sub) ->
            SheetActionRow(R.drawable.ic_plus, "添加 $kind", sub) {
                vm.openDialog(ActiveDialog.ServerForm(kind, null))
            }
        }
        SheetNote("需要 HTTPS 地址和对应账号，凭据通过 Android Keystore 加密保存。")
    }
}

@Composable
private fun ChannelSheetContent(ui: AppUiState, vm: AppViewModel) {
    val active = vm.selectedChoice()
    SheetHeader("选择搜索来源") { vm.closeSheet() }
    ScrollBody {
        ui.choices.forEach { c ->
            val icon = when {
                c.key == active.key -> R.drawable.ic_circle_check
                c.plugin.isNotEmpty() -> R.drawable.ic_puzzle
                c.source.startsWith("server.") -> R.drawable.ic_server
                else -> R.drawable.ic_cloud
            }
            SheetActionRow(icon, c.name, if (c.key == active.key) "当前使用" else null, selected = c.key == active.key) {
                vm.chooseChannel(c)
            }
        }
        SheetDivider()
        SheetActionRow(R.drawable.ic_puzzle, "音源管理") { vm.openSheet(ActiveSheet.Plugins) }
        SheetActionRow(R.drawable.ic_server, "自建曲库") { vm.openSheet(ActiveSheet.Servers) }
    }
}

@Composable
private fun OpenLinkContent(vm: AppViewModel) {
    SheetHeader("打开链接") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(R.drawable.ic_list_music, "网易云公开歌单", "链接或编号") {
            vm.openDialog(ActiveDialog.TextPrompt("网易云公开歌单", "粘贴完整链接或输入歌单编号", "", "读取", isUrl = true) {
                vm.openNeteasePlaylist(it)
            })
        }
        SheetActionRow(R.drawable.ic_link, "网络音乐或播放列表", "HTTPS") {
            vm.openDialog(ActiveDialog.TextPrompt("打开音频或播放列表", "https://", "", "继续", isUrl = true) {
                if (!it.startsWith("https://")) vm.showMessage("请填写以 https:// 开头的地址")
                else vm.openDirectUrl(it)
            })
        }
    }
}

@Composable
private fun ImportsContent(ui: AppUiState, lib: Library, onPickFolder: () -> Unit, onPickFiles: () -> Unit, vm: AppViewModel) {
    SheetHeader("导入音乐") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(R.drawable.ic_folder_plus, "添加音乐文件夹", "包括子文件夹") { vm.closeSheet(); onPickFolder() }
        SheetActionRow(R.drawable.ic_files, "选择歌曲", "可多选") { vm.closeSheet(); onPickFiles() }
        if (ui.folders.isNotEmpty()) {
            SheetActionRow(R.drawable.ic_refresh_cw, "重新扫描文件夹") { vm.closeSheet(); CoreBridge.refreshFolders(lib) }
            SheetActionRow(R.drawable.ic_folders, "管理扫描目录") { vm.openSheet(ActiveSheet.Folders) }
        }
    }
}

@Composable
private fun FoldersContent(lib: Library, ui: AppUiState, onPickFolder: () -> Unit, vm: AppViewModel) {
    SheetHeader("扫描目录") { vm.closeSheet() }
    ScrollBody {
        ui.folders.forEach { s ->
            val label = Uri.parse(s).lastPathSegment ?: s
            SheetActionRow(R.drawable.ic_folder_open, label, "移出扫描") {
                vm.openDialog(ActiveDialog.Confirm("停止扫描此目录？", "已导入的歌曲和书签将继续保留。", "停止扫描") {
                    CoreBridge.removeFolder(lib, s)
                    vm.refreshSources()
                })
            }
        }
        SheetActionRow(R.drawable.ic_folder_plus, "添加音乐文件夹") { vm.closeSheet(); onPickFolder() }
    }
}

@Composable
private fun SortContent(ui: AppUiState, vm: AppViewModel) {
    val names = listOf("添加顺序", "歌曲名称", "歌手", "专辑")
    SheetHeader("歌曲排序") { vm.closeSheet() }
    ScrollBody {
        names.forEachIndexed { idx, name ->
            SheetActionRow(if (idx == ui.sortMode) R.drawable.ic_circle_check else R.drawable.ic_arrow_up_down, name, selected = idx == ui.sortMode) {
                vm.setSortMode(idx)
            }
        }
    }
}

@Composable
private fun PlaylistsContent(lib: Library, ui: AppUiState, vm: AppViewModel) {
    val rows = vm.visibleLocalRows(ui)
    val loggedIn = remember(ui.dataVersion) { CoreBridge.neteaseAccount(lib) != null }
    SheetHeader("我的歌单") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(R.drawable.ic_plus, "新建本地歌单") {
            vm.openDialog(ActiveDialog.TextPrompt("新建本地歌单", "输入歌单名称", "", "创建") { name ->
                if (name.isEmpty() || name.length > 48) vm.showMessage("请输入 1 至 48 个字")
                else if (CoreBridge.hasPlaylist(lib, name)) vm.showMessage("歌单已存在")
                else {
                    CoreBridge.addToPlaylist(lib, name, emptyList())
                    vm.openPlaylist(name)
                }
            })
        }
        if (loggedIn) {
            SheetActionRow(R.drawable.ic_cloud, "网易云云歌单", "云端管理") {
                vm.loadNeteasePlaylists()
            }
        }
        SheetActionRow(R.drawable.ic_cloud_download, "打开网易云公开歌单") {
            vm.openDialog(ActiveDialog.TextPrompt("网易云公开歌单", "粘贴完整链接或输入歌单编号", "", "读取", isUrl = true) {
                vm.openNeteasePlaylist(it)
            })
        }
        if (ui.tab != 4 && rows.isNotEmpty() && !ui.expanded) {
            SheetActionRow(R.drawable.ic_list_plus, "当前列表加入歌单", "${rows.size} 首") { vm.openSheet(ActiveSheet.AddToPlaylist(rows)) }
        }
        SheetDivider()
        if (ui.playlistNames.size > 1) SheetActionRow(R.drawable.ic_arrow_up_down, "调整本地歌单顺序") {
            vm.openSheet(ActiveSheet.Arrange(allLists = true))
        }
        ui.playlistNames.forEach { (name, count) ->
            val desc = CoreBridge.playlistDescription(lib, name)
            val sub = if (desc.isNotEmpty()) "本地 · $count 首 · $desc" else "本地 · $count 首"
            SheetActionRow(R.drawable.ic_list_music, name, sub, selected = ui.activePlaylist == name) {
                vm.openPlaylist(name)
                vm.closeSheet()
            }
        }
        if (ui.playlistNames.isEmpty()) SheetNote("本地歌单能同时收录本地和在线歌曲，不上传云端。")
    }
}

@Composable
private fun EditPlaylistContent(lib: Library, name: String, playback: PlaybackSnapshot, vm: AppViewModel) {
    val desc = remember(name) { CoreBridge.playlistDescription(lib, name) }
    SheetHeader(name) { vm.closeSheet() }
    ScrollBody {
        SheetNote(if (desc.isNotEmpty()) "本地歌单 · $desc" else "本地歌单（仅保存在本机）")
        SheetActionRow(R.drawable.ic_list_music, "我的歌单") { vm.openSheet(ActiveSheet.Playlists) }
        if (CoreBridge.playlistSongs(lib, name).size > 1) SheetActionRow(R.drawable.ic_arrow_up_down, "调整歌曲顺序") {
            vm.openSheet(ActiveSheet.Arrange(playlist = name))
        }
        SheetActionRow(R.drawable.ic_pencil_line, "重命名") {
            vm.openDialog(ActiveDialog.TextPrompt("重命名", "歌单名称", name, "保存") { next ->
                if (next == name) return@TextPrompt
                if (CoreBridge.renamePlaylist(lib, name, next)) vm.openPlaylist(next)
                else vm.showMessage("名称为空、过长或已被使用")
            })
        }
        SheetActionRow(R.drawable.ic_text, "编辑简介", desc.ifEmpty { "留空清空" }) {
            vm.openDialog(ActiveDialog.TextPrompt("编辑简介", "歌单简介", desc, "保存") { next ->
                CoreBridge.setPlaylistDescription(lib, name, next)
                vm.showMessage("已保存简介")
                vm.openSheet(ActiveSheet.EditPlaylist(name))
            })
        }
        if (playback.queue.isNotEmpty()) {
            SheetActionRow(R.drawable.ic_list_plus, "添加当前播放队列") {
                val n = CoreBridge.addToPlaylist(lib, name, playback.queue)
                vm.showMessage("已添加 $n 首")
                vm.closeSheet()
            }
        }
        SheetActionRow(R.drawable.ic_trash_2, "删除此本地歌单", destructive = true) {
            vm.openDialog(ActiveDialog.Confirm("删除本地歌单「$name」？", "歌曲、书签和收藏仍然保留。", "删除") {
                CoreBridge.deletePlaylist(lib, name)
                vm.goTab(0)
                vm.closeSheet()
            })
        }
    }
}

@Composable
private fun AddToPlaylistContent(lib: Library, tracks: List<SongItem>, ui: AppUiState, vm: AppViewModel) {
    val loggedIn = remember(ui.dataVersion) { CoreBridge.neteaseAccount(lib) != null }
    val wyCount = remember(tracks) { tracks.count { CoreBridge.wySongId(it).isNotEmpty() } }
    var cloudLists by remember { mutableStateOf<List<BrowseItem>?>(null) }
    var cloudLoading by remember { mutableStateOf(false) }
    var cloudError by remember { mutableStateOf("") }
    LaunchedEffect(loggedIn, wyCount) {
        if (loggedIn && wyCount > 0) {
            cloudLoading = true
            cloudError = ""
            try {
                cloudLists = CoreBridge.neteaseUserPlaylists(lib).filter { it.editable }
            } catch (e: Exception) {
                cloudError = CoreBridge.netError(e)
            } finally {
                cloudLoading = false
            }
        }
    }
    SheetHeader("加入歌单 · ${tracks.size} 首") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(R.drawable.ic_plus, "新建本地歌单") {
            vm.openDialog(ActiveDialog.TextPrompt("新建本地歌单", "输入歌单名称", "", "创建") { name ->
                if (name.isEmpty() || name.length > 48) vm.showMessage("请输入 1 至 48 个字")
                else if (CoreBridge.hasPlaylist(lib, name)) vm.showMessage("歌单已存在")
                else {
                    CoreBridge.addToPlaylist(lib, name, tracks)
                    vm.clearSelection()
                    vm.showMessage("已创建本地歌单「$name」")
                }
            })
        }
        ui.playlistNames.forEach { (name, count) ->
            SheetActionRow(R.drawable.ic_list_music, name, "本地 · $count 首") {
                val n = CoreBridge.addToPlaylist(lib, name, tracks)
                vm.clearSelection()
                vm.showMessage(if (n > 0) "已添加 $n 首到本地「$name」" else "歌单中已包含这些歌曲")
                vm.closeSheet()
            }
        }
        if (loggedIn && wyCount > 0) {
            SheetDivider()
            val note = if (wyCount < tracks.size) "网易云云歌单（仅同步 $wyCount / ${tracks.size} 首网易云曲目）" else "网易云云歌单"
            SheetNote(note)
            if (cloudLoading) SheetNote("正在读取云歌单…")
            if (cloudError.isNotEmpty()) SheetNote(cloudError)
            cloudLists?.forEach { item ->
                SheetActionRow(R.drawable.ic_cloud, item.title, item.subtitle) {
                    vm.clearSelection()
                    vm.addTracksToNeteasePlaylist(item, tracks)
                }
            }
        }
    }
}

@Composable
private fun QueueContent(lib: Library, playback: PlaybackSnapshot, vm: AppViewModel, onRequestNotify: () -> Unit) {
    SheetHeader("播放队列 · ${playback.queue.size}") { vm.closeSheet() }
    Column(modifier = Modifier.fillMaxWidth()) {
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(playback.queue, key = { it.id }) { song ->
                SongRow(
                    lib = lib,
                    song = song,
                    isCurrent = playback.current?.id == song.id,
                    timeText = if (song.durationMs > 0) CoreBridge.formatTime(song.durationMs) else "",
                    highlightTime = false,
                    showMore = false,
                    onClick = {
                        onRequestNotify()
                        if (playback.current?.id != song.id) PlaybackHub.selectQueued(song)
                        else PlaybackHub.play(lib)
                        vm.closeSheet()
                    },
                    onLongClick = { vm.openSheet(ActiveSheet.SongOptions(song)) },
                )
            }
        }
        SheetDivider()
        if (playback.queue.size > 1) SheetActionRow(R.drawable.ic_arrow_up_down, "调整播放顺序") { vm.openSheet(ActiveSheet.Arrange()) }
        SheetActionRow(R.drawable.ic_list_plus, "将队列加入歌单") { vm.openSheet(ActiveSheet.AddToPlaylist(playback.queue)) }
        SheetActionRow(R.drawable.ic_power, "停止播放并清空队列", destructive = true) { PlaybackHub.stopAll(); vm.closeSheet() }
    }
}

@Composable
private fun SongOptionsContent(
    lib: Library,
    song: SongItem,
    cloudPlaylist: BrowseItem?,
    browseParent: ActiveSheet.BrowseList?,
    ui: AppUiState,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
    onPickLyrics: (SongItem) -> Unit,
    onRequestNotify: () -> Unit,
) {
    val context = LocalContext.current
    val isCurrent = playback.current?.id == song.id
    val liked = CoreBridge.isLiked(lib, song.id)
    val mark = CoreBridge.markOf(lib, song.id)
    SheetHeader(song.title) { vm.closeSheet() }
    ScrollBody {
        if (!isCurrent) {
            SheetActionRow(R.drawable.ic_play, "立即播放") {
                onRequestNotify()
                val ctxList = if (ui.tab == 4) ui.onlineResults else vm.visibleLocalRows(ui)
                val queueList = if (ctxList.any { it.id == song.id }) ctxList else CoreBridge.localQueue(lib, song)
                PlaybackHub.open(lib, song, queueList.ifEmpty { listOf(song) }, 0)
                vm.setExpanded(true)
                vm.closeSheet()
            }
            if (playback.current != null) {
                SheetActionRow(R.drawable.ic_list_start, "下一首播放") {
                    PlaybackHub.enqueueNext(lib, song)
                    vm.showMessage("已设为下一首")
                    vm.closeSheet()
                }
            }
        }
        SheetActionRow(if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart, if (liked) "取消喜欢" else "添加到我喜欢", selected = liked) {
            CoreBridge.flipLike(lib, song)
            vm.closeSheet()
        }
        SheetActionRow(R.drawable.ic_list_plus, "加入歌单") { vm.openSheet(ActiveSheet.AddToPlaylist(listOf(song))) }
        if (cloudPlaylist == null) {
            SheetActionRow(R.drawable.ic_check_check, "多选歌曲") {
                vm.enterSelection(song)
                vm.closeSheet()
            }
        }
        if (cloudPlaylist != null && cloudPlaylist.editable && browseParent != null) {
            SheetActionRow(R.drawable.ic_list_end, "移出云歌单「${cloudPlaylist.title}」", destructive = true) {
                vm.removeTrackFromNeteasePlaylist(browseParent, cloudPlaylist, song)
            }
        }
        if (ui.activePlaylist.isNotEmpty()) {
            SheetActionRow(R.drawable.ic_arrow_up, "移到歌单首位") {
                CoreBridge.moveSongToTopInPlaylist(lib, ui.activePlaylist, song.id)
                vm.closeSheet()
            }
            SheetActionRow(R.drawable.ic_list_end, "移出当前歌单") {
                CoreBridge.removeSongFromPlaylist(lib, ui.activePlaylist, song.id)
                vm.closeSheet()
            }
        }
        if (isCurrent || mark >= 0) {
            SheetActionRow(R.drawable.ic_bookmark, "听歌书签", if (mark < 0) "记录当前位置" else CoreBridge.formatTime(mark)) {
                vm.openSheet(ActiveSheet.Bookmark(song))
            }
        }
        if (song.isOnline) {
            if (isCurrent && playback.failure.isNotEmpty() && CoreBridge.publicSongLink(song) != null) {
                SheetActionRow(R.drawable.ic_search, "播放失败详情与其他版本") { vm.openSheet(ActiveSheet.PlaybackHelp(song)) }
            }
            if (app.splayer.mobile.Downloads.supports(song)) {
                val task = app.splayer.mobile.Downloads.get(song.id)
                SheetActionRow(R.drawable.ic_download, if (task == null) "下载到本机" else "下载与缓存", task?.state?.label) {
                    fun begin() {
                        onRequestNotify()
                        app.splayer.mobile.Downloads.start(lib, song)?.let { lib.message(it) }
                        vm.openSheet(ActiveSheet.Storage)
                    }
                    if (task != null) vm.openSheet(ActiveSheet.Storage)
                    else if (app.splayer.mobile.Downloads.needsPlugin(song) &&
                        !CoreBridge.getBool(lib, "offline.allowPlugin", false)) {
                        vm.openDialog(ActiveDialog.Confirm("允许脚本下载？",
                            "将使用已启用且获准联网的音源脚本下载歌曲。请只下载你有权保存的音频。之后可在「下载与缓存」中关闭。", "开启并下载") {
                            CoreBridge.setBool(lib, "offline.allowPlugin", true)
                            begin()
                        })
                    } else begin()
                }
            }
            if (app.splayer.mobile.ScriptExtras.eligible(song)) {
                SheetActionRow(R.drawable.ic_puzzle, "用脚本补充信息", "匹配歌词、封面与评论") {
                    vm.openSheet(ActiveSheet.Supplements(song))
                }
            }
            if (CoreBridge.hasComments(lib, song)) SheetActionRow(R.drawable.ic_quote, "歌曲评论") { vm.openComments(song, true, 1) }
            SheetActionRow(R.drawable.ic_puzzle, "音源管理", song.sourceLabel) { vm.openSheet(ActiveSheet.Plugins) }
            if (isCurrent) SheetActionRow(R.drawable.ic_refresh_cw, "重新解析并播放") { PlaybackHub.reloadCurrent(true); vm.closeSheet() }
            SheetActionRow(R.drawable.ic_audio_lines, "播放音质", CoreBridge.qualityName(ui.quality)) { vm.openSheet(ActiveSheet.Quality) }
            if (song.source == "itunes" && song.externalLink.isNotEmpty()) {
                SheetActionRow(R.drawable.ic_link, "在 Apple Music 打开") {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CoreBridge.https(song.externalLink))))
                    }.onFailure { vm.showMessage("无法打开链接") }
                    vm.closeSheet()
                }
            }
        }
        if (CoreBridge.findSong(lib, song.id) != null) {
            if (!song.isOnline) SheetActionRow(R.drawable.ic_pencil_line, "编辑曲目信息", "仅本机") {
                vm.openSheet(ActiveSheet.EditTags(song))
            }
            SheetActionRow(R.drawable.ic_mic_vocal, "选择本地歌词", if (song.lyricUri.isEmpty()) "同步歌词" else "重新关联") {
                vm.closeSheet()
                onPickLyrics(song)
            }
        }
        if (isCurrent) {
            SheetActionRow(R.drawable.ic_type, "歌词设置") { vm.openSheet(ActiveSheet.LyricPrefs(song)) }
            SheetActionRow(R.drawable.ic_audio_lines, "播放与音效引擎") { vm.openSheet(ActiveSheet.AudioEngine) }
            SheetActionRow(R.drawable.ic_audio_waveform, "音频流信息") { vm.openSheet(ActiveSheet.AudioInfo) }
            SheetActionRow(R.drawable.ic_audio_waveform, "10 段均衡器") { vm.openSheet(ActiveSheet.Equalizer) }
            SheetActionRow(R.drawable.ic_repeat, "A-B 循环") { vm.openSheet(ActiveSheet.Loop) }
            SheetActionRow(R.drawable.ic_timer, "定时暂停") { vm.openSheet(ActiveSheet.Sleep) }
        }
        SheetActionRow(R.drawable.ic_share_2, "分享歌曲信息") {
            val publicUrl = CoreBridge.publicSongLink(song)
            val shareText = buildString {
                append(song.title)
                if (song.artist.isNotBlank()) append(" - ").append(song.artist)
                if (!publicUrl.isNullOrBlank()) append('\n').append(publicUrl)
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText),
                        "分享歌曲",
                    ),
                )
            }.onFailure { vm.showMessage("未找到可用的分享应用") }
            vm.closeSheet()
        }
        SheetActionRow(R.drawable.ic_info, "歌曲信息") {
            val lrcDesc = when {
                isCurrent && playback.lyrics != null -> playback.lyrics.source + " · " + playback.lyrics.format +
                    if (playback.lyrics.wordTimed) " · 逐字" else " · 逐行"
                song.lyricUri.isNotEmpty() -> "已关联本地歌词"
                else -> "未关联外置歌词"
            }
            vm.openDialog(ActiveDialog.Info("歌曲信息", "${song.title}\n${song.artist}\n${song.album}\n\n时长  ${CoreBridge.formatTime(song.durationMs)}\n$lrcDesc"))
        }
        if (CoreBridge.findSong(lib, song.id) != null) {
            SheetActionRow(R.drawable.ic_trash_2, if (song.isOnline) "移除在线记录" else "从音乐库移除", destructive = true) {
                vm.openDialog(ActiveDialog.Confirm("从音乐库移除？", "将清除本应用中的收藏、书签与播放记录，手机原文件会保留。", "移除") {
                    PlaybackHub.removeFromQueue(song)
                    CoreBridge.forgetSong(lib, song)
                    vm.closeSheet()
                })
            }
        }
    }
}

@Composable
private fun BookmarkContent(lib: Library, song: SongItem, playback: PlaybackSnapshot, vm: AppViewModel, onRequestNotify: () -> Unit) {
    val mark = CoreBridge.markOf(lib, song.id)
    val isCurrent = playback.current?.id == song.id
    SheetHeader("听歌书签") { vm.closeSheet() }
    ScrollBody {
        if (mark >= 0) {
            SheetActionRow(R.drawable.ic_bookmark_check, "跳回书签", CoreBridge.formatTime(mark), selected = true) {
                onRequestNotify()
                val to = CoreBridge.cuePosition(mark, CoreBridge.leadSeconds(lib))
                if (isCurrent) {
                    PlaybackHub.clearLoop()
                    PlaybackHub.seek(to)
                    PlaybackHub.play(lib)
                } else PlaybackHub.open(lib, song, CoreBridge.localQueue(lib, song), to)
                vm.setExpanded(true)
                vm.closeSheet()
            }
        }
        if (isCurrent) {
            SheetActionRow(R.drawable.ic_bookmark_plus, if (mark < 0) "记住当前位置" else "用当前位置更新", CoreBridge.formatTime(playback.positionMs)) {
                if (!playback.isReady) vm.showMessage("请先播放这首歌")
                else {
                    CoreBridge.setMark(lib, song, playback.positionMs)
                    vm.showMessage("已记住 ${CoreBridge.formatTime(playback.positionMs)}")
                }
                vm.closeSheet()
            }
        }
        SheetActionRow(R.drawable.ic_rotate_ccw, "跳回时提前", "${CoreBridge.leadSeconds(lib)} 秒") { vm.openSheet(ActiveSheet.PreRoll) }
        if (mark >= 0) {
            SheetActionRow(R.drawable.ic_trash_2, "删除这首歌的书签", destructive = true) {
                CoreBridge.setMark(lib, song, -1)
                vm.showMessage("书签已删除")
                vm.closeSheet()
            }
        }
    }
}

@Composable
private fun PreRollContent(ui: AppUiState, vm: AppViewModel) {
    SheetHeader("跳回时提前") { vm.closeSheet() }
    ScrollBody {
        listOf(0, 1, 2, 3, 5, 10).forEach { sec ->
            val on = ui.leadSeconds == sec
            SheetActionRow(if (on) R.drawable.ic_circle_check else R.drawable.ic_rotate_ccw, if (sec == 0) "从书签处开始" else "提前 $sec 秒", selected = on) {
                vm.setLeadSeconds(sec)
                vm.closeSheet()
            }
        }
    }
}

@Composable
private fun LoopContent(playback: PlaybackSnapshot, vm: AppViewModel) {
    SheetHeader("A-B 循环") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(R.drawable.ic_step_back, "将当前位置设为 A 点", if (playback.loopA < 0) "未设置" else CoreBridge.formatTime(playback.loopA), selected = playback.loopA >= 0) {
            if (!playback.isReady) vm.showMessage("请先播放这首歌")
            else {
                PlaybackHub.setLoopA()
                vm.showMessage("已设 A 点")
            }
            vm.closeSheet()
        }
        SheetActionRow(R.drawable.ic_step_forward, "设为 B 点并循环", if (playback.loopB < 0) "未设置" else CoreBridge.formatTime(playback.loopB), selected = playback.loopEnabled) {
            if (playback.loopA < 0) vm.showMessage("请先设置 A 点")
            else if (playback.positionMs - playback.loopA < 500) vm.showMessage("B 点至少要在 A 点之后 0.5 秒")
            else PlaybackHub.setLoopB()
            vm.closeSheet()
        }
        if (playback.loopA >= 0) {
            SheetActionRow(R.drawable.ic_x, "清除循环区间", destructive = true) { PlaybackHub.clearLoop(); vm.closeSheet() }
        }
    }
}

@Composable
private fun SpeedContent(playback: PlaybackSnapshot, vm: AppViewModel) {
    SheetHeader("播放速度") { vm.closeSheet() }
    ScrollBody {
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { v ->
            val on = v == playback.speed
            SheetActionRow(if (on) R.drawable.ic_circle_check else R.drawable.ic_gauge, "${if (v == 1f) "1.0" else v}×", if (v == 1f) "正常" else null, selected = on) {
                PlaybackHub.setSpeed(v)
                vm.closeSheet()
            }
        }
    }
}

@Composable
private fun SleepContent(playback: PlaybackSnapshot, vm: AppViewModel) {
    SheetHeader("定时暂停") { vm.closeSheet() }
    ScrollBody {
        if (playback.sleepAfterCurrent) {
            SheetActionRow(R.drawable.ic_timer_off, "取消定时", "播完这首停止", selected = true) {
                PlaybackHub.setSleepAfterCurrent(false)
                vm.closeSheet()
            }
        } else if (playback.sleepEndElapsedMs > 0L) {
            val rem = (playback.sleepEndElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L).toInt()
            SheetActionRow(R.drawable.ic_timer_off, "取消定时", "剩余 ${CoreBridge.formatTime(rem)}", selected = true) {
                PlaybackHub.setSleepMinutes(0)
                vm.closeSheet()
            }
        }
        SheetActionRow(
            R.drawable.ic_timer,
            "播完这首再停",
            if (playback.sleepAfterCurrent) "已启用" else "兼容单曲循环/FM",
            selected = playback.sleepAfterCurrent,
        ) {
            val next = !playback.sleepAfterCurrent
            PlaybackHub.setSleepAfterCurrent(next)
            vm.showMessage(if (next) "将在本曲播完后暂停" else "已取消定时暂停")
            vm.closeSheet()
        }
        listOf(10, 15, 30, 45, 60, 90).forEach { min ->
            SheetActionRow(R.drawable.ic_timer, "$min 分钟后") {
                PlaybackHub.setSleepMinutes(min)
                vm.showMessage("$min 分钟后暂停播放")
                vm.closeSheet()
            }
        }
        SheetActionRow(R.drawable.ic_pencil_line, "自定义时长", "1 – 240 分钟") {
            vm.openDialog(
                ActiveDialog.TextPrompt(
                    title = "自定义定时暂停",
                    hint = "输入分钟数（1–240）",
                    initial = "20",
                    confirmLabel = "开始定时",
                    isNumber = true,
                ) { raw ->
                    val min = raw.trim().toIntOrNull()
                    if (min == null || min !in 1..240) {
                        vm.showMessage("请输入 1 到 240 之间的整数")
                    } else {
                        PlaybackHub.setSleepMinutes(min)
                        vm.showMessage("$min 分钟后暂停播放")
                        vm.closeSheet()
                    }
                },
            )
        }
    }
}

@Composable
private fun LyricOffsetButtons(adjust: (Int) -> Unit) {
    @Composable
    fun Action(label: String, delta: Int, modifier: Modifier) {
        FilledTonalButton(
            onClick = { adjust(delta) },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            modifier = modifier.heightIn(min = 48.dp),
        ) { Text(label, maxLines = 1, softWrap = false) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
        val fontScale = LocalDensity.current.fontScale
        val stacked = maxWidth < 270.dp * fontScale
        val vertical = maxWidth < 180.dp * fontScale
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (vertical) {
                Action("提前 0.2s", -200, Modifier.fillMaxWidth())
                Action("延后 0.2s", 200, Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("提前 0.2s", -200, Modifier.weight(1f))
                    if (!stacked) Action("重置", 0, Modifier.width(68.dp))
                    Action("延后 0.2s", 200, Modifier.weight(1f))
                }
            }
            if (stacked) Action("重置", 0, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun LyricPrefsContent(lib: Library, song: SongItem?, ui: AppUiState, vm: AppViewModel, onPickLyrics: (SongItem) -> Unit) {
    var onlineMatch by remember(song?.id) { mutableStateOf<app.splayer.mobile.LyricOnline.ManualMatch?>(null) }
    androidx.compose.runtime.LaunchedEffect(song?.id, ui.dataVersion) {
        onlineMatch = song?.let { app.splayer.mobile.LyricOnline.getManualMatch(lib, it) }
    }
    SheetHeader("歌词设置") { vm.closeSheet() }
    ScrollBody {
        OptionToggleRow(lib, ui.dataVersion, "逐字高亮", "lyrics.sweep", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "估算逐字时间", "lyrics.estimate", false, vm)
        OptionToggleRow(lib, ui.dataVersion, "歌词页屏幕常亮", "lyrics.keepScreenOn", false, vm)
        SheetNote("有逐字时间时按原词高亮。打开估算后，普通逐行歌词会按这一行的时长平均分配。")
        SheetActionRow(R.drawable.ic_list_ordered, "歌词来源与格式", "本地歌词库") { vm.openSheet(ActiveSheet.LyricOrder) }
        Text("歌词字号  ${ui.lyricSizeSp} sp", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
        Slider(
            value = ui.lyricSizeSp.toFloat(),
            onValueChange = { vm.setLyricSize(it.toInt()) },
            valueRange = 16f..32f,
            steps = 7,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        if (song != null) {
            val offset = CoreBridge.lyricOffset(lib, song.id)
            SheetDivider()
            SheetNote(
                song.title + "\n" + if (offset == 0) "与原时间同步" else String.format(Locale.ROOT, "歌词%s %.1f 秒", if (offset < 0) "提前" else "延后", kotlin.math.abs(offset / 1000.0)),
            )
            LyricOffsetButtons { delta -> vm.adjustLyricOffset(song.id, delta, reset = delta == 0) }
            SheetActionRow(R.drawable.ic_search, "搜索并匹配在线歌词", onlineMatch?.label()) {
                vm.openSheet(ActiveSheet.LyricMatch(song))
            }
            SheetActionRow(R.drawable.ic_save, "导出当前歌词", "LRC / 增强 LRC / TTML") {
                vm.openSheet(ActiveSheet.LyricExport(song))
            }
            SheetActionRow(R.drawable.ic_share_2, "复制歌词 / 生成海报", "PNG 海报与多行复制") {
                vm.openSheet(ActiveSheet.CopyLyrics(song))
            }
            if (CoreBridge.findSong(lib, song.id) != null) {
                SheetActionRow(R.drawable.ic_file_music, "关联本地歌词文件") { vm.closeSheet(); onPickLyrics(song) }
                if (app.splayer.mobile.LyricSources.manual(lib,song.id)) {
                    SheetActionRow(R.drawable.ic_refresh_cw, "取消本地关联并自动匹配") {
                        app.splayer.mobile.LyricSources.unpin(lib,song.id)
                        PlaybackHub.reloadLyrics()
                        vm.closeSheet()
                    }
                }
            }
        }
        SheetDivider()
        OptionToggleRow(lib, ui.dataVersion, "过滤词曲等元数据行", "lyrics.excludeMeta", false, vm)
        val cjkMode = remember(ui.dataVersion) { CoreBridge.getString(lib, "lyrics.cjkMode", app.splayer.mobile.CjkConvert.MODE_NONE) }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("简繁", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
            listOf(
                app.splayer.mobile.CjkConvert.MODE_NONE to "原文",
                app.splayer.mobile.CjkConvert.MODE_T2S to "繁 → 简",
                app.splayer.mobile.CjkConvert.MODE_S2T to "简 → 繁",
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = cjkMode == mode,
                    onClick = {
                        CoreBridge.setString(lib, "lyrics.cjkMode", mode)
                        vm.bumpDataVersion()
                    },
                    label = { Text(label) },
                )
            }
        }
        SheetActionRow(R.drawable.ic_text, "自定义排除关键词", CoreBridge.getString(lib, "lyrics.excludeKeywords", "").ifBlank { "未设置" }) {
            vm.openDialog(
                ActiveDialog.TextPrompt(
                    title = "排除歌词关键词",
                    hint = "用逗号分隔，例如：制作人,策划",
                    initial = CoreBridge.getString(lib, "lyrics.excludeKeywords", ""),
                    confirmLabel = "保存",
                ) { text ->
                    CoreBridge.setString(lib, "lyrics.excludeKeywords", text.trim())
                    vm.bumpDataVersion()
                    vm.showMessage("已更新过滤关键词")
                },
            )
        }
        val overlayContext = LocalContext.current
        val overlayEnabled = remember(ui.dataVersion) { CoreBridge.getBool(lib, app.splayer.mobile.FloatingLyricService.PREF_ENABLED, false) }
        val overlayLocked = remember(ui.dataVersion) { CoreBridge.getBool(lib, app.splayer.mobile.FloatingLyricService.PREF_LOCKED, false) }
        SheetActionRow(
            if (overlayEnabled) R.drawable.ic_circle_check else R.drawable.ic_type,
            "悬浮歌词（可选）",
            if (overlayEnabled) (if (overlayLocked) "已锁定" else "已开启") else "已关闭",
            selected = overlayEnabled,
        ) {
            if (overlayEnabled) {
                CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_ENABLED, false)
                CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_LOCKED, false)
                app.splayer.mobile.FloatingLyricService.stop(overlayContext)
                vm.bumpDataVersion()
                vm.showMessage("已关闭悬浮歌词")
            } else if (!app.splayer.mobile.FloatingLyricService.canDraw(overlayContext)) {
                runCatching {
                    val intent = Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + overlayContext.packageName),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    overlayContext.startActivity(intent)
                    vm.showMessage("请授予悬浮窗权限后再次开启")
                }.onFailure { vm.showMessage("未找到悬浮窗权限设置") }
            } else {
                CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_ENABLED, true)
                app.splayer.mobile.FloatingLyricService.start(overlayContext)
                vm.bumpDataVersion()
                vm.showMessage("已开启悬浮歌词")
            }
        }
        if (overlayEnabled && overlayLocked) {
            SheetActionRow(R.drawable.ic_lock, "解锁悬浮歌词位置") {
                app.splayer.mobile.FloatingLyricService.setLocked(overlayContext, false)
                vm.bumpDataVersion()
                vm.showMessage("已解锁悬浮歌词")
            }
        }
        OptionToggleRow(lib, ui.dataVersion, "启用在线 TTML 词库", app.splayer.mobile.LyricOnline.PREF_ONLINE_TTML, true, vm)
        OptionToggleRow(lib, ui.dataVersion, "在线歌曲自动尝试 AMLL TTML", app.splayer.mobile.LyricOnline.PREF_AUTO_TTML, false, vm)
        OptionToggleRow(lib, ui.dataVersion, "优先使用脚本逐字歌词", "preferPluginLyric", false, vm)
        OptionToggleRow(lib, ui.dataVersion, "显示歌词翻译", "translate", true, vm)
        OptionToggleRow(lib, ui.dataVersion, "显示歌词音译", "romanize", false, vm)
    }
}

@Composable
private fun ConcurrentPlaybackSwitch(checked: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = PlaybackHub::setAllowConcurrentPlayback,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("允许与其他应用同时播放", style = MaterialTheme.typography.bodyLarge)
            Text(
                "刷视频时继续播放音乐",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun AudioEngineContent(lib: Library, ui: AppUiState, playback: PlaybackSnapshot, vm: AppViewModel) {
    SheetHeader("播放与音效引擎") { vm.closeSheet() }
    ScrollBody {
        ConcurrentPlaybackSwitch(playback.allowConcurrentPlayback)
        val searchMode = remember(ui.dataVersion) { CoreBridge.getString(lib, "play.searchClickMode", "replace") }
        val listMode = remember(ui.dataVersion) { CoreBridge.getString(lib, "play.listClickMode", "replace") }
        Text("点歌队列策略", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("搜索", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilterChip(selected = searchMode == "replace", onClick = { CoreBridge.setString(lib, "play.searchClickMode", "replace"); vm.bumpDataVersion() }, label = { Text("载入整列") })
            FilterChip(selected = searchMode == "single", onClick = { CoreBridge.setString(lib, "play.searchClickMode", "single"); vm.bumpDataVersion() }, label = { Text("仅插入播放") })
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("列表", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilterChip(selected = listMode == "replace", onClick = { CoreBridge.setString(lib, "play.listClickMode", "replace"); vm.bumpDataVersion() }, label = { Text("载入整列") })
            FilterChip(selected = listMode == "single", onClick = { CoreBridge.setString(lib, "play.listClickMode", "single"); vm.bumpDataVersion() }, label = { Text("仅插入播放") })
        }
        SheetDivider()
        SheetActionRow(
            if (playback.gaplessEnabled) R.drawable.ic_circle_check else R.drawable.ic_audio_lines,
            "无缝播放",
            if (playback.gaplessEnabled) "已开启" else "已关闭",
            selected = playback.gaplessEnabled,
        ) { PlaybackHub.setGapless(!playback.gaplessEnabled) }
        SheetActionRow(
            if (playback.preloadEnabled) R.drawable.ic_circle_check else R.drawable.ic_cloud_download,
            "下一曲预载",
            if (playback.preloadedTitle.isNotEmpty()) "已就绪" else if (playback.preloadEnabled) "已开启" else "已关闭",
            selected = playback.preloadEnabled,
        ) { PlaybackHub.setPreload(!playback.preloadEnabled) }
        if (playback.preloadedTitle.isNotEmpty()) {
            SheetNote("已预载：${playback.preloadedTitle}")
        }
        SheetActionRow(
            if (playback.fadeEnabled) R.drawable.ic_circle_check else R.drawable.ic_waves,
            "暂停 / 恢复淡入淡出",
            if (playback.fadeEnabled) "200 ms" else "已关闭",
            selected = playback.fadeEnabled,
        ) { PlaybackHub.setFadeEnabled(!playback.fadeEnabled) }
        SheetActionRow(
            if (playback.spectrumEnabled) R.drawable.ic_circle_check else R.drawable.ic_chart_no_axes_column,
            "播放页实时频谱",
            if (playback.spectrumEnabled) "已开启" else "已关闭",
            selected = playback.spectrumEnabled,
        ) { PlaybackHub.setSpectrumEnabled(!playback.spectrumEnabled) }
        SheetDivider()
        Text("交叉淡入淡出", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 2, 3, 5, 8, 12).forEach { sec ->
                FilterChip(
                    selected = playback.crossfadeSec == sec,
                    onClick = { PlaybackHub.setCrossfadeSec(sec) },
                    label = { Text(if (sec == 0) "关闭" else "${sec}s") },
                )
            }
        }
        SheetDivider()
        Text("音量均衡 / ReplayGain", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(NORM_OFF to "关闭", NORM_AUTO to "自动 + RG", NORM_REPLAYGAIN to "仅 ReplayGain").forEach { (mode, label) ->
                FilterChip(
                    selected = playback.normalizationMode == mode,
                    onClick = { PlaybackHub.setNormalizationMode(mode) },
                    label = { Text(label) },
                )
            }
        }
        playback.replayGainTagDb?.let {
            SheetNote(String.format(Locale.ROOT, "当前曲目检测到 ReplayGain 标签：%+.1f dB", it))
        }
        SheetDivider()
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(String.format(Locale.ROOT, "音调 (Pitch)  %.2f×", playback.pitch), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { PlaybackHub.setPitch(1f) }) { Text("重置") }
        }
        SlimSlider(
            value = playback.pitch,
            onValueChange = { PlaybackHub.setPitch((kotlin.math.round(it * 20f) / 20f)) },
            valueRange = 0.5f..2f,
            trackHeight = 3.5.dp,
            thumbSize = 13.dp,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        SheetDivider()
        SheetActionRow(R.drawable.ic_audio_waveform, "10 段均衡器与前置增益", if (playback.eqEnabled) "已开启" else "已关闭", selected = playback.eqEnabled) {
            vm.openSheet(ActiveSheet.Equalizer)
        }
        SheetNote("音效在应用内 DSP 音频管线处理，不依赖机型均衡器接口，所有设备均可使用。")
    }
}

@Composable
private fun EqualizerContent(playback: PlaybackSnapshot, vm: AppViewModel) {
    SheetHeader("10 段均衡器") { vm.closeSheet() }
    ScrollBody {
        SheetActionRow(
            if (playback.eqEnabled) R.drawable.ic_circle_check else R.drawable.ic_power,
            "启用 DSP 均衡器",
            if (playback.eqEnabled) "已开启" else "已关闭",
            selected = playback.eqEnabled,
        ) { PlaybackHub.setEqEnabled(!playback.eqEnabled) }
        if (!playback.eqEnabled) {
            SheetNote("启用后支持前置增益、8 组预设与 31 Hz – 16 kHz 十段调节，内置软限幅防破音。")
            return@ScrollBody
        }
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EqPresets.ALL.forEach { preset ->
                FilterChip(
                    selected = playback.eqPresetId == preset.id,
                    onClick = { PlaybackHub.selectEqPreset(preset.id) },
                    label = { Text(preset.label) },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("前置", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(48.dp))
            SlimSlider(
                value = playback.eqPreampDb,
                onValueChange = { PlaybackHub.setEqPreamp(kotlin.math.round(it * 2f) / 2f) },
                valueRange = -12f..12f,
                trackHeight = 3.dp,
                thumbSize = 12.dp,
                modifier = Modifier.weight(1f),
            )
            Text(String.format(Locale.ROOT, "%+.1f dB", playback.eqPreampDb), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
        }
        SheetDivider()
        EqPresets.LABELS.forEachIndexed { idx, label ->
            val db = playback.eqBandsDb.getOrElse(idx) { 0f }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$label Hz", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                SlimSlider(
                    value = db,
                    onValueChange = { PlaybackHub.setEqBand(idx, kotlin.math.round(it * 2f) / 2f) },
                    valueRange = -12f..12f,
                    trackHeight = 3.dp,
                    thumbSize = 12.dp,
                    modifier = Modifier.weight(1f),
                )
                Text(String.format(Locale.ROOT, "%+.1f dB", db), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
            }
        }
        SheetActionRow(R.drawable.ic_rotate_ccw, "恢复平直") { PlaybackHub.resetEq() }
    }
}

@Composable
private fun StatsContent(lib: Library, vm: AppViewModel) {
    PlaybackHub.commitStats()
    val entries = CoreBridge.stats(lib)
    val totalMs = entries.sumOf { it.listenedMs }
    val totalPlays = entries.sumOf { it.plays }
    SheetHeader("听歌统计") { vm.closeSheet() }
    ScrollBody {
        SheetNote("${CoreBridge.formatDurationLong(totalMs)} · ${entries.size} 首歌 · 播放 $totalPlays 次\n保存在本机，时长为估算值。")
        entries.take(30).forEach { e ->
            SheetActionRow(R.drawable.ic_music_2, e.song.title, "${CoreBridge.formatDurationLong(e.listenedMs)} · ${e.plays} 次") {
                vm.openSheet(ActiveSheet.SongOptions(e.song))
            }
        }
        if (entries.isNotEmpty()) {
            SheetActionRow(R.drawable.ic_trash_2, "清空听歌统计", destructive = true) {
                vm.openDialog(ActiveDialog.Confirm("清空听歌统计？", "书签、收藏和最近播放将保留。", "清空") {
                    PlaybackHub.commitStats()
                    CoreBridge.clearStats(lib)
                    vm.openSheet(ActiveSheet.Stats)
                })
            }
        }
    }
}

@Composable
private fun HelpContent(vm: AppViewModel) {
    SheetHeader("手势与使用方法") { vm.openSheet(ActiveSheet.Settings) }
    ScrollBody {
        SheetNote(
            "选择文件夹会读取子文件夹、同名歌词和 MP3 内嵌同步歌词。在歌词设置中可选择本地歌词库、调整来源和格式顺序。\n\n" +
                "轻点歌曲播放。迷你播放栏左右滑动切歌，上滑或点按展开。竖屏时点封面或左右滑动切换歌词，点歌词跳转。下拉封面或顶部收起，横屏时封面和歌词并排显示。\n\n" +
                "点书签图标保存位置，每首歌保留一个书签。在「书签」页点歌曲即可从书签处播放。\n\n" +
                "长按歌曲可设为下一首、喜欢、加入歌单或移出曲库。",
        )
    }
}

@Composable
private fun PlayerToolsContent(playback: PlaybackSnapshot, ui: AppUiState, vm: AppViewModel) {
    SheetHeader("播放工具") { vm.closeSheet() }
    ScrollBody {
        ConcurrentPlaybackSwitch(playback.allowConcurrentPlayback)
        SheetActionRow(
            R.drawable.ic_repeat,
            "A-B 区间循环",
            when {
                playback.loopEnabled -> "${CoreBridge.formatTime(playback.loopA)} – ${CoreBridge.formatTime(playback.loopB)}"
                playback.loopA >= 0 -> "已设 A · ${CoreBridge.formatTime(playback.loopA)}"
                else -> "关闭"
            },
            selected = playback.loopEnabled || playback.loopA >= 0,
        ) { vm.openSheet(ActiveSheet.Loop) }
        SheetActionRow(
            R.drawable.ic_gauge,
            "播放倍速",
            "${if (playback.speed == 1f) "1.0" else playback.speed}×",
            selected = playback.speed != 1f,
        ) { vm.openSheet(ActiveSheet.Speed) }
        SheetActionRow(
            R.drawable.ic_timer,
            "定时暂停",
            when {
                playback.sleepAfterCurrent -> "播完停止"
                playback.sleepEndElapsedMs > 0L -> "计时中"
                else -> "关闭"
            },
            selected = playback.sleepAfterCurrent || playback.sleepEndElapsedMs > 0L,
        ) { vm.openSheet(ActiveSheet.Sleep) }
        SheetDivider()
        if (playback.current?.isOnline == true) {
            SheetActionRow(R.drawable.ic_globe, "音质偏好", CoreBridge.qualityName(ui.quality)) { vm.openSheet(ActiveSheet.Quality) }
        }
        SheetActionRow(R.drawable.ic_info, "音频流信息") { vm.openSheet(ActiveSheet.AudioInfo) }
        SheetActionRow(R.drawable.ic_audio_lines, "音效与交叉淡化") { vm.openSheet(ActiveSheet.AudioEngine) }
        SheetActionRow(R.drawable.ic_audio_waveform, "10 段均衡器", if (playback.eqEnabled) "已开启" else "已关闭", selected = playback.eqEnabled) {
            vm.openSheet(ActiveSheet.Equalizer)
        }
        if (playback.fmLabel.isNotEmpty()) {
            SheetDivider()
            SheetActionRow(R.drawable.ic_settings_2, "私人 FM 模式") { vm.openSheet(ActiveSheet.FmMode) }
            SheetActionRow(R.drawable.ic_power, "退出私人 FM", destructive = true) {
                PlaybackHub.leaveFm()
                vm.closeSheet()
                vm.showMessage("已退出私人 FM，保留当前队列")
            }
        }
    }
}

@Composable
private fun AboutContent(vm: AppViewModel) {
    SheetHeader("SPlayer Next") { vm.openSheet(ActiveSheet.Settings) }
    ScrollBody {
        SheetNote(
            "非官方 Android 移植版 · 0.5.1\n基于 SPlayer-Next v1.2.1，Jetpack Compose Material 3 + Media3 双引擎 + Room。\n原项目 © imsyy 及贡献者，AGPL-3.0。\nhttps://github.com/SPlayer-Dev/SPlayer-Next\n\n想边刷视频边听歌？在「播放工具」或「播放与音效引擎」中打开「允许与其他应用同时播放」。",
        )
        SheetActionRow(R.drawable.ic_refresh_cw, "检查上游更新") { vm.openSheet(ActiveSheet.UpdateCheck) }
        SheetActionRow(R.drawable.ic_info, "GNU AGPL v3") { vm.openSheet(ActiveSheet.License("LICENSE.txt", "GNU AGPL v3")) }
        SheetActionRow(R.drawable.ic_info, "Lucide 图标许可") { vm.openSheet(ActiveSheet.License("LUCIDE.txt", "Lucide 图标许可")) }
        SheetActionRow(R.drawable.ic_info, "脚本工具库许可") { vm.openSheet(ActiveSheet.License("THIRD_PARTY.txt", "脚本工具库许可")) }
    }
}

@Composable
private fun LicenseContent(lib: Library, asset: String, title: String, vm: AppViewModel) {
    val text = remember(asset) { runCatching { CoreBridge.readAssetText(lib, asset) }.getOrElse { "无法打开许可文本" } }
    SheetHeader(title) { vm.openSheet(ActiveSheet.About) }
    ScrollBody { SheetNote(text) }
}

@Composable
private fun CommentsContent(lib: Library, sheet: ActiveSheet.Comments, vm: AppViewModel) {
    val providers = remember(sheet.song.id) { CoreBridge.commentProviders(lib, sheet.song) }
    val activeLabel = sheet.data?.providerName?.takeIf { it.isNotBlank() }
        ?: providers.firstOrNull { it.first == sheet.provider }?.second
        ?: "自动"
    val title = (if (sheet.hot) "热门评论" else "最新评论") + " · 第 ${sheet.page} 页"
    SheetHeader(title) { vm.closeSheet() }
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(onClick = { vm.openComments(sheet.song, true, 1, sheet.provider) }, modifier = Modifier.weight(1f)) {
            Text("热门", fontWeight = if (sheet.hot) FontWeight.Bold else FontWeight.Normal)
        }
        FilledTonalButton(onClick = { vm.openComments(sheet.song, false, 1, sheet.provider) }, modifier = Modifier.weight(1f)) {
            Text("最新", fontWeight = if (!sheet.hot) FontWeight.Bold else FontWeight.Normal)
        }
    }
    if (providers.size > 1) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = sheet.provider == "auto",
                onClick = { vm.openComments(sheet.song, sheet.hot, 1, "auto") },
                label = { Text("自动") },
            )
            providers.forEach { (key, label) ->
                FilterChip(
                    selected = sheet.provider == key,
                    onClick = { vm.openComments(sheet.song, sheet.hot, 1, key) },
                    label = { Text(label) },
                )
            }
        }
    }
    Text(
        "来源：$activeLabel · 第 ${sheet.page} 页",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
    )
    when {
        sheet.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        sheet.error.isNotEmpty() -> SheetNote(sheet.error)
        else -> {
            val list = sheet.data?.list.orEmpty()
            val total = sheet.data?.total ?: list.size
            ScrollBody {
                if (list.isEmpty()) SheetNote("暂时没有评论")
                if (sheet.page > 1) SheetActionRow(R.drawable.ic_arrow_up, "上一页") { vm.openComments(sheet.song, sheet.hot, sheet.page - 1, sheet.provider) }
                list.forEach { c ->
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text(
                            if (c.likedCount > 0) "${c.userName} · ${c.likedCount} 赞" else c.userName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(c.text.take(1500), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                    SheetDivider()
                }
                if (list.isNotEmpty() && total > sheet.page * 15) {
                    SheetActionRow(R.drawable.ic_arrow_down, "下一页", "共 $total 条") { vm.openComments(sheet.song, sheet.hot, sheet.page + 1, sheet.provider) }
                }
            }
        }
    }
}

@Composable
fun DialogHost(lib: Library, ui: AppUiState, vm: AppViewModel) {
    ui.busyMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("请稍候") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text(msg)
                }
            },
            confirmButton = {},
        )
    }

    when (val d = ui.dialog) {
        ActiveDialog.None -> Unit
        is ActiveDialog.Info -> AlertDialog(
            onDismissRequest = { vm.closeDialog() },
            title = { Text(d.title) },
            text = { Text(d.message) },
            confirmButton = { TextButton(onClick = { vm.closeDialog() }) { Text("知道了") } },
        )
        is ActiveDialog.Confirm -> AlertDialog(
            onDismissRequest = { vm.closeDialog() },
            title = { Text(d.title) },
            text = { Text(d.message) },
            dismissButton = { TextButton(onClick = { vm.closeDialog() }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    vm.closeDialog()
                    d.onConfirm()
                }) { Text(d.confirmLabel) }
            },
        )
        is ActiveDialog.TextPrompt -> {
            var value by remember(d) { mutableStateOf(d.initial) }
            AlertDialog(
                onDismissRequest = { vm.closeDialog() },
                title = { Text(d.title) },
                text = {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        placeholder = { Text(d.hint) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = when {
                                d.isNumber -> KeyboardType.Decimal
                                d.isUrl -> KeyboardType.Uri
                                else -> KeyboardType.Text
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                dismissButton = { TextButton(onClick = { vm.closeDialog() }) { Text("取消") } },
                confirmButton = {
                    TextButton(onClick = {
                        vm.closeDialog()
                        d.onSubmit(value.trim())
                    }) { Text(d.confirmLabel) }
                },
            )
        }
        is ActiveDialog.ServerForm -> {
            var name by remember(d) { mutableStateOf(d.existing?.name ?: d.kind) }
            var url by remember(d) { mutableStateOf(d.existing?.base ?: "") }
            var user by remember(d) { mutableStateOf(d.existing?.user ?: "") }
            var pass by remember(d) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { vm.closeDialog() },
                title = { Text(d.kind) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(name, { name = it }, label = { Text("显示名称") }, singleLine = true)
                        OutlinedTextField(url, { url = it }, label = { Text("https://music.example.com") }, singleLine = true)
                        OutlinedTextField(user, { user = it }, label = { Text("用户名") }, singleLine = true)
                        OutlinedTextField(pass, { pass = it }, label = { Text("密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    }
                },
                dismissButton = { TextButton(onClick = { vm.closeDialog() }) { Text("取消") } },
                confirmButton = {
                    TextButton(onClick = {
                        val n = name.trim(); val addr = url.trim(); val u = user.trim()
                        if (n.isEmpty() || u.isEmpty() || !addr.startsWith("https://")) {
                            vm.showMessage("请填写名称、HTTPS 地址和用户名")
                        } else {
                            vm.closeDialog()
                            vm.connectServer(d.existing?.id, d.kind, n, addr, u, pass)
                        }
                    }) { Text("连接") }
                },
            )
        }
        is ActiveDialog.ReviewImport -> {
            val c = d.candidate
            val msg = "${c.name} · ${c.version}\n${c.id}\n\n" +
                if (c.existingName == null) "导入后默认停用，联网权限默认关闭。"
                else "将替换「${c.existingName}」并停用，保留原有参数。请先核对来源。"
            AlertDialog(
                onDismissRequest = { vm.closeDialog(); d.onFinished() },
                title = { Text(if (c.existingName == null) "导入音源脚本？" else "发现同名标识") },
                text = { Text(msg) },
                dismissButton = { TextButton(onClick = { vm.closeDialog(); d.onFinished() }) { Text("跳过") } },
                confirmButton = {
                    TextButton(onClick = {
                        vm.closeDialog()
                        CoreBridge.installPlugin(lib, c) { d.onFinished() }
                    }) { Text(if (c.existingName == null) "导入" else "替换") }
                },
            )
        }
        is ActiveDialog.RestoreProfile -> AlertDialog(
            onDismissRequest = { vm.closeDialog() },
            title = { Text("恢复音源设置？") },
            text = {
                Text("首选音质  ${d.qualityName}\n匹配到 ${d.matchCount} 个已安装脚本\n\n将替换当前音源偏好和优先级。脚本的参数、启用状态和联网权限保持原样。")
            },
            dismissButton = { TextButton(onClick = { vm.closeDialog() }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    vm.closeDialog()
                    vm.applySourceConfig(d.jsonText)
                }) { Text("恢复") }
            },
        )
    }
}
