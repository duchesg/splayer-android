package app.splayer.mobile.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.widget.RemoteViews
import app.splayer.mobile.MainActivity
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import kotlin.math.min

/**
 * Resizable Material-style home screen playback widget.
 * Adapts desktop mini-player / tray / taskbar controls to Android AppWidget.
 */
class SPlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val snap = PlaybackHub.state.value
        val liked = PlaybackHub.isCurrentLiked()
        val line = PlaybackHub.currentLyricLine()
        val views = buildViews(context, snap, liked, line)
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PREV -> PlaybackHub.stepOrStart(context, -1)
            ACTION_TOGGLE -> PlaybackHub.toggle(context)
            ACTION_NEXT -> PlaybackHub.stepOrStart(context, 1)
            ACTION_LIKE -> PlaybackHub.toggleCurrentLike(context)
        }
    }

    companion object {
        const val ACTION_PREV = "app.splayer.mobile.widget.PREV"
        const val ACTION_TOGGLE = "app.splayer.mobile.widget.TOGGLE"
        const val ACTION_NEXT = "app.splayer.mobile.widget.NEXT"
        const val ACTION_LIKE = "app.splayer.mobile.widget.LIKE"

        fun updateAll(context: Context, snap: PlaybackSnapshot, liked: Boolean, lyricLine: String) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SPlayerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildViews(context, snap, liked, lyricLine)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun actionIntent(context: Context, action: String, code: Int): PendingIntent {
            val i = Intent(context, SPlayerWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                code,
                i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun roundThumb(src: Bitmap): Bitmap? = runCatching {
            val size = 144
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
            val clip = Path().apply { addRoundRect(rect, 34f, 34f, Path.Direction.CW) }
            c.clipPath(clip)
            val s = min(src.width, src.height)
            val sx = (src.width - s) / 2
            val sy = (src.height - s) / 2
            c.drawBitmap(src, Rect(sx, sy, sx + s, sy + s), rect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            out
        }.getOrNull()

        private fun buildViews(context: Context, snap: PlaybackSnapshot, liked: Boolean, lyricLine: String): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_splayer)
            val song = snap.current
            rv.setTextViewText(R.id.widget_title, song?.title ?: "SPlayer Next")
            val sub = when {
                lyricLine.isNotBlank() -> lyricLine
                song != null -> song.artist.ifEmpty { song.sourceLabel.ifEmpty { "本地音乐" } }
                else -> "点击打开播放器"
            }
            rv.setTextViewText(R.id.widget_subtitle, sub)

            val thumb = snap.cover?.takeIf { !it.isRecycled }?.let(::roundThumb)
            if (thumb != null) rv.setImageViewBitmap(R.id.widget_cover, thumb)
            else rv.setImageViewResource(R.id.widget_cover, R.drawable.splayer)

            rv.setImageViewResource(R.id.widget_play, if (snap.isPlaying) R.drawable.ic_pause_fill else R.drawable.ic_play_fill)
            rv.setImageViewResource(R.id.widget_like, if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart)

            val open = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java).setAction("player")
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            rv.setOnClickPendingIntent(R.id.widget_root, open)
            rv.setOnClickPendingIntent(R.id.widget_prev, actionIntent(context, ACTION_PREV, 11))
            rv.setOnClickPendingIntent(R.id.widget_play, actionIntent(context, ACTION_TOGGLE, 12))
            rv.setOnClickPendingIntent(R.id.widget_next, actionIntent(context, ACTION_NEXT, 13))
            rv.setOnClickPendingIntent(R.id.widget_like, actionIntent(context, ACTION_LIKE, 14))
            return rv
        }
    }
}
