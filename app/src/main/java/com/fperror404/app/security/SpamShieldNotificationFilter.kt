package com.fperror404.app.security

import android.app.Notification

/** Decides which posted notifications are fed to the spam rules. Pure so it can be unit tested. */
internal object SpamShieldNotificationFilter {
    const val WHATSAPP_PACKAGE = "com.whatsapp"

    /**
     * Default SMS apps whose notifications feed the OTP-flood guard. Extend this set if a phone
     * uses a different messaging app; nothing outside WhatsApp and this set is ever read.
     */
    val SMS_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.android.messaging",
    )

    /**
     * Group summaries and ongoing notifications are skipped so one chat message is never counted
     * twice toward the burst window. Notifications without preview text are still inspected:
     * they carry a title and still count toward the rate limit.
     */
    fun shouldInspect(packageName: String?, notificationFlags: Int): Boolean {
        if (packageName != WHATSAPP_PACKAGE) return false
        return isCountableNotification(notificationFlags)
    }

    /** Same skip rules as [shouldInspect], for the SMS apps in [SMS_PACKAGES]. */
    fun shouldInspectSms(packageName: String?, notificationFlags: Int): Boolean {
        if (packageName == null || packageName !in SMS_PACKAGES) return false
        return isCountableNotification(notificationFlags)
    }

    private fun isCountableNotification(notificationFlags: Int): Boolean {
        if (notificationFlags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        if (notificationFlags and Notification.FLAG_ONGOING_EVENT != 0) return false
        return true
    }
}
