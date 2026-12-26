package com.ziadzero.hyperedge.core.gesture

/**
 * Extra visibility rules the system Recents overview applies on top of the raw recent-task
 * list. The system's own getRecentTasks() already drops invisible tasks, but callers that
 * fall back to IActivityTaskManager.getTasks() get every root task, and even the recent list
 * still contains the system search overlay that Recents never shows as a card.
 *
 * Kept free of Android framework types so the rules can be unit-tested on the JVM.
 */
internal object RecentTaskFilter {
    private const val FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS = 0x00800000
    private const val ACTION_MAIN = "android.intent.action.MAIN"
    private const val CATEGORY_HOME = "android.intent.category.HOME"
    private const val SEARCH_TRANSPARENT_SUFFIX = "SearchActivityTransparent"

    /** Tasks that are never cards in the system Recents overview. */
    val blockedPackages: Set<String> = setOf(
        "com.android.systemui",
        "com.miui.home",
        "com.mi.android.globallauncher",
        // System global-search overlay (the "搜索" entry opened from quick settings / search bar).
        // The system Recents overview does not list it and switching to it has no user value.
        "com.android.quicksearchbox",
    )

    fun isHidden(
        packageName: String?,
        baseFlags: Int,
        baseAction: String?,
        baseCategories: Set<String>?,
        topPackage: String?,
        topClass: String?,
        baseComponentPackage: String?,
        baseComponentClass: String?,
    ): Boolean {
        if (packageName.isNullOrBlank()) return true
        if (packageName in blockedPackages) return true
        // FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS: the task explicitly opted out of Recents.
        if (baseFlags and FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS != 0) return true
        // Launcher / home tasks never appear as cards.
        if (baseAction == ACTION_MAIN && baseCategories != null && CATEGORY_HOME in baseCategories) {
            return true
        }
        if (isSearchOverlayActivity(topPackage, topClass)) return true
        if (isSearchOverlayActivity(baseComponentPackage, baseComponentClass)) return true
        return false
    }

    private fun isSearchOverlayActivity(pkg: String?, className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        if (pkg in blockedPackages) return true
        return className.endsWith(SEARCH_TRANSPARENT_SUFFIX)
    }
}
