package app.splayer.mobile.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.splayer.mobile.BrowseItem
import app.splayer.mobile.ChoiceItem
import app.splayer.mobile.CommentsPage
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.MarketItem
import app.splayer.mobile.NeteaseAccountInfo
import app.splayer.mobile.ParsedImport
import app.splayer.mobile.PluginItem
import app.splayer.mobile.ServerItem
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ActiveSheet {
    data object None : ActiveSheet
    data object Settings : ActiveSheet
    data object Theme : ActiveSheet
    data object OnlineSettings : ActiveSheet
    data object Quality : ActiveSheet
    data class PlaybackHelp(val song: SongItem) : ActiveSheet
    data object PerPlatform : ActiveSheet
    data class PlatformPicker(val platform: String) : ActiveSheet
    data object Region : ActiveSheet
    data object ProfileBackup : ActiveSheet
    data object Plugins : ActiveSheet
    data class PluginDetail(val pluginId: String) : ActiveSheet
    data class PluginParams(val pluginId: String) : ActiveSheet
    data class PluginLogs(val pluginId: String) : ActiveSheet
    data object Market : ActiveSheet
    data object Servers : ActiveSheet
    data object NeteaseAccount : ActiveSheet
    data class BrowseList(
        val title: String,
        val items: List<BrowseItem> = emptyList(),
        val loading: Boolean = true,
        val error: String = "",
        val platform: String = "",
        val keyword: String = "",
        val kind: String = "",
        val page: Int = 0,
        val more: Boolean = false,
        val detail: BrowseItem? = null,
        val tracks: List<SongItem> = emptyList(),
        val trackPage: Int = 0,
        val moreTracks: Boolean = false,
        val note: String = "",
    ) : ActiveSheet
    data object Channel : ActiveSheet
    data object OpenLink : ActiveSheet
    data object Imports : ActiveSheet
    data object Folders : ActiveSheet
    data object Storage : ActiveSheet
    data object LyricOrder : ActiveSheet
    data object DownloadQuality : ActiveSheet
    data class EditTags(val song: SongItem) : ActiveSheet
    data object Backup : ActiveSheet
    data object Sort : ActiveSheet
    data object Playlists : ActiveSheet
    data class EditPlaylist(val name: String) : ActiveSheet
    data class AddToPlaylist(val tracks: List<SongItem>) : ActiveSheet
    data object Queue : ActiveSheet
    data class Arrange(val playlist: String? = null, val allLists: Boolean = false) : ActiveSheet
    data class SongOptions(val song: SongItem, val cloudPlaylist: BrowseItem? = null, val browseParent: BrowseList? = null) : ActiveSheet
    data class Supplements(val song: SongItem) : ActiveSheet
    data class Bookmark(val song: SongItem) : ActiveSheet
    data object PreRoll : ActiveSheet
    data object Loop : ActiveSheet
    data object Speed : ActiveSheet
    data object Sleep : ActiveSheet
    data class LyricPrefs(val song: SongItem?) : ActiveSheet
    data class LyricMatch(val song: SongItem) : ActiveSheet
    data class LyricExport(val song: SongItem) : ActiveSheet
    data class CopyLyrics(val song: SongItem) : ActiveSheet
    data object AudioInfo : ActiveSheet
    data object PlayerTools : ActiveSheet
    data object DeviceAdapt : ActiveSheet
    data object FmMode : ActiveSheet
    data object Lastfm : ActiveSheet
    data object UpdateCheck : ActiveSheet
    data object Equalizer : ActiveSheet
    data object AudioEngine : ActiveSheet
    data object Stats : ActiveSheet
    data object Help : ActiveSheet
    data object About : ActiveSheet
    data class License(val asset: String, val title: String) : ActiveSheet
    data class Comments(val song: SongItem, val hot: Boolean, val page: Int, val provider: String = "auto", val data: CommentsPage? = null, val loading: Boolean = true, val error: String = "") : ActiveSheet
}

sealed interface ActiveDialog {
    data object None : ActiveDialog
    data class Info(val title: String, val message: String) : ActiveDialog
    data class Confirm(val title: String, val message: String, val confirmLabel: String, val onConfirm: () -> Unit) : ActiveDialog
    data class TextPrompt(
        val title: String,
        val hint: String,
        val initial: String,
        val confirmLabel: String,
        val isUrl: Boolean = false,
        val isNumber: Boolean = false,
        val onSubmit: (String) -> Unit,
    ) : ActiveDialog
    data class ServerForm(val kind: String, val existing: ServerItem? = null) : ActiveDialog
    data class ReviewImport(val candidate: ParsedImport, val onFinished: () -> Unit) : ActiveDialog
    data class RestoreProfile(val jsonText: String, val qualityName: String, val matchCount: Int) : ActiveDialog
}

