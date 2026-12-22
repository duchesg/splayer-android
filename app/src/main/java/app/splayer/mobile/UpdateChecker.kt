package app.splayer.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Checks upstream SPlayer-Next GitHub Releases (desktop reference) or a user-configured HTTPS feed.
 * Mirrors desktop SPlayer-Next v1.2.1 (electron/main/services/updater.ts & UpdateDialog.vue).
 */
internal object UpdateChecker {
    const val DESKTOP_BASELINE = "1.2.1"
    const val UPSTREAM_RELEASES_API = "https://api.github.com/repos/SPlayer-Dev/SPlayer-Next/releases?per_page=5"
    const val UPSTREAM_RELEASES_PAGE = "https://github.com/SPlayer-Dev/SPlayer-Next/releases"

    data class ReleaseInfo(
        val tagName: String,
        val publishedAt: String,
        val notes: String,
        val htmlUrl: String,
        val prerelease: Boolean,
        val isNewerThanBaseline: Boolean,
    )

    fun parseVersion(tag: String): List<Int> {
        val core = tag.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        return core.split('.').mapNotNull { it.toIntOrNull() }
    }

    fun compareVersions(a: String, b: String): Int {
        val va = parseVersion(a)
        val vb = parseVersion(b)
        val n = maxOf(va.size, vb.size)
        for (i in 0 until n) {
            val x = va.getOrElse(i) { 0 }
            val y = vb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    suspend fun checkUpstream(includePrerelease: Boolean = false): ReleaseInfo = withContext(Dispatchers.IO) {
        val headers = Net.obj(
            "Accept", "application/vnd.github+json",
            "User-Agent", "SPlayer-Next-Android/${BuildConfig.VERSION_NAME}",
        )
        val res = Net.fetch(UPSTREAM_RELEASES_API, headers, null, 10000, 2 * Net.MB, false, false)
        if (res.code !in 200..299) throw Net.Issue("GitHub 返回 HTTP ${res.code}，请稍后再试")
        val arr = org.json.JSONArray(res.text())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val pre = o.optBoolean("prerelease", false)
            if (pre && !includePrerelease) continue
            val tag = o.optString("tag_name", "")
            val url = o.optString("html_url", UPSTREAM_RELEASES_PAGE)
            if (tag.isEmpty()) continue
            return@withContext ReleaseInfo(
                tagName = tag,
                publishedAt = o.optString("published_at", "").take(10),
                notes = ReleaseNotes.plain(o.optString("body", "")),
                htmlUrl = if (url.startsWith("https://")) url else UPSTREAM_RELEASES_PAGE,
                prerelease = pre,
                isNewerThanBaseline = compareVersions(tag, DESKTOP_BASELINE) > 0,
            )
        }
        throw Net.Issue("未获取到可用的版本发布信息")
    }
}
