package app.splayer.mobile.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot

@Composable
fun OnlineScreen(
    lib: Library,
    ui: AppUiState,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
    onRequestNotify: () -> Unit,
) {
    val hostView = androidx.compose.ui.platform.LocalView.current
    val active = vm.selectedChoice()
    val kb = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 450
    val results = ui.onlineResults.isNotEmpty()
    val showBack = results || ui.submittedQuery.isNotEmpty()
    val selecting = results && ui.selectMode
    val showKinds = active.plugin.isEmpty() && active.source in setOf("wy", "kg", "tx") &&
        ui.onlineQuery.isNotBlank()
    LaunchedEffect(ui.submittedQuery, ui.channelId, results) {
        listState.scrollToItem(0)
    }

    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            val chosen = ui.onlineResults.filter { it.id in ui.selectedIds }
            val allSel = ui.onlineResults.isNotEmpty() && ui.onlineResults.all { it.id in ui.selectedIds }
            SelectionActionBar(
                selectedCount = chosen.size,
                allSelected = allSel,
                inPlaylist = false,
                onToggleAll = { vm.selectAll(ui.onlineResults) },
                onClose = { vm.clearSelection() },
                onEnqueue = {
                    onRequestNotify()
                    val n = PlaybackHub.enqueueAll(lib, chosen)
                    vm.clearSelection()
                    vm.showMessage(if (n > 0) "已加入播放队列 $n 首" else "所选歌曲已在队列中")
                },
                onAddPlaylist = { vm.openSheet(ActiveSheet.AddToPlaylist(chosen)) },
                onDownload = {
                    onRequestNotify()
                    val res = app.splayer.mobile.Downloads.startBatch(lib, chosen)
                    vm.clearSelection()
                    val msg = buildString {
                        append("已加入下载 ${res.started} 首")
                        if (res.skipped > 0) append("，跳过 ${res.skipped} 首")
                        if (res.blockedByPlugin) append("（请先在下载与缓存中允许脚本下载）")
                    }
                    vm.showMessage(msg)
                },
                onLike = {
                    val n = CoreBridge.setLikedBatch(lib, chosen, true)
                    vm.clearSelection()
                    vm.showMessage(if (n > 0) "已添加 $n 首到我喜欢" else "所选歌曲已在喜欢中")
                },
            )
        } else {
            val search: @Composable (Modifier) -> Unit = { fieldModifier ->
                // Persistent MD3 Search Bar (never loses focus on state updates)
                OutlinedTextField(
                    value = ui.onlineQuery,
                    onValueChange = { vm.setOnlineQuery(it) },
                    placeholder = { Text("搜索歌曲或歌手", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    leadingIcon = {
                        Icon(painterResource(R.drawable.ic_search), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        TextButton(onClick = {
                            if (ui.onlineBusy) vm.cancelSearch()
                            else { kb?.hide(); vm.searchOnline(ui.onlineQuery, 1) }
                        }) {
                            Text(if (ui.onlineBusy) "取消" else "搜索", fontWeight = FontWeight.SemiBold)
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        kb?.hide()
                        vm.searchOnline(ui.onlineQuery, 1)
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = fieldModifier,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = if (showBack) 6.dp else 20.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showBack) {
                    IconButton(onClick = {
                        kb?.hide()
                        vm.returnToDiscovery()
                    }) {
                        Icon(painterResource(R.drawable.ic_arrow_left), "返回发现", tint = colors.onSurfaceVariant)
                    }
                }
                if (compact) search(Modifier.weight(1f).padding(end = 10.dp))
                else Text(
                    if (showBack) "搜索结果" else "发现",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.openSheet(ActiveSheet.Plugins) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_puzzle), "音源管理", tint = colors.onSurfaceVariant, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = { vm.openSheet(ActiveSheet.OnlineSettings) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_settings_2), "在线设置", tint = colors.onSurfaceVariant, modifier = Modifier.size(21.dp))
                }
            }

            if (!compact) search(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        if (ui.onlineBusy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(3.dp))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (!selecting) {
                item(key = "online:options") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SearchOption(active.name, R.drawable.ic_globe, Modifier.weight(1f, fill = false)) {
                            vm.openSheet(ActiveSheet.Channel)
                        }
                        SearchOption(CoreBridge.qualityName(ui.quality), R.drawable.ic_audio_lines) {
                            vm.openSheet(ActiveSheet.Quality)
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showKinds,
                        enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                        exit = fadeOut(tween(100)) + shrinkVertically(tween(140)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                        ) {
                            for ((kind, label) in listOf("album" to "搜专辑", "artist" to "搜歌手", "playlist" to "搜歌单")) {
                                TextButton(onClick = { kb?.hide(); vm.searchEntities(kind) }) { Text(label) }
                            }
                        }
                    }
                    if (ui.onlineNote.isNotEmpty()) {
                        Text(ui.onlineNote, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                    }
                }
            }
            if (!results && !ui.onlineBusy) {
                item(key = "online:discover") {
                    OnlineDiscovery(CoreBridge.hasNeteaseSession(lib), vm, onRequestNotify)
                }
            }
            if (results && !selecting) {
                item(key = "online:actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("共 ${ui.onlineResults.size} 首", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.enterSelection(ui.onlineResults.first()) }, modifier = Modifier.size(48.dp)) {
                            Icon(painterResource(R.drawable.ic_check_check), "多选", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                        }
                        IconButton(onClick = { vm.openSheet(ActiveSheet.AddToPlaylist(ui.onlineResults)) }, modifier = Modifier.size(48.dp)) {
                            Icon(painterResource(R.drawable.ic_list_plus), "全部加入歌单", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                        }
                        TextButton(onClick = {
                            onRequestNotify()
                            if (playback.shuffle) PlaybackHub.toggleShuffle()
                            PlaybackHub.open(lib, ui.onlineResults.first(), ui.onlineResults, 0)
                        }) {
                            Text("播放全部", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            items(ui.onlineResults, key = { "track:" + it.id }) { song ->
                SongRow(
                    lib = lib,
                    song = song,
                    isCurrent = playback.current?.id == song.id,
                    timeText = if (song.durationMs > 0) CoreBridge.formatTime(song.durationMs) else "",
                    highlightTime = false,
                    selectable = ui.selectMode,
                    selected = song.id in ui.selectedIds,
                    onClick = {
                        if (ui.selectMode) {
                            vm.toggleSelection(song.id)
                            return@SongRow
                        }
                        kb?.hide()
                        onRequestNotify()
                        if (playback.current?.id == song.id && playback.fmLabel.isEmpty() && playback.failure.isEmpty()) {
                            PlaybackHub.play(lib)
                        } else if (CoreBridge.getString(lib, "play.searchClickMode", "replace") == "single" && playback.current != null && playback.fmLabel.isEmpty()) {
                            PlaybackHub.playInPlace(lib, song, 0)
                        } else {
                            PlaybackHub.open(lib, song, ui.onlineResults, 0)
                        }
                        vm.setExpanded(true)
                    },
                    onLongClick = {
                        app.splayer.mobile.Haptics.select(hostView)
                        if (ui.selectMode) vm.toggleSelection(song.id)
                        else vm.enterSelection(song)
                    },
                    onMore = { vm.openSheet(ActiveSheet.SongOptions(song)) },
                )
            }
            if (ui.onlineHasMore) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        FilledTonalButton(
                            enabled = !ui.onlineBusy,
                            onClick = { vm.searchOnline(ui.submittedQuery, ui.onlinePage + 1) },
                        ) {
                            Text(if (ui.onlineBusy) "正在加载…" else "加载更多")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchOption(label: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(CircleShape).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val colors = MaterialTheme.colorScheme
        Icon(painterResource(icon), null, Modifier.size(17.dp), tint = colors.primary)
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun OnlineDiscovery(loggedIn: Boolean, vm: AppViewModel, onRequestNotify: () -> Unit) {
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 450
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 2.dp else 6.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DiscoveryTile(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                title = "私人 FM",
                note = if (loggedIn) "为你播放" else "访客试听",
                icon = R.drawable.ic_play_fill,
                fm = true,
            ) { onRequestNotify(); vm.loadNeteaseFm() }
            DiscoveryTile(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                title = if (loggedIn) "每日推荐" else "排行榜",
                note = if (loggedIn) "每日精选" else "热歌与新歌",
                icon = if (loggedIn) R.drawable.ic_sun else R.drawable.ic_chart_no_axes_column,
                fm = false,
            ) {
                if (loggedIn) vm.loadNeteaseDaily() else vm.openWyCharts()
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val shortcuts = if (loggedIn) listOf(
                Triple(R.drawable.ic_heart_fill, "心动模式") { onRequestNotify(); vm.loadNeteaseIntelligence() },
                Triple(R.drawable.ic_cloud, "云歌单") { vm.loadNeteasePlaylists() },
                Triple(R.drawable.ic_chart_no_axes_column, "排行榜") { vm.openWyCharts() },
                Triple(R.drawable.ic_server, "自建库") { vm.openSheet(ActiveSheet.Servers) },
            ) else listOf(
                Triple(R.drawable.ic_user_round, "网易云") { vm.openSheet(ActiveSheet.NeteaseAccount) },
                Triple(R.drawable.ic_list_music, "打开歌单") {
                    vm.openDialog(ActiveDialog.TextPrompt("网易云公开歌单", "粘贴完整链接或输入歌单编号", "", "读取", isUrl = true) {
                        vm.openNeteasePlaylist(it)
                    })
                },
                Triple(R.drawable.ic_link, "音频链接") {
                    vm.openDialog(ActiveDialog.TextPrompt("打开音频或播放列表", "https://", "", "继续", isUrl = true) {
                        if (!it.startsWith("https://")) vm.showMessage("请填写以 https:// 开头的地址")
                        else vm.openDirectUrl(it)
                    })
                },
                Triple(R.drawable.ic_server, "自建库") { vm.openSheet(ActiveSheet.Servers) },
            )
            shortcuts.forEach { (iconRes, label, action) ->
                if (compact) {
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = action).heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(iconRes), null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                } else Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = action).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(iconRes), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
                    }
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }

        if (loggedIn) Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            SheetActionRow(R.drawable.ic_user_round, "网易云账号", "同步与偏好") { vm.openSheet(ActiveSheet.NeteaseAccount) }
            SheetActionRow(R.drawable.ic_link, "打开歌单或音频链接") { vm.openSheet(ActiveSheet.OpenLink) }
        }
    }
}

@Composable
private fun DiscoveryTile(
    modifier: Modifier,
    title: String,
    note: String,
    icon: Int,
    fm: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surface = if (fm) colors.primaryContainer else colors.tertiaryContainer
    val accent = if (fm) colors.primary else colors.tertiary
    val ink = if (fm) colors.onPrimaryContainer else colors.onTertiaryContainer
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = surface,
        contentColor = ink,
    ) {
        Box {
            // Offset grooves on the FM tile and a small sun on its companion.
            Canvas(Modifier.matchParentSize()) {
                val radius = size.minDimension * .45f
                val center = Offset(size.width * .9f, size.height * .12f)
                if (fm) {
                    repeat(5) { n ->
                        drawCircle(accent.copy(alpha = .12f), radius * (.4f + n * .2f), center,
                            style = Stroke(2.dp.toPx()))
                    }
                } else {
                    drawCircle(accent.copy(alpha = .08f), radius, center)
                    drawCircle(accent.copy(alpha = .12f), radius * .66f, center)
                }
            }
            val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 450
            val badge: @Composable () -> Unit = {
                Box(
                    modifier = Modifier.size(35.dp).background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(icon), null, Modifier.size(19.dp),
                        tint = if (fm) colors.onPrimary else colors.onTertiary)
                }
            }
            if (compact) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    badge()
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Column(Modifier.padding(16.dp)) {
                    badge()
                    Spacer(Modifier.height(17.dp))
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(3.dp))
                    Text(note, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = .8f))
                }
            }
        }
    }
}
