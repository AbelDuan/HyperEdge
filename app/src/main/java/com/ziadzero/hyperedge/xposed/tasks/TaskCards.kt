package com.ziadzero.hyperedge.xposed.tasks

import android.app.ActivityManager
import android.app.TaskInfo
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.ziadzero.hyperedge.core.gesture.RecentTaskFilter
import com.ziadzero.hyperedge.xposed.EdgeLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

/** One recent task shown as a card: its app identity plus a snapshot of the task UI. */
internal data class TaskCardItem(
    val taskId: Int,
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val thumbnail: Bitmap? = null,
    /** Base task intent, used to relaunch an empty persisted recents entry. */
    val launchIntent: Intent? = null,
    /** False for a persisted recents row whose task currently has no live activities. */
    val alive: Boolean = true,
    /** True for the task currently visible on screen (its cached snapshot is stale). */
    val foreground: Boolean = false,
)

internal interface TaskCardsListener {
    fun onTaskList(items: List<TaskCardItem>, initialIndex: Int)
    fun onThumbnail(taskId: Int, bitmap: Bitmap)
}

/** A task list ready to hand straight to the overlay, including every preloaded thumbnail. */
internal data class TaskCardListSnapshot(
    val items: List<TaskCardItem>,
    val initialIndex: Int,
)

/**
 * Reads the system's recent-task order and loads each task's app icon, label and snapshot.
 *
 * Task order is never sorted locally: the list is taken verbatim from the system recent tasks
 * (most recent first) so the card strip matches the system's own task order. Snapshots load
 * asynchronously over the task list callback so cards appear immediately and fill in as their
 * thumbnails arrive.
 */
internal object TaskCardsLoader {
    const val MAX_CARDS = 20
    private const val QUERY_LIMIT = 32
    private const val ICON_SIZE = 96
    private val INT_CLASS: Class<*> = Int::class.javaPrimitiveType!!
    private val BOOL_CLASS: Class<*> = Boolean::class.javaPrimitiveType!!

