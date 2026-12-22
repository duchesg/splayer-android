package app.splayer.mobile

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.splayer.mobile.player.PlaybackHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Strictly opt-in floating lyric overlay pill (adapts desktop lyric / taskbar lyric).
 * Requests SYSTEM_ALERT_WINDOW only when user explicitly enables it.
 */
class FloatingLyricService : Service() {
    companion object {
        const val PREF_ENABLED = "lyrics.overlay"
        const val PREF_LOCKED = "lyrics.overlayLocked"
        const val PREF_CAPSULE = "lyrics.overlayCapsule"
        const val PREF_SIZE_SP = "lyrics.overlaySizeSp"
        const val PREF_ALPHA_PCT = "lyrics.overlayAlpha"
        const val PREF_SHOW_TRANS = "lyrics.overlayTrans"
        const val PREF_Y = "lyrics.overlayY"
        const val ACTION_UNLOCK = "app.splayer.mobile.overlay.UNLOCK"
        const val ACTION_STOP = "app.splayer.mobile.overlay.STOP"
        const val ACTION_REFRESH = "app.splayer.mobile.overlay.REFRESH"

        fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

        fun start(context: Context) {
            if (!canDraw(context)) return
            runCatching { context.startService(Intent(context, FloatingLyricService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, FloatingLyricService::class.java)) }
        }

        fun setLocked(context: Context, locked: Boolean) {
            context.getSharedPreferences("local", 0).edit().putBoolean(PREF_LOCKED, locked).apply()
            if (locked) start(context)
            else runCatching { context.startService(Intent(context, FloatingLyricService::class.java).setAction(ACTION_UNLOCK)) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var mainLine: TextView? = null
    private var transLine: TextView? = null
    private var lockBtn: ImageView? = null
    private var closeBtn: ImageView? = null
    private var tickJob: Job? = null
    private var lastText = ""
    private var lastTrans = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!canDraw(this)) {
            getSharedPreferences("local", 0).edit().putBoolean(PREF_ENABLED, false).apply()
            stopSelf()
            return
        }
        buildOverlay()
        startTicker()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                getSharedPreferences("local", 0).edit().putBoolean(PREF_ENABLED, false).apply()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UNLOCK -> {
                getSharedPreferences("local", 0).edit().putBoolean(PREF_LOCKED, false).apply()
                applyLockMode(false)
            }
            ACTION_REFRESH -> {
                root?.let { view -> runCatching { wm?.removeView(view) } }
                root = null
                lastText = ""
                lastTrans = ""
                buildOverlay()
            }
            else -> applyLockMode(getSharedPreferences("local", 0).getBoolean(PREF_LOCKED, false))
        }
        return START_STICKY
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics,
    ).toInt()

