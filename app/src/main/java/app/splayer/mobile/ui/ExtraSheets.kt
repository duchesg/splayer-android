package app.splayer.mobile.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.BuildConfig
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.LastfmAuth
import app.splayer.mobile.LastfmClient
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.UpdateChecker
import app.splayer.mobile.player.NORM_AUTO
import app.splayer.mobile.player.NORM_REPLAYGAIN
import app.splayer.mobile.player.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Mirrors desktop AudioInfoDialog.vue using live Media3 ExoPlayer & AudioManager telemetry. */
@Composable
internal fun AudioInfoContent(playback: PlaybackSnapshot, vm: AppViewModel) {
    val context = LocalContext.current
    val song = playback.current
    val sr = if (playback.sampleRateHz > 0) String.format(Locale.ROOT, "%.1f kHz", playback.sampleRateHz / 1000f) else "--"
    val bitDepth = when (playback.pcmEncoding) {
        2 -> "16 bit"
        3 -> "8 bit"
        4 -> "32f"
        21 -> "24 bit"
        22 -> "32 bit"
        else -> "--"
    }
    val br = if (playback.bitRateBps > 0) "${(playback.bitRateBps / 1000).coerceAtLeast(1)} kbps" else "--"
    val ch = when (playback.channelCount) {
        1 -> "单声道 · 1"
        2 -> "立体声 · 2"
        in 3..32 -> "多声道 · ${playback.channelCount}"
        else -> "--"
    }

    SheetHeader("音频流信息") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        if (song != null) {
            Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${song.artist.ifEmpty { "未知歌手" }}${if (song.album.isNotEmpty() && song.album != "未知专辑") " · ${song.album}" else ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoMiniCard("采样率", sr, Modifier.weight(1f))
            InfoMiniCard("位深", bitDepth, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoMiniCard("比特率", br, Modifier.weight(1f))
            InfoMiniCard("声道", ch, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        InfoSectionTitle("输出与解码")
        InfoPairRow("编码格式", playback.audioCodec.ifBlank { "--" })
        InfoPairRow("输出设备", playback.outputDeviceName.ifBlank { "默认输出" })
        InfoPairRow("音频来源", playback.origin.ifBlank { song?.sourceLabel ?: "--" })
        InfoPairRow("无缝 / 交叉", if (playback.crossfadeSec > 0) "交叉淡化 ${playback.crossfadeSec}s" else if (playback.gaplessEnabled) "无缝播放" else "标准切歌")
        Spacer(Modifier.height(12.dp))
        InfoSectionTitle("DSP 处理链")
        InfoPairRow("10 段均衡器", if (playback.eqEnabled) "已开启（${playback.eqPresetId}）" else "已关闭")
        InfoPairRow("变速 / 变调", if (playback.speed != 1f || playback.pitch != 1f) "${playback.speed}× / ${playback.pitch}×" else "已关闭")
        InfoPairRow(
            "响度均衡",
            when (playback.normalizationMode) {
                NORM_REPLAYGAIN -> playback.replayGainTagDb?.let { String.format(Locale.ROOT, "ReplayGain %+.1f dB", it) } ?: "ReplayGain"
                NORM_AUTO -> "动态响度（-16 dBFS）"
                else -> "已关闭"
            },
        )
        InfoPairRow("软限幅器", if (playback.eqEnabled || playback.normalizationMode != 0) "已启用" else "待机")
        InfoPairRow("耳机断开自动暂停", "已启用（ExoPlayer）")
        if (android.os.Build.VERSION.SDK_INT >= 32) {
            val spStatus = runCatching {
                val am = context.getSystemService(android.media.AudioManager::class.java)
                val sp = am?.spatializer
                when {
                    sp == null || !sp.isAvailable -> "设备不支持或未启用"
                    sp.isEnabled -> "已开启"
                    else -> "可用（未开启）"
                }
            }.getOrDefault("未知")
            InfoPairRow("空间音频 (Spatializer)", spStatus)
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Device & OriginOS / Android 17 adaptation status, official settings links, haptics, and capsule lyrics. */
@Composable
internal fun DeviceAdaptContent(lib: Library, ui: AppUiState, vm: AppViewModel) {
    val context = LocalContext.current
    val activity = remember(context) {
        var c: android.content.Context? = context
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) break
            c = c.baseContext
        }
        c as? android.app.Activity
    }
    val dm = context.resources.displayMetrics
    val power = remember { context.getSystemService(android.os.PowerManager::class.java) }
    val ignoringBattery = remember(ui.dataVersion) {
        power?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val notifyEnabled = remember(ui.dataVersion) {
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val overlayGranted = remember(ui.dataVersion) { app.splayer.mobile.FloatingLyricService.canDraw(context) }
    val overlayOn = remember(ui.dataVersion) { CoreBridge.getBool(lib, app.splayer.mobile.FloatingLyricService.PREF_ENABLED, false) }
    val capsuleOn = remember(ui.dataVersion) { CoreBridge.getBool(lib, app.splayer.mobile.FloatingLyricService.PREF_CAPSULE, true) }
    val overlayLocked = remember(ui.dataVersion) { CoreBridge.getBool(lib, app.splayer.mobile.FloatingLyricService.PREF_LOCKED, false) }
    val overlaySizeSp = remember(ui.dataVersion) { CoreBridge.getInt(lib, app.splayer.mobile.FloatingLyricService.PREF_SIZE_SP, 14) }
    val overlayAlphaPct = remember(ui.dataVersion) { CoreBridge.getInt(lib, app.splayer.mobile.FloatingLyricService.PREF_ALPHA_PCT, 85) }
    val overlayShowTrans = remember(ui.dataVersion) { CoreBridge.getBool(lib, app.splayer.mobile.FloatingLyricService.PREF_SHOW_TRANS, true) }
    val refreshOverlay = {
        if (overlayOn && overlayGranted) {
            runCatching {
                context.startService(
                    Intent(context, app.splayer.mobile.FloatingLyricService::class.java)
                        .setAction(app.splayer.mobile.FloatingLyricService.ACTION_REFRESH),
                )
            }
        }
    }
    val refreshHz = remember {
        runCatching {
            val d = if (android.os.Build.VERSION.SDK_INT >= 30) activity?.display else null
            @Suppress("DEPRECATION")
            val rate = d?.refreshRate ?: activity?.windowManager?.defaultDisplay?.refreshRate ?: 0f
            if (rate > 0f) String.format(Locale.ROOT, "%.0f Hz", rate) else "未知"
        }.getOrDefault("未知")
    }
    val cutoutPx = remember {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching { activity?.window?.decorView?.rootWindowInsets?.displayCutout?.safeInsetTop ?: 0 }.getOrDefault(0)
        } else 0
    }
    val cornerPx = remember {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            runCatching {
                activity?.display?.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
            }.getOrDefault(0)
        } else 0
    }
    val spatialStatus = remember {
        if (android.os.Build.VERSION.SDK_INT >= 32) {
            runCatching {
                val sp = context.getSystemService(android.media.AudioManager::class.java)?.spatializer
                when {
                    sp == null || !sp.isAvailable -> "不支持"
                    sp.isEnabled -> "已开启"
                    else -> "可用（未开启）"
                }
            }.getOrDefault("未知")
        } else "Android 12+ 支持"
    }

    SheetHeader("系统与设备适配") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoMiniCard("设备 / 系统", "${android.os.Build.MODEL} · API ${android.os.Build.VERSION.SDK_INT}", Modifier.weight(1f))
            InfoMiniCard("当前刷新率", refreshHz, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoMiniCard("挖孔 / 圆角", "${cutoutPx}px / ${cornerPx}px", Modifier.weight(1f))
            InfoMiniCard("空间音频", spatialStatus, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))

        InfoSectionTitle("交互与胶囊悬浮歌词")
        OptionToggleRow(lib, ui.dataVersion, "细腻触感反馈", app.splayer.mobile.Haptics.PREF_ENABLED, true, vm)
        SheetActionRow(
            if (capsuleOn) R.drawable.ic_circle_check else R.drawable.ic_type,
            "胶囊悬浮歌词",
            if (capsuleOn) "避让挖孔" else "经典双行",
            selected = capsuleOn,
        ) {
            val next = !capsuleOn
            CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_CAPSULE, next)
            if (overlayOn && overlayGranted) {
                runCatching {
                    context.startService(
                        Intent(context, app.splayer.mobile.FloatingLyricService::class.java)
                            .setAction(app.splayer.mobile.FloatingLyricService.ACTION_REFRESH),
                    )
                }
            }
            vm.bumpDataVersion()
        }
        SheetActionRow(
            if (overlayOn) R.drawable.ic_circle_check else R.drawable.ic_type,
            "悬浮歌词",
            if (overlayOn) (if (overlayLocked) "已锁定穿透" else "已开启") else (if (overlayGranted) "已关闭" else "需授权"),
            selected = overlayOn,
        ) {
            if (overlayOn) {
                CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_ENABLED, false)
                CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_LOCKED, false)
                app.splayer.mobile.FloatingLyricService.stop(context)
                vm.bumpDataVersion()
            } else if (!overlayGranted) {
                runCatching {
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    vm.showMessage("请授予悬浮窗权限后再次开启")
                }.onFailure { vm.showMessage("未找到悬浮窗设置") }
            } else {
                CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_ENABLED, true)
                app.splayer.mobile.FloatingLyricService.start(context)
                vm.bumpDataVersion()
            }
        }
        if (overlayOn && overlayLocked) {
            SheetActionRow(R.drawable.ic_lock, "解锁悬浮歌词位置") {
                app.splayer.mobile.FloatingLyricService.setLocked(context, false)
                vm.bumpDataVersion()
                vm.showMessage("已解锁悬浮歌词")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("字号", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(12, 14, 16, 18).forEach { sp ->
                FilterChip(
                    selected = overlaySizeSp == sp,
                    onClick = {
                        CoreBridge.setInt(lib, app.splayer.mobile.FloatingLyricService.PREF_SIZE_SP, sp)
                        refreshOverlay()
                        vm.bumpDataVersion()
                    },
                    label = { Text("${sp}sp") },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("底色", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(70, 85, 95).forEach { pct ->
                FilterChip(
                    selected = overlayAlphaPct == pct,
                    onClick = {
                        CoreBridge.setInt(lib, app.splayer.mobile.FloatingLyricService.PREF_ALPHA_PCT, pct)
                        refreshOverlay()
                        vm.bumpDataVersion()
                    },
                    label = { Text("${pct}%") },
                )
            }
            if (!capsuleOn) {
                FilterChip(
                    selected = overlayShowTrans,
                    onClick = {
                        CoreBridge.setBool(lib, app.splayer.mobile.FloatingLyricService.PREF_SHOW_TRANS, !overlayShowTrans)
                        refreshOverlay()
                        vm.bumpDataVersion()
                    },
                    label = { Text("译文") },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        InfoSectionTitle("OriginOS / 后台保活与通知")
        InfoPairRow("电池优化白名单", if (ignoringBattery) "已加入（推荐）" else "未加入（后台可能受限）")
        InfoPairRow("媒体通知权限", if (notifyEnabled) "已允许" else "未允许")
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }.onFailure {
                        runCatching {
                            context.startActivity(
                                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("电池设置") }
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("通知设置") }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("打开应用详情（自启动 / 后台耗电）") }
        Spacer(Modifier.height(8.dp))
        Text(
            "已启用：下拉控制中心磁贴（编辑控制中心添加「SPlayer 播放」）、长按桌面图标 4 项快捷方式、26dp 圆角深浅小组件及耳机断开自动暂停。\n提示：OriginOS 原生「原子岛」仅向合作白名单开放私有接口，本应用遵循官方媒体会话规范，不侵入系统。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun InfoMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun InfoSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun InfoPairRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Mirrors desktop FmModeDialog.vue for NetEase Personal FM mode & scene selection. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FmModeContent(lib: Library, vm: AppViewModel, onRequestNotify: () -> Unit) {
    val modes = remember {
        listOf(
            Triple("DEFAULT", "默认模式", "沿着目前喜好继续聆听"),
            Triple("FAMILIAR", "熟悉模式", "喜欢过的歌曲与相似推荐"),
            Triple("EXPLORE", "探索模式", "偏好曲风与潜力好歌"),
            Triple("SCENE_RCMD", "场景模式", "根据场景与心情推荐"),
        )
    }
    val subCategories = remember {
        listOf(
            "生活场景" to listOf(
                "EXERCISE" to "运动", "FOCUS" to "专注", "SLEEP_HELP" to "助眠",
                "COMMUTE" to "出行", "COFFEE_SHOP" to "咖啡馆", "TAKE_SHOWER" to "洗澡", "GAMES" to "游戏",
            ),
            "心情氛围" to listOf(
                "RELAX" to "放松", "CHEERFUL" to "欢快", "NIGHT_EMO" to "伤感",
                "CURE" to "治愈", "LYRICAL" to "抒情", "SWEET" to "情歌", "INSPIRATIONAL" to "励志", "RAINY" to "雨天",
            ),
            "曲风流派" to listOf(
                "GUOFENG" to "国风", "CHINESE" to "华语", "ENGLISH" to "欧美", "YUEYU" to "粤语",
                "JAPANESE" to "日语", "K_POP" to "K-Pop", "ELECTRONIC" to "电音", "RAP" to "说唱",
                "ROCK" to "摇滚", "FOLK" to "民谣", "ACG" to "二次元", "LIGHT" to "轻音乐",
                "JAZZ" to "爵士", "GUDIAN" to "古典", "RHYTHM_BLUES" to "R&B", "BLUE" to "蓝调",
            ),
        )
    }
    var activeMode by remember { mutableStateOf(CoreBridge.fmMode(lib)) }
    var activeSub by remember { mutableStateOf(CoreBridge.fmSubMode(lib)) }

    SheetHeader("私人 FM 模式") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Text("推荐模式", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        modes.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (key, title, desc) ->
                    val sel = activeMode == key
                    Surface(
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).clickable {
                            activeMode = key
                            CoreBridge.setFmMode(lib, key, activeSub)
                            if (key != "SCENE_RCMD") {
                                onRequestNotify()
                                vm.loadNeteaseFm()
                            }
                        },
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        subCategories.forEach { (cat, items) ->
            Text(cat, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { (key, label) ->
                    val sel = activeMode == "SCENE_RCMD" && activeSub == key
                    FilterChip(
                        selected = sel,
                        onClick = {
                            activeMode = "SCENE_RCMD"
                            activeSub = key
                            CoreBridge.setFmMode(lib, "SCENE_RCMD", key)
                            onRequestNotify()
                            vm.loadNeteaseFm()
                        },
                        label = { Text(label) },
                    )
                }
            }
        }
        SheetNote("切换后会立即拉取新一轮推荐；未登录时仅支持访客公开试听。")
        if (app.splayer.mobile.player.PlaybackHub.state.value.fmLabel.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            SheetActionRow(R.drawable.ic_power, "退出私人 FM", "保留当前队列", destructive = true) {
                app.splayer.mobile.player.PlaybackHub.leaveFm()
                vm.closeSheet()
                vm.showMessage("已退出私人 FM，保留当前队列")
            }
        }
    }
}

/** Mirrors desktop LastfmPanel.vue with user-supplied Last.fm API credentials (Keystore AES-GCM). */
@Composable
internal fun LastfmContent(lib: Library, ui: AppUiState, vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember(ui.dataVersion) { mutableStateOf(LastfmAuth.current(lib)) }
    var apiKey by remember { mutableStateOf("") }
    var apiSecret by remember { mutableStateOf("") }
    var manualSk by remember { mutableStateOf("") }
    var connecting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    SheetHeader("Last.fm 记录") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        val acc = account
        if (acc != null) {
            SheetNote("已连接：${acc.username}\n凭据已使用 Android Keystore AES-GCM 加密保存在本机。")
            OptionToggleRow(lib, ui.dataVersion, "启用 Last.fm 上报", LastfmAuth.PREF_ENABLED, true, vm)
            OptionToggleRow(lib, ui.dataVersion, "同步正在播放（Now Playing）", LastfmAuth.PREF_NOW_PLAYING, true, vm)
            OptionToggleRow(lib, ui.dataVersion, "播放记录（Scrobble）", LastfmAuth.PREF_SCROBBLE, true, vm)
            OptionToggleRow(lib, ui.dataVersion, "同步喜欢（Love / Unlove）", LastfmAuth.PREF_LOVE, false, vm)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    vm.openDialog(ActiveDialog.Confirm("断开 Last.fm？", "将清除本机加密保存的 Last.fm 凭据。", "断开") {
                        LastfmAuth.disconnect(lib)
                        account = null
                        vm.bumpDataVersion()
                        vm.showMessage("已断开 Last.fm")
                    })
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("断开连接") }
        } else {
            SheetNote("为避免内置第三方密钥，请填写你在 last.fm/api 申请的 API Key 与 Shared Secret（可浏览器授权或直接填 Session Key）。")
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = apiSecret,
                onValueChange = { apiSecret = it },
                label = { Text("Shared Secret") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = manualSk,
                onValueChange = { manualSk = it },
                label = { Text("Session Key（可选，留空则网页授权）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (status.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.last.fm/api/account/create")))
                        }
                    },
                ) { Text("申请 Key") }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = !connecting && apiKey.isNotBlank() && apiSecret.isNotBlank(),
                    onClick = {
                        if (manualSk.isNotBlank()) {
                            LastfmAuth.saveSession(lib, apiKey, apiSecret, "Last.fm", manualSk)
                            account = LastfmAuth.current(lib)
                            vm.bumpDataVersion()
                            vm.showMessage("已保存 Last.fm 会话")
                        } else {
                            connecting = true
                            status = "正在获取授权链接…"
                            val k = apiKey.trim()
                            val sec = apiSecret.trim()
                            scope.launch {
                                try {
                                    val token = withContext(Dispatchers.IO) { LastfmClient.getToken(k, sec) }
                                    val url = LastfmClient.getAuthUrl(k, token)
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    status = "已在浏览器打开授权页，等待确认…"
                                    var done = false
                                    repeat(30) {
                                        if (done) return@repeat
                                        delay(3000)
                                        val res = runCatching { withContext(Dispatchers.IO) { LastfmClient.getSession(k, sec, token) } }.getOrNull()
                                        if (res != null) {
                                            LastfmAuth.saveSession(lib, k, sec, res.username, res.sessionKey)
                                            account = LastfmAuth.current(lib)
                                            vm.bumpDataVersion()
                                            status = "已连接：${res.username}"
                                            vm.showMessage("已连接 Last.fm：${res.username}")
                                            done = true
                                        }
                                    }
                                    if (!done) status = "等待授权超时，请确认后重试"
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    status = CoreBridge.netError(e)
                                } finally {
                                    connecting = false
                                }
                            }
                        }
                    },
                ) { Text(if (connecting) "等待授权…" else "连接") }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Mirrors desktop UpdateDialog.vue — honestly tracks upstream desktop reference releases. */
@Composable
internal fun UpdateCheckContent(vm: AppViewModel) {
    val context = LocalContext.current
    var includePre by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<UpdateChecker.ReleaseInfo?>(null) }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(includePre, tick) {
        loading = true
        error = ""
        try {
            info = UpdateChecker.checkUpstream(includePre)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = CoreBridge.netError(e)
        } finally {
            loading = false
        }
    }

    SheetHeader("检查更新") { vm.closeSheet() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(
            "安卓移植版：${BuildConfig.VERSION_NAME}（versionCode ${BuildConfig.VERSION_CODE}）\n上游桌面参照基线：v${UpdateChecker.DESKTOP_BASELINE}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !includePre, onClick = { includePre = false }, label = { Text("正式版") })
            FilterChip(selected = includePre, onClick = { includePre = true }, label = { Text("含测试版") })
            Spacer(Modifier.weight(1f))
            TextButton(enabled = !loading, onClick = { tick++ }) { Text("重新检查") }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 100.dp, max = 260.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(14.dp),
        ) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.5.dp)
                error.isNotEmpty() -> Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                info != null -> {
                    val r = info!!
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            "上游最新：${r.tagName}${if (r.publishedAt.isNotEmpty()) "  ·  ${r.publishedAt}" else ""}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (r.isNewerThanBaseline) "上游桌面版已有比当前移植基线（v${UpdateChecker.DESKTOP_BASELINE}）更新的发布。"
                            else "当前移植基线与上游桌面版保持一致。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (r.notes.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(r.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        SheetNote("本应用为非官方安卓个人构建，上游仓库仅提供桌面版；此处用于跟踪上游功能演进。")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = { vm.closeSheet() }) { Text("关闭") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val url = info?.htmlUrl ?: UpdateChecker.UPSTREAM_RELEASES_PAGE
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                },
            ) { Text("打开发布页") }
        }
    }
}
