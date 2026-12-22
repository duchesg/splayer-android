package app.splayer.mobile

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.splayer.mobile.player.PlaybackHub

/**
 * Control Center Quick Settings Tile ("SPlayer 播放").
 * Toggles current playback or opens the player when idle.
 */
class SPlayerTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val snap = PlaybackHub.state.value
        if (snap.current != null) {
            PlaybackHub.toggle(applicationContext)
            refreshTile(playingOverride = !snap.isPlaying)
        } else {
            val open = Intent(this, MainActivity::class.java)
                .setAction("player")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(
                    PendingIntent.getActivity(this, 42, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(open)
            }
        }
    }

    private fun refreshTile(playingOverride: Boolean? = null) {
        val tile = qsTile ?: return
        val snap = PlaybackHub.state.value
        val playing = playingOverride ?: snap.isPlaying
        val song = snap.current
        tile.label = song?.title?.takeIf { it.isNotBlank() } ?: "SPlayer 播放"
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                song == null -> "点击打开"
                playing -> "正在播放"
                else -> "已暂停"
            }
        }
        tile.icon = Icon.createWithResource(
            this,
            if (playing) R.drawable.ic_pause_fill else R.drawable.ic_play_fill,
        )
        tile.state = when {
            song == null -> Tile.STATE_INACTIVE
            playing -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
