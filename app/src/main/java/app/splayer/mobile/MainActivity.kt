package app.splayer.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.splayer.mobile.player.PlaybackHub
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import app.splayer.mobile.ui.ActiveDialog
import app.splayer.mobile.ui.ActiveSheet
import app.splayer.mobile.ui.AppViewModel
import app.splayer.mobile.ui.DialogHost
import app.splayer.mobile.ui.FullPlayerOverlay
import app.splayer.mobile.ui.LibraryScreen
import app.splayer.mobile.ui.MiniPlayerBar
import app.splayer.mobile.ui.MusicNavigation
import app.splayer.mobile.ui.SettingsScreen
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import app.splayer.mobile.ui.OnlineScreen
import app.splayer.mobile.ui.SheetHost
import app.splayer.mobile.ui.theme.SPlayerTheme

internal data class NavTab(val index: Int, val label: String, val iconRes: Int)

private val NAV_TABS = listOf(
    NavTab(0, "音乐库", R.drawable.ic_library),
    NavTab(4, "发现", R.drawable.ic_globe),
    NavTab(1, "喜欢", R.drawable.ic_heart),
    NavTab(2, "书签", R.drawable.ic_bookmark),
)

@Composable
private fun TabIcon(tab: NavTab, current: Int) {
    val selected = current == tab.index || (current == 3 && tab.index == 0)
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, tween(170), label = "tabIcon")
    val icon = when {
        selected && tab.index == 1 -> R.drawable.ic_heart_fill
        selected && tab.index == 2 -> R.drawable.ic_bookmark_fill
        else -> tab.iconRes
    }
    Icon(painterResource(icon), null, Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale })
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PlaybackHub.ensureStarted(this)
        handleShortcutOrAction(intent)

        setContent {
            val ui by vm.ui.collectAsState()
            val playback by PlaybackHub.state.collectAsState()
            val snackbarHost = remember { SnackbarHostState() }

            // The library stays composed under the player. Release the Android text
            // selection action mode as well as the IME when another surface takes over.
            val focus = LocalFocusManager.current
            val toolbar = LocalTextToolbar.current
            val keyboardController = LocalSoftwareKeyboardController.current
            val covered = ui.settingsOpen || ui.expanded || ui.sheet != ActiveSheet.None || ui.dialog != ActiveDialog.None
            LaunchedEffect(covered, ui.sheet != ActiveSheet.None, ui.dialog != ActiveDialog.None) {
                if (covered) {
                    focus.clearFocus(force = true)
                    toolbar.hide()
                    keyboardController?.hide()
                }
            }

            LaunchedEffect(ui.snackbar) {
                ui.snackbar?.let {
                    snackbarHost.showSnackbar(it)
                    vm.consumeSnackbar()
                }
            }

            val notifyLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}

            val requestNotifyIfNeeded = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    !CoreBridge.getBool(vm.lib, "askedNotify", false) &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    CoreBridge.setBool(vm.lib, "askedNotify", true)
                    notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            val folderLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree(),
            ) { uri: Uri? ->
                if (uri != null) {
                    vm.goTab(0)
                    CoreBridge.addFolder(vm.lib, uri)
                }
            }

            val filesLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments(),
            ) { uris: List<Uri> ->
                if (uris.isNotEmpty()) {
                    vm.goTab(0)
                    CoreBridge.scanFiles(vm.lib, uris)
                }
            }

            val scriptsLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments(),
            ) { uris: List<Uri> ->
                if (uris.isNotEmpty()) vm.importPluginUris(uris)
            }

            val lyricLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                val songId = ui.trackForLyric
                if (uri != null && songId.isNotEmpty()) {
                    CoreBridge.attachManualLyric(vm.lib, songId, uri) { msg, ok ->
                        vm.showMessage(msg)
                        if (ok && playback.current?.id == songId) {
                            vm.setShowLyrics(ui.expanded)
                            PlaybackHub.reloadLyrics()
                        }
                    }
                }
            }

            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json"),
            ) { uri: Uri? ->
                if (uri != null) vm.exportSourceConfig(uri)
            }

            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) vm.loadSourceConfigForConfirm(uri)
            }

            val onPickLyrics: (SongItem) -> Unit = { song ->
                vm.setTrackForLyric(song.id)
                runCatching { lyricLauncher.launch(arrayOf("*/*")) }
                    .onFailure { vm.showMessage("未找到系统文件选择器") }
            }

            BackHandler(enabled = ui.settingsOpen || ui.selectMode || ui.localView != app.splayer.mobile.ui.LocalView.Songs || ui.expanded || ui.localSearching || ui.activePlaylist.isNotEmpty() || ui.tab != 0) {
                when {
                    ui.settingsOpen && ui.sheet != ActiveSheet.None -> vm.closeSheet()
                    ui.settingsOpen -> vm.closeSettings()
                    ui.expanded -> vm.setExpanded(false)
                    ui.selectMode -> vm.clearSelection()
                    ui.tab == 4 && (ui.onlineResults.isNotEmpty() || ui.submittedQuery.isNotEmpty()) ->
                        vm.returnToDiscovery()
                    ui.localSearching -> vm.setLocalSearching(false)
                    ui.localGroup != null -> vm.browseLocal(ui.localView)
                    ui.localView != app.splayer.mobile.ui.LocalView.Songs -> vm.goTab(0)
                    ui.activePlaylist.isNotEmpty() || ui.tab != 0 -> vm.goTab(0)
                }
            }

            SPlayerTheme(
                themeMode = ui.themeMode,
                dynamicColor = ui.dynamicColor,
                amoledBlack = ui.amoledBlack,
                forceDarkBars = ui.expanded && playback.current != null,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    if (!ui.ready) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        val libraryModifier = if (ui.settingsOpen || (ui.expanded && playback.current != null)) {
                            Modifier.fillMaxSize().clearAndSetSemantics { }
                        } else Modifier.fillMaxSize()
                        BoxWithConstraints(modifier = libraryModifier) {
                            val useRail = maxWidth >= 600.dp || (maxWidth >= 540.dp && maxHeight < 460.dp)
                            val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                            Scaffold(
                                modifier = Modifier.imePadding(),
                                containerColor = MaterialTheme.colorScheme.background,
                                snackbarHost = { if (!ui.expanded && !ui.settingsOpen) SnackbarHost(snackbarHost) },
                                bottomBar = {
                                    if (!useRail && !keyboard) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.surface),
                                        ) {
                                            if (playback.current != null) {
                                                MiniPlayerBar(
                                                    lib = vm.lib,
                                                    playback = playback,
                                                    onExpand = { vm.setExpanded(true) },
                                                    onQueue = { vm.openSheet(ActiveSheet.Queue) },
                                                    onRequestNotify = requestNotifyIfNeeded,
                                                )
                                            }
                                            MusicNavigation(NAV_TABS, ui.tab, vm::goTab)

                                        }
                                    }
                                },
                            ) { innerPadding ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding),
                                ) {
                                    if (useRail && !keyboard) {
                                        NavigationRail(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.fillMaxHeight(),
                                            windowInsets = WindowInsets(0, 0, 0, 0),
                                        ) {
                                            NAV_TABS.forEach { t ->
                                                NavigationRailItem(
                                                    selected = ui.tab == t.index || (t.index == 0 && ui.tab == 3),
                                                    onClick = { vm.goTab(t.index) },
                                                    icon = {
                                                        TabIcon(t, ui.tab)
                                                    },
                                                    label = { Text(t.label) },
                                                )
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                        // Enter only the new destination. Never leave two live search screens running.
                                        val entry = remember(ui.tab) { Animatable(0f) }
                                        LaunchedEffect(ui.tab) { entry.animateTo(1f, tween(210)) }
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                                            alpha = entry.value
                                            translationY = 12.dp.toPx() * (1f - entry.value)
                                        }) {
                                            if (ui.tab == 4) {
                                                OnlineScreen(vm.lib, ui, playback, vm, requestNotifyIfNeeded)
                                            } else {
                                                LibraryScreen(
                                                    lib = vm.lib,
                                                    ui = ui,
                                                    playback = playback,
                                                    vm = vm,
                                                    onRequestNotify = requestNotifyIfNeeded,
                                                    onPickFolder = {
                                                        runCatching { folderLauncher.launch(null) }
                                                            .onFailure { vm.showMessage("未找到系统文件选择器") }
                                                    },
                                                    onPickFiles = {
                                                        runCatching { filesLauncher.launch(arrayOf("audio/*")) }
                                                            .onFailure { vm.showMessage("未找到系统文件选择器") }
                                                    },
                                                )
                                            }
                                        }
                                        if (useRail && !keyboard && playback.current != null) {
                                            MiniPlayerBar(
                                                lib = vm.lib,
                                                playback = playback,
                                                onExpand = { vm.setExpanded(true) },
                                                onQueue = { vm.openSheet(ActiveSheet.Queue) },
                                                onRequestNotify = requestNotifyIfNeeded,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = ui.settingsOpen, modifier = Modifier.fillMaxSize(),
                            enter = slideInHorizontally(tween(270)) { it / 3 } + fadeIn(tween(190)),
                            exit = slideOutHorizontally(tween(220)) { it / 3 } + fadeOut(tween(180)),
                        ) {
                            SettingsScreen(vm.lib, ui, playback, vm)
                        }

                        FullPlayerOverlay(
                            visible = ui.expanded,
                            lib = vm.lib,
                            ui = ui,
                            playback = playback,
                            vm = vm,
                            onRequestNotify = requestNotifyIfNeeded,
                            onPickLyrics = onPickLyrics,
                        )

                        if (ui.expanded) {
                            SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter)
                                .navigationBarsPadding().padding(bottom = 60.dp))
                        }

                        SheetHost(
                            lib = vm.lib,
                            ui = ui,
                            playback = playback,
                            vm = vm,
                            onPickFolder = {
                                runCatching { folderLauncher.launch(null) }
                                    .onFailure { vm.showMessage("未找到系统文件选择器") }
                            },
                            onPickFiles = {
                                runCatching { filesLauncher.launch(arrayOf("audio/*")) }
                                    .onFailure { vm.showMessage("未找到系统文件选择器") }
                            },
                            onPickScripts = {
                                runCatching { scriptsLauncher.launch(arrayOf("*/*")) }
                                    .onFailure { vm.showMessage("未找到系统文件选择器") }
                            },
                            onPickLyrics = onPickLyrics,
                            onExportProfile = {
                                runCatching { exportLauncher.launch("SPlayer-sources.json") }
                                    .onFailure { vm.showMessage("未找到系统文件选择器") }
                            },
                            onImportProfile = {
                                runCatching { importLauncher.launch(arrayOf("*/*")) }
                                    .onFailure { vm.showMessage("未找到系统文件选择器") }
                            },
                            onRequestNotify = requestNotifyIfNeeded,
                        )

                        if (ui.settingsOpen) {
                            SnackbarHost(snackbarHost, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
                        }
                        DialogHost(vm.lib, ui, vm)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShortcutOrAction(intent)
    }

    private fun handleShortcutOrAction(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("openTransfers", false)) vm.openSheet(ActiveSheet.Storage)
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data!!
            intent.action = null
            vm.closeSheet()
            vm.setExpanded(false)
            vm.goTab(0)
            CoreBridge.scanFiles(vm.lib, listOf(uri))
            vm.showMessage("正在导入外部音频到音乐库…")
            return
        }
        when (intent.action) {
            "player", "app.splayer.mobile.shortcut.CONTINUE" -> {
                vm.closeSheet()
                if (PlaybackHub.state.value.current != null) vm.setExpanded(true)
                else vm.goTab(0)
            }
            "app.splayer.mobile.shortcut.FM" -> {
                vm.closeSheet()
                vm.loadNeteaseFm()
            }
            "app.splayer.mobile.shortcut.HEARTBEAT" -> {
                vm.closeSheet()
                vm.loadNeteaseIntelligence()
            }
            "app.splayer.mobile.shortcut.BOOKMARKS" -> {
                vm.closeSheet()
                vm.setExpanded(false)
                vm.goTab(2)
            }
        }
    }

    override fun onStart() {
        PlaybackHub.uiVisible = true
        super.onStart()
    }

    override fun onStop() {
        PlaybackHub.uiVisible = false
        PlaybackHub.commitStats()
        super.onStop()
    }
}
