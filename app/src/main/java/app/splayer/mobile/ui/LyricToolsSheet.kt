package app.splayer.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.Lrc
import app.splayer.mobile.LyricData
import app.splayer.mobile.LyricExport
import app.splayer.mobile.LyricMatcher
import app.splayer.mobile.LyricOnline
import app.splayer.mobile.LyricSources
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Online lyric candidate search, preview, and explicit manual binding sheet.
 * Mirrors desktop LyricMatchDialog.vue without sending local metadata automatically.
 */
@Composable
internal fun LyricMatchContent(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
) {
    val openedForCurrent = remember(song.id) { playback.current?.id == song.id }
    // Mirror desktop behavior: close when playback moves to a different song to prevent cross-track binding.
    LaunchedEffect(playback.current?.id) {
        if (openedForCurrent && playback.current?.id != song.id) {
            vm.closeSheet()
        }
    }

    val scope = rememberCoroutineScope()
    val ttmlEnabled = remember { LyricOnline.onlineTtmlEnabled(lib) }
    val tabs = remember(ttmlEnabled) {
        if (ttmlEnabled) LyricOnline.SOURCES else LyricOnline.SOURCES.filter { it != "ttml" }
    }

    var keyword by remember(song.id) { mutableStateOf(LyricMatcher.buildSearchKeyword(song.title, song.artist)) }
    var activeTab by remember(song.id) { mutableStateOf(tabs.first()) }
    var currentMatch by remember(song.id) { mutableStateOf<LyricOnline.ManualMatch?>(null) }
    val results = remember(song.id) { mutableStateMapOf<String, List<LyricMatcher.Candidate>>() }
    var searching by remember(song.id) { mutableStateOf(false) }
    var searchError by remember(song.id) { mutableStateOf("") }
    var resultsKeyword by remember(song.id) { mutableStateOf("") }
    var searchToken by remember(song.id) { mutableIntStateOf(0) }

    var selected by remember(song.id) { mutableStateOf<LyricMatcher.Candidate?>(null) }
    var previewLines by remember(song.id) { mutableStateOf<List<Lrc.Line>>(emptyList()) }
    var previewFormat by remember(song.id) { mutableStateOf("") }
    var previewCached by remember(song.id) { mutableStateOf(false) }
    var previewing by remember(song.id) { mutableStateOf(false) }
    var previewError by remember(song.id) { mutableStateOf("") }
    var previewToken by remember(song.id) { mutableIntStateOf(0) }
    var saving by remember(song.id) { mutableStateOf(false) }

    val hasLocalPin = remember(song.id) { LyricSources.manual(lib, song.id) }

    fun isSameAsCurrent(c: LyricMatcher.Candidate): Boolean {
        val m = currentMatch
        if (m != null) return m.platform == c.platform && m.platformId == c.id
        if (playback.current?.id == song.id) {
            val active = playback.lyrics
            if (active != null && active.matchPlatform.isNotEmpty() && active.matchId.isNotEmpty()) {
                return active.matchPlatform == c.platform && active.matchId == c.id
            }
        }
        return false
    }

    fun clearPreview() {
        previewToken++
        selected = null
        previewing = false
        previewError = ""
        previewLines = emptyList()
        previewFormat = ""
        previewCached = false
    }

    fun showCurrentPreview() {
        previewToken++
        previewing = false
        previewError = ""
        val active = if (playback.current?.id == song.id) playback.lyrics else null
        previewLines = active?.rows.orEmpty().take(120)
        previewFormat = active?.format.orEmpty()
        previewCached = active?.fromCache == true
    }

    fun runSearch(tab: String, refresh: Boolean = false) {
        val text = keyword.trim()
        // Invalidate even when returning to a cached tab, or when the query was erased.
        val token = ++searchToken
        searching = false
        searchError = ""
        if (refresh || resultsKeyword != text) {
            results.clear()
            resultsKeyword = text
        }
        if (refresh) clearPreview()
        if (text.isEmpty() || results.containsKey(tab)) return
        searching = true
        scope.launch {
            try {
                val list = LyricOnline.searchCandidates(lib, tab, text, song)
                if (token != searchToken) return@launch
                results[tab] = list
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token != searchToken) return@launch
                searchError = e.message ?: "搜索失败，请检查网络或切换来源"
            } finally {
                if (token == searchToken) searching = false
            }
        }
    }

    fun previewCandidate(c: LyricMatcher.Candidate) {
        selected = c
        if (isSameAsCurrent(c) && playback.current?.id == song.id && playback.lyrics != null) {
            showCurrentPreview()
            return
        }
        val token = ++previewToken
        previewing = true
        previewError = ""
        previewLines = emptyList()
        previewFormat = ""
        previewCached = false
        scope.launch {
            try {
                val payload = LyricOnline.fetchPayload(lib, c.platform, c.id, c.name, c.artist, c.durationMs)
                if (token != previewToken) return@launch
                val data = payload?.toLyricData()
                if (payload == null || data == null || data.rows.isEmpty()) {
                    previewError = "该条目暂无可用歌词"
                } else {
                    previewFormat = data.format
                    previewCached = payload.fromCache
                    previewLines = data.rows.take(120)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (token != previewToken) return@launch
                previewError = "读取歌词预览失败"
            } finally {
                if (token == previewToken) previewing = false
            }
        }
    }

    LaunchedEffect(song.id) {
        currentMatch = LyricOnline.getManualMatch(lib, song)
        if (searchToken != 0 || previewToken != 0) return@LaunchedEffect
        val preferred = currentMatch?.platform?.takeIf { it in tabs }
            ?: (if (song.isOnline && song.source in tabs) song.source else tabs.first())
        activeTab = preferred
        showCurrentPreview()
        // Explicit user open of the match sheet runs the search they requested.
        runSearch(preferred)
    }

    val candidates = remember(results[activeTab], currentMatch) {
        val list = results[activeTab].orEmpty()
        val pinned = list.firstOrNull { isSameAsCurrent(it) }
        if (pinned != null) listOf(pinned) + list.filter { it !== pinned } else list
    }

    SheetHeader("搜索并匹配在线歌词") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            text = "${song.title}${if (song.artist.isNotEmpty()) " · ${song.artist}" else ""}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (hasLocalPin) {
            Text(
                text = "当前已固定本地歌词文件；确认新候选后会切换为所选在线歌词（原本地文件不会删除）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                singleLine = true,
                placeholder = { Text("输入歌名或歌手") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(activeTab, refresh = true) }),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { runSearch(activeTab, refresh = true) },
                enabled = !searching && keyword.trim().isNotEmpty(),
            ) {
                Text("搜索")
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = {
                        if (activeTab != tab) {
                            clearPreview()
                            activeTab = tab
                            runSearch(tab)
                        }
                    },
                    enabled = !saving,
                    label = { Text(LyricOnline.SOURCE_LABELS[tab] ?: tab.uppercase()) },
                )
            }
        }

        // Candidate list
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 210.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            when {
                searching && candidates.isEmpty() -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(26.dp), strokeWidth = 2.5.dp)
                }
                searchError.isNotEmpty() && candidates.isEmpty() -> {
                    Text(
                        searchError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                }
                candidates.isEmpty() -> {
                    Text(
                        "未找到候选结果，可修改关键词或切换来源",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(candidates, key = { "${it.platform}:${it.id}" }) { cand ->
                            val isSelected = selected?.let { it.platform == cand.platform && it.id == cand.id } == true
                            val isCurr = isSameAsCurrent(cand)
                            val diff = LyricMatcher.durationDiffLabel(cand.durationMs, song.durationMs)
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                    .clickable { previewCandidate(cand) },
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            cand.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected || isCurr) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (isCurr) MiniBadge("当前")
                                        if (cand.best) MiniBadge("最佳", accent = true)
                                    }
                                    val sub = buildString {
                                        append(cand.artist.ifEmpty { "未知歌手" })
                                        if (cand.album.isNotEmpty()) append(" · ${cand.album}")
                                    }
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 2.dp),
                                    ) {
                                        if (cand.durationMs > 0) {
                                            Text(
                                                CoreBridge.formatTime(cand.durationMs) + if (diff.isNotEmpty()) " ($diff)" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        cand.tags.forEach { tag ->
                                            val label = when (tag) {
                                                "name" -> "歌名"
                                                "artist" -> "歌手"
                                                "duration" -> "时长"
                                                else -> tag
                                            }
                                            MiniBadge(label)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Preview pane
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("预览", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val source = when {
                selected != null -> LyricOnline.SOURCE_LABELS[selected?.platform] ?: activeTab.uppercase()
                previewLines.isNotEmpty() -> {
                    val current = playback.lyrics
                    val label = LyricOnline.SOURCE_LABELS[current?.matchPlatform] ?: current?.source.orEmpty()
                    if (label.isEmpty()) "当前歌词" else "当前 · $label"
                }
                else -> LyricOnline.SOURCE_LABELS[activeTab] ?: activeTab.uppercase()
            }
            Text(source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (previewFormat.isNotEmpty()) MiniBadge(previewFormat)
            if (previewCached) MiniBadge("缓存")
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 90.dp, max = 160.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            when {
                previewing -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(22.dp), strokeWidth = 2.dp)
                previewError.isNotEmpty() -> Text(
                    previewError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center),
                )
                previewLines.isEmpty() -> Text(
                    if (selected == null) "点击上方候选查看歌词预览" else "暂无可预览内容",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    previewLines.forEach { row ->
                        Text(
                            text = "[${CoreBridge.formatTime(row.start)}] ${row.text}",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (row.translation.isNotBlank()) {
                            Text(
                                text = row.translation,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        currentMatch?.let { m ->
            Text(
                "已绑定：${m.label()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (currentMatch != null) {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            LyricOnline.clearManualMatch(lib, song)
                            PlaybackHub.reloadLyrics()
                            vm.showMessage("已解除绑定并恢复自动匹配")
                            vm.closeSheet()
                        }
                    },
                ) { Text("恢复自动") }
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(enabled = !saving, onClick = { vm.closeSheet() }) { Text("取消") }
            Button(
                enabled = !saving && !previewing && selected?.platform == activeTab && previewLines.isNotEmpty() && !(selected?.let { isSameAsCurrent(it) } == true),
                onClick = {
                    val pick = selected?.takeIf { it.platform == activeTab } ?: return@Button
                    saving = true
                    scope.launch {
                        try {
                            LyricOnline.setManualMatch(lib, song, pick)
                            PlaybackHub.reloadLyrics()
                            vm.showMessage("已绑定歌词：${pick.name}")
                            vm.closeSheet()
                        } catch (_: Exception) {
                            saving = false
                            vm.showMessage("保存绑定失败")
                        }
                    }
                },
            ) {
                Text(if (saving) "保存中…" else "使用此歌词")
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, accent: Boolean = false) {
    val bg = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = text,
        fontSize = 10.sp,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * Exports active or resolved lyrics for a track via Android SAF CreateDocument.
 * Mirrors desktop src/utils/lyric/serialize.ts.
 */
@Composable
internal fun LyricExportContent(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
) {
    val scope = rememberCoroutineScope()
    var lyricData by remember(song.id) {
        mutableStateOf<LyricData?>(if (playback.current?.id == song.id) playback.lyrics else null)
    }
    var loading by remember(song.id) { mutableStateOf(lyricData == null) }
    var targetFormat by remember(song.id) {
        mutableStateOf(
            when {
                lyricData?.rawFormat.equals("TTML", ignoreCase = true) -> LyricExport.FORMAT_TTML
                lyricData?.wordTimed == true -> LyricExport.FORMAT_ENHANCED_LRC
                else -> LyricExport.FORMAT_LRC
            },
        )
    }
    var includeTrans by remember { mutableStateOf(true) }
    var includeRoma by remember { mutableStateOf(false) }
    var applyOffset by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val offsetMs = remember(song.id) { CoreBridge.lyricOffset(lib, song.id) }

    LaunchedEffect(song.id) {
        if (lyricData == null) {
            lyricData = CoreBridge.loadLyrics(lib, song)
            if (lyricData?.wordTimed == true && targetFormat == LyricExport.FORMAT_LRC) {
                targetFormat = LyricExport.FORMAT_ENHANCED_LRC
            }
            if (lyricData?.rawFormat.equals("TTML", ignoreCase = true)) {
                targetFormat = LyricExport.FORMAT_TTML
            }
            loading = false
        }
    }

    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(LyricExport.mimeType(targetFormat)),
    ) { uri ->
        val data = lyricData
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        saving = true
        status = "正在导出…"
        scope.launch {
            try {
                val text = withContext(Dispatchers.Default) {
                    LyricExport.build(
                        data.rows,
                        data.rawFormat,
                        data.rawContent,
                        targetFormat,
                        includeTrans,
                        includeRoma,
                        if (applyOffset) offsetMs else 0,
                    )
                } ?: throw IllegalStateException("没有可导出的歌词内容")
                val savedName = withContext(Dispatchers.IO) {
                    val out = lib.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IllegalStateException("无法写入所选位置")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    CoreBridge.documentName(lib, uri)
                }
                status = "已导出 $savedName".trimEnd()
                vm.showMessage("歌词已导出")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "导出失败，请检查可用空间和目标位置"
            } finally {
                saving = false
            }
        }
    }

    SheetHeader("导出歌词") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(
            "${song.title}${if (song.artist.isNotEmpty()) " · ${song.artist}" else ""}",
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        when {
            loading -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("正在读取歌词…", style = MaterialTheme.typography.bodySmall)
                }
            }
            lyricData == null || lyricData?.rows.isNullOrEmpty() -> {
                SheetNote("这首歌目前没有可导出的同步歌词。")
            }
            else -> {
                val d = lyricData!!
                Text(
                    "当前来源：${d.source} · ${d.format} · ${d.rows.size} 行${if (d.wordTimed) "（含逐字时间）" else ""}${if (d.fromCache) " · 缓存" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Text("导出格式", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        LyricExport.FORMAT_LRC to "标准 LRC",
                        LyricExport.FORMAT_ENHANCED_LRC to "增强 LRC（逐字）",
                        LyricExport.FORMAT_TTML to "TTML",
                    ).forEach { (fmt, label) ->
                        FilterChip(
                            selected = targetFormat == fmt,
                            onClick = { targetFormat = fmt },
                            label = { Text(label) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = includeTrans,
                        onClick = { includeTrans = !includeTrans },
                        label = { Text("包含翻译") },
                    )
                    FilterChip(
                        selected = includeRoma,
                        onClick = { includeRoma = !includeRoma },
                        label = { Text("包含音译") },
                    )
                    if (offsetMs != 0) {
                        FilterChip(
                            selected = applyOffset,
                            onClick = { applyOffset = !applyOffset },
                            label = { Text("应用偏移 (${if (offsetMs > 0) "+" else ""}${offsetMs / 1000.0}s)") },
                        )
                    }
                }
                if (targetFormat == LyricExport.FORMAT_TTML && d.rawFormat.equals("TTML", ignoreCase = true) && (!applyOffset || offsetMs == 0) && includeTrans && includeRoma && d.rawContent.isNotBlank()) {
                    SheetNote("将原样保留 TTML 文本与元数据。")
                }
                if (status.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = !saving,
                    onClick = {
                        val name = LyricExport.safeFilename(song.artist, song.title, targetFormat)
                        runCatching { createDoc.launch(name) }
                            .onFailure { status = "未找到系统文件选择器" }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painterResource(R.drawable.ic_save), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (saving) "正在导出…" else "选择保存位置并导出")
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/**
 * Multi-line lyric copy and shareable PNG poster generator.
 * Mirrors desktop CopyLyricsDialog.vue & poster.ts.
 */
@Composable
internal fun CopyLyricsContent(
    lib: Library,
    song: SongItem,
    playback: PlaybackSnapshot,
    vm: AppViewModel,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var lyricData by remember(song.id) {
        mutableStateOf<LyricData?>(if (playback.current?.id == song.id) playback.lyrics else null)
    }
    var loading by remember(song.id) { mutableStateOf(lyricData == null) }
    var picked by remember(song.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var showTrans by remember { mutableStateOf(true) }
    var showRoma by remember { mutableStateOf(false) }
    var blankLine by remember { mutableStateOf(false) }
    var withTitle by remember { mutableStateOf(true) }
    var withArtist by remember { mutableStateOf(true) }
    var exporting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val rows = remember(lyricData) { lyricData?.rows.orEmpty() }

    LaunchedEffect(song.id) {
        if (lyricData == null) {
            lyricData = CoreBridge.loadLyrics(lib, song)
            loading = false
        }
        picked = lyricData?.rows.orEmpty().indices.toSet()
    }
    LaunchedEffect(lyricData) {
        if (picked.isEmpty() && rows.isNotEmpty()) picked = rows.indices.toSet()
    }

    val savePoster = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        if (uri == null || rows.isEmpty() || picked.isEmpty()) return@rememberLauncherForActivityResult
        exporting = true
        status = "正在生成歌词海报…"
        val selectedLines = rows.filterIndexed { i, _ -> i in picked }
        val cover = if (playback.current?.id == song.id) playback.cover else null
        scope.launch {
            try {
                val png = withContext(Dispatchers.Default) {
                    app.splayer.mobile.LyricPoster.renderPng(
                        title = song.title,
                        artist = song.artist,
                        cover = cover,
                        lines = selectedLines,
                        includeTrans = showTrans,
                        includeRoma = showRoma,
                    )
                }
                withContext(Dispatchers.IO) {
                    val out = lib.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IllegalStateException("无法写入所选位置")
                    out.use { it.write(png) }
                }
                status = "海报已保存（${png.size / 1024} KB）"
                vm.showMessage("歌词海报已导出")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "导出海报失败"
            } finally {
                exporting = false
            }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        status = "已复制"
        vm.showMessage("已复制到剪贴板")
    }

    SheetHeader("复制歌词 / 生成海报") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        when {
            loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            rows.isEmpty() -> SheetNote("这首歌目前没有可用歌词。")
            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "已选 ${picked.size} / ${rows.size} 行",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { picked = if (picked.size == rows.size) emptySet() else rows.indices.toSet() }) {
                        Text(if (picked.size == rows.size) "清空" else "全选")
                    }
                    TextButton(onClick = { picked = rows.indices.filter { it !in picked }.toSet() }) {
                        Text("反选")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 240.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    LazyColumn(Modifier.fillMaxWidth()) {
                        items(rows.indices.toList(), key = { it }) { i ->
                            val row = rows[i]
                            val checked = i in picked
                            Surface(
                                color = if (checked) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .clickable {
                                        picked = if (checked) picked - i else picked + i
                                    },
                            ) {
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(
                                        row.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (showTrans && row.translation.isNotBlank()) {
                                        Text(
                                            row.translation.replace('\n', ' '),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (showRoma && row.romanization.isNotBlank()) {
                                        Text(
                                            row.romanization,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(selected = showTrans, onClick = { showTrans = !showTrans }, label = { Text("翻译") })
                    FilterChip(selected = showRoma, onClick = { showRoma = !showRoma }, label = { Text("音译") })
                    FilterChip(selected = blankLine, onClick = { blankLine = !blankLine }, label = { Text("空行") })
                    FilterChip(selected = withTitle, onClick = { withTitle = !withTitle }, label = { Text("歌名") })
                    FilterChip(selected = withArtist, onClick = { withArtist = !withArtist }, label = { Text("歌手") })
                }
                if (status.isNotEmpty()) {
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (lyricData?.rawContent?.isNotBlank() == true) {
                        TextButton(onClick = { copyToClipboard("歌词原文", lyricData?.rawContent.orEmpty()) }) {
                            Text("复制原文")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        enabled = !exporting && picked.isNotEmpty(),
                        onClick = {
                            val base = LyricExport.safeFilename(song.artist, song.title, LyricExport.FORMAT_LRC)
                                .removeSuffix(".lrc") + "-poster.png"
                            runCatching { savePoster.launch(base) }
                                .onFailure { status = "未找到系统文件选择器" }
                        },
                    ) { Text(if (exporting) "生成中…" else "导出海报") }
                    Button(
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            val sep = if (blankLine) "\n\n" else "\n"
                            val body = rows.filterIndexed { i, _ -> i in picked }
                                .joinToString(sep) { row ->
                                    buildList {
                                        add(row.text)
                                        if (showTrans && row.translation.isNotBlank()) add(row.translation)
                                        if (showRoma && row.romanization.isNotBlank()) add(row.romanization)
                                    }.joinToString("\n")
                                }
                            val suffix = when {
                                withTitle && withArtist && song.artist.isNotBlank() -> "——《${song.title}》 - ${song.artist}"
                                withTitle -> "——《${song.title}》"
                                withArtist && song.artist.isNotBlank() -> "—— ${song.artist}"
                                else -> ""
                            }
                            val text = if (suffix.isEmpty()) body else "$body$sep$suffix"
                            copyToClipboard("歌词", text)
                        },
                    ) { Text("复制文本") }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
