package app.splayer.mobile.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot

@Composable
private fun LibraryIcon(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), label, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LibraryHeader(ui: AppUiState, vm: AppViewModel, count: Int, inlineTabs: Boolean) {
    val colors = MaterialTheme.colorScheme
    val kb = LocalSoftwareKeyboardController.current
    val group = ui.localGroup
    val playlist = ui.activePlaylist.isNotEmpty()
    val detail = group != null || playlist
    val title = when {
        group != null -> group.title
        playlist -> ui.activePlaylist
        ui.tab == 1 -> "我喜欢"
        ui.tab == 2 -> "听歌书签"
        else -> "音乐库"
    }
    AnimatedContent(
        targetState = ui.localSearching,
        transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(100)) },
        label = "librarySearch",
    ) { searching ->
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .padding(start = if (searching || detail || inlineTabs) 6.dp else 20.dp, end = if (searching) 16.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searching) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(focus) { focus.requestFocus() }
                LibraryIcon(R.drawable.ic_arrow_left, "返回") { kb?.hide(); vm.setLocalSearching(false) }
                OutlinedTextField(
                    value = ui.localQuery, onValueChange = vm::setLocalQuery,
                    placeholder = { Text("歌曲、歌手或专辑", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { kb?.hide() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                    ),
                    trailingIcon = {
                        if (ui.localQuery.isNotEmpty()) LibraryIcon(R.drawable.ic_x, "清空") { vm.setLocalQuery("") }
                    },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
            } else {
                if (group != null) {
                    LibraryIcon(R.drawable.ic_arrow_left, "返回" + ui.localView.label + "列表") { vm.browseLocal(ui.localView) }
                } else if (playlist) {
                    LibraryIcon(R.drawable.ic_arrow_left, "退出歌单") { vm.goTab(0) }
                }
                if (inlineTabs) {
                    Box(Modifier.weight(1f)) { LocalTabs(ui, vm) }
                } else if (detail) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$count 首", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
                        if (count > 0 && ui.localView == LocalView.Songs && LocalDensity.current.fontScale <= 1.2f) {
                            Text("$count 首", Modifier.padding(start = 9.dp),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        }
                    }
                }
                if (ui.songs.isNotEmpty()) LibraryIcon(R.drawable.ic_search, "搜索") { vm.setLocalSearching(true) }
                if (playlist) {
                    LibraryIcon(R.drawable.ic_ellipsis, "管理歌单") { vm.openSheet(ActiveSheet.EditPlaylist(ui.activePlaylist)) }
                } else {
                    LibraryIcon(R.drawable.ic_plus, "导入音乐") { vm.openSheet(ActiveSheet.Imports) }
                }
                LibraryIcon(R.drawable.ic_settings_2, "设置") { vm.openSheet(ActiveSheet.Settings) }
            }
        }
    }
}

