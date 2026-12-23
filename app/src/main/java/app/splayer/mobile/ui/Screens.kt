package app.splayer.mobile.ui

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.sp
import app.splayer.mobile.Haptics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot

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

    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val art = playback.cover?.takeUnless { it.isRecycled }
    val tones = remember(song.id, art) { coverPalette(art, song) }
    val dark = scheme.surface.luminance() < .42f
    val left by animateColorAsState(
        lerp(scheme.surfaceContainerHigh, tones.first, if (dark) .52f else .13f),
        tween(520), label = "miniCover",
    )
    val right by animateColorAsState(
        lerp(scheme.surfaceContainer, tones.second, if (dark) .38f else .055f),
        tween(520), label = "miniActions",
    )
    var drag by remember(song.id) { mutableFloatStateOf(0f) }
    var horizontal by remember(song.id) { mutableFloatStateOf(0f) }
    val shift by animateFloatAsState(drag * .30f, spring(stiffness = 650f), label = "barLift")
    val drift by animateFloatAsState(horizontal * .22f, spring(stiffness = 610f), label = "miniSlide")
    val shape = RoundedCornerShape(25.dp)
    Surface(
        color = right, shape = shape, shadowElevation = if (dark) 3.dp else 6.dp,
        border = BorderStroke(.7.dp, Color.White.copy(alpha = if (dark) .12f else .64f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .graphicsLayer { translationY = shift }
            .pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragStart = { horizontal = 0f },
                    onHorizontalDrag = { _, d -> horizontal = (horizontal + d).coerceIn(-160.dp.toPx(), 160.dp.toPx()) },
                    onDragCancel = { horizontal = 0f },
                    onDragEnd = {
                        if (kotlin.math.abs(horizontal) > 54.dp.toPx()) {
                            Haptics.tick(view)
                            PlaybackHub.step(if (horizontal > 0) -1 else 1)
                        }
                        horizontal = 0f
                    },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, d -> drag = (drag + d).coerceIn(-100.dp.toPx(), 0f) },
                    onDragCancel = { drag = 0f },
                    onDragEnd = {
                        if (drag < -32.dp.toPx()) { Haptics.tick(view); onExpand() }
                        drag = 0f
                    },
                )
            }
            .clickable(onClickLabel = "展开播放器", onClick = onExpand),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(left, right)))) {
            val next = maxWidth >= 332.dp
            if (Build.VERSION.SDK_INT >= 31 && art != null) {
                // A small, self-contained blurred layer avoids reading pixels behind the bar.
                Image(art.asImageBitmap(), null, Modifier.matchParentSize()
                    .graphicsLayer { alpha = if (dark) .18f else .085f }
                    .blur(26.dp), contentScale = ContentScale.Crop)
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 9.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).graphicsLayer { translationX = drift }.padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    SongArtwork(lib, song, Modifier.size(46.dp), cornerRadius = 16.dp,
                        preloaded = art, fetchOnline = song.isOnline)
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(song.title, style = MaterialTheme.typography.titleMedium, fontSize = 15.sp,
                            color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            playback.failure.isNotEmpty() -> "播放失败 · 查看详情"
                            playback.isResolving -> playback.origin.ifEmpty { "正在解析…" }
                            else -> song.artist
                        }, style = MaterialTheme.typography.bodyMedium,
                            color = if (playback.failure.isNotEmpty()) scheme.error else scheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { onRequestNotify(); Haptics.tick(view); PlaybackHub.toggle(lib) }) {
                    Box(Modifier.size(39.dp).drawBehind {
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawCircle(scheme.onSurface.copy(alpha = .14f), style = stroke)
                        drawArc(scheme.onSurface, -90f, 360f * progress, false, style = stroke)
                    }, contentAlignment = Alignment.Center) {
                        PlayPauseGlyph(playback.isPlaying, scheme.onSurface, Modifier.size(20.dp))
                    }
                }
                if (next) IconButton(onClick = { Haptics.tick(view); PlaybackHub.step(1) }) {
                    Icon(painterResource(R.drawable.ic_skip_forward_fill), "下一首", tint = scheme.onSurface, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onQueue) {
                    Icon(painterResource(R.drawable.ic_list_music), "播放队列", tint = scheme.onSurface, modifier = Modifier.size(21.dp))
                }
            }
        }
    }
}

@Composable
internal fun PlayPauseGlyph(playing: Boolean, tint: Color, modifier: Modifier) {
    Crossfade(playing, animationSpec = tween(140), label = "playPause") { active ->
        Icon(
            painterResource(if (active) R.drawable.ic_pause_fill else R.drawable.ic_play_fill),
            if (active) "暂停" else "播放", modifier, tint,
        )
    }
}
