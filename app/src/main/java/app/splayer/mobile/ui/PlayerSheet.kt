package app.splayer.mobile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import app.splayer.mobile.player.REPEAT_ALL
import app.splayer.mobile.player.REPEAT_ONE

private val PlayerLight = Color(0xFFFCFAFA)
private val PlayerMuted = Color(0xA6FFFFFF)
private val PlayerAccent = Color(0xFFFF9B94)

@Composable
fun FullPlayerOverlay(
    visible: Boolean,
    lib: Library,
    ui: AppUiState,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
    onRequestNotify: () -> Unit,
    onPickLyrics: (SongItem) -> Unit,
) {
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    val keepScreenOn = remember(ui.dataVersion) { CoreBridge.getBool(lib, "lyrics.keepScreenOn", false) }
    androidx.compose.runtime.DisposableEffect(visible, ui.showLyrics, keepScreenOn, hostContext) {
        var c: android.content.Context? = hostContext
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) break
            c = c.baseContext
        }
        val window = (c as? android.app.Activity)?.window
        val hold = visible && ui.showLyrics && keepScreenOn && playback.current != null
        if (hold) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (hold) window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    AnimatedVisibility(
        visible = visible && playback.current != null,
        enter = slideInVertically(tween(280)) { it },
        exit = slideOutVertically(tween(240)) { it },
    ) {
        val song = playback.current ?: return@AnimatedVisibility
        var preview by remember(song.id) { mutableStateOf<Int?>(null) }
        val targetTone = remember(song.id, playback.cover) {
            extractToneColor(playback.cover, song)
        }
        val tone by animateColorAsState(targetTone, tween(450), label = "playerTone")
        val gradient = remember(tone) {
            Brush.verticalGradient(
                colors = listOf(
                    tone,
                    lerp(tone, Color(0xFF141318), 0.58f),
                    Color(0xFF0E0D11),
                ),
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient)
                .pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent() }
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding(),
        ) {
            val wide = maxWidth > maxHeight && maxWidth >= 560.dp
            val compact = maxHeight < 700.dp
            val sidePad = if (wide) 24.dp else 26.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = sidePad),
            ) {
                if (wide) {
                    // Landscape / tablet: artwork or lyrics left, full controls right
                    PlayerCoverTopBar(
                        playback = playback,
                        song = song,
                        compact = true,
                        onCollapse = { vm.setExpanded(false) },
                        onContextClick = {
                            if (playback.fmLabel.isNotEmpty()) vm.openSheet(ActiveSheet.FmMode)
                            else vm.openSheet(ActiveSheet.Queue)
                        },
                        onMore = { vm.openSheet(ActiveSheet.SongOptions(song)) },
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (ui.showLyrics) {
                                LyricPanel(lib, song, playback, ui.lyricSizeSp, ui.dataVersion, preview,
                                    onSettings = { vm.openSheet(ActiveSheet.LyricPrefs(song)) },
                                    onMatchOnline = { vm.openSheet(ActiveSheet.LyricMatch(song)) },
                                    onShowCover = { vm.setShowLyrics(false) },
                                    onPickLyrics = onPickLyrics)
                            } else {
                                CoverSleeve(lib, song, playback, wide = true,
                                    onShowLyrics = { vm.setShowLyrics(true) },
                                    onCollapse = { vm.setExpanded(false) })
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        ) {
                            CoverControls(lib, song, playback, ui.showLyrics, ui.dataVersion, preview, { preview = it }, false, vm, onRequestNotify)
                        }
                    }
                } else if (ui.showLyrics) {
                    // Portrait Lyrics Mode (Apple Music style: mini header + expansive lyrics + slim transport)
                    LyricsMiniHeader(
                        lib = lib,
                        song = song,
                        playback = playback,
                        dataVersion = ui.dataVersion,
                        onShowCover = { vm.setShowLyrics(false) },
                        onMore = { vm.openSheet(ActiveSheet.SongOptions(song)) },
                    )
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        LyricPanel(lib, song, playback, ui.lyricSizeSp, ui.dataVersion, preview,
                            onSettings = { vm.openSheet(ActiveSheet.LyricPrefs(song)) },
                            onMatchOnline = { vm.openSheet(ActiveSheet.LyricMatch(song)) },
                            onShowCover = { vm.setShowLyrics(false) },
                            onPickLyrics = onPickLyrics)
                    }
                    LyricsBottomBar(
                        lib = lib,
                        song = song,
                        playback = playback,
                        preview = preview,
                        onPreview = { preview = it },
                        onShowCover = { vm.setShowLyrics(false) },
                        onLyricSettings = { vm.openSheet(ActiveSheet.LyricPrefs(song)) },
                        onRequestNotify = onRequestNotify,
                    )
                    Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
                } else {
                    // Portrait Cover Mode (Apple Music / Salt Player clean breathing layout)
                    PlayerCoverTopBar(
                        playback = playback,
                        song = song,
                        compact = compact,
                        onCollapse = { vm.setExpanded(false) },
                        onContextClick = {
                            if (playback.fmLabel.isNotEmpty()) vm.openSheet(ActiveSheet.FmMode)
                            else vm.openSheet(ActiveSheet.Queue)
                        },
                        onMore = { vm.openSheet(ActiveSheet.SongOptions(song)) },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = if (compact) 8.dp else 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CoverSleeve(
                            lib = lib,
                            song = song,
                            playback = playback,
                            wide = false,
                            onShowLyrics = { vm.setShowLyrics(true) },
                            onCollapse = { vm.setExpanded(false) },
                        )
                    }
                    CoverControls(lib, song, playback, ui.showLyrics, ui.dataVersion, preview, { preview = it }, compact, vm, onRequestNotify)
                    Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayerCoverTopBar(
    playback: PlaybackSnapshot,
    song: SongItem,
    compact: Boolean,
    onCollapse: () -> Unit,
    onContextClick: () -> Unit,
    onMore: () -> Unit,
) {
    val contextLabel = when {
        playback.fmLabel.isNotEmpty() -> playback.fmLabel
        playback.smartLabel.isNotEmpty() -> playback.smartLabel
        song.album.isNotEmpty() && song.album != "未知专辑" -> song.album
        else -> "正在播放"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 48.dp else 56.dp)
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onVerticalDrag = { _, drag -> dy += drag },
                    onDragEnd = { if (dy > 80f) onCollapse() },
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCollapse, modifier = Modifier.size(44.dp)) {
            Icon(painterResource(R.drawable.ic_chevron_down), "收起播放页", tint = PlayerLight, modifier = Modifier.size(25.dp))
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onContextClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = contextLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xBDFFFFFF),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (playback.fmLabel.isNotEmpty()) {
                Spacer(Modifier.width(3.dp))
                Icon(painterResource(R.drawable.ic_chevron_down), null, tint = Color(0xA0FFFFFF), modifier = Modifier.size(14.dp))
            }
        }
        IconButton(onClick = onMore, modifier = Modifier.size(44.dp)) {
            Icon(painterResource(R.drawable.ic_ellipsis), "更多操作", tint = PlayerLight, modifier = Modifier.size(22.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricsMiniHeader(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    dataVersion: Int,
    onShowCover: () -> Unit,
    onMore: () -> Unit,
) {
    val liked = remember(song.id, dataVersion) { CoreBridge.isLiked(lib, song.id) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onShowCover)
                .padding(end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongArtwork(
                lib = lib,
                song = song,
                modifier = Modifier.size(44.dp),
                cornerRadius = 10.dp,
                preloaded = playback.cover,
                fetchOnline = song.isOnline,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    song.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PlayerLight,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Text(
                    song.artist,
                    fontSize = 13.sp,
                    color = PlayerMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = { CoreBridge.flipLike(lib, song) }, modifier = Modifier.size(42.dp)) {
            Icon(
                painterResource(if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart),
                contentDescription = if (liked) "取消喜欢" else "喜欢",
                tint = if (liked) Color(0xFFFF7A74) else PlayerMuted,
                modifier = Modifier.size(21.dp),
            )
        }
        IconButton(onClick = onMore, modifier = Modifier.size(42.dp)) {
            Icon(painterResource(R.drawable.ic_ellipsis), "更多操作", tint = PlayerMuted, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun CoverSleeve(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    wide: Boolean,
    onShowLyrics: () -> Unit,
    onCollapse: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(song.id) {
                var dx = 0f
                var dy = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onHorizontalDrag = { _, drag -> dx += drag },
                    onDragEnd = { if (kotlin.math.abs(dx) > 90f) onShowLyrics() },
                )
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onVerticalDrag = { _, drag -> dy += drag },
                    onDragEnd = { if (dy > 110f) onCollapse() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        SongArtwork(
            lib = lib,
            song = song,
            modifier = Modifier
                .fillMaxWidth(if (wide) 0.84f else 0.94f)
                .widthIn(max = 390.dp)
                .aspectRatio(1f)
                .shadow(28.dp, RoundedCornerShape(20.dp))
                .clickable { onShowLyrics() },
            cornerRadius = 20.dp,
            large = true,
            fetchOnline = song.isOnline,
            preloaded = playback.cover,
        )
    }
}

@Composable
private fun LyricPanel(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    lyricSizeSp: Int,
    dataVersion: Int,
    preview: Int?,
    onSettings: () -> Unit,
    onMatchOnline: () -> Unit,
    onShowCover: () -> Unit,
    onPickLyrics: (SongItem) -> Unit,
) {
    val lrc = playback.lyrics
    if (lrc == null || lrc.rows.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onHorizontalDrag = { _, d -> dx += d },
                        onDragEnd = { if (kotlin.math.abs(dx) > 90f) onShowCover() },
                    )
                },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_mic_vocal), null, tint = Color(0x66FFFFFF), modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(14.dp))
            Text(
                text = when {
                    playback.readingLyrics -> "正在读取歌词…"
                    song.lyricUri.isEmpty() -> "暂无同步歌词"
                    else -> "未读到带时间的歌词"
                },
                style = MaterialTheme.typography.titleMedium,
                color = PlayerMuted,
            )
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = { onPickLyrics(song) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = PlayerLight,
                ),
            ) {
                Icon(painterResource(R.drawable.ic_file_music), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("选择同步歌词")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onMatchOnline) { Text("在线搜索歌词", color = PlayerLight) }
                TextButton(onClick = onSettings) { Text("歌词设置", color = PlayerMuted) }
            }
        }
        return
    }
    TimedLyrics(lib, song, playback, lrc, lyricSizeSp, dataVersion, preview, onSettings, onShowCover)
}

@Composable
private fun SpectrumStrip(enabled: Boolean, modifier: Modifier = Modifier) {
    if (!enabled) return
    val bars by PlaybackHub.spectrum.collectAsState()
    Canvas(modifier = modifier.fillMaxWidth().height(14.dp)) {
        val count = bars.size
        if (count == 0) return@Canvas
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1.5f)
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        for (i in 0 until count) {
            val mag = bars[i].coerceIn(0f, 1f)
            val h = (size.height * (0.12f + 0.88f * mag)).coerceAtMost(size.height)
            drawRoundRect(
                color = PlayerLight.copy(alpha = 0.16f + 0.38f * mag),
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverControls(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    showLyrics: Boolean,
    dataVersion: Int,
    preview: Int?,
    onPreview: (Int?) -> Unit,
    compact: Boolean,
    vm: AppViewModel,
    onRequestNotify: () -> Unit,
) {
    val liked = remember(song.id, dataVersion) { CoreBridge.isLiked(lib, song.id) }
    val markMs = remember(song.id, dataVersion) { CoreBridge.markOf(lib, song.id) }
    val isFm = playback.fmLabel.isNotEmpty()
    val view = LocalView.current

    Column(modifier = Modifier.fillMaxWidth()) {
        if (playback.spectrumEnabled) {
            SpectrumStrip(enabled = true, modifier = Modifier.padding(bottom = 12.dp))
        }
        // Title + Artist + Heart
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = if (compact) 20.sp else 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = PlayerLight,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Spacer(Modifier.height(3.dp))
                val meta = if (preview != null) {
                    playback.lyrics?.let { timed ->
                        timed.rows.getOrNull(timed.indexAt(preview - CoreBridge.lyricOffset(lib, song.id)))?.text
                    } ?: song.artist
                } else {
                    if (song.album.isEmpty() || song.album == "未知专辑") song.artist
                    else "${song.artist} · ${song.album}"
                }
                Text(
                    text = meta,
                    fontSize = 14.5.sp,
                    color = if (preview != null) PlayerLight else PlayerMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (playback.failure.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        modifier = Modifier.clickable(enabled = song.isOnline) {
                            if (CoreBridge.publicSongLink(song) != null) vm.openSheet(ActiveSheet.PlaybackHelp(song))
                            else vm.openSheet(ActiveSheet.Quality)
                        },
                        text = if (CoreBridge.publicSongLink(song) != null)
                            playback.failure.substringBefore("\n") + " · 查看选项 ›" else playback.failure,
                        fontSize = 12.sp,
                        color = PlayerAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { app.splayer.mobile.Haptics.confirm(view); CoreBridge.flipLike(lib, song) },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    painterResource(if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart),
                    contentDescription = if (liked) "取消喜欢" else "喜欢",
                    tint = if (liked) Color(0xFFFF7A74) else PlayerLight,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Spacer(Modifier.height(if (compact) 10.dp else 18.dp))

        // Seek bar
        var dragPos by remember(song.id) { mutableFloatStateOf(0f) }
        val duration = playback.durationMs.coerceAtLeast(1)
        val shownPos = preview ?: playback.positionMs.coerceIn(0, duration)

        SlimSlider(
            value = shownPos.toFloat(),
            onValueChange = {
                dragPos = it
                onPreview(it.toInt())
            },
            onValueChangeFinished = {
                PlaybackHub.seek(dragPos.toInt())
                onPreview(null)
            },
            valueRange = 0f..duration.toFloat(),
            activeColor = PlayerLight,
            inactiveColor = Color(0x36FFFFFF),
            thumbColor = PlayerLight,
            trackHeight = 3.5.dp,
            thumbSize = 11.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(CoreBridge.formatTime(shownPos), fontSize = 11.5.sp, color = Color(0x8AFFFFFF))
            Spacer(Modifier.weight(1f))
            if (playback.loopEnabled) {
                Text(
                    "A ${CoreBridge.formatTime(playback.loopA)} · B ${CoreBridge.formatTime(playback.loopB)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = PlayerAccent,
                )
                Spacer(Modifier.weight(1f))
            }
            Text(CoreBridge.formatTime(playback.durationMs), fontSize = 11.5.sp, color = Color(0x8AFFFFFF))
        }

        Spacer(Modifier.height(if (compact) 8.dp else 16.dp))

        // Transport row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = {
                    if (isFm) {
                        onRequestNotify()
                        val synced = PlaybackHub.trashFmCurrent()
                        vm.showMessage(if (synced) "已减少此类推荐，切到下一首" else "已跳过（登录网易云后同步减少推荐）")
                    } else {
                        PlaybackHub.toggleShuffle()
                        vm.showMessage(if (!playback.shuffle) "随机播放" else "顺序播放")
                    }
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painterResource(if (isFm) R.drawable.ic_x else R.drawable.ic_shuffle),
                    contentDescription = if (isFm) "不喜欢并切歌" else "随机播放",
                    tint = if (!isFm && playback.shuffle) PlayerAccent else PlayerMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = { onRequestNotify(); PlaybackHub.step(-1) }, modifier = Modifier.size(52.dp)) {
                Icon(painterResource(R.drawable.ic_skip_back_fill), "上一首", tint = PlayerLight, modifier = Modifier.size(28.dp))
            }
            Surface(
                onClick = {
                    app.splayer.mobile.Haptics.confirm(view)
                    onRequestNotify()
                    PlaybackHub.toggle(lib)
                },
                color = PlayerLight,
                shape = CircleShape,
                modifier = Modifier.size(if (compact) 60.dp else 68.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(if (playback.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill),
                        contentDescription = if (playback.isPlaying) "暂停" else "播放",
                        tint = Color(0xFF141317),
                        modifier = Modifier.size(29.dp),
                    )
                }
            }
            IconButton(onClick = { onRequestNotify(); PlaybackHub.step(1) }, modifier = Modifier.size(52.dp)) {
                Icon(painterResource(R.drawable.ic_skip_forward_fill), "下一首", tint = PlayerLight, modifier = Modifier.size(28.dp))
            }
            IconButton(
                onClick = {
                    val nextLabel = if (isFm) {
                        if (playback.repeatMode == REPEAT_ONE) "继续私人 FM" else "单曲循环"
                    } else when ((playback.repeatMode + 1) % 3) {
                        REPEAT_ALL -> "列表循环"
                        REPEAT_ONE -> "单曲循环"
                        else -> "播完停止"
                    }
                    PlaybackHub.cycleRepeat()
                    vm.showMessage(nextLabel)
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painterResource(if (playback.repeatMode == REPEAT_ONE) R.drawable.ic_repeat_1 else R.drawable.ic_repeat),
                    contentDescription = "循环模式",
                    tint = if (playback.repeatMode == 0) Color(0x5AFFFFFF) else if (playback.repeatMode == REPEAT_ONE) PlayerAccent else PlayerMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

        // Clean Apple Music style icon-only utility bar (4 icons)
        val toolActive = playback.loopEnabled || playback.speed != 1f || playback.sleepEndElapsedMs > 0L || playback.eqEnabled
        Row(
            modifier = Modifier.fillMaxWidth().height(46.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.setShowLyrics(!showLyrics) }, modifier = Modifier.size(46.dp)) {
                Icon(
                    painterResource(R.drawable.ic_quote),
                    contentDescription = "歌词",
                    tint = if (showLyrics) PlayerLight else Color(0x94FFFFFF),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = {
                if (markMs < 0) {
                    if (!playback.isReady) vm.showMessage("请先播放这首歌")
                    else {
                        CoreBridge.setMark(lib, song, playback.positionMs)
                        vm.showMessage("已记住 ${CoreBridge.formatTime(playback.positionMs)}")
                    }
                } else {
                    vm.openSheet(ActiveSheet.Bookmark(song))
                }
            }, modifier = Modifier.size(46.dp)) {
                Icon(
                    painterResource(if (markMs >= 0) R.drawable.ic_bookmark_fill else R.drawable.ic_bookmark),
                    contentDescription = "听歌书签",
                    tint = if (markMs >= 0) PlayerAccent else Color(0x94FFFFFF),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = { vm.openSheet(ActiveSheet.PlayerTools) }, modifier = Modifier.size(46.dp)) {
                Icon(
                    painterResource(R.drawable.ic_audio_lines),
                    contentDescription = "播放工具与音效",
                    tint = if (toolActive) PlayerAccent else Color(0x94FFFFFF),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = { vm.openSheet(ActiveSheet.Queue) }, modifier = Modifier.size(46.dp)) {
                Icon(
                    painterResource(R.drawable.ic_list_music),
                    contentDescription = "播放队列",
                    tint = Color(0x94FFFFFF),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun LyricsBottomBar(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    preview: Int?,
    onPreview: (Int?) -> Unit,
    onShowCover: () -> Unit,
    onLyricSettings: () -> Unit,
    onRequestNotify: () -> Unit,
) {
    val view = LocalView.current
    var dragPos by remember(song.id) { mutableFloatStateOf(0f) }
    val duration = playback.durationMs.coerceAtLeast(1)
    val shownPos = preview ?: playback.positionMs.coerceIn(0, duration)

    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        SlimSlider(
            value = shownPos.toFloat(),
            onValueChange = {
                dragPos = it
                onPreview(it.toInt())
            },
            onValueChangeFinished = {
                PlaybackHub.seek(dragPos.toInt())
                onPreview(null)
            },
            valueRange = 0f..duration.toFloat(),
            activeColor = Color(0xD9FFFFFF),
            inactiveColor = Color(0x2FFFFFFF),
            thumbColor = PlayerLight,
            trackHeight = 3.dp,
            thumbSize = 10.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(CoreBridge.formatTime(shownPos), fontSize = 11.sp, color = Color(0x80FFFFFF))
            Spacer(Modifier.weight(1f))
            Text(CoreBridge.formatTime(playback.durationMs), fontSize = 11.sp, color = Color(0x80FFFFFF))
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onShowCover, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_disc_3), "返回封面", tint = Color(0xB3FFFFFF), modifier = Modifier.size(21.dp))
            }
            IconButton(onClick = { onRequestNotify(); PlaybackHub.step(-1) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_skip_back_fill), "上一首", tint = PlayerLight, modifier = Modifier.size(25.dp))
            }
            Surface(
                onClick = {
                    app.splayer.mobile.Haptics.confirm(view)
                    onRequestNotify()
                    PlaybackHub.toggle(lib)
                },
                color = Color.White.copy(alpha = 0.16f),
                shape = CircleShape,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(if (playback.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill),
                        contentDescription = if (playback.isPlaying) "暂停" else "播放",
                        tint = PlayerLight,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            IconButton(onClick = { onRequestNotify(); PlaybackHub.step(1) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_skip_forward_fill), "下一首", tint = PlayerLight, modifier = Modifier.size(25.dp))
            }
            IconButton(onClick = onLyricSettings, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_settings_2), "歌词设置", tint = Color(0xB3FFFFFF), modifier = Modifier.size(20.dp))
            }
        }
    }
}
