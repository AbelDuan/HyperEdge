package com.ziadzero.hyperedge.service

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.ziadzero.hyperedge.BuildConfig
import com.ziadzero.hyperedge.core.update.UpdateReleaseInfo
import com.ziadzero.hyperedge.core.update.selectLatestUpdate
import java.net.HttpURLConnection
import java.net.URL

/**
 * Check-only GitHub Releases client using `HttpURLConnection` + `ETag` caching (`If-None-Match`).
 * Never downloads or installs APKs inside the app; surfaces changelog info and opens the release page
 * in the user's browser or LSPosed store workflow.
 */
object GitHubUpdateChecker {

    private const val PREFS_NAME = "hyperedge_updater"
    private const val KEY_AUTO_CHECK = "auto_check_enabled"
    private const val KEY_INCLUDE_BETA = "include_prereleases"
    private const val KEY_SKIPPED_TAG = "skipped_version"
    private const val KEY_LAST_CHECK_STABLE_MS = "last_check_stable_ms"
    private const val KEY_LAST_CHECK_BETA_MS = "last_check_beta_ms"
    private const val KEY_ETAG_STABLE = "etag_stable"
    private const val KEY_ETAG_BETA = "etag_beta"
    private const val KEY_CACHE_STABLE = "cached_release_stable"
    private const val KEY_CACHE_BETA = "cached_release_beta"

    private const val CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val URL_LATEST_STABLE = "https://api.github.com/repos/AbelDuan/HyperEdge/releases/latest"
    private const val URL_RELEASES_ALL = "https://api.github.com/repos/AbelDuan/HyperEdge/releases?per_page=10"

    /**
     * Upstream (the project this fork tracks) compared against [BuildConfig.UPSTREAM_BASE] - the
     * version this build was derived from. Version names start with that base on purpose, so a plain
     * comparison is enough to notice upstream moving ahead.
     */
    data class UpstreamState(
        val latestTag: String?,
        val baseTag: String = BuildConfig.UPSTREAM_BASE,
    ) {
        val hasUpdate: Boolean get() = latestTag != null
    }

    sealed class UpdateState {
        data object Idle : UpdateState()
        data object Checking : UpdateState()
        data object UpToDate : UpdateState()
        data class UpdateAvailable(val release: UpdateReleaseInfo, val isSkipped: Boolean) : UpdateState()
        data class Error(val message: String) : UpdateState()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAutoCheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHECK, true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
    }

    fun isIncludePrereleases(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INCLUDE_BETA, false)

