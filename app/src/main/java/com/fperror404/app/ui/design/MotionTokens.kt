package com.fperror404.app.ui.design

/**
 * Shared durations for the mini-app experience. Keep transitions short: they exist to
 * orient the user, not to decorate. Compose scales these with the system animator
 * duration scale, so "Remove animations" in Android settings still applies.
 */
object MotionTokens {
    /** A tool screen sliding/fading in. */
    const val TOOL_ENTER_MS = 220

    /** A tool screen leaving (back navigation). */
    const val TOOL_EXIT_MS = 180

    /** The screen underneath fading out while a tool opens. */
    const val UNDERLAY_FADE_MS = 120

    /** Switching between the primary bottom-navigation tabs. */
    const val TAB_FADE_MS = 160

    /** Bottom navigation collapsing when a tool opens / expanding when it closes. */
    const val BOTTOM_BAR_MS = 200

    /** A tool slides by 1/N of the screen width instead of the full width. */
    const val TOOL_SLIDE_DIVISOR = 12

    /** Score / coverage number and ring settling on the final value after a result arrives. */
    const val SCORE_SETTLE_MS = 450

    /** A finding's evidence panel opening or closing. */
    const val EXPAND_MS = 200

    /** One full turn of the scanner radar sweep. It only runs while a scan is really in progress. */
    const val RADAR_PERIOD_MS = 2200
}
