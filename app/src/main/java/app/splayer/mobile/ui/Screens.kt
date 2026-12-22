package app.splayer.mobile.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayerBar(
    lib: Library,
    playback: PlaybackSnapshot,
    onExpand: () -> Unit,
    onQueue: () -> Unit,
    onRequestNotify: () -> Unit,
) {
    val song = playback.current ?: return
    val progress = if (playback.durationMs > 0) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 1.dp,
        shadowElevation = 3.dp,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .pointerInput(song.id) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onHorizontalDrag = { _, d -> dx += d },
                    onDragEnd = {
                        if (dx > 80f) PlaybackHub.step(-1)
                        else if (dx < -80f) PlaybackHub.step(1)
                    },
                )
            }
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onVerticalDrag = { _, d -> dy += d },
                    onDragEnd = { if (dy < -55f) onExpand() },
                )
            }
            .clickable(onClick = onExpand),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SongArtwork(
                    lib = lib,
                    song = song,
                    modifier = Modifier.size(42.dp),
                    cornerRadius = 10.dp,
                    preloaded = playback.cover,
                    fetchOnline = song.isOnline,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        song.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    )
                    Text(
                        if (playback.isResolving) playback.origin.ifEmpty { "正在解析…" } else song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        onRequestNotify()
                        PlaybackHub.toggle(lib)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painterResource(if (playback.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill),
                        contentDescription = if (playback.isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
                IconButton(onClick = onQueue, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_list_music),
                        contentDescription = "播放队列",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                strokeCap = StrokeCap.Butt,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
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
    val rows = androidx.compose.runtime.remember(ui.tab, ui.dataVersion, ui.localGroup, ui.localView, ui.localQuery, ui.sortMode, ui.activePlaylist) { vm.visibleLocalRows(ui) }
    val local = ui.tab == 0 && ui.activePlaylist.isEmpty()
    val group = if (local) ui.localGroup else null
    val discStarts = androidx.compose.runtime.remember(rows, group) {
        if (group != null && ui.localView == LocalView.Albums && rows.any { it.discNo > 1 })
            rows.distinctBy { it.discNo.coerceAtLeast(1) }.associate { it.id to it.discNo.coerceAtLeast(1) } else emptyMap()
    }
    val kb = LocalSoftwareKeyboardController.current

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!ui.localSearching) {
                if (ui.activePlaylist.isEmpty()) {
                    Text(
                        "音乐库",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                } else {
                    Text(
                        ui.activePlaylist,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (ui.activePlaylist.isNotEmpty()) {
                    IconButton(onClick = { vm.goTab(0) }, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_left), "退出歌单", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
                    }
                }
                if (ui.songs.isNotEmpty()) {
                    IconButton(onClick = { vm.setLocalSearching(true) }, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_search), "搜索", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
                    }
                }
                if (ui.activePlaylist.isEmpty()) {
                    IconButton(onClick = { vm.openSheet(ActiveSheet.Imports) }, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_plus), "导入音乐", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
                    }
                } else {
                    IconButton(onClick = { vm.openSheet(ActiveSheet.EditPlaylist(ui.activePlaylist)) }, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.ic_ellipsis), "管理歌单", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
                    }
                }
                IconButton(onClick = { vm.openSheet(ActiveSheet.Settings) }, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.ic_settings_2), "设置", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
                }
            } else {
                IconButton(onClick = { kb?.hide(); vm.setLocalSearching(false) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_left), "返回", tint = MaterialTheme.colorScheme.onBackground)
                }
                OutlinedTextField(
                    value = ui.localQuery,
                    onValueChange = { vm.setLocalQuery(it) },
                    placeholder = { Text("搜索歌曲、歌手或专辑") },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { kb?.hide() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    trailingIcon = {
                        IconButton(onClick = {
                            if (ui.localQuery.isEmpty()) vm.setLocalSearching(false) else vm.setLocalQuery("")
                        }) {
                            Icon(painterResource(R.drawable.ic_x), "清空", modifier = Modifier.size(18.dp))
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
            }
        }

        if (ui.scanning) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(ui.scanProgress, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
            }
        }

        if ((local || ui.tab == 3) && !ui.localSearching && ui.songs.isNotEmpty()) LocalTabs(ui, vm)
        if (rows.isEmpty()) {
            LibraryEmptyState(ui, onPickFolder, onPickFiles) { vm.goTab(0) }
        } else {
            if (local && group == null && ui.localView != LocalView.Songs) {
                androidx.compose.runtime.key(ui.localView) { LocalGroups(lib, rows, ui, vm) }
                return@Column
            }
            val sectionTitle = if (group != null) group.title else if (ui.activePlaylist.isNotEmpty()) ui.activePlaylist else when (ui.tab) {
                0 -> "本地音乐"
                1 -> "我喜欢"
                2 -> "听歌书签"
                else -> "最近播放"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (group != null) IconButton(onClick = { vm.browseLocal(ui.localView) }) {
                    Icon(painterResource(R.drawable.ic_arrow_left), "返回" + ui.localView.label + "列表")
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        sectionTitle,
                        style = if (group != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${rows.size} 首",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ui.tab == 1 && !ui.selectMode && CoreBridge.neteaseAccount(lib) != null) {
                    IconButton(onClick = { onRequestNotify(); vm.loadNeteaseIntelligence() }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_heart_fill), "心动模式", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }
                if (!ui.selectMode && rows.isNotEmpty()) {
                    IconButton(onClick = { vm.enterSelection(rows.first()) }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_check_check), "多选", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                    }
                }
                if (group == null && ui.activePlaylist.isEmpty() && ui.tab <= 1) {
                    IconButton(onClick = { vm.openSheet(ActiveSheet.Sort) }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_up_down), "排序", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                    }
                }
                if (local && group == null) {
                    IconButton(onClick = {
                        if (ui.folders.isEmpty()) onPickFolder() else CoreBridge.refreshFolders(lib)
                    }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_refresh_cw), "重新扫描", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                    }
                }
                if (ui.tab == 2) {
                    IconButton(onClick = { vm.openSheet(ActiveSheet.PreRoll) }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_rotate_ccw), "跳回时提前", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                    }
                }
                if (ui.tab == 3) {
                    IconButton(onClick = {
                        vm.openDialog(ActiveDialog.Confirm("清空最近播放？", "不会删除歌曲、收藏和书签。", "清空") {
                            CoreBridge.clearHistory(lib)
                        })
                    }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_trash_2), "清空记录", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                    }
                }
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
            } else if (!ui.localSearching && ui.tab != 2) {
                // Compact single-row inline playback bar (Apple Music / Salt Player density)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            onRequestNotify()
                            if (playback.shuffle) PlaybackHub.toggleShuffle()
                            PlaybackHub.open(lib, rows.first(), rows, 0)
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_play_fill), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("播放", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        onClick = {
                            onRequestNotify()
                            if (!playback.shuffle) PlaybackHub.toggleShuffle()
                            PlaybackHub.open(lib, rows.random(), rows, 0)
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_shuffle), "随机播放", modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }
            } else if (ui.tab == 2) {
                Text(
                    "点歌曲从书签处播放，长按管理书签",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
            ) {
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
            ui.activePlaylist.isNotEmpty() -> ui.activePlaylist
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
            ui.tab == 2 -> "在播放页点「记书签」，留下喜欢的瞬间"
            else -> "播放过的歌曲会出现在这里"
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(desc, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        if (first) {
            Button(onClick = onPickFolder, modifier = Modifier.width(240.dp).height(50.dp)) {
                Icon(painterResource(R.drawable.ic_folder_plus), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("添加音乐文件夹")
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onPickFiles, modifier = Modifier.width(240.dp).height(48.dp)) {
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

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "发现",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { vm.openSheet(ActiveSheet.Plugins) }, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_puzzle), "音源管理", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
            }
            IconButton(onClick = { vm.openSheet(ActiveSheet.OnlineSettings) }, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_settings_2), "在线设置", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
            }
        }

        // Persistent MD3 Search Bar (never loses focus on state updates)
        OutlinedTextField(
            value = ui.onlineQuery,
            onValueChange = { vm.setOnlineQuery(it) },
            placeholder = { Text("搜索歌曲或歌手") },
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = true,
                onClick = { vm.openSheet(ActiveSheet.Channel) },
                label = { Text(active.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_globe), null, modifier = Modifier.size(16.dp)) },
                trailingIcon = { Icon(painterResource(R.drawable.ic_chevron_down), null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.weight(1f),
            )
            AssistChip(
                onClick = { vm.openSheet(ActiveSheet.Quality) },
                label = { Text(CoreBridge.qualityName(ui.quality)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_audio_lines), null, modifier = Modifier.size(16.dp)) },
            )
        }

        if (active.plugin.isEmpty() && active.source in setOf("wy", "kg", "tx") && ui.onlineQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((kind, label) in listOf("album" to "搜专辑", "artist" to "搜歌手", "playlist" to "搜歌单")) {
                    AssistChip(onClick = { kb?.hide(); vm.searchEntities(kind) }, label = { Text(label) })
                }
            }
        }

        if (ui.onlineBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(3.dp))
        }
        if (ui.onlineNote.isNotEmpty()) {
            Text(
                ui.onlineNote,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }

        if (ui.onlineResults.isEmpty()) {
            if (!ui.onlineBusy) {
                val loggedIn = CoreBridge.hasNeteaseSession(lib)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Editorial featured duo cards (Apple Music / NetEase style)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            onClick = { onRequestNotify(); vm.loadNeteaseFm() },
                            shape = RoundedCornerShape(22.dp),
                            color = Color.Transparent,
                            modifier = Modifier.weight(1f).height(118.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFFD84F4B), Color(0xFFA82C3C)),
                                        ),
                                    )
                                    .padding(16.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_radio),
                                    null,
                                    tint = Color.White.copy(alpha = 0.22f),
                                    modifier = Modifier.size(54.dp).align(Alignment.BottomEnd),
                                )
                                Column(modifier = Modifier.align(Alignment.TopStart)) {
                                    Text("私人 FM", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                                    Spacer(Modifier.height(3.dp))
                                    Text(if (loggedIn) "随心听 · 个性推荐" else "访客试听", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
                                }
                            }
                        }
                        Surface(
                            onClick = {
                                if (loggedIn) vm.loadNeteaseDaily() else vm.openWyCharts()
                            },
                            shape = RoundedCornerShape(22.dp),
                            color = Color.Transparent,
                            modifier = Modifier.weight(1f).height(118.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFF47578A), Color(0xFF283152)),
                                        ),
                                    )
                                    .padding(16.dp),
                            ) {
                                Icon(
                                    painterResource(if (loggedIn) R.drawable.ic_sun else R.drawable.ic_chart_no_axes_column),
                                    null,
                                    tint = Color.White.copy(alpha = 0.22f),
                                    modifier = Modifier.size(54.dp).align(Alignment.BottomEnd),
                                )
                                Column(modifier = Modifier.align(Alignment.TopStart)) {
                                    Text(if (loggedIn) "每日推荐" else "排行榜", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                                    Spacer(Modifier.height(3.dp))
                                    Text(if (loggedIn) "每日精选更新" else "飙升 / 新歌 / 热歌", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
                                }
                            }
                        }
                    }

                    // Clean 4-icon shortcut strip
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
                            Triple(R.drawable.ic_list_music, "开歌单") {
                                vm.openDialog(ActiveDialog.TextPrompt("网易云公开歌单", "粘贴完整链接或输入歌单编号", "", "读取", isUrl = true) {
                                    vm.openNeteasePlaylist(it)
                                })
                            },
                            Triple(R.drawable.ic_link, "直链") {
                                vm.openDialog(ActiveDialog.TextPrompt("打开音频或播放列表", "https://", "", "继续", isUrl = true) {
                                    if (!it.startsWith("https://")) vm.showMessage("请填写以 https:// 开头的地址")
                                    else vm.openDirectUrl(it)
                                })
                            },
                            Triple(R.drawable.ic_server, "自建库") { vm.openSheet(ActiveSheet.Servers) },
                        )
                        shortcuts.forEach { (iconRes, label, action) ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(onClick = action)
                                    .padding(vertical = 10.dp),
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
                                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }

                    // Clean grouped list section
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        SheetActionRow(R.drawable.ic_globe, "当前搜索渠道", active.name) { vm.openSheet(ActiveSheet.Channel) }
                        if (loggedIn) {
                            SheetActionRow(R.drawable.ic_user_round, "网易云账号", "同步与偏好") { vm.openSheet(ActiveSheet.NeteaseAccount) }
                        }
                        SheetActionRow(R.drawable.ic_link, "打开歌单或 HTTPS 音频") { vm.openSheet(ActiveSheet.OpenLink) }
                    }
                }
            }
        } else {
            if (ui.selectMode) {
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
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                items(ui.onlineResults, key = { it.id }) { song ->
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
}
