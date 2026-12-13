package com.fperror404.app.ui.navigation

sealed class AppDestination(
    val route: String,
    val label: String,
    val symbol: String,
) {
    data object Overview : AppDestination(
        route = "overview",
        label = "Overview",
        symbol = "⌂",
    )

    data object Intelligence : AppDestination(
        route = "intelligence",
        label = "Intel",
        symbol = "◈",
    )

    data object GeoLab : AppDestination(
        route = "geo_lab",
        label = "Geo Lab",
        symbol = "⌖",
    )

    data object PortScanner : AppDestination(
        route = "port_scanner",
        label = "Port Scanner",
        symbol = "▤",
    )

    data object WaSpamShield : AppDestination(
        route = "wa_spam_shield",
        label = "WA Spam Shield",
        symbol = "🛡",
    )

    data object HashChecker : AppDestination(
        route = "hash_checker",
        label = "Hash Checker",
        symbol = "#",
    )

    data object WebAudit : AppDestination(
        route = "web_audit",
        label = "Website Audit",
        symbol = "◎",
    )

    data object M13Prank : AppDestination(
        route = "m13_prank",
        label = "M13 Prank",
        symbol = "⚡",
    )

    data object Settings : AppDestination(
        route = "settings",
        label = "Settings",
        symbol = "⚙",
    )
}

val appDestinations = listOf(
    AppDestination.Overview,
    AppDestination.Intelligence,
    AppDestination.Settings,
)
