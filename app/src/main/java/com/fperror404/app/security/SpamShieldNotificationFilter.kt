package com.fperror404.app.security

import android.app.Notification

/** Decides which posted notifications are fed to the spam rules. Pure so it can be unit tested. */
internal object SpamShieldNotificationFilter {
    const val WHATSAPP_PACKAGE = "com.whatsapp"

    /**
     * Group summaries and ongoing notifications are skipped so one chat message is never counted
     * twice toward the burst window. Notifications without preview text are still inspected:
     * they carry a title and still count toward the rate limit.
     */
    fun shouldInspect(packageName: String?, notificationFlags: Int): Boolean {
        if (packageName != WHATSAPP_PACKAGE) return false
        if (notificationFlags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        if (notificationFlags and Notification.FLAG_ONGOING_EVENT != 0) return false
        return true
    }
}
