package com.ziadzero.hyperedge.core.update

/**
 * SemVer 2.0.0 comparator supporting `v`-prefixed tags, `major.minor` fallback, and dotted
 * prerelease identifiers (`alpha.1 < beta.1 < beta.2 < rc.1 < release`).
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: String? = null,
) : Comparable<SemanticVersion> {

    val normalizedTag: String
        get() = buildString {
            append(major).append('.').append(minor).append('.').append(patch)
            if (!prerelease.isNullOrBlank()) {
                append('-').append(prerelease)
            }
        }

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val aPre = prerelease
        val bPre = other.prerelease
        if (aPre == null && bPre == null) return 0
        if (aPre == null) return 1
        if (bPre == null) return -1

        val aParts = aPre.split('.')
        val bParts = bPre.split('.')
        val len = maxOf(aParts.size, bParts.size)
        for (i in 0 until len) {
            if (i >= aParts.size) return -1
            if (i >= bParts.size) return 1
            val ap = aParts[i]
            val bp = bParts[i]
            val ai = ap.toIntOrNull()
            val bi = bp.toIntOrNull()
            val cmp = when {
                ai != null && bi != null -> ai.compareTo(bi)
                ai != null && bi == null -> -1
                ai == null && bi != null -> 1
                else -> ap.compareTo(bp)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        private val PATTERN = Regex("""^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""")

        fun parse(raw: String?): SemanticVersion? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val m = PATTERN.matchEntire(trimmed) ?: return null
            val maj = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues[2].toIntOrNull() ?: return null
            val pat = m.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null
            val pre = m.groupValues[4].takeIf { it.isNotBlank() }
            return SemanticVersion(major = maj, minor = min, patch = pat, prerelease = pre)
        }
    }
}
