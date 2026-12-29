package kireii.launcher.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import kireii.launcher.music.MediaNotificationListener
import kireii.launcher.music.MusicController
import kireii.launcher.music.NotifItem

/**
 * Single source of notifications for every screen: the real notification
 * listener when the phone allows it, otherwise what [HelperService] saw.
 *
 * The accessibility events only announce new notifications. They never
 * say that one was removed, so an entry disappears here when its app is
 * opened or when the user clears it, and clearing it here does not clear
 * it from the phone's own status bar.
 */
object Notifs {
    private const val MAX = 50

    @Volatile private var seen: List<NotifItem> = emptyList()
    @Volatile private var seenBadges: Map<String, Int> = emptyMap()

    private val listener get() = MediaNotificationListener.instance

    val items: List<NotifItem>
        get() = if (listener != null) MediaNotificationListener.items else seen

    val badgeCounts: Map<String, Int>
        get() = if (listener != null) MediaNotificationListener.badgeCounts else seenBadges

    val count: Int
        get() = if (listener != null) MediaNotificationListener.notificationCount else seen.size

    val connected: Boolean
        get() = listener != null || HelperService.instance != null

    fun hasAccess(context: Context): Boolean =
        MusicController(context).hasNotificationAccess() || HelperService.isEnabled(context)

    fun refresh() {
        listener?.refresh()
    }

    /** Access is granted, but Android has dropped the connection: ask for it again. */
    fun reconnect(context: Context) {
        if (listener != null || !MusicController(context).hasNotificationAccess()) return
        try {
            NotificationListenerService.requestRebind(
                ComponentName(context, MediaNotificationListener::class.java)
            )
        } catch (_: Exception) {
        }
    }

    fun cancel(item: NotifItem) {
        listener?.cancelNotification(item.key)
            ?: update(seen.filterNot { it.key == item.key })
    }

    /** Opened from the list: the real listener learns about it by itself. */
    fun opened(item: NotifItem) {
        if (listener == null) cancel(item)
    }

    fun cancelAll() {
        listener?.apply {
            // By key as well: "cancel all" leaves chat bubbles behind.
            cancelNotifications(items.filter { it.clearable }.map { it.key }.toTypedArray())
            cancelAllNotifications()
        }
        update(emptyList())
    }

    fun removePackage(packageName: String) {
        if (seen.any { it.packageName == packageName }) {
            update(seen.filterNot { it.packageName == packageName })
        }
    }

    fun add(context: Context, packageName: String, n: Notification) {
        val skipped = Notification.FLAG_ONGOING_EVENT or
            Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
        if (n.flags and skipped != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT ||
            n.category == Notification.CATEGORY_SERVICE
        ) return
        val pm = context.packageManager
        val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (_: Exception) {
            packageName
        }
        fun extra(key: String) = n.extras?.getCharSequence(key)?.toString().orEmpty()
        val title = extra(Notification.EXTRA_TITLE).ifEmpty { label }.take(200)
        val text = extra(Notification.EXTRA_BIG_TEXT)
            .ifEmpty { extra(Notification.EXTRA_TEXT) }
            .ifEmpty { n.tickerText?.toString().orEmpty() }.take(1000)
        // The event carries no notification id. App + title is the closest
        // thing: a new message in the same chat replaces the previous one.
        val key = "$packageName|$title"
        val item = NotifItem(
            key = key,
            packageName = packageName,
            appLabel = label.take(100),
            title = title,
            text = text,
            postTime = System.currentTimeMillis(),
            clearable = true,
            contentIntent = n.contentIntent,
            icon = try { pm.getApplicationIcon(packageName) } catch (_: Exception) { null }
        )
        update((listOf(item) + seen.filterNot { it.key == key }).take(MAX))
    }

    private fun update(list: List<NotifItem>) {
        seen = list
        seenBadges = list.groupingBy { it.packageName }.eachCount()
    }
}
