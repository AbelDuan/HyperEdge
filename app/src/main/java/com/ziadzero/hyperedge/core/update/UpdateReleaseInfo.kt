package com.ziadzero.hyperedge.core.update

import org.json.JSONArray
import org.json.JSONObject

data class UpdateReleaseInfo(
    val tagName: String,
    val version: SemanticVersion,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
    val publishedAt: String,
) {
    fun toJson(): String = JSONObject().apply {
        put("tag_name", tagName)
        put("name", title)
        put("body", notes)
        put("html_url", htmlUrl)
        put("prerelease", isPrerelease)
        put("published_at", publishedAt)
    }.toString()

    companion object {
        fun fromGitHubReleaseJson(obj: JSONObject): UpdateReleaseInfo? {
            if (obj.optBoolean("draft", false)) return null
            val tag = obj.optString("tag_name", "").trim()
            val ver = SemanticVersion.parse(tag) ?: return null
            val htmlUrl = obj.optString("html_url", "").trim()
            if (htmlUrl.isEmpty()) return null
            val isPre = obj.optBoolean("prerelease", false) || ver.prerelease != null
            return UpdateReleaseInfo(
                tagName = tag,
                version = ver,
                title = obj.optString("name", tag).ifBlank { tag },
                notes = obj.optString("body", "").trim(),
                htmlUrl = htmlUrl,
                isPrerelease = isPre,
                publishedAt = obj.optString("published_at", ""),
            )
        }

        fun fromCachedJson(raw: String?): UpdateReleaseInfo? {
            if (raw.isNullOrBlank()) return null
            return runCatching { fromGitHubReleaseJson(JSONObject(raw)) }.getOrNull()
        }

        fun parseListJson(raw: String): List<UpdateReleaseInfo> = runCatching {
            val trimmed = raw.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        fromGitHubReleaseJson(arr.optJSONObject(i) ?: continue)?.let(::add)
                    }
                }
            } else {
                listOfNotNull(fromGitHubReleaseJson(JSONObject(trimmed)))
            }
        }.getOrDefault(emptyList())
    }
}

fun selectLatestUpdate(
    currentVersionRaw: String,
    releases: List<UpdateReleaseInfo>,
    includePrereleases: Boolean,
): UpdateReleaseInfo? {
    val current = SemanticVersion.parse(currentVersionRaw) ?: return null
    return releases
        .asSequence()
        .filter { includePrereleases || !it.isPrerelease }
        .filter { it.version > current }
        .maxByOrNull { it.version }
}
