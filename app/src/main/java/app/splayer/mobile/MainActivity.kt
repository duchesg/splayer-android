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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import app.splayer.mobile.ui.ActiveSheet
import app.splayer.mobile.ui.AppViewModel
import app.splayer.mobile.ui.DialogHost
import app.splayer.mobile.ui.FullPlayerOverlay
import app.splayer.mobile.ui.LibraryScreen
import app.splayer.mobile.ui.MiniPlayerBar
import app.splayer.mobile.ui.OnlineScreen
import app.splayer.mobile.ui.SheetHost
import app.splayer.mobile.ui.theme.SPlayerTheme

private data class NavTab(val index: Int, val label: String, val iconRes: Int)

private val NAV_TABS = listOf(
    NavTab(0, "音乐库", R.drawable.ic_library),
    NavTab(4, "在线", R.drawable.ic_globe),
    NavTab(1, "喜欢", R.drawable.ic_heart),
    NavTab(2, "书签", R.drawable.ic_bookmark),
)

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

            BackHandler(enabled = ui.selectMode || ui.localView != app.splayer.mobile.ui.LocalView.Songs || ui.expanded || ui.localSearching || ui.activePlaylist.isNotEmpty() || ui.tab != 0) {
                when {
                    ui.expanded -> vm.setExpanded(false)
                    ui.selectMode -> vm.clearSelection()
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
                        val libraryModifier = if (ui.expanded && playback.current != null) {
                            Modifier.fillMaxSize().clearAndSetSemantics { }
                        } else Modifier.fillMaxSize()
                        BoxWithConstraints(modifier = libraryModifier) {
                            val useRail = maxWidth >= 600.dp
                            Scaffold(
                                containerColor = MaterialTheme.colorScheme.background,
                                snackbarHost = { SnackbarHost(snackbarHost) },
                                bottomBar = {
                                    if (!useRail && !ui.expanded) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.surfaceContainer),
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
                                            NavigationBar(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                modifier = Modifier.navigationBarsPadding(),
                                            ) {
                                                NAV_TABS.forEach { t ->
                                                    NavigationBarItem(
                                                        selected = ui.tab == t.index || (t.index == 0 && ui.tab == 3),
                                                        onClick = { vm.goTab(t.index) },
                                                        icon = {
                                                            Icon(
                                                                painterResource(t.iconRes),
                                                                contentDescription = t.label,
                                                                modifier = Modifier.size(22.dp),
                                                            )
                                                        },
                                                        label = { Text(t.label) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                            ) { innerPadding ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding),
                                ) {
                                    if (useRail) {
                                        NavigationRail(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxHeight().navigationBarsPadding(),
                                        ) {
                                            NAV_TABS.forEach { t ->
                                                NavigationRailItem(
                                                    selected = ui.tab == t.index,
                                                    onClick = { vm.goTab(t.index) },
                                                    icon = {
                                                        Icon(
                                                            painterResource(t.iconRes),
                                                            contentDescription = t.label,
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    },
                                                    label = { Text(t.label) },
                                                )
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                        if (useRail && playback.current != null && !ui.expanded) {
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

                        FullPlayerOverlay(
                            visible = ui.expanded,
                            lib = vm.lib,
                            ui = ui,
                            playback = playback,
                            vm = vm,
                            onRequestNotify = requestNotifyIfNeeded,
                            onPickLyrics = onPickLyrics,
                        )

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
