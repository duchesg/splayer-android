package app.splayer.mobile.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.remember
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
    val focus = LocalFocusManager.current
    val toolbar = LocalTextToolbar.current
    val searchFocus = remember { FocusRequester() }
    fun finishEditing() {
        focus.clearFocus(force = true)
        toolbar.hide()
        kb?.hide()
    }
    fun submit() {
        if (ui.onlineQuery.isBlank()) searchFocus.requestFocus()
        else {
            finishEditing()
            vm.searchOnline(ui.onlineQuery, 1)
        }
    }
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val compact = LocalConfiguration.current.screenHeightDp < 450
    val narrow = LocalConfiguration.current.screenWidthDp < 350 || LocalDensity.current.fontScale > 1.15f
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
                OutlinedTextField(
                    value = ui.onlineQuery,
                    onValueChange = vm::setOnlineQuery,
                    placeholder = { Text(if (compact || narrow) "搜索音乐" else "歌曲、歌手或专辑", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    shape = CircleShape,
                    leadingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.clip(CircleShape).clickable {
                                finishEditing()
                                vm.openSheet(ActiveSheet.Channel)
                            }.heightIn(min = 48.dp).padding(start = 17.dp, end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(active.name, Modifier.widthIn(max = if (compact) 68.dp else 82.dp),
                                    style = MaterialTheme.typography.labelLarge, color = colors.onSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(painterResource(R.drawable.ic_chevron_down), "切换音源", Modifier.size(15.dp),
                                    tint = colors.onSurfaceVariant)
                            }
                            VerticalDivider(Modifier.height(17.dp), color = colors.outlineVariant)
                            Spacer(Modifier.width(7.dp))
                        }
                    },
                    trailingIcon = {
                        if (ui.onlineBusy) TextButton(onClick = { finishEditing(); vm.cancelSearch() }) {
                            Text("取消")
                        } else Row(verticalAlignment = Alignment.CenterVertically) {
                            if (ui.onlineQuery.isNotEmpty() && !narrow) {
                                IconButton(onClick = {
                                    vm.returnToDiscovery()
                                    searchFocus.requestFocus()
                                }) {
                                    Icon(painterResource(R.drawable.ic_x), "清空搜索", Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = ::submit) {
                                Icon(painterResource(R.drawable.ic_search), "搜索", Modifier.size(21.dp), tint = colors.onSurface)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = colors.surfaceContainer,
                        unfocusedContainerColor = colors.surfaceContainer,
                    ),
                    modifier = fieldModifier.focusRequester(searchFocus),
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
                        finishEditing()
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
                Row(
                    Modifier.widthIn(min = 48.dp).clip(CircleShape).clickable { vm.openSheet(ActiveSheet.Quality) }
                        .heightIn(min = 48.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(painterResource(R.drawable.ic_audio_lines), "播放音质", Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                    if (!compact && !(narrow && showBack)) Text(CoreBridge.qualityName(ui.quality),
                        Modifier.widthIn(max = 80.dp), style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                }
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
                                TextButton(onClick = { finishEditing(); vm.searchEntities(kind) }) { Text(label) }
                            }
                        }
                    }
                    if (ui.onlineNote.isNotEmpty()) {
                        Text(ui.onlineNote, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                    }
                }
            }
            if (!showBack && !ui.onlineBusy) {
                item(key = "online:discover") {
                    OnlineDiscovery(lib, ui, playback, vm, onRequestNotify)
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
                        finishEditing()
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
