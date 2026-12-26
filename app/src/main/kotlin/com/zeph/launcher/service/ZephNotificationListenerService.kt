package com.zeph.launcher.service

import android.app.Notification
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zeph.launcher.data.NotificationPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Optional NotificationListenerService powering Inline Notification Peek:
 * replaces noisy red badge counts with a single muted line of preview text
 * underneath a pinned app's name when an unread notification exists.
 */
class ZephNotificationListenerService : NotificationListenerService() {

    private val userManager: UserManager? by lazy {
        getSystemService(UserManager::class.java)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        refreshActiveNotifications()
    }

    override fun onListenerDisconnected() {
        if (instanceRef?.get() === this) {
            instanceRef = null
            _isConnected.value = false
            _previews.value = emptyMap()
        }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
            _isConnected.value = false
            _previews.value = emptyMap()
        }
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.isOngoing == true) {
            val userSerial = userManager?.getSerialNumberForUser(sbn.user) ?: 0L
            val key = "${sbn.packageName}/$userSerial"
            if (key !in _previews.value) return
        }
        refreshActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.isOngoing == true) return
        refreshActiveNotifications()
    }

    private fun refreshActiveNotifications() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val um = userManager
        val latestByKey = LinkedHashMap<String, NotificationPreview>()
        val summaryByKey = LinkedHashMap<String, NotificationPreview>()
        for (sbn in active) {
            if (sbn.isOngoing) continue
            val n = sbn.notification ?: continue
            val isSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            val extras = n.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.take(80).orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()?.take(140).orEmpty()
            if (title.isEmpty() && text.isEmpty()) continue

            val userSerial = um?.getSerialNumberForUser(sbn.user) ?: 0L
            val key = "${sbn.packageName}/$userSerial"
            val targetMap = if (isSummary) summaryByKey else latestByKey
            val existing = targetMap[key]
            if (existing == null || sbn.postTime > existing.timestamp) {
                targetMap[key] = NotificationPreview(
                    packageName = sbn.packageName,
                    title = title,
                    text = text,
                    timestamp = sbn.postTime,
                    userSerial = userSerial
                )
            }
        }
        summaryByKey.forEach { (k, v) -> latestByKey.putIfAbsent(k, v) }
        _previews.value = latestByKey
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<ZephNotificationListenerService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _previews = MutableStateFlow<Map<String, NotificationPreview>>(emptyMap())
        val previews: StateFlow<Map<String, NotificationPreview>> = _previews.asStateFlow()
    }
}