    private const val THUMBNAIL_MAX_EDGE = 640
    private const val PRELOAD_FRESH_MS = 5000L

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val thumbnailExecutor: ExecutorService = Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "HyperEdgeTaskThumbs").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }
    private val blockedPackages = RecentTaskFilter.blockedPackages

    private data class TaskListResult(
        val items: List<TaskCardItem>,
        val initialIndex: Int,
    )

    private data class CachedTaskList(
        val result: TaskListResult,
        val generation: Long,
        val readAt: Long,
    )

    private data class CachedThumbnail(
        val bitmap: Bitmap,
        val generation: Long,
        val loadedAt: Long,
    )

    private class LoadSession(
        val id: Long,
        val listener: TaskCardsListener,
    ) {
        var listDelivered = false
    }

    private val cacheLock = Any()
    private var preloadGeneration = 0L
    private var nextSessionId = 0L
    private var cachedList: CachedTaskList? = null
    private val thumbnailCache = LinkedHashMap<Int, CachedThumbnail>()
    @Volatile private var activeSession: LoadSession? = null
    private var refreshRunning = false
    private var refreshQueued = false
    private var refreshContext: Context? = null
    private var refreshMaxCards = 12

    /**
     * Warm the recent-task list and every snapshot while the user is still reaching the long-swipe
     * tier. The card overlay can then bind the completed list on its first frame instead of
     * opening with placeholders and repainting thumbnails one by one.
     */
    fun preload(context: Context, maxCards: Int) {
        val app = context.applicationContext ?: context
        synchronized(cacheLock) {
            preloadGeneration++
        }
        requestRefresh(app, maxCards, queueIfRunning = true)
    }

    /**
     * Attach [listener] for later thumbnail updates. Returns a ready snapshot synchronously when
     * this gesture's preload has completed, so the caller can draw the full grid on entry.
     */
    fun load(context: Context, maxCards: Int, listener: TaskCardsListener): TaskCardListSnapshot? {
        val app = context.applicationContext ?: context
        val limit = maxCards.coerceIn(1, MAX_CARDS)
        val session = LoadSession(nextSessionId++, listener)
        val initial = synchronized(cacheLock) {
            val now = SystemClock.uptimeMillis()
            val cached = cachedList
            val usable = cached != null &&
                cached.generation == preloadGeneration &&
                cached.result.items.size <= limit &&
                now - cached.readAt <= PRELOAD_FRESH_MS
            val snapshot = if (usable) {
                TaskCardListSnapshot(
                    items = bindThumbnailsLocked(cached!!.result.items, cached.generation, cached.readAt),
                    initialIndex = cached.result.initialIndex,
                )
            } else {
                null
            }
            session.listDelivered = snapshot != null
            activeSession = session
            snapshot
        }
        if (initial == null) requestRefresh(app, maxCards, queueIfRunning = false)
        return initial
    }

    private fun requestRefresh(context: Context, maxCards: Int, queueIfRunning: Boolean) {
        val app = context.applicationContext ?: context
        var start = false
        synchronized(cacheLock) {
            refreshContext = app
            refreshMaxCards = maxCards.coerceIn(1, MAX_CARDS)
            if (refreshRunning) {
                if (queueIfRunning) refreshQueued = true
            } else {
                refreshRunning = true
                start = true
            }
        }
        if (!start) return
        Thread({ runRefreshLoop() }, "HyperEdgeTaskCards").apply { isDaemon = true }.start()
    }

    private fun runRefreshLoop() {
        while (true) {
            val (app, limit, generation) = synchronized(cacheLock) {
                val context = refreshContext
                if (context == null) {
                    refreshRunning = false
                    return
                }
                Triple(context, refreshMaxCards, preloadGeneration)
            }

            val result = runCatching { readTaskList(app, limit) }.getOrElse { error ->
                EdgeLog.warn("TaskCards: 读取最近任务失败 (${error.javaClass.simpleName})")
                TaskListResult(emptyList(), 0)
            }
            val readAt = SystemClock.uptimeMillis()
            EdgeLog.i("TaskCards: 系统顺序 ${result.items.size} 项，初始选择 #${result.initialIndex}")

            val stillCurrent = synchronized(cacheLock) {
                if (generation != preloadGeneration) {
                    false
                } else {
                    val ids = result.items.mapTo(HashSet()) { it.taskId }
                    thumbnailCache.keys.retainAll(ids)
                    cachedList = CachedTaskList(result, generation, readAt)
                    true
                }
            }
            if (stillCurrent) {
                activeSession?.let { deliverList(it, result) }
                loadThumbnails(app, result.items, generation, readAt)
            }

            synchronized(cacheLock) {
                if (!refreshQueued) {
                    refreshRunning = false
                    return
                }
                refreshQueued = false
            }
        }
    }

    private fun deliverList(session: LoadSession, result: TaskListResult) {
        mainHandler.post {
            val snapshot = synchronized(cacheLock) {
                if (activeSession !== session ||
                    session.listDelivered ||
                    result !== cachedList?.result ||
                    cachedList?.generation != preloadGeneration
                ) {
                    return@post
                }
                session.listDelivered = true
                val cached = cachedList ?: return@post
                TaskCardListSnapshot(
                    items = bindThumbnailsLocked(result.items, cached.generation, cached.readAt),
                    initialIndex = result.initialIndex,
                )
            }
            session.listener.onTaskList(snapshot.items, snapshot.initialIndex)
        }
    }

    private fun loadThumbnails(
        context: Context,
        items: List<TaskCardItem>,
        generation: Long,
        readAt: Long,
    ) {
        if (items.isEmpty()) return
        val latch = CountDownLatch(items.size)
        for (item in items) {
            thumbnailExecutor.execute {
                try {
                    val bitmap = runCatching {
                        loadThumbnail(context, item.taskId, item.foreground)
                    }
                        .getOrNull()
                        ?.let { raw -> runCatching { scaleThumbnail(raw) }.getOrNull() }
                        ?: return@execute
                    val accepted = synchronized(cacheLock) {
                        val current = cachedList
                        if (generation != preloadGeneration ||
                            current?.generation != generation ||
                            current.result.items.none { it.taskId == item.taskId }
                        ) {
                            false
                        } else {
                            putThumbnailLocked(item.taskId, bitmap, generation, readAt)
                            true
                        }
                    }
                    if (!accepted) return@execute
                    val session = activeSession ?: return@execute
                    mainHandler.post {
                        val deliver = synchronized(cacheLock) {
                            activeSession === session && session.listDelivered &&
                                generation == preloadGeneration
                        }
                        if (deliver) session.listener.onThumbnail(item.taskId, bitmap)
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        try {
            latch.await()
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            EdgeLog.warn("TaskCards: 缩略图预热被中断 (${error.javaClass.simpleName})")
        }
    }

    private fun putThumbnailLocked(
        taskId: Int,
        bitmap: Bitmap,
        generation: Long,
        loadedAt: Long,
    ) {
        thumbnailCache.remove(taskId)
        thumbnailCache[taskId] = CachedThumbnail(bitmap, generation, loadedAt)
        while (thumbnailCache.size > MAX_CARDS) {
            val iterator = thumbnailCache.entries.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
    }

    private fun bindThumbnailsLocked(
        items: List<TaskCardItem>,
        generation: Long,
        minLoadedAt: Long,
    ): List<TaskCardItem> = items.map { item ->
        val cached = thumbnailCache[item.taskId]
        if (cached != null && cached.generation == generation && cached.loadedAt >= minLoadedAt) {
            item.copy(thumbnail = cached.bitmap)
        } else {
            item
        }
    }

    /**
     * Snapshots arrive at full display resolution. Cards only occupy a few hundred pixels, so
     * keep a pre-scaled copy and release the full-size source immediately. This cuts the cached
     * bitmap memory by roughly an order of magnitude and keeps selection redraws cheap.
     */
    private fun scaleThumbnail(bitmap: Bitmap): Bitmap? {
        val longEdge = max(bitmap.width, bitmap.height)
        if (longEdge <= 0) return null
        if (longEdge <= THUMBNAIL_MAX_EDGE) return bitmap
        val scale = THUMBNAIL_MAX_EDGE.toFloat() / longEdge.toFloat()
        val width = max(1, (bitmap.width * scale).roundToInt())
        val height = max(1, (bitmap.height * scale).roundToInt())
        val software = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            bitmap
        }
        val scaled = Bitmap.createScaledBitmap(software, width, height, true)
        if (software !== bitmap && software !== scaled) software.recycle()
        return scaled
    }

    private fun readTaskList(context: Context, maxCards: Int): TaskListResult {
        val raw = readSystemTasks(context)
        if (raw.isEmpty()) return TaskListResult(emptyList(), 0)

        val pm = context.packageManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        @Suppress("DEPRECATION")
        val running = runCatching { am?.getRunningTasks(64) }.getOrNull().orEmpty()
        val aliveTaskIds = running.mapTo(HashSet()) { it.taskId }
        val currentPkg = running.firstOrNull()?.topActivity?.packageName
            ?: packageOf(raw.firstOrNull())
        // Mirror NavigationWindowActions.performPreviousApp so the initially selected card is
        // exactly the task an immediate release would switch to.
        val previousTaskId = if (running.size >= 2) {
            running.drop(1).firstOrNull { info ->
                val pkg = info.topActivity?.packageName
                pkg != null &&
                    pkg != currentPkg &&
                    pkg !in blockedPackages
            }?.taskId ?: running[1].taskId
        } else {
            null
        }
        val out = ArrayList<TaskCardItem>()
        val seenTaskIds = HashSet<Int>()
        val foregroundTaskId = running.firstOrNull()?.taskId
        for (task in raw) {
            val taskId = task.taskId
            if (taskId <= 0 || !seenTaskIds.add(taskId)) continue
            val pkg = packageOf(task) ?: continue
            val baseIntent = task.baseIntent
            val topComponent = task.topActivity
            val baseComponent = baseIntent?.component ?: task.baseActivity
            if (RecentTaskFilter.isHidden(
                    packageName = pkg,
                    baseFlags = baseIntent?.flags ?: 0,
                    baseAction = baseIntent?.action,
                    baseCategories = baseIntent?.categories,
                    topPackage = topComponent?.packageName,
                    topClass = topComponent?.className,
                    baseComponentPackage = baseComponent?.packageName,
                    baseComponentClass = baseComponent?.className,
                )
            ) {
                EdgeLog.d(
                    "TaskCards: 跳过系统最近任务不显示的任务 $pkg/" +
                        (topComponent?.className ?: baseComponent?.className ?: "-"),
                )
                continue
            }

            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            val label = appInfo?.let {
                runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
            }?.takeIf { it.isNotBlank() }
                ?: runCatching { task.taskDescription?.label?.toString() }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                ?: pkg
            val icon = appInfo?.let { loadIcon(pm, it) }
            // A Recents entry can outlive its activities (for example an app killed for memory).
            // moveTaskToFront() on such an entry has nothing to show, so remember the base
            // intent to relaunch the app when that card is chosen.
            val alive = taskId in aliveTaskIds || task.numActivities > 0
            out.add(
                TaskCardItem(
                    taskId = taskId,
                    packageName = pkg,
                    label = label,
                    icon = icon,
                    launchIntent = task.baseIntent?.let { Intent(it) },
                    alive = alive,
                    foreground = taskId == foregroundTaskId,
                ),
            )
            if (out.size >= maxCards) break
        }

        // Same choice as the existing previous-app action when that task is in the strip.
        // Otherwise fall back to the most recent card from another app (or the newest card).
        val newestFirstInitial = previousTaskId?.let { taskId ->
            out.indexOfFirst { it.taskId == taskId }
        }?.takeIf { it >= 0 }
            ?: out.indexOfFirst { it.packageName != currentPkg }
                .let { if (it >= 0) it else 0 }

        // The system Recents overview lays tasks out oldest on the left and newest on the
        // right (in landscape the current task is the right-most card). RecentTasks itself is
        // newest-first, so reverse the display list to match the system's visual order.
        val display = out.asReversed()
        val initialIndex = if (display.isEmpty()) {
            0
        } else {
            display.lastIndex - newestFirstInitial.coerceIn(0, display.lastIndex)
        }
        EdgeLog.i(
            "TaskCards: 列表(旧→新)=" + display.joinToString(" | ") {
                "${it.taskId}${if (it.alive) "" else "*"}:${it.label}"
            } +
                " 初始=$initialIndex",
        )
        return TaskListResult(display, initialIndex)
    }

    /**
     * Prefer ActivityManager's recent-task list, whose order is the Recents order used by the
     * system UI. If that read is denied, fall back to ActivityTaskManager running tasks.
     */
    private fun readSystemTasks(context: Context): List<TaskInfo> {
        val recent = runCatching {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
                ?.getRecentTasks(QUERY_LIMIT, 0)
        }.onFailure {
            EdgeLog.d("TaskCards: getRecentTasks failed (${it.javaClass.simpleName})")
        }.getOrNull()
        if (!recent.isNullOrEmpty()) return recent.filterNotNull()

        return runCatching {
            val atmClass = Class.forName("android.app.ActivityTaskManager")
            val service = atmClass.getMethod("getService").invoke(null) ?: return emptyList()
            val iface = Class.forName("android.app.IActivityTaskManager")
            val method = iface.getMethod(
                "getTasks",
                INT_CLASS,
                BOOL_CLASS,
                BOOL_CLASS,
                INT_CLASS,
            )
            // filterOnlyVisibleRecents=true: use the same visibility filter as system Recents
            // instead of every root task (which would include the home/search overlay tasks).
            val result = method.invoke(service, QUERY_LIMIT, true, false, -1)
            (result as? List<*>)?.filterIsInstance<TaskInfo>().orEmpty()
        }.onFailure {
            EdgeLog.warn("TaskCards: 读取运行任务失败 (${it.javaClass.simpleName})")
        }.getOrDefault(emptyList())
    }

    private fun packageOf(task: TaskInfo?): String? = task?.let {
        it.topActivity?.packageName
            ?: it.baseIntent?.component?.packageName
            ?: it.baseIntent?.`package`
    }

    private fun loadIcon(pm: PackageManager, info: ApplicationInfo): Bitmap? = runCatching {
        val drawable = pm.getApplicationIcon(info)
        val bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, ICON_SIZE, ICON_SIZE)
        drawable.draw(canvas)
        bitmap
    }.getOrNull()

    /**
     * Uses the system's own snapshot service (the same source the system Recents overview
     * draws). Background tasks return the system's cached snapshot. The foreground task's
     * cached snapshot is only recorded when the task leaves the foreground, so it can be
     * arbitrarily stale; for that task ask the service to take a fresh snapshot and update
     * its cache (`takeTaskSnapshot` only succeeds for visible tasks).
     */
    private fun loadThumbnail(context: Context, taskId: Int, preferFresh: Boolean): Bitmap? {
        val managerClass = findClass("android.window.TaskSnapshotManager", context.classLoader)
            ?: return null
        val manager = runCatching {
            managerClass.getMethod("getInstance").invoke(null)
        }.getOrNull() ?: return null
        val resolution = runCatching {
            managerClass.getMethod("convertRetrieveFlag", BOOL_CLASS).invoke(null, false) as? Int
        }.getOrNull() ?: 1

        fun cachedSnapshot(): Any? = runCatching {
            managerClass.getMethod("getTaskSnapshot", INT_CLASS, INT_CLASS)
                .invoke(manager, taskId, resolution)
        }.getOrNull()

        fun takeSnapshot(updateCache: Boolean, lowResolution: Boolean): Any? = runCatching {
            managerClass.getMethod(
                "takeTaskSnapshot", INT_CLASS, BOOL_CLASS, BOOL_CLASS,
            ).invoke(manager, taskId, updateCache, lowResolution)
        }.getOrNull()

        var snapshot: Any? = null
        if (preferFresh) {
            snapshot = takeSnapshot(updateCache = true, lowResolution = true)
        }
        if (snapshot == null) snapshot = cachedSnapshot()
        if (snapshot == null) {
            snapshot = takeSnapshot(updateCache = false, lowResolution = true)
                ?: takeSnapshot(updateCache = false, lowResolution = false)
        }
        return snapshot?.let { snapshotToBitmap(context, it) }
    }

    private fun findClass(name: String, preferredLoader: ClassLoader?): Class<*>? {
        if (preferredLoader != null) {
            runCatching { Class.forName(name, false, preferredLoader) }.getOrNull()?.let { return it }
        }
        return runCatching { Class.forName(name) }.getOrNull()
    }

    /**
     * SystemUI's ThumbnailData does the exact wrap/close dance the stock thumbnail loader uses.
     * The direct wrapToBitmap fallback keeps the launcher host working if that class is absent.
     */
    private fun snapshotToBitmap(context: Context, snapshot: Any): Bitmap? {
        val viaThumbnailData = runCatching {
            val tdClass = findClass(
                "com.android.systemui.shared.recents.model.ThumbnailData",
                context.classLoader,
            ) ?: return@runCatching null
            val snapshotClass = Class.forName("android.window.TaskSnapshot")
            val thumbnailData = tdClass.getMethod("fromSnapshot", snapshotClass)
                .invoke(null, snapshot)
            tdClass.getField("thumbnail").get(thumbnailData) as? Bitmap
        }.getOrNull()
        if (viaThumbnailData != null) return viaThumbnailData

        return runCatching {
            val wrapped = snapshot.javaClass.getMethod("wrapToBitmap").invoke(snapshot) as? Bitmap
            val copy = wrapped?.let { src ->
                Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888).also { out ->
                    Canvas(out).drawBitmap(src, 0f, 0f, null)
                }
            }
            runCatching { snapshot.javaClass.getMethod("closeBuffer").invoke(snapshot) }
            copy
        }.getOrNull()
    }
}
