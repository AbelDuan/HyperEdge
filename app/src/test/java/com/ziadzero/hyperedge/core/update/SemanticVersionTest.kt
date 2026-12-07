package com.ziadzero.hyperedge.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticVersionTest {

    @Test
    fun parse_supportsPrefixAndPrerelease() {
        val stable = SemanticVersion.parse("v1.4.0")
        assertNotNull(stable)
        assertEquals(1, stable!!.major)
        assertEquals(4, stable.minor)
        assertEquals(0, stable.patch)
        assertNull(stable.prerelease)

        val beta = SemanticVersion.parse("1.4.0-beta.2+build42")
        assertNotNull(beta)
        assertEquals("beta.2", beta!!.prerelease)

        assertNull(SemanticVersion.parse("not-a-version"))
        assertNull(SemanticVersion.parse(""))
    }

    @Test
    fun ordering_respectsSemVerPrereleaseRules() {
        val v130 = SemanticVersion.parse("1.3.0")!!
        val v140Alpha = SemanticVersion.parse("1.4.0-alpha.1")!!
        val v140Beta1 = SemanticVersion.parse("1.4.0-beta.1")!!
        val v140Beta2 = SemanticVersion.parse("1.4.0-beta.2")!!
        val v140Beta10 = SemanticVersion.parse("1.4.0-beta.10")!!
        val v140Rc1 = SemanticVersion.parse("1.4.0-rc.1")!!
        val v140 = SemanticVersion.parse("v1.4.0")!!

        assertTrue(v140Alpha > v130)
        assertTrue(v140Beta1 > v140Alpha)
        assertTrue(v140Beta2 > v140Beta1)
        assertTrue(v140Beta10 > v140Beta2)
        assertTrue(v140Rc1 > v140Beta10)
        assertTrue(v140 > v140Rc1)
    }

    @Test
    fun selectLatestUpdate_filtersPrereleasesUnlessOptedIn() {
        val beta = UpdateReleaseInfo(
            tagName = "v1.4.0-beta.1",
            version = SemanticVersion.parse("v1.4.0-beta.1")!!,
            title = "HyperEdge v1.4.0-beta.1",
            notes = "Beta",
            htmlUrl = "https://github.com/Ziadzero0/HyperEdge/releases/tag/v1.4.0-beta.1",
            isPrerelease = true,
            publishedAt = "2026-12-07T00:00:00Z",
        )
        val oldStable = UpdateReleaseInfo(
            tagName = "v1.3.0",
            version = SemanticVersion.parse("v1.3.0")!!,
            title = "HyperEdge v1.3.0",
            notes = "Old",
            htmlUrl = "https://github.com/Ziadzero0/HyperEdge/releases/tag/v1.3.0",
            isPrerelease = false,
            publishedAt = "2026-12-06T00:00:00Z",
        )

        assertNull(selectLatestUpdate("1.3.0", listOf(oldStable, beta), includePrereleases = false))
        assertEquals(beta, selectLatestUpdate("1.3.0", listOf(oldStable, beta), includePrereleases = true))
    }
}