    private fun buildOverlay() {
        val manager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = manager
        val prefs = getSharedPreferences("local", 0)
        val locked = prefs.getBoolean(PREF_LOCKED, false)
        val capsule = prefs.getBoolean(PREF_CAPSULE, true)
        val sizeSp = prefs.getInt(PREF_SIZE_SP, 14).coerceIn(11, 20)
        val alphaPct = prefs.getInt(PREF_ALPHA_PCT, 85).coerceIn(50, 98)
        val bgAlpha = (alphaPct * 255 / 100).coerceIn(120, 250)
        val cutoutTop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                manager.currentWindowMetrics.windowInsets.displayCutout?.safeInsetTop ?: 0
            }.getOrDefault(0)
        } else 0

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (capsule) setPadding(dp(14), dp(6), dp(8), dp(6))
            else setPadding(dp(14), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(if (capsule) 99 else 20).toFloat()
                setColor(Color.argb(bgAlpha, 20, 19, 25))
                setStroke(1, Color.argb(56, 255, 255, 255))
            }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val main = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = if (capsule) (sizeSp - 1).coerceAtLeast(11).toFloat() else sizeSp.toFloat()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = "SPlayer Next"
        }
        val trans = TextView(this).apply {
            setTextColor(Color.argb(190, 255, 255, 255))
            textSize = (sizeSp - 3).coerceAtLeast(10).toFloat()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        textCol.addView(main)
        textCol.addView(trans)
        container.addView(textCol)

        val lock = ImageView(this).apply {
            setImageResource(R.drawable.ic_lock)
            setColorFilter(Color.argb(210, 255, 255, 255))
            setPadding(dp(8), dp(6), dp(6), dp(6))
            contentDescription = "锁定悬浮歌词"
            setOnClickListener {
                getSharedPreferences("local", 0).edit().putBoolean(PREF_LOCKED, true).apply()
                applyLockMode(true)
                (application as Library).notifyUI()
            }
        }
        val close = ImageView(this).apply {
            setImageResource(R.drawable.ic_x)
            setColorFilter(Color.argb(210, 255, 255, 255))
            setPadding(dp(6), dp(6), dp(4), dp(6))
            contentDescription = "关闭悬浮歌词"
            setOnClickListener {
                getSharedPreferences("local", 0).edit().putBoolean(PREF_ENABLED, false).putBoolean(PREF_LOCKED, false).apply()
                (application as Library).notifyUI()
                stopSelf()
            }
        }
        container.addView(lock, LinearLayout.LayoutParams(dp(34), dp(34)))
        container.addView(close, LinearLayout.LayoutParams(dp(32), dp(34)))

        val maxW = (resources.displayMetrics.widthPixels * (if (capsule) 0.78f else 0.88f)).toInt().coerceAtMost(dp(if (capsule) 320 else 420))
        val defaultY = if (cutoutTop > 0) cutoutTop + dp(8) else dp(44)
        val lp = WindowManager.LayoutParams(
            maxW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                (if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = prefs.getInt(PREF_Y, defaultY).coerceAtLeast(if (cutoutTop > 0) cutoutTop + dp(4) else dp(8))
        }

        // Drag vertically to reposition
        var startY = 0
        var touchY = 0f
        container.setOnTouchListener { _, ev ->
            if (lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = lp.y
                    touchY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val minY = if (cutoutTop > 0) cutoutTop + dp(4) else dp(24)
                    val maxY = (resources.displayMetrics.heightPixels - dp(100)).coerceAtLeast(minY + dp(20))
                    lp.y = (startY + (ev.rawY - touchY).toInt()).coerceIn(minY, maxY)
                    runCatching { manager.updateViewLayout(container, lp) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.edit().putInt(PREF_Y, lp.y).apply()
                    true
                }
                else -> false
            }
        }

        root = container
        params = lp
        mainLine = main
        transLine = trans
        lockBtn = lock
        closeBtn = close
        applyLockMode(locked)
        runCatching { manager.addView(container, lp) }.onFailure { stopSelf() }
    }

    private fun applyLockMode(locked: Boolean) {
        val lp = params ?: return
        val container = root ?: return
        if (locked) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            lockBtn?.visibility = View.GONE
            closeBtn?.visibility = View.GONE
            // Window opacity controls touch delivery to apps underneath a locked overlay.
            lp.alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                minOf(0.78f, getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: 0.78f)
            } else 0.78f
        } else {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            lockBtn?.visibility = View.VISIBLE
            closeBtn?.visibility = View.VISIBLE
            lp.alpha = 1f
        }
        runCatching { wm?.updateViewLayout(container, lp) }
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                val snap = PlaybackHub.state.value
                val song = snap.current
                val container = root ?: break
                if (song == null || !snap.isPlaying) {
                    container.visibility = if (snap.current != null) View.VISIBLE else View.GONE
                    val idleText = song?.title ?: "SPlayer Next"
                    if (idleText != lastText) {
                        lastText = idleText
                        mainLine?.text = idleText
                        transLine?.visibility = View.GONE
                        lastTrans = ""
                    }
                    delay(500L)
                    continue
                }
                container.visibility = View.VISIBLE
                val data = snap.lyrics
                val pos = PlaybackHub.lyricPosition(song.id) ?: snap.positionMs
                val prefs = getSharedPreferences("local", 0)
                val offset = CoreBridge.lyricOffset(application as Library, song.id)
                val showTrans = prefs.getBoolean(PREF_SHOW_TRANS, true) && prefs.getBoolean("translate", true)
                val row = data?.let {
                    val i = it.indexAt(pos - offset)
                    it.rows.getOrNull(i)
                }
                val text = row?.text?.takeIf { it.isNotBlank() } ?: song.title
                val capsule = prefs.getBoolean(PREF_CAPSULE, true)
                val tr = if (showTrans && !capsule) row?.translation?.replace('\n', ' ').orEmpty() else ""
                if (text != lastText) {
                    lastText = text
                    mainLine?.text = text
                }
                if (tr != lastTrans) {
                    lastTrans = tr
                    if (tr.isBlank()) {
                        transLine?.visibility = View.GONE
                    } else {
                        transLine?.text = tr
                        transLine?.visibility = View.VISIBLE
                    }
                }
                delay(240L)
            }
        }
    }

    override fun onDestroy() {
        tickJob?.cancel()
        scope.cancel()
        root?.let { view -> runCatching { wm?.removeView(view) } }
        root = null
        super.onDestroy()
    }
}
