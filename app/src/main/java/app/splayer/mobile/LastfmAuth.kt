package app.splayer.mobile

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.Key
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Keystore AES-GCM sealed Last.fm session & opt-in scrobble/love sync.
 * Mirrors desktop SPlayer-Next lastfm/index.ts with user-supplied API credentials (no hardcoded secret).
 */
internal object LastfmAuth {
    private const val ALIAS = "SPlayer.Lastfm.Session.v1"
    private const val PREF_KEY = "lastfm.auth.sealed"
    const val PREF_ENABLED = "lastfm.enabled"
    const val PREF_NOW_PLAYING = "lastfm.nowPlaying"
    const val PREF_SCROBBLE = "lastfm.scrobble"
    const val PREF_LOVE = "lastfm.loveSync"

    data class Account(
        val apiKey: String,
        val apiSecret: String,
        val username: String,
        val sessionKey: String,
    )

    @Synchronized
    private fun key(): Key {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (ks.containsAlias(ALIAS)) return ks.getKey(ALIAS, null)
        val gen = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    private fun seal(obj: JSONObject): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        c.updateAAD(ALIAS.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(c.doFinal(obj.toString().toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun unseal(raw: String): JSONObject {
        val parts = raw.split(":")
        require(parts.size == 2)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.DEFAULT)))
        c.updateAAD(ALIAS.toByteArray(Charsets.UTF_8))
        return JSONObject(String(c.doFinal(Base64.decode(parts[1], Base64.DEFAULT)), Charsets.UTF_8))
    }

    fun current(lib: Library): Account? = runCatching {
        val raw = lib.prefs.getString(PREF_KEY, "").orEmpty()
        if (raw.isEmpty()) return null
        val o = unseal(raw)
        val sk = o.optString("sessionKey", "")
        val ak = o.optString("apiKey", "")
        val sec = o.optString("apiSecret", "")
        if (sk.isEmpty() || ak.isEmpty() || sec.isEmpty()) return null
        Account(ak, sec, o.optString("username", "Last.fm"), sk)
    }.getOrNull()

    fun saveSession(lib: Library, apiKey: String, apiSecret: String, username: String, sessionKey: String) {
        val obj = JSONObject()
            .put("apiKey", apiKey.trim())
            .put("apiSecret", apiSecret.trim())
            .put("username", username.trim().ifEmpty { "Last.fm" })
            .put("sessionKey", sessionKey.trim())
        lib.prefs.edit()
            .putString(PREF_KEY, seal(obj))
            .putBoolean(PREF_ENABLED, true)
            .apply()
    }

    fun disconnect(lib: Library) {
        lib.prefs.edit()
            .remove(PREF_KEY)
            .putBoolean(PREF_ENABLED, false)
            .apply()
    }

    fun report(lib: Library, song: SongItem, submission: Boolean) {
        if (!lib.prefs.getBoolean(PREF_ENABLED, false)) return
        val acc = current(lib) ?: return
        val artist = song.artist.substringBefore(" / ").trim()
        if (artist.isEmpty() || song.title.isBlank()) return
        val album = if (song.album == "未知专辑") "" else song.album
        val durSec = (song.durationMs / 1000).coerceAtLeast(0)
        runCatching {
            if (submission) {
                if (lib.prefs.getBoolean(PREF_SCROBBLE, true)) {
                    LastfmClient.scrobble(
                        acc.apiKey, acc.apiSecret, acc.sessionKey,
                        song.title, artist, System.currentTimeMillis() / 1000L, album, durSec,
                    )
                }
            } else if (lib.prefs.getBoolean(PREF_NOW_PLAYING, true)) {
                LastfmClient.updateNowPlaying(
                    acc.apiKey, acc.apiSecret, acc.sessionKey,
                    song.title, artist, album, durSec,
                )
            }
        }
    }

    fun loveAsync(lib: Library, song: SongItem, loved: Boolean) {
        if (!lib.prefs.getBoolean(PREF_ENABLED, false) || !lib.prefs.getBoolean(PREF_LOVE, false)) return
        val acc = current(lib) ?: return
        val artist = song.artist.substringBefore(" / ").trim()
        if (artist.isEmpty() || song.title.isBlank()) return
        lib.network.execute {
            runCatching {
                LastfmClient.love(acc.apiKey, acc.apiSecret, acc.sessionKey, song.title, artist, loved)
            }
        }
    }
}
