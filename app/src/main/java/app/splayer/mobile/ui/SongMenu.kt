package app.splayer.mobile.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.BrowseItem
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Downloads
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.ScriptExtras
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot

@Composable
internal fun SongOptionsContent(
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
    val current = playback.current?.id == song.id
    val liked = CoreBridge.isLiked(lib, song.id)
    val mark = CoreBridge.markOf(lib, song.id)
    val saved = CoreBridge.findSong(lib, song.id) != null
    val canDownload = song.isOnline && Downloads.supports(song)
    val showMark = current || mark >= 0
    val colors = MaterialTheme.colorScheme
    val details = remember(song.id) { MutableTransitionState(false) }
    val more = details.targetState
    val revealDetails = remember { BringIntoViewRequester() }

    fun share() {
        val publicUrl = CoreBridge.publicSongLink(song)
        val shareText = buildString {
            append(song.title)
            if (song.artist.isNotBlank()) append(" - ").append(song.artist)
            if (!publicUrl.isNullOrBlank()) append('\n').append(publicUrl)
        }
        runCatching {
            context.startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText), "分享歌曲",
            ))
        }.onFailure { vm.showMessage("未找到可用的分享应用") }
        vm.closeSheet()
    }
    fun download() {
        fun begin() {
            onRequestNotify()
            Downloads.start(lib, song)?.let { lib.message(it) }
            vm.openSheet(ActiveSheet.Storage)
        }
        if (Downloads.get(song.id) != null) vm.openSheet(ActiveSheet.Storage)
        else if (Downloads.needsPlugin(song) && !CoreBridge.getBool(lib, "offline.allowPlugin", false)) {
            vm.openDialog(ActiveDialog.Confirm("允许脚本下载？",
                "将使用已启用且获准联网的音源脚本下载歌曲。请只下载你有权保存的音频。之后可在「下载与缓存」中关闭。", "开启并下载") {
                CoreBridge.setBool(lib, "offline.allowPlugin", true)
                begin()
            })
        } else begin()
    }
    fun info() {
        val lyric = when {
            current && playback.lyrics != null -> playback.lyrics.source + " · " + playback.lyrics.format +
                if (playback.lyrics.wordTimed) " · 逐字" else " · 逐行"
            song.lyricUri.isNotEmpty() -> "已关联本地歌词"
            else -> "未关联外置歌词"
        }
        val length = CoreBridge.formatTime(song.durationMs)
        vm.openDialog(ActiveDialog.Info("歌曲信息", "${song.title}\n${song.artist}\n${song.album}\n\n时长  $length\n$lyric"))
    }
    val showNext = !current && playback.current != null
    val shareOnTop = !canDownload || (!showNext && !showMark)
    val canSelect = cloudPlaylist == null && (ui.tab != 4 || ui.onlineResults.any { it.id == song.id })
    fun selectTracks() {
        vm.setExpanded(false)
        vm.enterSelection(song)
        vm.closeSheet()
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SongArtwork(lib, song, Modifier.size(58.dp), preloaded = playback.cover.takeIf { current })
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "歌曲信息", onClick = ::info)
                .heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(listOf(song.artist, song.album).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = vm::closeSheet) {
                Icon(painterResource(R.drawable.ic_x), "关闭", Modifier.size(21.dp), tint = colors.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            QuickSongAction(if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart,
                if (liked) "已喜欢" else "喜欢", liked) {
                CoreBridge.flipLike(lib, song)
                vm.closeSheet()
            }
            QuickSongAction(R.drawable.ic_list_plus, "加入歌单") { vm.openSheet(ActiveSheet.AddToPlaylist(listOf(song))) }
            if (showNext) {
                QuickSongAction(R.drawable.ic_list_start, "下一首") {
                    PlaybackHub.enqueueNext(lib, song)
                    vm.showMessage("已设为下一首")
                    vm.closeSheet()
                }
            } else if (showMark) {
                QuickSongAction(if (mark < 0) R.drawable.ic_bookmark else R.drawable.ic_bookmark_fill,
                    if (mark < 0) "听歌书签" else "书签 " + CoreBridge.formatTime(mark), mark >= 0) {
                    vm.openSheet(ActiveSheet.Bookmark(song))
                }
            }
            if (canDownload) {
                val task = Downloads.get(song.id)
                QuickSongAction(R.drawable.ic_download, task?.state?.label ?: "下载", task != null, ::download)
            }
            if (shareOnTop) QuickSongAction(R.drawable.ic_share_2, "分享", onClick = ::share)
        }
        SongMenuGroup {
            if (!current) SheetActionRow(R.drawable.ic_play, "立即播放") {
                onRequestNotify()
                val rows = if (ui.tab == 4) ui.onlineResults else vm.visibleLocalRows(ui)
                val queue = if (rows.any { it.id == song.id }) rows else CoreBridge.localQueue(lib, song)
                PlaybackHub.open(lib, song, queue.ifEmpty { listOf(song) }, 0)
                vm.setExpanded(true)
                vm.closeSheet()
            }
            if (current && song.isOnline && playback.failure.isNotEmpty() && CoreBridge.publicSongLink(song) != null) {
                SheetActionRow(R.drawable.ic_search, "播放失败详情与其他版本") { vm.openSheet(ActiveSheet.PlaybackHelp(song)) }
            }
            if (showNext && showMark) {
                SheetActionRow(R.drawable.ic_bookmark, "听歌书签", CoreBridge.formatTime(mark)) {
                    vm.openSheet(ActiveSheet.Bookmark(song))
                }
            }
            if (song.isOnline && CoreBridge.hasComments(lib, song)) {
                SheetActionRow(R.drawable.ic_quote, "歌曲评论") { vm.openComments(song, true, 1) }
            }
            if (saved && !song.isOnline) {
                SheetActionRow(R.drawable.ic_pencil_line, "编辑曲目信息") { vm.openSheet(ActiveSheet.EditTags(song)) }
            }
            if (current) {
                SheetActionRow(R.drawable.ic_type, "歌词设置") { vm.openSheet(ActiveSheet.LyricPrefs(song)) }
                SheetActionRow(R.drawable.ic_audio_waveform, "播放工具", "音效、倍速与定时") { vm.openSheet(ActiveSheet.PlayerTools) }
            } else if (saved) {
                SheetActionRow(R.drawable.ic_mic_vocal, "选择本地歌词") { vm.closeSheet(); onPickLyrics(song) }
            }
            if (song.isOnline) {
                SheetActionRow(R.drawable.ic_audio_lines, "播放音质", CoreBridge.qualityName(ui.quality)) { vm.openSheet(ActiveSheet.Quality) }
            }
        }
        SongMenuGroup {
            if (!shareOnTop) SheetActionRow(R.drawable.ic_share_2, "分享歌曲", onClick = ::share)
            if (!ui.expanded && canSelect) {
                SheetActionRow(R.drawable.ic_check_check, "多选歌曲", onClick = ::selectTracks)
            }
            val angle by animateFloatAsState(if (more) 180f else 0f, label = "moreSongActions")
            Row(Modifier.fillMaxWidth().clickable { details.targetState = !more }
                .semantics { stateDescription = if (more) "已展开" else "已收起" }
                .padding(horizontal = 26.dp).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(painterResource(R.drawable.ic_ellipsis), null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
                Text("更多操作", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(18.dp).rotate(angle), tint = colors.onSurfaceVariant)
            }
            AnimatedVisibility(visibleState = details) {
                LaunchedEffect(details.currentState) {
                    if (details.currentState) revealDetails.bringIntoView()
                }
                Column(Modifier.bringIntoViewRequester(revealDetails)) {
                    SheetDivider()
                    if (ui.expanded && canSelect) {
                        SheetActionRow(R.drawable.ic_check_check, "多选歌曲", onClick = ::selectTracks)
                    }
                    SheetActionRow(R.drawable.ic_info, "歌曲信息", if (song.isOnline) song.sourceLabel else "本地音乐", onClick = ::info)
                    if (song.isOnline) {
                        if (ScriptExtras.eligible(song)) SheetActionRow(R.drawable.ic_puzzle, "用脚本补充信息") {
                            vm.openSheet(ActiveSheet.Supplements(song))
                        }
                        SheetActionRow(R.drawable.ic_puzzle, "音源管理", song.sourceLabel) { vm.openSheet(ActiveSheet.Plugins) }
                        if (current) SheetActionRow(R.drawable.ic_refresh_cw, "重新解析并播放") {
                            PlaybackHub.reloadCurrent(true)
                            vm.closeSheet()
                        }
                        if (song.source == "itunes" && song.externalLink.isNotEmpty()) {
                            SheetActionRow(R.drawable.ic_link, "在 Apple Music 打开") {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CoreBridge.https(song.externalLink))))
                                }.onFailure { vm.showMessage("无法打开链接") }
                                vm.closeSheet()
                            }
                        }
                    }
                    if (current && saved) SheetActionRow(R.drawable.ic_mic_vocal, "选择本地歌词") {
                        vm.closeSheet()
                        onPickLyrics(song)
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
                    if (cloudPlaylist != null && cloudPlaylist.editable && browseParent != null) {
                        SheetActionRow(R.drawable.ic_list_end, "移出云歌单「${cloudPlaylist.title}」", destructive = true) {
                            vm.removeTrackFromNeteasePlaylist(browseParent, cloudPlaylist, song)
                        }
                    }
                    if (saved) {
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
        }
    }
}

@Composable
private fun SongMenuGroup(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)
        .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        content()
    }
}

@Composable
private fun RowScope.QuickSongAction(icon: Int, label: String, selected: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(44.dp).background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = if (selected) scheme.onPrimaryContainer else scheme.onSurface)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis, color = if (selected) scheme.primary else scheme.onSurface)
    }
}
