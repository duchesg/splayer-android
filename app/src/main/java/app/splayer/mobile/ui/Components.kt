package app.splayer.mobile.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SongArtwork(
    lib: Library,
    song: SongItem,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    large: Boolean = false,
    fetchOnline: Boolean = false,
    preloaded: Bitmap? = null,
) {
    val artworkVersion = if (song.isOnline) app.splayer.mobile.ScriptExtras.artVersion.intValue else 0
    var bitmap by remember(song.id, preloaded, artworkVersion) { mutableStateOf(preloaded) }
    var fallback by remember(song.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(song.id, song.hasArt, preloaded, fetchOnline, artworkVersion) {
        if (preloaded != null) {
            bitmap = preloaded
            return@LaunchedEffect
        }
        val loaded = if (song.hasArt) {
            CoreBridge.loadArtwork(lib, song, large = large, fetchOnline = fetchOnline && song.hasCoverHint)
        } else null
        if (loaded != null) {
            bitmap = loaded
        } else {
            val fb = withContext(Dispatchers.Default) {
                CoreBridge.fallbackArtBitmap(song, if (large) 512 else 192)
            }
            fallback = fb
            if (fetchOnline && song.isOnline && (song.hasCoverHint || song.source.startsWith("server."))) {
                val fetched = CoreBridge.loadArtwork(lib, song, large = large, fetchOnline = true)
                if (fetched != null) bitmap = fetched
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val shown = bitmap ?: fallback
        if (shown != null && !shown.isRecycled) {
            Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_music_2),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

// Sample only when the artwork changes. Separate upper and lower colors
// keep complementary covers vivid without tinting the text itself.
internal fun coverPalette(bitmap: Bitmap?, song: SongItem): Pair<Color, Color> {
    val dark = Color(0xFF101320)
    val fallback = lerp(Color(CoreBridge.fallbackToneColor(song)), dark, 0.56f)
    if (bitmap == null || bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE) {
        return fallback to lerp(fallback, dark, 0.4f)
    }
    fun sample(start: Int): Color {
        var r = 0
        var g = 0
        var b = 0
        var weight = 0
        for (x in 1..9) for (y in start until start + 4) {
            val pixel = bitmap.getPixel(x * bitmap.width / 10, y * bitmap.height / 10)
            val red = android.graphics.Color.red(pixel)
            val green = android.graphics.Color.green(pixel)
            val blue = android.graphics.Color.blue(pixel)
            val w = 24 + maxOf(red, green, blue) - minOf(red, green, blue)
            weight += w
            r += red * w
            g += green * w
            b += blue * w
        }
        return lerp(Color(r / weight, g / weight, b / weight), dark, 0.60f)
    }
    return sample(1) to sample(6)
}

internal fun extractToneColor(bitmap: Bitmap?, song: SongItem): Color {
    val (upper, lower) = coverPalette(bitmap, song)
    return lerp(upper, lower, 0.5f)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    lib: Library,
    song: SongItem,
    isCurrent: Boolean,
    timeText: String,
    highlightTime: Boolean,
    showMore: Boolean = true,
    selectable: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
) {
    val containerColor by animateColorAsState(when {
        selectable && selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.075f)
        else -> Color.Transparent
    }, tween(200), label = "songSelection")
    val subtitle = buildString {
        if (song.isOnline) {
            append(song.sourceLabel)
            append(" · ")
        }
        append(song.artist)
        if (song.album.isNotEmpty() && song.album != "未知专辑" && song.album != song.title) {
            append(" · ")
            append(song.album)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .heightIn(min = 65.dp)
            .padding(start = 10.dp, end = if (showMore && !selectable) 2.dp else 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectable) {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        Box(contentAlignment = Alignment.Center) {
            SongArtwork(
                lib = lib, song = song, modifier = Modifier.size(48.dp), cornerRadius = 11.dp,
                fetchOnline = song.isOnline,
            )
            if (isCurrent && !selectable) {
                Box(Modifier.size(48.dp).background(Color.Black.copy(alpha = .37f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_audio_lines), "当前曲目", Modifier.size(22.dp), tint = Color.White)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (timeText.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlightTime || isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (highlightTime) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        if (showMore && !selectable && onMore != null) {
            IconButton(
                onClick = onMore,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ellipsis),
                    contentDescription = "${song.title} 的选项",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun SelectionActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    inPlaylist: Boolean,
    onToggleAll: () -> Unit,
    onClose: () -> Unit,
    onEnqueue: () -> Unit,
    onAddPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onLike: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(painterResource(R.drawable.ic_x), "退出多选", modifier = Modifier.size(20.dp))
                }
                Text(
                    "已选 $selectedCount 首",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.TextButton(onClick = onToggleAll) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AssistChip(
                    onClick = onEnqueue,
                    enabled = selectedCount > 0,
                    label = { Text("队列") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_list_start), null, Modifier.size(15.dp)) },
                )
                AssistChip(
                    onClick = onAddPlaylist,
                    enabled = selectedCount > 0,
                    label = { Text("歌单") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_list_plus), null, Modifier.size(15.dp)) },
                )
                AssistChip(
                    onClick = onDownload,
                    enabled = selectedCount > 0,
                    label = { Text("下载") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_download), null, Modifier.size(15.dp)) },
                )
                AssistChip(
                    onClick = onLike,
                    enabled = selectedCount > 0,
                    label = { Text("喜欢") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_heart), null, Modifier.size(15.dp)) },
                )
                if (inPlaylist && onRemoveFromPlaylist != null) {
                    AssistChip(
                        onClick = onRemoveFromPlaylist,
                        enabled = selectedCount > 0,
                        label = { Text("移出") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_list_end), null, Modifier.size(15.dp)) },
                    )
                }
            }
        }
    }
}

@Composable
fun SheetSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
fun QuickCard(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String? = null,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    thumbColor: Color = activeColor,
    trackHeight: Dp = 4.dp,
    thumbSize: Dp = 14.dp,
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        modifier = modifier.height(30.dp),
        thumb = {
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        },
        track = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(inactiveColor),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(activeColor),
                )
            }
        },
    )
}

@Composable
fun SheetHeader(
    title: String,
    onClose: () -> Unit,
) {
    if (LocalSettingsPage.current) {
        SettingsTitle(title, onClose)
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_x),
                contentDescription = "关闭",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun SheetActionRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String? = null,
    selected: Boolean = false,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = when {
        destructive -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconColor = when {
        destructive -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bgColor = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent

    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 116.dp),
                )
            }
        }
    }
}

@Composable
fun SheetNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp),
    )
}

@Composable
fun SheetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}
