package app.splayer.mobile.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val PlayerLight = Color(0xFFFFFBF6)
private val PlayerMuted = PlayerLight.copy(alpha = 0.74f)
private val PlayerInk = Color(0xFF121113)
private val PlayerRose = Color(0xFFFF8886)

@Composable
private fun playerAccent(): Color {
    val primary = MaterialTheme.colorScheme.primary
    return if (primary.luminance() < 0.38f) lerp(primary, PlayerLight, 0.6f) else primary
}

// The artwork palette is already darkened. Lift the two light sources a little
// and leave the lower half in charcoal so that the controls stay legible.
private fun Color.lightSource() = Color(
    (red * 1.36f).coerceAtMost(0.62f),
    (green * 1.30f).coerceAtMost(0.57f),
    (blue * 1.28f).coerceAtMost(0.61f),
)

@Composable
private fun PlayerBackdrop(song: SongItem, playback: PlaybackSnapshot, moving: Boolean) {
    val palette = remember(song.id, playback.cover) { coverPalette(playback.cover, song) }
    val upper = animateColorAsState(palette.first, tween(840), label = "artworkTop")
    val lower = animateColorAsState(palette.second, tween(840), label = "artworkBottom")
    val phase = remember { mutableFloatStateOf(0f) }
    val active = moving && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val motion = coroutineContext[MotionDurationScale]
        snapshotFlow { motion?.scaleFactor ?: 1f }.collectLatest { speed ->
            if (speed <= 0f) return@collectLatest
            // A slow 32-second movement needs no frame-rate animation. Keep
            // the phase over pauses and redraw only the backdrop's layer.
            val periodMs = 32_000f * speed.coerceAtLeast(.5f)
            val turn = (2 * PI).toFloat()
            val sampleMs = 80L
            while (true) {
                delay(sampleMs)
                phase.floatValue = (phase.floatValue + turn * sampleMs / periodMs) % turn
            }
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer().drawWithCache {
            val a = upper.value
            val b = lower.value
            val base = Brush.verticalGradient(
                0f to lerp(a, PlayerInk, .37f),
                .61f to lerp(b, PlayerInk, .46f),
                1f to PlayerInk,
            )
            val width = size.width
            val height = size.height
            val radius = size.maxDimension.coerceAtLeast(1f)
            fun wash(color: Color, x: Float, y: Float, r: Float) = Brush.radialGradient(
                listOf(color, color.copy(alpha = 0f)),
                center = Offset(x * width, y * height),
                radius = radius * r,
            )
            val left = wash(a.lightSource(), .02f, .20f, .52f)
            val right = wash(b.lightSource(), .93f, .40f, .54f)
            val shade = Brush.verticalGradient(
                0f to PlayerInk.copy(alpha = .18f),
                .32f to PlayerInk.copy(alpha = .04f),
                .76f to PlayerInk.copy(alpha = .47f),
                1f to PlayerInk.copy(alpha = .60f),
            )
            onDrawBehind {
                val dx = width * .25f * sin(phase.floatValue)
                val dy = height * .12f * cos(phase.floatValue)
                drawRect(base)
                // Translate the cached shaders without rebuilding gradients.
                translate(dx, dy) { drawRect(left, Offset(-dx, -dy), size) }
                translate(-dx, -dy) { drawRect(right, Offset(dx, dy), size) }
                drawRect(shade)
            }
        },
    )
}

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
    DisposableEffect(visible, showingLyrics, keepScreenOn, hostContext, playback.current != null) {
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
        enter = EnterTransition.None,
        exit = ExitTransition.None,
    ) {
        val song = playback.current ?: return@AnimatedVisibility
        var preview by remember(song.id) { mutableStateOf<Int?>(null) }
        val reveal = transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) tween(390, easing = CubicBezierEasing(.2f, .84f, .25f, 1f))
                else tween(285, easing = CubicBezierEasing(.35f, 0f, .24f, 1f))
            },
            label = "playerReveal",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        var rebound by remember { mutableStateOf<Job?>(null) }
        val offset = remember { mutableFloatStateOf(0f) }
        val pullDown = Modifier.draggable(
            state = rememberDraggableState { change ->
                offset.floatValue = (offset.floatValue + change).coerceAtLeast(0f)
            },
            enabled = visible,
            orientation = Orientation.Vertical,
            onDragStarted = { rebound?.cancel() },
            onDragStopped = { velocity ->
                val dy = offset.floatValue
                if (dy > with(density) { 82.dp.toPx() } ||
                    (dy > with(density) { 14.dp.toPx() } && velocity > with(density) { 840.dp.toPx() })) {
                    vm.setExpanded(false)
                } else {
                    rebound = scope.launch {
                        animate(dy, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 440f)) { value, _ ->
                            offset.floatValue = value
                        }
                    }
                }
            },
        )
        LaunchedEffect(visible) {
            if (visible && offset.floatValue > 0f) {
                animate(offset.floatValue, 0f, animationSpec = tween(160)) { value, _ -> offset.floatValue = value }
            }
        }
        // Keep the outgoing page in place while the entire overlay slides away.
        var lastPage by remember { mutableStateOf(ui.showLyrics) }
        if (visible) SideEffect { lastPage = ui.showLyrics }
        val lyricPage = if (visible) ui.showLyrics else lastPage
        // The scrim stays fixed until the transition finishes so that a second
        // tap while pulling down cannot hit the library underneath.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .drawBehind {
                    val drag = (offset.floatValue / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    drawRect(Color.Black.copy(alpha = .38f * reveal.value * (1f - drag)))
                },
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val drag = (offset.floatValue / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val hidden = 1f - reveal.value * (1f - drag)
                    translationY = hidden * size.height
                    val lift = (hidden * 5f).coerceIn(0f, 1f)
                    scaleX = 1f - lift * .045f
                    clip = lift > 0f
                    if (clip) shape = RoundedCornerShape(32.dp * lift)
                },
            ) {
                PlayerBackdrop(song, playback, visible && playback.isPlaying &&
                    ui.sheet == ActiveSheet.None && ui.dialog == ActiveDialog.None)
                BoxWithConstraints(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding(),
                ) {
                    val wide = maxWidth > maxHeight && maxWidth >= 540.dp
                    SideEffect { widePlayer = wide }
                    val compact = maxHeight < 670.dp || maxWidth < 350.dp || density.fontScale > 1.15f
                    val side = if (maxWidth < 350.dp || wide) 16.dp else 26.dp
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
                        val shallow = maxHeight < 390.dp || density.fontScale > 1.25f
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
                        val controlLimit = maxHeight * .66f
                        val short = maxHeight < 465.dp || (maxHeight < 580.dp && density.fontScale > 1.4f)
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
                                    Box(Modifier.fillMaxWidth().weight(1f).padding(top = if (compact) 5.dp else 10.dp, bottom = if (compact) 10.dp else 22.dp)
                                        .then(pullDown)) {
                                        CoverSleeve(lib, song, playback, false) { vm.setShowLyrics(true) }
                                    }
                                    Column(Modifier.fillMaxWidth().then(
                                        if (short) Modifier.heightIn(max = controlLimit).verticalScroll(rememberScrollState()) else Modifier
                                    )) {
                                        TrackIdentity(lib, song, playback, ui.dataVersion, preview, compact, vm, false)
                                        Spacer(Modifier.height(if (compact) 3.dp else 9.dp))
                                        timeline()
                                        Spacer(Modifier.height(if (compact) 7.dp else 18.dp))
                                        controls()
                                        Spacer(Modifier.height(if (compact) 6.dp else 17.dp))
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
        IconButton(onClick = onCollapse, modifier = Modifier.size(48.dp)) {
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
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = PlayerLight.copy(alpha = .85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (playback.fmLabel.isNotEmpty()) {
                Spacer(Modifier.width(3.dp))
                Icon(painterResource(R.drawable.ic_chevron_down), null, tint = Color(0xA0FFFFFF), modifier = Modifier.size(14.dp))
            }
        }
        if (tools != null) Box(Modifier.width(208.dp)) { tools() }
        IconButton(onClick = onMore, modifier = Modifier.size(48.dp)) {
            Box(Modifier.size(32.dp).background(PlayerLight.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_ellipsis), "更多操作", tint = PlayerLight, modifier = Modifier.size(20.dp))
            }
        }
    }
}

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
        LikeTrack(lib, song, liked, small = true)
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
    val scale = animateFloatAsState(
        if (playback.isPlaying) 1f else if (wide) .94f else .885f,
        animationSpec = spring(dampingRatio = .87f, stiffness = 195f),
        label = "albumSize",
    )
    val shift = remember(song.id, wide) { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var settle by remember { mutableStateOf<Job?>(null) }
    val threshold = with(LocalDensity.current) { 46.dp.toPx() }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().draggable(
            state = rememberDraggableState { delta ->
                shift.floatValue = (shift.floatValue + delta).coerceIn(-4f * threshold, 4f * threshold)
            },
            enabled = !wide,
            orientation = Orientation.Horizontal,
            onDragStarted = { settle?.cancel() },
            onDragStopped = {
                if (abs(shift.floatValue) > threshold) onShowLyrics()
                settle = scope.launch {
                    animate(shift.floatValue, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 450f)) { x, _ ->
                        shift.floatValue = x
                    }
                }
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        val edge = minOf(maxHeight, maxWidth, 440.dp).coerceAtLeast(0.dp)
        val radius = minOf(edge * .09f, if (wide) 16.dp else 20.dp)
        val shape = RoundedCornerShape(radius)
        Box(
            Modifier.size(edge)
                .graphicsLayer {
                    val stretch = abs(shift.floatValue) / threshold
                    scaleX = scale.value - stretch * .012f
                    scaleY = scaleX
                    translationX = shift.floatValue * .26f
                }
                .shadow(
                    if (wide) 12.dp else 24.dp, shape, clip = false,
                    ambientColor = Color.Black, spotColor = Color.Black,
                )
                .clip(shape)
                .border(.75.dp, PlayerLight.copy(alpha = .14f), shape)
                .clickable(onClickLabel = if (wide) "歌词设置" else "显示歌词", onClick = onShowLyrics),
        ) {
            Crossfade(song, animationSpec = tween(380), label = "albumArt", modifier = Modifier.fillMaxSize()) { track ->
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
            if (mag < .015f) continue  // Silence should never look like a dashed divider.
            val h = (size.height * mag).coerceIn(1.dp.toPx(), size.height.coerceAtLeast(1.dp.toPx()))
            drawRoundRect(
                color = PlayerLight.copy(alpha = 0.16f + 0.38f * mag),
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun LikeTrack(lib: Library, song: SongItem, liked: Boolean, small: Boolean) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (down) .75f else if (liked) 1.08f else 1f,
        spring(dampingRatio = .55f, stiffness = 450f), label = "heart",
    )
    val tint = animateColorAsState(if (liked) PlayerRose else PlayerLight, tween(165), label = "heartTint")
    IconButton(
        onClick = { app.splayer.mobile.Haptics.confirm(view); CoreBridge.flipLike(lib, song) },
        modifier = Modifier.size(48.dp),
        interactionSource = source,
    ) {
        Icon(
            painterResource(if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart),
            contentDescription = if (liked) "取消喜欢" else "喜欢",
            tint = tint.value,
            modifier = Modifier.size(if (small) 21.dp else 25.dp).graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        )
    }
}

@Composable
private fun SourceBadge(song: SongItem, playback: PlaybackSnapshot, vm: AppViewModel, iconOnly: Boolean) {
    val online = song.isOnline && playback.origin != "离线下载"
    val codec = when (playback.audioCodec) {
        "MPEG" -> "MP3"
        "MP4A-LATM" -> "AAC"
        else -> playback.audioCodec
    }
    val label = when {
        online -> playback.origin.ifBlank { song.sourceLabel.ifBlank { "在线音源" } }
        song.isOnline -> "离线下载"
        else -> codec.ifBlank { "本地音乐" }
    }
    Row(
        Modifier.widthIn(max = 130.dp)
            .clip(RoundedCornerShape(50))
            .clickable { vm.openSheet(if (online) ActiveSheet.Quality else ActiveSheet.AudioInfo) }
            .padding(vertical = 6.dp)
            .background(PlayerLight.copy(alpha = .11f), RoundedCornerShape(50))
            .padding(horizontal = if (iconOnly) 11.dp else 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painterResource(if (online) R.drawable.ic_globe else R.drawable.ic_audio_lines),
            if (online) "播放音质" else "音频流信息",
            tint = PlayerLight, modifier = Modifier.size(if (iconOnly) 16.dp else 13.dp),
        )
        if (!iconOnly) {
            Text(label, color = PlayerLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = PlayerMuted, modifier = Modifier.size(11.dp))
        }
    }
}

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
    val meta = if (preview != null) {
        playback.lyrics?.let { timed ->
            timed.rows.getOrNull(timed.indexAt(preview - CoreBridge.lyricOffset(lib, song.id)))?.text
        } ?: song.artist
    } else song.artist
    Column(modifier = Modifier.fillMaxWidth()) {
        if (playback.spectrumEnabled) {
            SpectrumStrip(enabled = true, modifier = Modifier.padding(bottom = if (compact) 4.dp else 10.dp))
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    fontSize = if (compact) 20.sp else 25.sp,
                    lineHeight = if (compact) 25.sp else 31.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-.4).sp,
                    color = PlayerLight,
                    maxLines = if (shallow) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val iconOnly = shallow || maxWidth < 230.dp || LocalDensity.current.fontScale > 1.25f
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = if (shallow) 32.dp else 36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = meta,
                            fontSize = if (compact) 14.sp else 15.sp,
                            lineHeight = if (compact) 19.sp else 21.sp,
                            color = if (preview != null) PlayerLight else PlayerMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (preview == null && playback.failure.isEmpty()) {
                            SourceBadge(song, playback, vm, iconOnly)
                        }
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            LikeTrack(lib, song, liked, small = compact)
        }
        if (playback.failure.isNotEmpty()) {
            val help = CoreBridge.publicSongLink(song) != null
            Text(
                modifier = Modifier.clickable(enabled = song.isOnline) {
                    vm.openSheet(if (help) ActiveSheet.PlaybackHelp(song) else ActiveSheet.Quality)
                }.padding(vertical = 4.dp),
                text = if (help) playback.failure.substringBefore("\n") + " · 查看选项 ›" else playback.failure,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = PlayerRose,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Timeline(song: SongItem, playback: PlaybackSnapshot, preview: Int?, onPreview: (Int?) -> Unit) {
    var dragPos by remember(song.id) { mutableStateOf<Int?>(null) }
    val duration = playback.durationMs.coerceAtLeast(1)
    val shownPos = (preview ?: playback.positionMs).coerceIn(0, duration)
    val scrub by animateFloatAsState(if (preview != null) 1f else 0f, tween(150), label = "scrub")
    Column(Modifier.fillMaxWidth()) {
        SlimSlider(
            value = shownPos.toFloat(),
            onValueChange = {
                if (playback.durationMs > 0) {
                    dragPos = it.toInt()
                    onPreview(dragPos)
                }
            },
            onValueChangeFinished = {
                dragPos?.let { PlaybackHub.seek(it) }
                dragPos = null
                onPreview(null)
            },
            valueRange = 0f..duration.toFloat(),
            activeColor = PlayerLight,
            inactiveColor = PlayerLight.copy(alpha = .25f + .12f * scrub),
            thumbColor = PlayerLight,
            trackHeight = (4f + 3f * scrub).dp,
            thumbSize = (10f + 6f * scrub).dp,
            modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(CoreBridge.formatTime(shownPos), fontSize = 12.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.Medium, color = if (preview != null) PlayerLight else PlayerMuted)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (playback.loopEnabled) {
                    Text(
                        "A ${CoreBridge.formatTime(playback.loopA)} · B ${CoreBridge.formatTime(playback.loopB)}",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        color = playerAccent(),
                    )
                }
            }
            Text(CoreBridge.formatTime(playback.durationMs), fontSize = 12.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.Medium, color = PlayerMuted)
        }
    }
}

@Composable
private fun PlaybackButton(
    lib: Library,
    playback: PlaybackSnapshot,
    onRequestNotify: () -> Unit,
    diameter: Dp,
) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (down) .89f else 1f, spring(dampingRatio = .62f, stiffness = 520f), label = "playPress",
    )
    val curvature by animateFloatAsState(
        if (playback.isPlaying) .34f else .50f,
        spring(dampingRatio = .81f, stiffness = 280f), label = "playShape",
    )
    Surface(
        onClick = {
            app.splayer.mobile.Haptics.confirm(view)
            onRequestNotify()
            PlaybackHub.toggle(lib)
        },
        interactionSource = source,
        color = PlayerLight,
        shape = RoundedCornerShape(diameter * curvature),
        modifier = Modifier.size(diameter).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    ) {
        Box(contentAlignment = Alignment.Center) {
            PlayPauseGlyph(playback.isPlaying, PlayerInk, Modifier.size(diameter * .46f))
            if (playback.isResolving || (playback.isPlaying && playback.isBuffering)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(diameter - 8.dp),
                    color = PlayerInk.copy(alpha = .52f),
                    strokeWidth = 2.dp,
                )
            }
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
                tint = if (!isFm && playback.shuffle) playerAccent() else PlayerMuted,
                modifier = Modifier.size(22.dp),
            )
        }
        IconButton(onClick = { onRequestNotify(); PlaybackHub.step(-1) }, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_skip_back_fill), "上一首", tint = PlayerLight, modifier = Modifier.size(28.dp))
        }
        PlaybackButton(lib, playback, onRequestNotify, if (compact) 56.dp else 70.dp)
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
                tint = if (playback.repeatMode == 0) PlayerLight.copy(alpha = .52f) else if (playback.repeatMode == REPEAT_ONE) playerAccent() else PlayerMuted,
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
        modifier = Modifier.fillMaxWidth().height(48.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { if (wide) vm.openSheet(ActiveSheet.LyricPrefs(song)) else vm.setShowLyrics(true) }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(R.drawable.ic_quote),
                contentDescription = if (wide) "歌词设置" else "歌词",
                tint = PlayerLight.copy(alpha = .82f),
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
        }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(if (markMs >= 0) R.drawable.ic_bookmark_fill else R.drawable.ic_bookmark),
                contentDescription = "听歌书签",
                tint = if (markMs >= 0) playerAccent() else PlayerLight.copy(alpha = .82f),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = { vm.openSheet(ActiveSheet.PlayerTools) }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(R.drawable.ic_audio_lines),
                contentDescription = "播放工具与音效",
                tint = if (toolActive) playerAccent() else PlayerLight.copy(alpha = .82f),
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = { vm.openSheet(ActiveSheet.Queue) }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(R.drawable.ic_list_music),
                contentDescription = "播放队列",
                tint = PlayerLight.copy(alpha = .82f),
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
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Timeline(song, playback, preview, onPreview)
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
            PlaybackButton(lib, playback, onRequestNotify, 56.dp)
            IconButton(onClick = { onRequestNotify(); PlaybackHub.step(1) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_skip_forward_fill), "下一首", tint = PlayerLight, modifier = Modifier.size(25.dp))
            }
            IconButton(onClick = onLyricSettings, modifier = Modifier.size(44.dp)) {
                Icon(painterResource(R.drawable.ic_settings_2), "歌词设置", tint = Color(0xB3FFFFFF), modifier = Modifier.size(20.dp))
            }
        }
    }
}
