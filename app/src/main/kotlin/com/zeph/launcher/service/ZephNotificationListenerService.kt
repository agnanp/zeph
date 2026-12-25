package com.zeph.launcher.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zeph.launcher.data.NotificationPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional NotificationListenerService powering Inline Notification Peek:
 * replaces noisy red badge counts with a single muted line of preview text
 * underneath a pinned app's name when an unread notification exists.
 */
class ZephNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        refreshActiveNotifications()
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        _previews.value = emptyMap()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        _isConnected.value = false
        _previews.value = emptyMap()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    private fun refreshActiveNotifications() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val latestByPackage = LinkedHashMap<String, NotificationPreview>()
        for (sbn in active) {
            if (sbn.isOngoing) continue
            val extras = sbn.notification?.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.take(80).orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()?.take(140).orEmpty()
            if (title.isEmpty() && text.isEmpty()) continue

            val existing = latestByPackage[sbn.packageName]
            if (existing == null || sbn.postTime > existing.timestamp) {
                latestByPackage[sbn.packageName] = NotificationPreview(
                    packageName = sbn.packageName,
                    title = title,
                    text = text,
                    timestamp = sbn.postTime
                )
            }
        }
        _previews.value = latestByPackage
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _previews = MutableStateFlow<Map<String, NotificationPreview>>(emptyMap())
        val previews: StateFlow<Map<String, NotificationPreview>> = _previews.asStateFlow()
    }
}
