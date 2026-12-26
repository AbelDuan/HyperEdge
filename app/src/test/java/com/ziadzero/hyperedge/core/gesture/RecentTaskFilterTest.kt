package com.ziadzero.hyperedge.core.gesture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentTaskFilterTest {

    @Test
    fun keepsNormalAppTask() {
        assertFalse(
            RecentTaskFilter.isHidden(
                packageName = "com.tencent.mm",
                baseFlags = 0x14000000,
                baseAction = "android.intent.action.MAIN",
                baseCategories = setOf("android.intent.category.LAUNCHER"),
                topPackage = "com.tencent.mm",
                topClass = "com.tencent.mm.ui.LauncherUI",
                baseComponentPackage = "com.tencent.mm",
                baseComponentClass = "com.tencent.mm.ui.LauncherUI",
            ),
        )
    }

    @Test
    fun hidesSystemSearchOverlayPackage() {
        assertTrue(
            RecentTaskFilter.isHidden(
                packageName = "com.android.quicksearchbox",
                baseFlags = 0x14000000,
                baseAction = "android.intent.action.SEARCH",
                baseCategories = null,
                topPackage = "com.android.quicksearchbox",
                topClass = "com.android.quicksearchbox.SearchActivityTransparent",
                baseComponentPackage = "com.android.quicksearchbox",
                baseComponentClass = "com.android.quicksearchbox.SearchActivityTransparent",
            ),
        )
    }

    @Test
    fun hidesSearchActivityTransparentInAnyPackage() {
        assertTrue(
            RecentTaskFilter.isHidden(
                packageName = "com.example.search",
                baseFlags = 0,
                baseAction = "android.intent.action.SEARCH",
                baseCategories = null,
                topPackage = "com.example.search",
                topClass = "com.example.search.SearchActivityTransparent",
                baseComponentPackage = null,
                baseComponentClass = null,
            ),
        )
    }

    @Test
    fun hidesHomeAndLauncherPackages() {
        assertTrue(
            RecentTaskFilter.isHidden(
                packageName = "com.android.systemui",
                baseFlags = 0,
                baseAction = null,
                baseCategories = null,
                topPackage = null,
                topClass = null,
                baseComponentPackage = null,
                baseComponentClass = null,
            ),
        )
        assertTrue(
            RecentTaskFilter.isHidden(
                packageName = "com.example.launcher",
                baseFlags = 0,
                baseAction = "android.intent.action.MAIN",
                baseCategories = setOf("android.intent.category.HOME"),
                topPackage = "com.example.launcher",
                topClass = "com.example.launcher.HomeActivity",
                baseComponentPackage = "com.example.launcher",
                baseComponentClass = "com.example.launcher.HomeActivity",
            ),
        )
    }

    @Test
    fun hidesExplicitlyExcludedTask() {
        assertTrue(
            RecentTaskFilter.isHidden(
                packageName = "com.example.dialog",
                baseFlags = 0x00800000,
                baseAction = "android.intent.action.VIEW",
                baseCategories = null,
                topPackage = "com.example.dialog",
                topClass = "com.example.dialog.DialogActivity",
                baseComponentPackage = "com.example.dialog",
                baseComponentClass = "com.example.dialog.DialogActivity",
            ),
        )
    }
}
