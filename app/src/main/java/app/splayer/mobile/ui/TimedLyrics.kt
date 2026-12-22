package app.splayer.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.*
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import kotlinx.coroutines.delay

private data class Run(val bounds: Rect, val rtl: Boolean)
private data class Sweep(val word: Lrc.Word, val runs: List<Run>, val width: Float)

/** Measure the fully shaped line once. Splitting Text at each timestamp changes kerning and wrapping. */
private fun measure(layout: TextLayoutResult, words: List<Lrc.Word>): List<Sweep> {
    val text = layout.layoutInput.text.text
    return words.map { word ->
        val runs = ArrayList<Run>()
        var i = word.from
        while (i < minOf(word.to,text.length)) {
            val box = layout.getBoundingBox(i)
            val rtl = layout.getBidiRunDirection(i) == ResolvedTextDirection.Rtl
            val prev = runs.lastOrNull()
            if (box.width > 0f) {
                if (prev != null && prev.rtl == rtl && prev.bounds.top == box.top &&
                    box.left <= prev.bounds.right + 1f && box.right >= prev.bounds.left - 1f) {
                    runs[runs.lastIndex] = Run(Rect(minOf(prev.bounds.left,box.left), box.top,
                        maxOf(prev.bounds.right,box.right), box.bottom), rtl)
                } else runs.add(Run(box,rtl))
            }
            i += Character.charCount(text.codePointAt(i))
        }
        Sweep(word,runs,runs.fold(0f) { total, run -> total + run.bounds.width })
    }
}

@Composable
private fun MainLyric(text: String, active: Boolean, size: Int, words: List<Lrc.Word>, clock: State<Int>) {
    var layout by remember(text, size, active, words.isNotEmpty()) { mutableStateOf<TextLayoutResult?>(null) }
    val sweep = active && words.isNotEmpty()
    val font = if (active) size + 2 else size
    val paint = if (!sweep) Modifier else Modifier.drawWithCache {
        val result = layout
        val measured = if (result != null) measure(result,words) else emptyList()
        val fill = Path()
        val feather = 5.dp.toPx()
        onDrawWithContent {
            drawContent()
            val now = clock.value
            if (result == null || measured.isEmpty()) return@onDrawWithContent
            fill.reset()
            var any = false
            for (item in measured) {
                val progress = item.word.progress(now)
                if (progress <= 0f) continue
                var left = progress * item.width
                for ((bounds,rtl) in item.runs) {
                    if (left <= 0f) break
                    val width = minOf(left,bounds.width)
                    val x = if (rtl) bounds.right - width else bounds.left + width
                    val soft = if (progress < 1f && left < bounds.width) minOf(width,feather) else 0f
                    val edge = if (rtl) x + soft else x - soft
                    val l = if (rtl) edge else bounds.left
                    val r = if (rtl) bounds.right else edge
                    if (r > l) {
                        fill.addRect(Rect(l,bounds.top,r,bounds.bottom))
                        any = true
                    }
                    if (soft > 0.1f) {
                        clipRect(minOf(edge,x),bounds.top,maxOf(edge,x),bounds.bottom) {
                            drawText(result, brush = Brush.linearGradient(listOf(Color.White, Color.Transparent),
                                start=Offset(edge,0f),end=Offset(x,0f)))
                        }
                    }
                    left -= bounds.width
                }
            }
            if (any) clipPath(fill) { drawText(result, color=Color.White) }
        }
    }
    Text(text, modifier=paint, fontSize=font.sp, lineHeight=(font * 1.28f).sp,
        fontWeight=if (active) FontWeight.Bold else FontWeight.SemiBold,
        color=when { sweep -> Color(0x66FFFFFF); active -> Color.White; else -> Color(0x5CFFFFFF) },
        onTextLayout={ if (sweep && layout != it) layout = it })
}