@Composable
private fun LibraryActions(
    lib: Library, ui: AppUiState, vm: AppViewModel, rows: List<SongItem>,
    shuffle: Boolean, onRequestNotify: () -> Unit, onPickFolder: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val local = ui.tab == 0 && ui.activePlaylist.isEmpty() && ui.localGroup == null
    val canSort = local || ui.tab == 1
    val hasAccount = ui.tab == 1 && remember(lib, ui.dataVersion) { CoreBridge.neteaseAccount(lib) != null }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)) {
        val compact = maxWidth < 316.dp || LocalDensity.current.fontScale > 1.25f
        val iconOnly = maxWidth < 285.dp || (maxWidth < 360.dp && LocalDensity.current.fontScale > 1.55f)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (ui.tab == 2 || ui.localSearching) {
                    Text(
                        when {
                            ui.localSearching -> "找到 ${rows.size} 首"
                            compact -> "点歌曲跳至书签"
                            else -> "点歌曲从书签处播放"
                        },
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                } else {
                    Button(
                        onClick = {
                            onRequestNotify()
                            if (shuffle) PlaybackHub.toggleShuffle()
                            PlaybackHub.open(lib, rows.first(), rows, 0)
                        },
                        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Icon(painterResource(R.drawable.ic_play_fill), if (iconOnly) "播放全部" else null, Modifier.size(16.dp))
                        if (!iconOnly) {
                            Spacer(Modifier.width(5.dp))
                            Text(if (compact) "播放" else "播放全部", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    FilledTonalIconButton(onClick = {
                        onRequestNotify()
                        if (!shuffle) PlaybackHub.toggleShuffle()
                        PlaybackHub.open(lib, rows.random(), rows, 0)
                    }) {
                        Icon(painterResource(R.drawable.ic_shuffle), "随机播放", Modifier.size(19.dp))
                    }
                }
            }
            if (hasAccount) LibraryIcon(R.drawable.ic_heart_fill, "心动模式") {
                onRequestNotify()
                vm.loadNeteaseIntelligence()
            }
            LibraryIcon(R.drawable.ic_check_check, "多选") { vm.enterSelection(rows.first()) }
            if (canSort) LibraryIcon(R.drawable.ic_arrow_up_down, "排序") { vm.openSheet(ActiveSheet.Sort) }
            if (local) LibraryIcon(R.drawable.ic_refresh_cw, "重新扫描") {
                if (ui.folders.isEmpty()) onPickFolder() else CoreBridge.refreshFolders(lib)
            }
            if (ui.tab == 2) LibraryIcon(R.drawable.ic_rotate_ccw, "跳回时提前") { vm.openSheet(ActiveSheet.PreRoll) }
            if (ui.tab == 3) LibraryIcon(R.drawable.ic_trash_2, "清空记录") {
                vm.openDialog(ActiveDialog.Confirm("清空最近播放？", "不会删除歌曲、收藏和书签。", "清空") {
                    CoreBridge.clearHistory(lib)
                })
            }
        }
    }
}

@Composable
fun LibraryScreen(
    lib: Library,
    ui: AppUiState,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
    onRequestNotify: () -> Unit,
    onPickFolder: () -> Unit,
    onPickFiles: () -> Unit,
) {
    val hostView = androidx.compose.ui.platform.LocalView.current
    val rows = remember(ui.tab, ui.dataVersion, ui.localGroup, ui.localView, ui.localQuery, ui.sortMode, ui.activePlaylist) { vm.visibleLocalRows(ui) }
    val local = ui.tab == 0 && ui.activePlaylist.isEmpty()
    val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 450
    val group = if (local) ui.localGroup else null
    val discStarts = remember(rows, group) {
        if (group != null && ui.localView == LocalView.Albums && rows.any { it.discNo > 1 })
            rows.distinctBy { it.discNo.coerceAtLeast(1) }.associate { it.id to it.discNo.coerceAtLeast(1) } else emptyMap()
    }
    val kb = LocalSoftwareKeyboardController.current

    Column(modifier = Modifier.fillMaxSize()) {
        val tabs = (local || ui.tab == 3) && !ui.localSearching && !ui.selectMode && ui.songs.isNotEmpty()
        val inlineTabs = short && tabs && group == null
        LibraryHeader(ui, vm, rows.size, inlineTabs)
        AnimatedVisibility(visible = ui.scanning) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(ui.scanProgress, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
            }
        }

        if (tabs && !short) LocalTabs(ui, vm)
        if (rows.isEmpty()) {
            LibraryEmptyState(ui, onPickFolder, onPickFiles) { vm.goTab(0) }
        } else {
            if (local && group == null && ui.localView != LocalView.Songs) {
                key(ui.localView) { LocalGroups(lib, rows, ui, vm) }
                return@Column
            }
            if (ui.selectMode) {
                val chosen = rows.filter { it.id in ui.selectedIds }
                val allSel = rows.isNotEmpty() && rows.all { it.id in ui.selectedIds }
                SelectionActionBar(
                    selectedCount = chosen.size,
                    allSelected = allSel,
                    inPlaylist = ui.activePlaylist.isNotEmpty(),
                    onToggleAll = { vm.selectAll(rows) },
                    onClose = { vm.clearSelection() },
                    onEnqueue = {
                        onRequestNotify()
                        val n = PlaybackHub.enqueueAll(lib, chosen)
                        vm.clearSelection()
                        vm.showMessage(if (n > 0) "已加入播放队列 $n 首" else "所选歌曲已在队列中")
                    },
                    onAddPlaylist = {
                        vm.openSheet(ActiveSheet.AddToPlaylist(chosen))
                    },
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
                    onRemoveFromPlaylist = if (ui.activePlaylist.isNotEmpty()) {
                        {
                            val plName = ui.activePlaylist
                            vm.openDialog(ActiveDialog.Confirm("移出 ${chosen.size} 首歌曲？", "仅从「$plName」移除，不删除原文件、收藏和书签。", "移出") {
                                val removed = CoreBridge.removeSongsFromPlaylist(lib, plName, chosen.map { it.id })
                                vm.clearSelection()
                                vm.showMessage("已从「$plName」移出 $removed 首")
                            })
                        }
                    } else null,
                )
            } else if (!short) {
                LibraryActions(lib, ui, vm, rows, playback.shuffle, onRequestNotify, onPickFolder)
            }

            val listState = key(ui.tab, ui.localView, group, ui.activePlaylist) { rememberLazyListState() }
            LaunchedEffect(ui.localQuery) {
                if (ui.localSearching) listState.scrollToItem(0)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
            ) {
                if (short && !ui.selectMode) {
                    item {
                        LibraryActions(lib, ui, vm, rows, playback.shuffle, onRequestNotify, onPickFolder)
                    }
                }
                items(rows, key = { it.id }) { song ->
                    discStarts[song.id]?.let { number ->
                        Text("第 " + number + " 碟", Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    val isBookmarkTab = ui.tab == 2
                    val timeText = if (isBookmarkTab) {
                        CoreBridge.formatTime(CoreBridge.markOf(lib, song.id))
                    } else if (song.durationMs > 0) CoreBridge.formatTime(song.durationMs) else ""
                    SongRow(
                        lib = lib,
                        song = song,
                        isCurrent = playback.current?.id == song.id,
                        timeText = timeText,
                        highlightTime = isBookmarkTab,
                        selectable = ui.selectMode,
                        selected = song.id in ui.selectedIds,
                        onClick = {
                            if (ui.selectMode) {
                                vm.toggleSelection(song.id)
                                return@SongRow
                            }
                            kb?.hide()
                            onRequestNotify()
                            if (isBookmarkTab) {
                                val mark = CoreBridge.markOf(lib, song.id)
                                if (mark >= 0) {
                                    val to = CoreBridge.cuePosition(mark, CoreBridge.leadSeconds(lib))
                                    if (playback.current?.id == song.id) {
                                        PlaybackHub.clearLoop()
                                        PlaybackHub.seek(to)
                                        PlaybackHub.play(lib)
                                    } else {
                                        PlaybackHub.open(lib, song, CoreBridge.localQueue(lib, song), to)
                                    }
                                    vm.setExpanded(true)
                                }
                            } else {
                                if (playback.current?.id == song.id && (group == null || playback.queue.map { it.id } == rows.map { it.id })) {
                                    PlaybackHub.play(lib)
                                } else if (CoreBridge.getString(lib, "play.listClickMode", "replace") == "single" && playback.current != null) {
                                    PlaybackHub.playInPlace(lib, song, 0)
                                } else {
                                    PlaybackHub.open(lib, song, rows, 0)
                                }
                                vm.setExpanded(true)
                            }
                        },
                        onLongClick = {
                            app.splayer.mobile.Haptics.select(hostView)
                            if (ui.selectMode) vm.toggleSelection(song.id)
                            else vm.enterSelection(song)
                        },
                        onMore = {
                            if (isBookmarkTab) vm.openSheet(ActiveSheet.Bookmark(song))
                            else vm.openSheet(ActiveSheet.SongOptions(song))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    ui: AppUiState,
    onPickFolder: () -> Unit,
    onPickFiles: () -> Unit,
    onGoLibrary: () -> Unit,
) {
    val first = ui.tab == 0 && !ui.localSearching && ui.activePlaylist.isEmpty()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            val icon = when {
                ui.localSearching -> R.drawable.ic_search
                ui.tab == 1 -> R.drawable.ic_heart
                ui.tab == 2 -> R.drawable.ic_bookmark
                ui.tab == 3 -> R.drawable.ic_history
                else -> R.drawable.ic_library
            }
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(22.dp))
        val title = when {
            ui.localSearching -> "没有找到歌曲"
            ui.activePlaylist.isNotEmpty() -> "歌单里还没有歌曲"
            ui.tab == 0 -> "把音乐带进来"
            ui.tab == 1 -> "还没有喜欢的歌"
            ui.tab == 2 -> "还没有听歌书签"
            else -> "还没有播放记录"
        }
        val desc = when {
            ui.localSearching -> "换个关键词，或在音乐库里搜索"
            ui.activePlaylist.isNotEmpty() -> "在歌曲菜单中点「加入歌单」，也可以保存整个播放队列"
            ui.tab == 0 -> "添加音乐文件夹，或从手机里挑选几首歌"
            ui.tab == 1 -> "轻点播放页的爱心，收藏喜欢的歌"
            ui.tab == 2 -> "点播放页的书签图标，记下喜欢的瞬间"
            else -> "播放过的歌曲会出现在这里"
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(desc, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        if (first) {
            Button(onClick = onPickFolder, modifier = Modifier.width(240.dp).heightIn(min = 50.dp)) {
                Icon(painterResource(R.drawable.ic_folder_plus), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("添加音乐文件夹")
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onPickFiles, modifier = Modifier.width(240.dp).heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_file_audio_2), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("选择歌曲")
            }
        } else {
            FilledTonalButton(onClick = onGoLibrary) {
                Icon(painterResource(R.drawable.ic_library), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("前往音乐库")
            }
        }
    }
}