    fun setIncludePrereleases(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_INCLUDE_BETA, enabled).apply()
    }

    fun skipVersion(context: Context, tagName: String) {
        prefs(context).edit().putString(KEY_SKIPPED_TAG, tagName).apply()
    }

    fun loadCachedState(context: Context): UpdateState {
        val sp = prefs(context)
        val includeBeta = sp.getBoolean(KEY_INCLUDE_BETA, false)
        val cachedJson = sp.getString(if (includeBeta) KEY_CACHE_BETA else KEY_CACHE_STABLE, null)
        val cached = UpdateReleaseInfo.fromCachedJson(cachedJson) ?: return UpdateState.Idle
        val selected = selectLatestUpdate(BuildConfig.VERSION_NAME, listOf(cached), includeBeta)
            ?: return UpdateState.UpToDate
        val skipped = sp.getString(KEY_SKIPPED_TAG, null) == selected.tagName
        return UpdateState.UpdateAvailable(selected, skipped)
    }

    fun checkForUpdates(
        context: Context,
        force: Boolean,
        onState: (UpdateState) -> Unit,
    ) {
        val appCtx = context.applicationContext ?: context
        val sp = prefs(appCtx)
        val includeBeta = sp.getBoolean(KEY_INCLUDE_BETA, false)
        if (!force && !sp.getBoolean(KEY_AUTO_CHECK, true)) {
            onState(loadCachedState(appCtx))
            return
        }

        val lastCheckKey = if (includeBeta) KEY_LAST_CHECK_BETA_MS else KEY_LAST_CHECK_STABLE_MS
        val lastCheckMs = sp.getLong(lastCheckKey, 0L)
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckMs < CHECK_INTERVAL_MS) {
            onState(loadCachedState(appCtx))
            return
        }

        onState(UpdateState.Checking)
        Thread {
            val state = performNetworkCheck(appCtx, includeBeta, sp)
            mainHandler.post { onState(state) }
        }.start()
    }

    /** Queries the upstream repo; reports a tag only when it is newer than the build's base. */
    fun checkUpstream(onResult: (UpstreamState) -> Unit) {
        Thread {
            val baseTag = BuildConfig.UPSTREAM_BASE
            var conn: HttpURLConnection? = null
            val state = try {
                val url = "https://api.github.com/repos/" + BuildConfig.UPSTREAM_REPO + "/releases/latest"
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "HyperEdge/" + BuildConfig.VERSION_NAME)
                }
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val tag = org.json.JSONObject(body).optString("tag_name", "").trim()
                    val latest = com.ziadzero.hyperedge.core.update.SemanticVersion.parse(tag)
                    val base = com.ziadzero.hyperedge.core.update.SemanticVersion.parse(baseTag)
                    UpstreamState(
                        latestTag = if (latest != null && base != null && latest > base) tag else null,
                        baseTag = baseTag,
                    )
                } else {
                    UpstreamState(latestTag = null, baseTag = baseTag)
                }
            } catch (t: Throwable) {
                UpstreamState(latestTag = null, baseTag = baseTag)
            } finally {
                conn?.disconnect()
            }
            mainHandler.post { onResult(state) }
        }.start()
    }

    private fun performNetworkCheck(
        context: Context,
        includeBeta: Boolean,
        sp: SharedPreferences,
    ): UpdateState {
        val urlStr = if (includeBeta) URL_RELEASES_ALL else URL_LATEST_STABLE
        val etagKey = if (includeBeta) KEY_ETAG_BETA else KEY_ETAG_STABLE
        val cacheKey = if (includeBeta) KEY_CACHE_BETA else KEY_CACHE_STABLE
        val lastCheckKey = if (includeBeta) KEY_LAST_CHECK_BETA_MS else KEY_LAST_CHECK_STABLE_MS

        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HyperEdge/${BuildConfig.VERSION_NAME}")
                val cachedEtag = sp.getString(etagKey, null)
                if (!cachedEtag.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", cachedEtag)
                }
            }

            val code = conn.responseCode
            val now = System.currentTimeMillis()
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                sp.edit().putLong(lastCheckKey, now).apply()
                val cached = loadCachedState(context)
                return if (cached is UpdateState.Idle) UpdateState.UpToDate else cached
            }

            if (code == HttpURLConnection.HTTP_NOT_FOUND && !includeBeta) {
                sp.edit().putLong(lastCheckKey, now).remove(cacheKey).apply()
                return UpdateState.UpToDate
            }

            if (code !in 200..299) {
                return UpdateState.Error("HTTP $code")
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val newEtag = conn.getHeaderField("ETag")
            val releases = UpdateReleaseInfo.parseListJson(body)
            val newestOverall = releases.maxByOrNull { it.version }

            sp.edit().apply {
                putLong(lastCheckKey, now)
                if (!newEtag.isNullOrBlank()) putString(etagKey, newEtag)
                if (newestOverall != null) putString(cacheKey, newestOverall.toJson()) else remove(cacheKey)
                apply()
            }

            val available = selectLatestUpdate(BuildConfig.VERSION_NAME, releases, includeBeta)
            if (available != null) {
                val skipped = sp.getString(KEY_SKIPPED_TAG, null) == available.tagName
                UpdateState.UpdateAvailable(available, skipped)
            } else {
                UpdateState.UpToDate
            }
        } catch (t: Throwable) {
            UpdateState.Error(t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
