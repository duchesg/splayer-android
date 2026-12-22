package app.splayer.mobile.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.*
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
private fun MainLyric(text: String, size: Int, words: List<Lrc.Word>, clock: IntState) {
    // The line is already laid out when it becomes current. Never reflow it on that transition.
    val layout = remember(text, size) { mutableStateOf<TextLayoutResult?>(null) }
    val sweep = words.isNotEmpty()
    val paint = if (!sweep) Modifier else remember(layout, words, clock) {
        sweepModifier(layout, words, clock)
    }
    Text(
        text = text,
        style = androidx.compose.ui.text.TextStyle(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
        modifier = paint,
        fontSize = size.sp,
        lineHeight = (size * 1.32f).sp,
        fontWeight = FontWeight.Bold,
        color = if (sweep) Color(0x96FFFFFF) else Color.White,
        onTextLayout = { layout.value = it },
    )
}

private fun sweepModifier(layout: State<TextLayoutResult?>, words: List<Lrc.Word>, clock: IntState) =
    Modifier.drawWithCache {
        val result = layout.value
        val measured = if (result != null) measure(result,words) else emptyList()
        val fill = Path()
        val feather = 5.dp.toPx()
        onDrawWithContent {
            drawContent()
            val now = clock.intValue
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
    val clock = remember(song.id,data,offset) { mutableIntStateOf(playback.positionMs - offset) }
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
            val now = clock.intValue
            if (start>=0 && next-start>=5000 && now in (start+120) until next)
                (next-now+999)/1000 else 0
        }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
    val dragging by list.interactionSource.collectIsDraggedAsState()
    var held by remember(data) { mutableStateOf(false) }
    var first by remember(displayRows) { mutableStateOf(true) }
    LaunchedEffect(dragging,data) {
        if (dragging) held = true
        else if (held) {
            while (list.isScrollInProgress) delay(100)
            delay(3200)
            held = false
        }
    }
    val latestCover by rememberUpdatedState(onCover)
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart={dx=0f},onHorizontalDrag={_,d->dx+=d},
            onDragEnd={ if(kotlin.math.abs(dx)>70.dp.toPx()) latestCover() })
    }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val textHeight = with(LocalDensity.current) { size.sp.toDp() }
            val compact = maxHeight < 280.dp || maxHeight < textHeight * 10f
            val stacked = romanization && translation
            // Reserve room below the active line for wrapping and secondary scripts.
            val anchor = when {
                compact && (stacked || maxHeight < textHeight * 7f) -> 0.11f
                compact -> 0.21f
                stacked || textHeight >= 28.dp -> 0.26f
                else -> 0.33f
            }
            val before = maxHeight * anchor
            val fade = minOf(0.15f, anchor * 0.72f)
            val rowPad = if (compact) 7.dp else 12.dp
            LaunchedEffect(index, held, dragging, preview != null, displayRows, size,
                translation, romanization, maxWidth, maxHeight, textHeight) {
                if (dragging || (held && preview == null) || displayRows.isEmpty()) return@LaunchedEffect
                val target = index.coerceAtLeast(0)
                val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
                when {
                    first || preview != null || kotlin.math.abs(list.firstVisibleItemIndex - target) > 5 ->
                        list.scrollToItem(target)
                    item == null -> list.animateScrollToItem(target)
                    item.offset != 0 -> {
                        // Item offsets are relative to content padding. Animate to that same anchor
                        // at a bounded pace, even when quick lines interrupt a previous scroll.
                        val duration = ((displayRows[target].end - displayRows[target].start) / 2)
                            .coerceIn(180, 390)
                        list.animateScrollBy(item.offset.toFloat(), tween(duration, easing = FastOutSlowInEasing))
                    }
                }
                first = false
            }
            LazyColumn(state=list,modifier=Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val edge = Brush.verticalGradient(0f to Color.Transparent, fade to Color.Black,
                        (1f - fade) to Color.Black, 1f to Color.Transparent)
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
                    val focus = animateFloatAsState(
                        targetValue = if (active) 1f else 0f,
                        animationSpec = tween(if (active) 250 else 330),
                        label = "lyricFocus",
                    )
                    val dim = if (held) 0.74f else 0.53f
                    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .semantics { selected = active }
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClickLabel = "跳到这一句") {
                            Haptics.tick(view)
                            held = false
                            PlaybackHub.seek((row.start + offset).coerceAtLeast(0))
                        }
                        .padding(horizontal = 4.dp, vertical = rowPad)
                        .graphicsLayer {
                            // Read the animation only on the render layer. The hitbox, wrapping,
                            // word geometry and list offsets all stay fixed during emphasis.
                            val strength = focus.value
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = 0.955f + strength * 0.045f
                            scaleY = scaleX
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = if (words.isNotEmpty()) 1f else dim + (1f - dim) * strength
                        },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val text = remember(row, cjkMode) { CjkConvert.convert(row.text, cjkMode) }
                        MainLyric(text, size, words, clock)
                        if (translation && row.translation.isNotBlank())
                            SubLyric(remember(row, cjkMode) { CjkConvert.convert(row.translation, cjkMode) },
                                (size - 5).coerceAtLeast(13), false)
                        if (romanization && row.romanization.isNotBlank())
                            SubLyric(row.romanization, (size - 7).coerceAtLeast(12), true)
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
                        fontSize = 13.sp,
                        modifier = Modifier.clip(CircleShape).background(Color(0xE2343642))
                            .clickable { held = false }.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubLyric(value: String, size: Int, roman: Boolean) {
    Text(value, Modifier.padding(top = 4.dp), fontSize = size.sp, lineHeight = (size * 1.35f).sp,
        color = if (roman) Color(0xBCFFFFFF) else Color(0xDEFFFFFF))
}
