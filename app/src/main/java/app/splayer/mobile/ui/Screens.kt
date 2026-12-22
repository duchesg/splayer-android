package app.splayer.mobile.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
    val coverTone = remember(song.id, playback.cover) { extractToneColor(playback.cover, song) }
    val background by animateColorAsState(
        lerp(scheme.surfaceContainerHigh, coverTone, 0.10f), tween(380), label = "barTint",
    )
    var drag by remember { mutableFloatStateOf(0f) }
    val shift by animateFloatAsState(drag * 0.16f, tween(if (drag == 0f) 170 else 40), label = "barLift")
    Surface(
        color = background,
        shape = RoundedCornerShape(23.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .graphicsLayer { translationY = shift }
            .pointerInput(song.id) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onHorizontalDrag = { _, d -> dx += d },
                    onDragEnd = {
                        if (dx > 54.dp.toPx()) PlaybackHub.step(-1)
                        else if (dx < -54.dp.toPx()) PlaybackHub.step(1)
                    },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, d -> drag = (drag + d).coerceIn(-100.dp.toPx(), 0f) },
                    onDragCancel = { drag = 0f },
                    onDragEnd = {
                        if (drag < -32.dp.toPx()) onExpand()
                        drag = 0f
                    },
                )
            }
            .clickable(onClick = onExpand),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 63.dp).padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SongArtwork(
                    lib = lib, song = song, modifier = Modifier.size(44.dp), cornerRadius = 14.dp,
                    preloaded = playback.cover, fetchOnline = song.isOnline,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(
                        song.title, style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            playback.failure.isNotEmpty() -> "播放失败 · 查看详情"
                            playback.isResolving -> playback.origin.ifEmpty { "正在解析…" }
                            else -> song.artist
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (playback.failure.isNotEmpty()) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onRequestNotify(); PlaybackHub.toggle(lib) }) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                        PlayPauseGlyph(playback.isPlaying, scheme.onPrimary, Modifier.size(21.dp))
                    }
                }
                IconButton(onClick = onQueue) {
                    Icon(painterResource(R.drawable.ic_list_music), "播放队列", tint = scheme.onSurface, modifier = Modifier.size(21.dp))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = scheme.primary,
                trackColor = Color.Transparent,
                strokeCap = StrokeCap.Butt, gapSize = 0.dp, drawStopIndicator = {},
            )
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
