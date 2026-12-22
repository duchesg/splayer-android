package app.splayer.mobile.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
    var widePlayer by remember { mutableStateOf(false) }
    val showingLyrics = ui.showLyrics || widePlayer
    androidx.compose.runtime.DisposableEffect(visible, showingLyrics, keepScreenOn, hostContext, playback.current != null) {
        var c: android.content.Context? = hostContext
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) break
            c = c.baseContext
        }
        val window = (c as? android.app.Activity)?.window
        val hold = visible && showingLyrics && keepScreenOn && playback.current != null
        if (hold) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (hold) window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    AnimatedVisibility(
        visible = visible && playback.current != null,
        enter = slideInVertically(tween(320)) { it } + fadeIn(tween(145)),
        exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(200)),
    ) {
        val song = playback.current ?: return@AnimatedVisibility
        var preview by remember(song.id) { mutableStateOf<Int?>(null) }
        val coverColors = remember(song.id, playback.cover) { coverPalette(playback.cover, song) }
        val top = animateColorAsState(coverColors.first, tween(540), label = "coverTop")
        val glow = animateColorAsState(coverColors.second, tween(540), label = "coverGlow")
        val density = LocalDensity.current
        var dragging by remember { mutableStateOf(false) }
        var offset by remember { mutableFloatStateOf(0f) }
        val movement = animateFloatAsState(offset, if (dragging) snap() else tween(190), label = "pull")
        val pullDown = Modifier.draggable(
            state = rememberDraggableState { change -> offset = (offset + change).coerceAtLeast(0f) },
            orientation = Orientation.Vertical,
            onDragStarted = { dragging = true },
            onDragStopped = { velocity ->
                dragging = false
                if (offset > with(density) { 82.dp.toPx() } ||
                    (offset > with(density) { 14.dp.toPx() } && velocity > with(density) { 840.dp.toPx() })) {
                    vm.setExpanded(false)
                } else offset = 0f
            },
        )
        androidx.compose.runtime.LaunchedEffect(visible) { if (visible) offset = 0f }
        // Keep the outgoing page in place while the entire overlay slides away.
        var lastPage by remember { mutableStateOf(ui.showLyrics) }
        if (visible) SideEffect { lastPage = ui.showLyrics }
        val lyricPage = if (visible) ui.showLyrics else lastPage
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .graphicsLayer { translationY = movement.value }
                .drawWithCache {
                    val base = Brush.verticalGradient(listOf(top.value, Color(0xFF10121C)))
                    val light = Brush.radialGradient(
                        listOf(glow.value.copy(alpha = 0.74f), glow.value.copy(alpha = 0f)),
                        center = Offset(size.width * 0.96f, size.height * 0.45f),
                        radius = size.maxDimension * 0.73f,
                    )
                    onDrawBehind { drawRect(base); drawRect(light) }
                }
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .statusBarsPadding().navigationBarsPadding().displayCutoutPadding(),
        ) {
            val wide = maxWidth > maxHeight && maxWidth >= 540.dp
            SideEffect { widePlayer = wide }
            val compact = maxHeight < 670.dp || maxWidth < 350.dp || density.fontScale > 1.15f
            val side = if (maxWidth < 350.dp || wide) 16.dp else 24.dp
            val collapse = { vm.setExpanded(false) }
            val more = { vm.openSheet(ActiveSheet.SongOptions(song)) }
            val prefs = { vm.openSheet(ActiveSheet.LyricPrefs(song)) }
            val showCover = { vm.setShowLyrics(false) }
            val lyricPanel: @Composable () -> Unit = {
                LyricPanel(lib, song, playback, ui.lyricSizeSp, ui.dataVersion, preview,
                    onSettings = prefs, onMatchOnline = { vm.openSheet(ActiveSheet.LyricMatch(song)) },
                    onShowCover = showCover, onPickLyrics = onPickLyrics)
            }
            val tools: @Composable () -> Unit = {
                PlayerActions(lib, song, playback, ui.dataVersion, wide, vm)
            }

            val moveToolsUp = wide && maxWidth < 740.dp
            val topBar: @Composable () -> Unit = {
                PlayerCoverTopBar(playback, song, compact, collapse, {
                    if (playback.fmLabel.isNotEmpty()) vm.openSheet(ActiveSheet.FmMode)
                    else vm.openSheet(ActiveSheet.Queue)
                }, more, pullDown, if (moveToolsUp) tools else null)
            }
            val timeline: @Composable () -> Unit = {
                Timeline(song, playback, preview, { preview = it })
            }
            val controls: @Composable () -> Unit = {
                Transport(lib, playback, compact, vm, onRequestNotify)
            }
            if (wide) {
                val shallow = maxHeight < 390.dp
                Column(Modifier.fillMaxSize().padding(horizontal = side)) {
                    topBar()
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        Column(Modifier.weight(0.92f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().weight(1f).then(pullDown)) {
                                CoverSleeve(lib, song, playback, true, prefs)
                            }
                            Spacer(Modifier.height(8.dp))
                            TrackIdentity(lib, song, playback, ui.dataVersion, preview, true, vm, shallow)
                        }
                        Box(Modifier.weight(1.08f).fillMaxHeight()) { lyricPanel() }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(Modifier.weight(1f).padding(end = 20.dp)) { timeline() }
                        Box(Modifier.width(272.dp)) { controls() }
                        if (!moveToolsUp) {
                            Box(Modifier.weight(1f).padding(start = 10.dp)) { tools() }
                        }
                    }
                }
            } else {
                val short = maxHeight < 485.dp || (maxHeight < 575.dp && density.fontScale > 1.4f)
                AnimatedContent(
                    targetState = lyricPage, modifier = Modifier.fillMaxSize(), label = "playerPage",
                    transitionSpec = {
                        val sign = if (targetState) 1 else -1
                        (fadeIn(tween(225)) + slideInHorizontally(tween(260)) { sign * it / 6 })
                            .togetherWith(fadeOut(tween(140)) + slideOutHorizontally(tween(210)) { -sign * it / 8 })
                    },
                ) { lyrics ->
                    Column(Modifier.fillMaxSize().padding(horizontal = side)) {
                        if (lyrics) {
                            Box(pullDown) {
                                LyricsMiniHeader(lib, song, playback, ui.dataVersion, showCover, more)
                            }
                            Box(Modifier.fillMaxWidth().weight(1f)) { lyricPanel() }
                            LyricsBottomBar(lib, song, playback, preview, { preview = it },
                                showCover, prefs, onRequestNotify)
                        } else {
                            topBar()
                            Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = if (compact) 6.dp else 14.dp)
                                .then(pullDown)) {
                                CoverSleeve(lib, song, playback, false) { vm.setShowLyrics(true) }
                            }
                            Column(Modifier.fillMaxWidth().then(
                                if (short) Modifier.heightIn(max = 293.dp).verticalScroll(rememberScrollState()) else Modifier
                            )) {
                                TrackIdentity(lib, song, playback, ui.dataVersion, preview, compact, vm, false)
                                Spacer(Modifier.height(if (compact) 2.dp else 9.dp))
                                timeline()
                                Spacer(Modifier.height(if (compact) 6.dp else 13.dp))
                                controls()
                                Spacer(Modifier.height(if (compact) 5.dp else 12.dp))
                                tools()
                            }
                        }
                        Spacer(Modifier.height(if (compact) 3.dp else 10.dp))
                    }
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
    pullDown: Modifier,
    tools: (@Composable () -> Unit)?,
) {
    val contextLabel = when {
        playback.fmLabel.isNotEmpty() -> playback.fmLabel
        playback.smartLabel.isNotEmpty() -> playback.smartLabel
        song.album.isNotEmpty() && song.album != "未知专辑" && song.album != song.title -> song.album
        else -> "正在播放"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 48.dp else 56.dp)
            .then(pullDown),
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
        if (tools != null) Box(Modifier.width(208.dp)) { tools() }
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
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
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
) {
    val scale = animateFloatAsState(if (playback.isPlaying) 1f else 0.945f, tween(340), label = "sleeve")
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
            .pointerInput(wide, song.id) {
                if (!wide) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onHorizontalDrag = { _, d -> dx += d },
                        onDragEnd = { if (kotlin.math.abs(dx) > 46.dp.toPx()) onShowLyrics() },
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val radius = if (wide) 18.dp else 26.dp
        val edge = minOf(maxHeight, maxWidth * (if (wide) 1f else 0.94f), 400.dp)
        Box(
            Modifier.size(edge)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .shadow(22.dp, RoundedCornerShape(radius)).clip(RoundedCornerShape(radius))
                .clickable(onClickLabel = if (wide) "歌词设置" else "显示歌词", onClick = onShowLyrics),
        ) {
            Crossfade(song, animationSpec = tween(280), label = "albumArt", modifier = Modifier.fillMaxSize()) { track ->
                // Retain the outgoing bitmap during the fade, without starting a second cover request.
                var cachedCover by remember(track.id) { mutableStateOf(playback.cover) }
                val current = track.id == song.id
                if (current) SideEffect { cachedCover = playback.cover }
                SongArtwork(lib, track, Modifier.fillMaxSize(), radius, large = true,
                    fetchOnline = track.isOnline, preloaded = if (current) playback.cover else cachedCover)
            }
        }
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
                .verticalScroll(rememberScrollState())
                .pointerInput(Unit) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onHorizontalDrag = { _, d -> dx += d },
                        onDragEnd = { if (kotlin.math.abs(dx) > 46.dp.toPx()) onShowCover() },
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
private fun TrackIdentity(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    dataVersion: Int,
    preview: Int?,
    compact: Boolean,
    vm: AppViewModel,
    shallow: Boolean,
) {
    val liked = remember(song.id, dataVersion) { CoreBridge.isLiked(lib, song.id) }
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
                    fontSize = if (compact) 20.sp else 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = PlayerLight,
                    maxLines = if (shallow) 1 else 2, overflow = TextOverflow.Ellipsis,
                    lineHeight = if (compact) 25.sp else 31.sp,
                )
                Spacer(Modifier.height(3.dp))
                val meta = if (preview != null) {
                    playback.lyrics?.let { timed ->
                        timed.rows.getOrNull(timed.indexAt(preview - CoreBridge.lyricOffset(lib, song.id)))?.text
                    } ?: song.artist
                } else {
                    song.artist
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

        if (!shallow && playback.failure.isEmpty()) {
            val online = song.isOnline && playback.origin != "离线下载"
            val codec = when (playback.audioCodec) {
                "MPEG" -> "MP3"
                "MP4A-LATM" -> "AAC"
                else -> playback.audioCodec
            }
            val label = if (online) playback.origin.ifBlank { song.sourceLabel.ifBlank { "在线音源" } }
                else listOf(playback.origin.ifBlank { "本地音乐" }, codec).filter { it.isNotBlank() }.joinToString(" · ")
            Row(
                Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(12.dp))
                    .clickable { vm.openSheet(if (online) ActiveSheet.Quality else ActiveSheet.AudioInfo) }
                    .padding(vertical = 6.dp)
                    .background(Color.White.copy(alpha = 0.11f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(if (online) R.drawable.ic_globe else R.drawable.ic_audio_lines),
                    null, tint = PlayerLight, modifier = Modifier.size(14.dp))
                Text(label, color = PlayerLight, fontSize = 12.sp, lineHeight = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(painterResource(R.drawable.ic_chevron_right),
                    if (online) "播放音质" else "音频流信息", tint = PlayerMuted, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun Timeline(song: SongItem, playback: PlaybackSnapshot, preview: Int?, onPreview: (Int?) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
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
            Text(CoreBridge.formatTime(shownPos), fontSize = 11.5.sp, color = Color(0xB5FFFFFF))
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
            Text(CoreBridge.formatTime(playback.durationMs), fontSize = 11.5.sp, color = Color(0xB5FFFFFF))
        }
    }
}

@Composable
private fun Transport(
    lib: Library,
    playback: PlaybackSnapshot,
    compact: Boolean,
    vm: AppViewModel,
    onRequestNotify: () -> Unit,
) {
    val isFm = playback.fmLabel.isNotEmpty()
    val view = LocalView.current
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
        IconButton(onClick = { onRequestNotify(); PlaybackHub.step(-1) }, modifier = Modifier.size(48.dp)) {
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
            modifier = Modifier.size(if (compact) 56.dp else 68.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlayPauseGlyph(playback.isPlaying, Color(0xFF141317), Modifier.size(29.dp))
            }
        }
        IconButton(onClick = { onRequestNotify(); PlaybackHub.step(1) }, modifier = Modifier.size(48.dp)) {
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
}

@Composable
private fun PlayerActions(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    dataVersion: Int,
    wide: Boolean,
    vm: AppViewModel,
) {
    val markMs = remember(song.id, dataVersion) { CoreBridge.markOf(lib, song.id) }
    val toolActive = playback.sleepAfterCurrent || playback.loopEnabled || playback.speed != 1f || playback.sleepEndElapsedMs > 0L || playback.eqEnabled
    Row(
        modifier = Modifier.fillMaxWidth().height(46.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { if (wide) vm.openSheet(ActiveSheet.LyricPrefs(song)) else vm.setShowLyrics(true) }, modifier = Modifier.size(46.dp)) {
            Icon(
                painterResource(R.drawable.ic_quote),
                contentDescription = if (wide) "歌词设置" else "歌词",
                tint = Color(0xC4FFFFFF),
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
                tint = if (markMs >= 0) PlayerAccent else Color(0xC4FFFFFF),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = { vm.openSheet(ActiveSheet.PlayerTools) }, modifier = Modifier.size(46.dp)) {
            Icon(
                painterResource(R.drawable.ic_audio_lines),
                contentDescription = "播放工具与音效",
                tint = if (toolActive) PlayerAccent else Color(0xC4FFFFFF),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = { vm.openSheet(ActiveSheet.Queue) }, modifier = Modifier.size(46.dp)) {
            Icon(
                painterResource(R.drawable.ic_list_music),
                contentDescription = "播放队列",
                tint = Color(0xC4FFFFFF),
                modifier = Modifier.size(20.dp),
            )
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
            Text(CoreBridge.formatTime(shownPos), fontSize = 11.sp, color = Color(0xB5FFFFFF))
            Spacer(Modifier.weight(1f))
            Text(CoreBridge.formatTime(playback.durationMs), fontSize = 11.sp, color = Color(0xB5FFFFFF))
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
                    PlayPauseGlyph(playback.isPlaying, PlayerLight, Modifier.size(26.dp))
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