@Composable
internal fun TimedLyrics(lib: Library, song: SongItem, playback: PlaybackSnapshot, data: LyricData,
                         size: Int, revision: Int, preview: Int?, onSettings: () -> Unit, onCover: () -> Unit) {
    val offset = remember(song.id,revision) { CoreBridge.lyricOffset(lib,song.id) }
    val view = androidx.compose.ui.platform.LocalView.current
    val highlight = remember(revision) { CoreBridge.getBool(lib,"lyrics.sweep",true) }
    val estimate = remember(revision) { CoreBridge.getBool(lib,"lyrics.estimate",false) }
    val translation = remember(revision) { CoreBridge.getBool(lib,"translate",true) }
    val romanization = remember(revision) { CoreBridge.getBool(lib,"romanize",false) }
    val excludeMeta = remember(revision) { CoreBridge.getBool(lib,"lyrics.excludeMeta",false) }
    val excludeKeywords = remember(revision) { CoreBridge.getString(lib,"lyrics.excludeKeywords","") }
    val cjkMode = remember(revision) { CoreBridge.getString(lib,"lyrics.cjkMode",CjkConvert.MODE_NONE) }
    val displayRows = remember(data, song.title, song.artist, excludeMeta, excludeKeywords) {
        if (excludeMeta) LyricStripper.strip(data.rows, song.title, song.artist, excludeKeywords)
        else data.rows
    }
    val clock = remember(data,offset) { mutableIntStateOf(playback.positionMs - offset) }
    // The progress publisher runs at a low rate. Only the visible lyric layer reads the actual media clock per frame.
    LaunchedEffect(clock, playback.isPlaying, if (!playback.isPlaying) playback.positionMs else null, preview) {
        if (preview != null) clock.intValue = preview - offset
        else if (!playback.isPlaying) clock.intValue = playback.positionMs - offset
        else while (true) withFrameNanos {
            PlaybackHub.lyricPosition(song.id)?.let { position -> clock.intValue = position - offset }
        }
    }
    val index by remember(displayRows,clock) {
        derivedStateOf {
            val i = displayRows.binarySearchBy(clock.intValue) { it.start }
            if (i >= 0) i else -i - 2
        }
    }
    val gap by remember(displayRows,clock) {
        derivedStateOf {
            val i = index
            val start = displayRows.getOrNull(i)?.end ?: 0
            val next = displayRows.getOrNull(i+1)?.start ?: 0
            val now = clock.value
            if (start>=0 && next-start>=5000 && now in (start+120) until next)
                (next-now+999)/1000 else 0
        }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
    val dragging by list.interactionSource.collectIsDraggedAsState()
    var held by remember(data) { mutableStateOf(false) }
    var first by remember(data) { mutableStateOf(true) }
    LaunchedEffect(dragging,data) {
        if (dragging) held = true
        else if (held) {
            delay(3200)
            while (list.isScrollInProgress) delay(100)
            held = false
        }
    }
    LaunchedEffect(index,held,dragging,preview != null,data,size,translation,romanization) {
        if (dragging || held && preview == null) return@LaunchedEffect
        val target = index.coerceAtLeast(0)
        if (first || preview != null || kotlin.math.abs(list.firstVisibleItemIndex-target) > 5) list.scrollToItem(target)
        else list.animateScrollToItem(target)
        first = false
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart={dx=0f},onHorizontalDrag={_,d->dx+=d},
            onDragEnd={ if(kotlin.math.abs(dx)>70.dp.toPx()) onCover() })
    }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val before = maxHeight * (if (size >= 28 || romanization && translation) 0.22f else 0.30f)
            LazyColumn(state=list,modifier=Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val edge = Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black,
                        0.86f to Color.Black, 1f to Color.Transparent)
                    onDrawWithContent {
                        drawContent()
                        drawRect(edge,blendMode=BlendMode.DstIn)
                    }
                },
                contentPadding=PaddingValues(top=before,bottom=maxHeight-before)) {
                itemsIndexed(displayRows) { i, row ->
                    val active = index == i
                    val words = remember(row,active,estimate,highlight,playback.durationMs) {
                        when {
                            !active || !highlight -> emptyList()
                            estimate && row.words.isEmpty() -> row.estimated(playback.durationMs)
                            else -> row.words
                        }
                    }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        Haptics.tick(view)
                        held=false
                        PlaybackHub.seek((row.start+offset).coerceAtLeast(0))
                    }.padding(horizontal=4.dp,vertical=12.dp)) {
                        MainLyric(CjkConvert.convert(row.text, cjkMode),active,size,words,clock)
                        if (translation && row.translation.isNotBlank())
                            SubLyric(CjkConvert.convert(row.translation, cjkMode),active,(size-5).coerceAtLeast(13),false)
                        if (romanization && row.romanization.isNotBlank())
                            SubLyric(row.romanization,active,(size-7).coerceAtLeast(12),true)
                    }
                }
            }
        }
        if (held || gap > 0) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!held && gap > 0) {
                    Text(
                        (if (index < 0) "前奏 " else "间奏 ") + gap + "s",
                        color = Color(0xCCFFFFFF),
                        fontSize = 11.5.sp,
                        modifier = Modifier.clip(CircleShape).background(Color(0x28FFFFFF)).padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                if (held) {
                    Text(
                        "回到当前",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.clip(CircleShape).background(Color(0x36FFFFFF))
                            .clickable { held = false }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubLyric(value: String,active: Boolean,size: Int,roman: Boolean) {
    Text(value,Modifier.padding(top=4.dp),fontSize=size.sp,lineHeight=(size*1.3f).sp,
        color=if (!active) Color(0x68FFFFFF) else if (roman) Color(0xB8FFFFFF) else Color(0xDDFFFFFF))
}
