package com.fperror404.app.ui.navigation

sealed class AppDestination(
    val route: String,
    val label: String,
    val symbol: String,
) {
    // Primary bottom navigation. Keep Crash and RPC as independent destinations.
    data object Home : AppDestination("home", "Home", "⌂")
    data object Crash : AppDestination("crash", "Crash", "⚡")
    data object Info : AppDestination("info", "Info", "ⓘ")
    data object Tools : AppDestination("tools", "Tools", "▦")
    data object Rpc : AppDestination("rpc", "RPC", "◈")

    // Tool destinations opened from the Tools hub or Home quick actions.
    data object Intelligence : AppDestination("intelligence", "Intel", "◈")
    data object GeoLab : AppDestination("geo_lab", "Geo Lab", "⌖")
    data object PortScanner : AppDestination("port_scanner", "Port Scanner", "▤")
    data object WaSpamShield : AppDestination("wa_spam_shield", "WA Spam Shield", "🛡")
    data object HashChecker : AppDestination("hash_checker", "Hash Checker", "#")
    data object WebAudit : AppDestination("web_audit", "Website Audit", "◎")
    data object NetworkRecon : AppDestination("network_recon", "Network Recon", "⌘")
    data object ApkIntelligence : AppDestination("apk_intelligence", "APK Intelligence", "⬡")
    data object TrafficShield : AppDestination("traffic_shield", "Traffic Shield", "≈")
    data object VulnerabilityReport : AppDestination("vulnerability_report", "Vulnerability Report", "▦")
    data object DeviceAudit : AppDestination("device_audit", "Device Audit", "◉")
}

val appDestinations = listOf(
    AppDestination.Home,
    AppDestination.Crash,
    AppDestination.Info,
    AppDestination.Tools,
    AppDestination.Rpc,
)
