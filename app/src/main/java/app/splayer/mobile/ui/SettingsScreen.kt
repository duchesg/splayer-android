package app.splayer.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Haptics
import app.splayer.mobile.LastfmAuth
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.player.EqPresets
import app.splayer.mobile.player.PlaybackSnapshot

internal val LocalSettingsPage = staticCompositionLocalOf { false }

internal fun ActiveSheet.isSettingsPage() = when (this) {
    ActiveSheet.Theme, ActiveSheet.AudioEngine, ActiveSheet.OnlineSettings, ActiveSheet.DeviceAdapt,
    ActiveSheet.Help, ActiveSheet.About, ActiveSheet.Equalizer, ActiveSheet.Stats, ActiveSheet.Plugins,
    ActiveSheet.Folders, ActiveSheet.Servers, ActiveSheet.Storage, ActiveSheet.Backup,
    ActiveSheet.Lastfm, ActiveSheet.LyricOrder, ActiveSheet.Playlists, is ActiveSheet.LyricPrefs -> true
    else -> false
}

@Composable
internal fun SettingsPage(page: ActiveSheet, content: @Composable () -> Unit) {
    val enter = remember(page.javaClass) { Animatable(0f) }
    LaunchedEffect(enter) { enter.animateTo(1f, tween(220)) }
    Surface(Modifier.fillMaxSize().graphicsLayer {
        translationX = (1f - enter.value) * 46.dp.toPx()
        alpha = enter.value
    }, color = MaterialTheme.colorScheme.background) {
        CompositionLocalProvider(LocalSettingsPage provides true) {
            Box(Modifier.safeDrawingPadding().imePadding().fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(vertical = 6.dp)) { content() }
            }
        }
    }
}

private data class Setting(
    val title: String, val icon: Int, val screen: ActiveSheet, val value: String = "", val keywords: String = "",
)