data class AppUiState(
    val ready: Boolean = false,
    val scanning: Boolean = false,
    val scanProgress: String = "",
    val tab: Int = 0, // 0=本地, 1=喜欢, 2=书签, 3=最近, 4=在线
    val activePlaylist: String = "",
    val localView: LocalView = LocalView.Songs,
    val localGroup: LocalGroup? = null,
    val expanded: Boolean = false,
    val showLyrics: Boolean = false,
    val sortMode: Int = 0,
    val localSearching: Boolean = false,
    val localQuery: String = "",
    val selectMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val songs: List<SongItem> = emptyList(),
    val playlistNames: List<Pair<String, Int>> = emptyList(),
    val folders: List<String> = emptyList(),
    val libraryRevision: Int = 0,
    // Appearance (MD3)
    val themeMode: Int = 0, // 0=system, 1=light, 2=dark
    val dynamicColor: Boolean = true,
    val amoledBlack: Boolean = false,
    // Online
    val channelId: String = ":wy",
    val choices: List<ChoiceItem> = emptyList(),
    val onlineQuery: String = "",
    val submittedQuery: String = "",
    val onlineResults: List<SongItem> = emptyList(),
    val onlinePage: Int = 1,
    val onlineHasMore: Boolean = false,
    val onlineBusy: Boolean = false,
    val onlineNote: String = "",
    val quality: String = "hq",
    val itunesCountry: String = "JP",
    val plugins: List<PluginItem> = emptyList(),
    val servers: List<ServerItem> = emptyList(),
    val marketItems: List<MarketItem> = emptyList(),
    val marketLoading: Boolean = false,
    val marketError: String = "",
    val settingsOpen: Boolean = false,
    val sheet: ActiveSheet = ActiveSheet.None,
    val dialog: ActiveDialog = ActiveDialog.None,
    val busyMessage: String? = null,
    val snackbar: String? = null,
    val lyricSizeSp: Int = 22,
    val leadSeconds: Int = 0,
    val dataVersion: Int = 0,
    val trackForLyric: String = "",
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    val lib: Library = application as Library
    private val _ui = MutableStateFlow(AppUiState())
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()

    private var searchJob: Job? = null
    private var searchTicket = 0
    private val importQueue = ArrayDeque<Uri>()

    init {
        loadPrefs()
        CoreBridge.setLibraryListener(lib) { onLibraryChanged() }
        CoreBridge.setDataMutatedListener(lib) { onDataMutated() }
        CoreBridge.setSourcesListener(lib) { refreshSources() }
        onLibraryChanged()
    }

    override fun onCleared() {
        CoreBridge.setLibraryListener(lib, null)
        CoreBridge.setDataMutatedListener(lib, null)
        CoreBridge.setSourcesListener(lib, null)
        super.onCleared()
    }

    private fun loadPrefs() {
        _ui.update {
            it.copy(
                sortMode = CoreBridge.getInt(lib, "sort", 0),
                themeMode = CoreBridge.getInt(lib, "theme", 0),
                dynamicColor = CoreBridge.getBool(lib, "md3.dynamic", true),
                amoledBlack = CoreBridge.getBool(lib, "md3.amoled", false),
                channelId = CoreBridge.getString(lib, "channel", ":wy"),
                quality = CoreBridge.selectedQuality(lib),
                itunesCountry = CoreBridge.getString(lib, "itunesCountry", "JP"),
                lyricSizeSp = CoreBridge.lyricSize(lib),
                leadSeconds = CoreBridge.leadSeconds(lib),
            )
        }
    }

    private fun onLibraryChanged() {
        val ready = CoreBridge.isReady(lib)
        _ui.update {
            it.copy(
                ready = ready,
                scanning = CoreBridge.isScanning(lib),
                scanProgress = CoreBridge.scanProgress(lib),
                songs = CoreBridge.songs(lib),
                playlistNames = CoreBridge.playlistNames(lib),
                folders = CoreBridge.folders(lib),
                choices = CoreBridge.choices(lib),
                plugins = CoreBridge.plugins(lib),
                servers = CoreBridge.servers(lib),
                libraryRevision = it.libraryRevision + 1,
                dataVersion = it.dataVersion + 1,
            )
        }
        if (ready) {
            PlaybackHub.rebindLibrary()
        }
    }

    private fun onDataMutated() {
        _ui.update {
            it.copy(
                songs = CoreBridge.songs(lib),
                playlistNames = CoreBridge.playlistNames(lib),
                folders = CoreBridge.folders(lib),
                dataVersion = it.dataVersion + 1,
            )
        }
    }

    fun refreshSources() {
        _ui.update {
            it.copy(
                choices = CoreBridge.choices(lib),
                plugins = CoreBridge.plugins(lib),
                servers = CoreBridge.servers(lib),
                quality = CoreBridge.selectedQuality(lib),
                itunesCountry = CoreBridge.getString(lib, "itunesCountry", "JP"),
                dataVersion = it.dataVersion + 1,
            )
        }
    }

    fun showMessage(msg: String) {
        _ui.update { it.copy(snackbar = msg) }
    }

    fun consumeSnackbar() {
        _ui.update { it.copy(snackbar = null) }
    }

    fun browseLocal(view: LocalView, group: LocalGroup? = null) {
        _ui.update { it.copy(settingsOpen = false, tab = 0, activePlaylist = "", localView = view, localGroup = group,
            localSearching = false, localQuery = "", selectMode = false, selectedIds = emptySet()) }
    }

    fun goTab(tab: Int) {
        _ui.update {
            it.copy(
                tab = tab, settingsOpen = false,
                activePlaylist = "", localView = LocalView.Songs, localGroup = null,
                expanded = false,
                localSearching = false,
                localQuery = "",
                selectMode = false,
                selectedIds = emptySet(),
            )
        }
    }

    fun openPlaylist(name: String) {
        if (!CoreBridge.hasPlaylist(lib, name)) return
        _ui.update {
            it.copy(
                tab = 0, settingsOpen = false,
                activePlaylist = name, localView = LocalView.Songs, localGroup = null,
                expanded = false,
                localSearching = false,
                localQuery = "",
                selectMode = false,
                selectedIds = emptySet(),
            )
        }
    }

    fun enterSelection(song: SongItem) {
        _ui.update { it.copy(selectMode = true, selectedIds = setOf(song.id)) }
    }

    fun toggleSelection(id: String) {
        _ui.update { state ->
            val next = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id
            state.copy(selectMode = true, selectedIds = next)
        }
    }

    fun selectAll(rows: List<SongItem>) {
        _ui.update { state ->
            val rowIds = rows.mapTo(linkedSetOf()) { it.id }
            val all = rowIds.isNotEmpty() && rowIds.all { it in state.selectedIds }
            state.copy(selectMode = true, selectedIds = if (all) emptySet() else rowIds)
        }
    }

    fun clearSelection() {
        _ui.update { it.copy(selectMode = false, selectedIds = emptySet()) }
    }

    fun setLocalSearching(active: Boolean) {
        _ui.update { it.copy(localSearching = active, localQuery = if (active) it.localQuery else "") }
    }

    fun setLocalQuery(q: String) {
        _ui.update { it.copy(localQuery = q) }
    }

    fun setSortMode(mode: Int) {
        CoreBridge.setInt(lib, "sort", mode)
        _ui.update { it.copy(sortMode = mode, sheet = ActiveSheet.None) }
    }

    fun setExpanded(expanded: Boolean) {
        _ui.update { it.copy(expanded = expanded, showLyrics = if (!expanded) false else it.showLyrics,
            settingsOpen = !expanded && it.settingsOpen,
            sheet = if (expanded && it.settingsOpen) ActiveSheet.None else it.sheet) }
    }

    fun setShowLyrics(show: Boolean) {
        _ui.update { it.copy(showLyrics = show) }
    }

    fun openSheet(sheet: ActiveSheet) {
        _ui.update {
            if (sheet == ActiveSheet.Settings) it.copy(settingsOpen = true, sheet = ActiveSheet.None, expanded = false)
            else it.copy(sheet = sheet)
        }
    }

    fun closeSettings() {
        _ui.update { it.copy(settingsOpen = false, sheet = ActiveSheet.None) }
    }

    fun closeSheet() {
        browseJob?.cancel()
        _ui.update { it.copy(sheet = ActiveSheet.None) }
    }

    fun openDialog(dialog: ActiveDialog) {
        _ui.update { it.copy(dialog = dialog) }
    }

    fun closeDialog() {
        _ui.update { it.copy(dialog = ActiveDialog.None) }
    }

    // Theme
    fun setThemeMode(mode: Int) {
        CoreBridge.setInt(lib, "theme", mode)
        _ui.update { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        CoreBridge.setBool(lib, "md3.dynamic", enabled)
        _ui.update { it.copy(dynamicColor = enabled) }
    }

    fun setAmoledBlack(enabled: Boolean) {
        CoreBridge.setBool(lib, "md3.amoled", enabled)
        _ui.update { it.copy(amoledBlack = enabled) }
    }

    // Online preferences
    fun setQuality(code: String) {
        CoreBridge.setString(lib, "quality", code)
        _ui.update { it.copy(quality = code) }
        PlaybackHub.changeQuality(code)
    }

    fun setRegion(region: String) {
        CoreBridge.setString(lib, "itunesCountry", region)
        _ui.update { it.copy(itunesCountry = region) }
    }

    fun toggleOnlineOption(key: String, default: Boolean) {
        val next = !CoreBridge.getBool(lib, key, default)
        CoreBridge.setBool(lib, key, next)
        if (key == "netLyric" || key == "preferPluginLyric" || key == "lyrics.autoTtml" || key == "lyrics.onlineTtml") PlaybackHub.reloadLyrics()
        if (key == "netCover") PlaybackHub.reloadArtwork()
        _ui.update { it.copy(dataVersion = it.dataVersion + 1) }
    }

    fun bumpDataVersion() {
        _ui.update { it.copy(dataVersion = it.dataVersion + 1) }
    }

    fun setLyricSize(sp: Int) {
        CoreBridge.setLyricSize(lib, sp)
        _ui.update { it.copy(lyricSizeSp = sp) }
    }

    fun adjustLyricOffset(songId: String, deltaMs: Int, reset: Boolean = false) {
        val next = if (reset) 0 else CoreBridge.lyricOffset(lib, songId) + deltaMs
        CoreBridge.setLyricOffset(lib, songId, next)
    }

    fun setLeadSeconds(sec: Int) {
        CoreBridge.setLeadSeconds(lib, sec)
        _ui.update { it.copy(leadSeconds = sec) }
    }

    fun setTrackForLyric(songId: String) {
        _ui.update { it.copy(trackForLyric = songId) }
    }

    // Online Search
    fun selectedChoice(): ChoiceItem {
        val cur = _ui.value
        return cur.choices.firstOrNull { it.key == cur.channelId }
            ?: ChoiceItem("wy", "", "网易云")
    }

    fun setOnlineQuery(text: String) {
        _ui.update { it.copy(onlineQuery = text) }
    }

    fun chooseChannel(choice: ChoiceItem, autoSearch: Boolean = false) {
        searchTicket++
        searchJob?.cancel()
        CoreBridge.setString(lib, "channel", choice.key)
        _ui.update {
            it.copy(
                channelId = choice.key,
                tab = 4, settingsOpen = false,
                expanded = false,
                activePlaylist = "", localView = LocalView.Songs, localGroup = null,
                onlineResults = emptyList(),
                onlineHasMore = false,
                onlineBusy = false,
                onlineNote = "",
                submittedQuery = "",
                selectMode = false,
                selectedIds = emptySet(),
                sheet = ActiveSheet.None,
            )
        }
        if (autoSearch && _ui.value.onlineQuery.trim().isNotEmpty()) {
            searchOnline(_ui.value.onlineQuery, 1)
        }
    }

    fun returnToDiscovery() {
        searchTicket++
        searchJob?.cancel()
        _ui.update {
            it.copy(onlineQuery = "", submittedQuery = "", onlineResults = emptyList(),
                onlinePage = 1, onlineNote = "", onlineBusy = false, onlineHasMore = false,
                selectMode = false, selectedIds = emptySet())
        }
    }

    fun cancelSearch() {
        searchTicket++
        searchJob?.cancel()
        _ui.update { it.copy(onlineBusy = false, onlineNote = "") }
    }

    fun searchOnline(raw: String, page: Int) {
        val query = raw.trim()
        if (query.isEmpty()) {
            showMessage("请输入歌曲名或歌手名")
            return
        }
        val choice = selectedChoice()
        val ticket = ++searchTicket
        searchJob?.cancel()
        _ui.update {
            it.copy(
                onlineQuery = query,
                submittedQuery = query,
                onlineBusy = true,
                onlineNote = "正在搜索 ${choice.name}…",
                onlineResults = if (page == 1) emptyList() else it.onlineResults,
                onlineHasMore = if (page == 1) false else it.onlineHasMore,
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val res = CoreBridge.search(lib, choice, query, page)
                if (ticket != searchTicket) return@launch
                _ui.update { state ->
                    val existing = if (page == 1) LinkedHashMap() else state.onlineResults.associateByTo(LinkedHashMap()) { s -> s.id }
                    for (item in res.items) existing.putIfAbsent(item.id, item)
                    val merged = existing.values.toList()
                    state.copy(
                        onlineBusy = false,
                        onlinePage = page,
                        onlineHasMore = res.hasMore && res.items.isNotEmpty(),
                        onlineResults = merged,
                        onlineNote = if (merged.isEmpty()) "没有找到歌曲，请换个关键词或切换来源" else res.note,
                    )
                }
            } catch (e: Exception) {
                if (ticket != searchTicket) return@launch
                _ui.update { it.copy(onlineBusy = false, onlineNote = CoreBridge.netError(e)) }
            }
        }
    }

    fun openNeteasePlaylist(link: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在读取歌单…") }
            try {
                val res = CoreBridge.loadPlaylistLink(lib, link)
                _ui.update { it.copy(busyMessage = null) }
                if (res.items.isEmpty()) showMessage("此歌单暂无可用歌曲")
                else showDirectPage(res, ChoiceItem("wy", "", "网易云"))
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun openDirectUrl(url: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在读取网络地址…") }
            try {
                val res = CoreBridge.loadDirectUrl(lib, url)
                _ui.update { it.copy(busyMessage = null) }
                if (res.items.isEmpty()) showMessage("没有可用的音频地址")
                else {
                    showDirectPage(res, null)
                    if (res.items.size == 1 && res.items[0].source == "direct") {
                        PlaybackHub.open(lib, res.items[0], res.items, 0)
                        setExpanded(true)
                    }
                }
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    private fun showDirectPage(res: app.splayer.mobile.PageResult, switchChoice: ChoiceItem?) {
        searchTicket++
        searchJob?.cancel()
        if (switchChoice != null) CoreBridge.setString(lib, "channel", switchChoice.key)
        _ui.update {
            it.copy(
                tab = 4, settingsOpen = false,
                expanded = false,
                activePlaylist = "", localView = LocalView.Songs, localGroup = null,
                channelId = switchChoice?.key ?: it.channelId,
                onlineBusy = false,
                onlineHasMore = false,
                onlineQuery = "",
                submittedQuery = "",
                onlineResults = res.items,
                onlineNote = res.note,
                selectMode = false,
                selectedIds = emptySet(),
                sheet = ActiveSheet.None,
            )
        }
    }

    // Comments
    fun openComments(song: SongItem, hot: Boolean, page: Int, provider: String = "auto") {
        _ui.update { it.copy(sheet = ActiveSheet.Comments(song, hot, page, provider = provider, data = null, loading = true, error = "")) }
        viewModelScope.launch {
            try {
                val data = CoreBridge.comments(lib, song, hot, page, provider)
                _ui.update { state ->
                    val cur = state.sheet
                    if (cur is ActiveSheet.Comments && cur.song.id == song.id && cur.hot == hot && cur.page == page && cur.provider == provider) {
                        state.copy(sheet = cur.copy(data = data, loading = false))
                    } else state
                }
            } catch (e: Exception) {
                _ui.update { state ->
                    val cur = state.sheet
                    if (cur is ActiveSheet.Comments && cur.song.id == song.id && cur.provider == provider) {
                        state.copy(sheet = cur.copy(loading = false, error = CoreBridge.netError(e)))
                    } else state
                }
            }
        }
    }

    // Plugins
    fun importPluginUris(uris: List<Uri>) {
        importQueue.clear()
        uris.take(30).forEach { importQueue.addLast(it) }
        nextPluginFromQueue()
    }

    private fun nextPluginFromQueue() {
        val next = importQueue.removeFirstOrNull()
        if (next == null) {
            refreshSources()
            openSheet(ActiveSheet.Plugins)
            return
        }
        if (next.scheme != "content") {
            showMessage("已跳过非本地 JS 文件")
            nextPluginFromQueue()
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在读取脚本…") }
            try {
                val parsed = CoreBridge.parsePluginUri(lib, next)
                _ui.update {
                    it.copy(
                        busyMessage = null,
                        dialog = ActiveDialog.ReviewImport(parsed) { nextPluginFromQueue() },
                    )
                }
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
                nextPluginFromQueue()
            }
        }
    }

    fun importPluginUrl(url: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在下载脚本…") }
            try {
                val parsed = CoreBridge.parsePluginUrl(lib, url)
                _ui.update {
                    it.copy(
                        busyMessage = null,
                        dialog = ActiveDialog.ReviewImport(parsed) {
                            refreshSources()
                            openSheet(ActiveSheet.Plugins)
                        },
                    )
                }
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun loadMarket() {
        _ui.update { it.copy(sheet = ActiveSheet.Market, marketLoading = true, marketError = "") }
        viewModelScope.launch {
            try {
                val list = CoreBridge.loadMarket(lib)
                _ui.update { it.copy(marketItems = list, marketLoading = false) }
            } catch (e: Exception) {
                _ui.update { it.copy(marketLoading = false, marketError = CoreBridge.netError(e)) }
            }
        }
    }

    // Source config export/import
    fun exportSourceConfig(uri: Uri) {
        viewModelScope.launch {
            try {
                CoreBridge.exportSourceConfig(lib, uri)
                showMessage("音源设置已导出")
            } catch (e: Exception) {
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun loadSourceConfigForConfirm(uri: Uri) {
        viewModelScope.launch {
            try {
                val (text, matches) = CoreBridge.readSourceConfig(lib, uri)
                val obj = org.json.JSONObject(text)
                val qName = CoreBridge.qualityName(obj.optString("quality"))
                _ui.update { it.copy(dialog = ActiveDialog.RestoreProfile(text, qName, matches)) }
            } catch (e: Exception) {
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun applySourceConfig(jsonText: String) {
        try {
            CoreBridge.applySourceConfig(lib, jsonText)
            refreshSources()
            PlaybackHub.reloadLyrics()
            showMessage("已恢复音源设置")
            openSheet(ActiveSheet.OnlineSettings)
        } catch (e: Exception) {
            showMessage(CoreBridge.netError(e))
        }
    }

    // NetEase account & multi-type browse
    fun openWyCharts() {
        _ui.update {
            it.copy(sheet = ActiveSheet.BrowseList("网易云排行榜", CoreBridge.wyCharts(), loading = false))
        }
    }

    fun searchEntities(kind: String) {
        val kw = _ui.value.onlineQuery.trim().ifEmpty { _ui.value.submittedQuery.trim() }
        if (kw.isEmpty()) return showMessage("请先在搜索框输入关键词")
        val source = selectedChoice()
        if (source.plugin.isNotEmpty() || source.source !in setOf("wy", "kg", "tx")) return
        val label = when (kind) { "album" -> "专辑"; "artist" -> "歌手"; else -> "歌单" }
        val sheet = ActiveSheet.BrowseList(
            source.name + " · " + label + "「" + kw + "」", platform = source.source,
            keyword = kw, kind = kind, loading = false,
        )
        openSheet(sheet)
        nextBrowsePage(sheet)
    }

    private var browseJob: Job? = null

    fun returnToResults(sheet: ActiveSheet.BrowseList) {
        if (_ui.value.sheet !== sheet) return
        browseJob?.cancel()
        openSheet(sheet.copy(detail = null, loading = false, error = "", tracks = emptyList(),
            trackPage = 0, moreTracks = false, note = ""))
    }

    fun nextBrowsePage(sheet: ActiveSheet.BrowseList, entry: BrowseItem? = sheet.detail) {
        if (_ui.value.sheet !== sheet || sheet.keyword.isEmpty() || sheet.loading && entry == sheet.detail) return
        browseJob?.cancel()
        val pending = sheet.copy(loading = true, error = "", detail = entry)
        openSheet(pending)
        browseJob = viewModelScope.launch {
            val next = try {
                if (entry == null) {
                    val res = CoreBridge.searchEntities(sheet.platform, sheet.keyword, sheet.kind, sheet.page + 1)
                    val merged = (sheet.items + res.items).distinctBy { it.id }
                    pending.copy(items = merged, loading = false, page = sheet.page + 1,
                        more = res.more && merged.size > sheet.items.size)
                } else {
                    val res = CoreBridge.loadDetail(lib, entry, sheet.trackPage + 1)
                    val merged = (sheet.tracks + res.items).distinctBy { it.id }
                    pending.copy(tracks = merged, loading = false, trackPage = sheet.trackPage + 1,
                        moreTracks = res.hasMore && merged.size > sheet.tracks.size, note = res.note)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                pending.copy(loading = false, error = CoreBridge.netError(e))
            }
            _ui.update { if (it.sheet === pending) it.copy(sheet = next) else it }
        }
    }

    fun openBrowseEntry(item: BrowseItem) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在读取「${item.title}」…") }
            try {
                val res = if (item.platform.startsWith("server.")) {
                    val serverId = item.platform.removePrefix("server.")
                    CoreBridge.browseServerSongs(lib, serverId, item.kind, item.id)
                } else {
                    CoreBridge.loadDetail(lib, item)
                }
                _ui.update { it.copy(busyMessage = null) }
                if (res.items.isEmpty()) showMessage("没有找到歌曲")
                else showDirectPage(res, null)
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun browseServer(serverId: String, serverName: String, kind: String) {
        if (kind == "starred") {
            openBrowseEntry(BrowseItem("", "$serverName · 收藏", "", "", "starred", "server.$serverId"))
            return
        }
        val label = when (kind) { "artist" -> "歌手"; "album" -> "专辑"; else -> "歌单" }
        val pending = ActiveSheet.BrowseList("$serverName · $label", loading = true)
        openSheet(pending)
        viewModelScope.launch {
            try {
                val items = CoreBridge.browseServer(lib, serverId, kind)
                _ui.update { state ->
                    if (state.sheet === pending) state.copy(sheet = pending.copy(items = items, loading = false))
                    else state
                }
            } catch (e: Exception) {
                _ui.update { state ->
                    if (state.sheet === pending) state.copy(sheet = pending.copy(loading = false, error = CoreBridge.netError(e)))
                    else state
                }
            }
        }
    }

    fun logoutNetease() {
        PlaybackHub.leaveFm()
        CoreBridge.neteaseLogout(lib)
        _ui.update { it.copy(dataVersion = it.dataVersion + 1) }
        showMessage("已退出网易云登录")
    }

    fun loadNeteaseDaily() {
        if (_ui.value.busyMessage != null) return
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在读取每日推荐…") }
            try {
                val owner = CoreBridge.neteaseAccount(lib)?.userId
                val res = CoreBridge.neteaseDaily(lib)
                _ui.update { it.copy(busyMessage = null) }
                if (owner == null || owner != CoreBridge.neteaseAccount(lib)?.userId) return@launch
                if (res.items.isEmpty()) showMessage("每日推荐为空")
                else showDirectPage(res, ChoiceItem("wy", "", "网易云"))
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun loadNeteaseFm() {
        if (_ui.value.busyMessage != null) return
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在获取私人 FM…") }
            try {
                val owner = CoreBridge.neteaseAccount(lib)?.userId.orEmpty()
                val res = CoreBridge.neteasePersonalFm(lib, owner, initial = true)
                if (owner != CoreBridge.neteaseAccount(lib)?.userId.orEmpty()) return@launch
                _ui.update { it.copy(sheet = ActiveSheet.None) }
                PlaybackHub.open(lib, res.items.first(), res.items, 0, fmOwner = owner)
                setExpanded(true)
            } catch (e: Exception) {
                showMessage(CoreBridge.netError(e))
            } finally {
                _ui.update { it.copy(busyMessage = null) }
            }
        }
    }

    fun loadNeteasePlaylists() {
        if (_ui.value.busyMessage != null) return
        val pending = ActiveSheet.BrowseList("网易云云歌单", loading = true, platform = "wy", kind = "user_playlist")
        _ui.update { it.copy(sheet = pending) }
        viewModelScope.launch {
            try {
                val owner = CoreBridge.neteaseAccount(lib)?.userId
                val items = CoreBridge.neteaseUserPlaylists(lib)
                val sameAccount = owner != null && owner == CoreBridge.neteaseAccount(lib)?.userId
                _ui.update { state ->
                    if (state.sheet !== pending) state
                    else if (!sameAccount) state.copy(sheet = ActiveSheet.None)
                    else state.copy(sheet = pending.copy(items = items, loading = false))
                }
            } catch (e: Exception) {
                _ui.update { state ->
                    if (state.sheet === pending) state.copy(sheet = pending.copy(loading = false, error = CoreBridge.netError(e)))
                    else state
                }
            }
        }
    }

    fun loadNeteaseIntelligence(seedSongId: String = "", playlistId: String = "") {
        if (_ui.value.busyMessage != null) return
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在开启心动模式…") }
            try {
                val owner = CoreBridge.neteaseAccount(lib)?.userId
                if (owner == null) {
                    showMessage("请先登录网易云账号")
                    return@launch
                }
                val res = CoreBridge.neteaseIntelligenceList(lib, seedSongId, playlistId, 20)
                if (owner != CoreBridge.neteaseAccount(lib)?.userId) return@launch
                _ui.update { it.copy(sheet = ActiveSheet.None) }
                PlaybackHub.open(lib, res.items.first(), res.items, 0, smartLabel = "心动模式")
                setExpanded(true)
            } catch (e: Exception) {
                showMessage(CoreBridge.netError(e))
            } finally {
                _ui.update { it.copy(busyMessage = null) }
            }
        }
    }

    fun createNeteasePlaylist(name: String, privacy: Int, reopenList: Boolean = true) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在创建云歌单…") }
            try {
                CoreBridge.neteaseCreatePlaylist(lib, name, privacy)
                _ui.update { it.copy(busyMessage = null) }
                showMessage("已创建云歌单「$name」")
                if (reopenList) loadNeteasePlaylists()
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun deleteNeteasePlaylist(item: BrowseItem) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在删除云歌单…") }
            try {
                CoreBridge.neteaseDeletePlaylist(lib, item.id)
                _ui.update { it.copy(busyMessage = null) }
                showMessage("已删除云歌单「${item.title}」")
                loadNeteasePlaylists()
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun renameNeteasePlaylist(sheet: ActiveSheet.BrowseList, item: BrowseItem, newName: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在修改歌单名…") }
            try {
                CoreBridge.neteaseRenamePlaylist(lib, item.id, newName)
                _ui.update { it.copy(busyMessage = null) }
                showMessage("已重命名为「$newName」")
                refreshCloudPlaylist(sheet, item.copy(title = newName))
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun updateNeteasePlaylistDesc(sheet: ActiveSheet.BrowseList, item: BrowseItem, desc: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在更新歌单简介…") }
            try {
                CoreBridge.neteaseUpdatePlaylistDesc(lib, item.id, desc)
                _ui.update { it.copy(busyMessage = null) }
                showMessage("已更新云歌单简介")
                refreshCloudPlaylist(sheet, item.copy(description = desc.trim()))
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun toggleSubscribeNeteasePlaylist(sheet: ActiveSheet.BrowseList, item: BrowseItem) {
        val nextSub = !item.subscribed
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = if (nextSub) "正在收藏歌单…" else "正在取消收藏…") }
            try {
                CoreBridge.neteaseSubscribePlaylist(lib, item.id, nextSub)
                _ui.update { it.copy(busyMessage = null) }
                showMessage(if (nextSub) "已收藏「${item.title}」" else "已取消收藏「${item.title}」")
                refreshCloudPlaylist(sheet, item.copy(subscribed = nextSub))
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun addTracksToNeteasePlaylist(item: BrowseItem, songs: List<SongItem>) {
        val wyIds = songs.map { CoreBridge.wySongId(it) }.filter { it.isNotEmpty() }.distinct()
        if (wyIds.isEmpty()) {
            showMessage("所选曲目中没有可同步到云歌单的网易云歌曲")
            return
        }
        val skipped = songs.size - wyIds.size
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在添加到「${item.title}」…") }
            try {
                val msg = CoreBridge.neteaseManipulatePlaylistTracks(lib, "add", item.id, wyIds)
                _ui.update { it.copy(busyMessage = null, sheet = ActiveSheet.None) }
                showMessage(if (skipped > 0) "$msg（跳过 $skipped 首非网易云曲目）" else msg)
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun removeTrackFromNeteasePlaylist(sheet: ActiveSheet.BrowseList, item: BrowseItem, song: SongItem) {
        val wyId = CoreBridge.wySongId(song)
        if (wyId.isEmpty()) return showMessage("无法识别网易云歌曲编号")
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在移出歌曲…") }
            try {
                val msg = CoreBridge.neteaseManipulatePlaylistTracks(lib, "del", item.id, listOf(wyId))
                _ui.update { it.copy(busyMessage = null) }
                showMessage(msg)
                refreshCloudPlaylist(sheet, item)
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    fun refreshCloudPlaylist(sheet: ActiveSheet.BrowseList, item: BrowseItem) {
        browseJob?.cancel()
        val pending = sheet.copy(detail = item, loading = true, error = "")
        openSheet(pending)
        browseJob = viewModelScope.launch {
            val next = try {
                val res = CoreBridge.loadDetail(lib, item, 1)
                pending.copy(detail = item, tracks = res.items, loading = false, trackPage = 1,
                    moreTracks = res.hasMore, note = res.note, error = "")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                pending.copy(loading = false, error = CoreBridge.netError(e))
            }
            _ui.update { if (it.sheet === pending) it.copy(sheet = next) else it }
        }
    }

    fun syncLikesFromNetease() {
        if (_ui.value.busyMessage != null) return
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在从网易云拉取喜欢列表…") }
            try {
                val added = CoreBridge.neteaseSyncLikesFromCloud(lib)
                _ui.update { it.copy(busyMessage = null, dataVersion = it.dataVersion + 1) }
                showMessage(if (added > 0) "已合并 $added 首网易云红心歌曲（保留原有本地喜欢）" else "本地喜欢已包含网易云红心")
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    // Servers
    fun connectServer(id: String?, kind: String, name: String, url: String, user: String, pass: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busyMessage = "正在连接 $name…") }
            try {
                CoreBridge.connectServer(lib, id, kind, name, url, user, pass)
                refreshSources()
                _ui.update { it.copy(busyMessage = null, sheet = ActiveSheet.Servers) }
                showMessage("已连接 $name")
            } catch (e: Exception) {
                _ui.update { it.copy(busyMessage = null) }
                showMessage(CoreBridge.netError(e))
            }
        }
    }

    // Filtered rows helper
    fun visibleLocalRows(state: AppUiState): List<SongItem> {
        val base = if (state.activePlaylist.isNotEmpty()) {
            CoreBridge.playlistSongs(lib, state.activePlaylist)
        } else {
            state.songs
        }
        val key = state.localQuery.trim().lowercase()
        val containers = if (state.tab == 0 && state.activePlaylist.isEmpty())
            base.filter { it.cueStartMs >= 0 }.mapTo(hashSetOf()) { it.audioId } else emptySet()
        val filtered = base.filter { s ->
            val tabMatch = when {
                state.activePlaylist.isNotEmpty() -> true
                state.tab == 0 -> !s.isOnline && s.id !in containers && (state.localGroup == null || s.groups(state.localView).any {
                    if (state.localView == LocalView.Artists) it.title.equals(state.localGroup.title, ignoreCase = true)
                    else it == state.localGroup
                })
                state.tab == 1 -> CoreBridge.isLiked(lib, s.id)
                state.tab == 2 -> CoreBridge.markOf(lib, s.id) >= 0
                state.tab == 3 -> CoreBridge.lastPlayed(lib, s.id) > 0L
                else -> true
            }
            tabMatch && s.matches(key)
        }
        return when {
            state.tab == 2 -> filtered.sortedByDescending { CoreBridge.markedAt(lib, it.id) }
            state.tab == 3 -> filtered.sortedByDescending { CoreBridge.lastPlayed(lib, it.id) }
            state.activePlaylist.isNotEmpty() -> filtered
            state.localGroup != null && state.localView == LocalView.Albums -> filtered.sortedWith(albumOrder)
            state.localGroup != null && state.localView == LocalView.Artists ->
                filtered.sortedWith(compareBy<SongItem> { it.album }.then(albumOrder))
            state.sortMode == 1 -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            state.sortMode == 2 -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist })
            state.sortMode == 3 -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.album })
            else -> filtered
        }
    }
}