@Composable
internal fun SettingsScreen(lib: Library, ui: AppUiState, playback: PlaybackSnapshot, vm: AppViewModel) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    val term = query.trim()
    fun back() {
        if (query.isNotEmpty()) {
            query = ""
            focus.clearFocus()
        } else vm.closeSettings()
    }
    BackHandler(ui.settingsOpen && ui.sheet == ActiveSheet.None && ui.dialog == ActiveDialog.None) { back() }
    LaunchedEffect(term) { if (term.isNotEmpty()) state.scrollToItem(0) }
    val connected = remember(ui.dataVersion, ui.sheet) { LastfmAuth.current(lib) != null }
    val groups = listOf(
        "播放体验" to buildList {
            add(Setting("外观与主题", R.drawable.ic_sun, ActiveSheet.Theme,
                listOf("跟随系统","浅色","深色").getOrNull(ui.themeMode).orEmpty(), "颜色 壁纸 动态取色 纯黑 日间 夜间 AMOLED"))
            add(Setting("播放与音效引擎", R.drawable.ic_audio_lines, ActiveSheet.AudioEngine,
                if (playback.allowConcurrentPlayback) "同时播放" else if (playback.crossfadeSec > 0) "交叉 ${playback.crossfadeSec}s" else "",
                "允许与其他应用同时播放 多应用 声音 混音 音频焦点 预载 淡入淡出 无缝播放 交叉淡化 频谱 音量均衡 队列"))
            add(Setting("歌词设置", R.drawable.ic_type, ActiveSheet.LyricPrefs(playback.current), "${ui.lyricSizeSp} sp",
                "逐字高亮 自动生成 模糊 上浮 动效 译文 翻译 音译 偏移 对齐 悬浮歌词 字号 歌词导出 海报 常亮"))
            add(Setting("10 段均衡器", R.drawable.ic_audio_waveform, ActiveSheet.Equalizer,
                if (playback.eqEnabled) EqPresets.byId(playback.eqPresetId)?.label ?: "自定义" else "已关闭", "EQ 低音 预设"))
            add(Setting("跳回书签时提前", R.drawable.ic_bookmark, ActiveSheet.PreRoll, "${ui.leadSeconds} 秒"))
            if (playback.current != null) add(Setting("定时暂停", R.drawable.ic_timer, ActiveSheet.Sleep, keywords = "睡眠"))
            add(Setting("系统与设备适配", R.drawable.ic_smartphone, ActiveSheet.DeviceAdapt, keywords = "手势 触感 震动 后台 电池 小组件 通知"))
        },
        "音源与网络" to listOf(
            Setting("音源管理", R.drawable.ic_puzzle, ActiveSheet.Plugins, "${ui.plugins.size} 个", "脚本 导入 插件"),
            Setting("在线音源设置", R.drawable.ic_globe, ActiveSheet.OnlineSettings, CoreBridge.qualityName(ui.quality), "音质 网易云 登录 账号 云歌单 脚本 优先级 回退"),
            Setting("自建曲库", R.drawable.ic_server, ActiveSheet.Servers, "${ui.servers.size} 个", "服务器 Subsonic Jellyfin Emby"),
            Setting("Last.fm 记录", R.drawable.ic_radio, ActiveSheet.Lastfm, if (connected) "已连接" else ""),
        ),
        "曲库与存储" to listOf(
            Setting("我的歌单", R.drawable.ic_list_music, ActiveSheet.Playlists, "${ui.playlistNames.size} 个"),
            Setting("音乐文件夹", R.drawable.ic_folders, ActiveSheet.Folders, "${ui.folders.size} 个", "本地 扫描"),
            Setting("下载与缓存", R.drawable.ic_download, ActiveSheet.Storage, keywords = "离线 清理 容量"),
            Setting("曲库备份与恢复", R.drawable.ic_save, ActiveSheet.Backup, keywords = "数据 歌单 书签 导入 导出"),
            Setting("听歌统计", R.drawable.ic_chart_no_axes_column, ActiveSheet.Stats, keywords = "时长"),
        ),
        "支持" to listOf(
            Setting("手势与使用方法", R.drawable.ic_circle_help, ActiveSheet.Help, keywords = "帮助"),
            Setting("检查更新", R.drawable.ic_refresh_cw, ActiveSheet.UpdateCheck),
            Setting("关于 SPlayer Next", R.drawable.ic_info, ActiveSheet.About, app.splayer.mobile.BuildConfig.VERSION_NAME, "版本 许可 开源"),
        ),
    ).mapNotNull { (group, entries) ->
        entries.filter { "$group ${it.title} ${it.keywords} ${it.value}".contains(term, ignoreCase = true) }
            .takeIf { it.isNotEmpty() }?.let { group to it }
    }
    val hidden = ui.sheet.isSettingsPage()
    Surface(Modifier.fillMaxSize().then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier),
        color = colors.background) {
        Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                SettingsTitle("设置", ::back)
                LazyColumn(state = state, modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 30.dp)) {
                    item("search") {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            placeholder = { Text("搜索设置", style = MaterialTheme.typography.bodyLarge) },
                            shape = CircleShape,
                            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(19.dp)) },
                            trailingIcon = if (query.isEmpty()) null else ({
                                IconButton(onClick = { query = "" }) { Icon(painterResource(R.drawable.ic_x), "清空搜索", Modifier.size(19.dp)) }
                            }),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surfaceContainer, unfocusedContainerColor = colors.surfaceContainer,
                                focusedBorderColor = colors.primary, unfocusedBorderColor = Color.Transparent,
                            ),
                        )
                    }
                    if (groups.isEmpty()) item {
                        Text("没有匹配的设置", Modifier.padding(16.dp), color = colors.onSurfaceVariant)
                    }
                    groups.forEach { (group, entries) ->
                        item(group) {
                            Text(group, Modifier.padding(start = 6.dp, top = 21.dp, bottom = 9.dp),
                                color = colors.primary, style = MaterialTheme.typography.labelLarge)
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.surfaceContainerLow)) {
                                entries.forEachIndexed { i, entry ->
                                    if (i > 0) HorizontalDivider(Modifier.padding(start = 62.dp, end = 16.dp),
                                        color = colors.outlineVariant.copy(alpha = .46f), thickness = .6.dp)
                                    Row(Modifier.fillMaxWidth().clickable {
                                        focus.clearFocus()
                                        vm.openSheet(entry.screen)
                                    }.heightIn(min = 61.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        val tone = when (i % 3) {
                                            1 -> colors.tertiary
                                            2 -> colors.secondary
                                            else -> colors.primary
                                        }
                                        Box(Modifier.size(35.dp).background(tone.copy(alpha = .115f), RoundedCornerShape(12.dp)),
                                            contentAlignment = Alignment.Center) {
                                            Icon(painterResource(entry.icon), null, Modifier.size(19.dp), tint = tone)
                                        }
                                        Text(entry.title, Modifier.weight(1f).padding(start = 12.dp, end = 5.dp),
                                            style = MaterialTheme.typography.bodyLarge)
                                        if (entry.value.isNotBlank()) Text(entry.value, Modifier.widthIn(max = 83.dp),
                                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(painterResource(R.drawable.ic_chevron_right), null,
                                            Modifier.padding(start = 5.dp).size(16.dp), tint = colors.outline)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsTitle(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 4.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) {
            Icon(painterResource(R.drawable.ic_arrow_left), "返回", Modifier.size(23.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ThemeSamples(ui: AppUiState, vm: AppViewModel) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().padding(14.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val system = if (LocalDensity.current.fontScale > 1.15f) "系统" else "跟随系统"
        listOf(system, "浅色", "深色").forEachIndexed { index, name ->
            val selected = ui.themeMode == index
            val line by animateColorAsState(if (selected) colors.primary else colors.outlineVariant, label = "themeBorder")
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                .selectable(selected, role = Role.RadioButton) { Haptics.tick(view); vm.setThemeMode(index) }
                .border(if (selected) 2.dp else 1.dp, line, RoundedCornerShape(18.dp))
                .padding(horizontal = 7.dp, vertical = 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val paper = Color(0xFFFFF8F8)
                val ink = Color(0xFF24242C)
                fun swatch(a: Color,b: Color) = when (index) {
                    0 -> Brush.linearGradient(0f to a,.5f to a,.5f to b,1f to b)
                    1 -> Brush.linearGradient(listOf(a,a))
                    else -> Brush.linearGradient(listOf(b,b))
                }
                Column(Modifier.widthIn(max = 84.dp).fillMaxWidth().background(swatch(paper,ink), RoundedCornerShape(12.dp))
                    .padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(7.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF7762A7), Color(0xFFFFA183)))))
                    Box(Modifier.fillMaxWidth(.7f).height(4.dp).background(swatch(ink,paper), CircleShape))
                    Box(Modifier.fillMaxWidth().height(3.dp).background(lerp(ink,paper,.5f), CircleShape))
                }
                Text(name, style = MaterialTheme.typography.labelLarge, color = if (selected) colors.primary else colors.onSurface)
            }
        }
    }
}
