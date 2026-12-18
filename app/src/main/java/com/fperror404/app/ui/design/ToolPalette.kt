package com.fperror404.app.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.fperror404.app.ui.navigation.AppDestination

/**
 * Visual identity of one tool. Every tool keeps the Sakura Cyber dark base, but gets its
 * own accent colour, code name and tagline so opening a tool feels like opening a
 * different app inside the same ecosystem.
 */
@Immutable
data class ToolPalette(
    val route: String,
    val code: String,
    val title: String,
    val tagline: String,
    val symbol: String,
    val accent: Color,
) {
    /** Dim tint of the accent for badges, chips and the top-of-screen glow. */
    val accentDim: Color get() = accent.copy(alpha = 0.16f)
}

object ToolPalettes {
    private val intelligence = ToolPalette(
        route = AppDestination.Intelligence.route,
        code = "M04.2",
        title = "IP Intelligence",
        tagline = "INTELLIGENCE DOSSIER",
        symbol = AppDestination.Intelligence.symbol,
        accent = Color(0xFF9D8CFF), // violet
    )
    private val geoLab = ToolPalette(
        route = AppDestination.GeoLab.route,
        code = "M06",
        title = "Geo Lab",
        tagline = "GEO CONSOLE",
        symbol = AppDestination.GeoLab.symbol,
        accent = Color(0xFF2DD4BF), // teal
    )
    private val portScanner = ToolPalette(
        route = AppDestination.PortScanner.route,
        code = "M08",
        title = "Port Scanner",
        tagline = "TCP INSPECTOR",
        symbol = AppDestination.PortScanner.symbol,
        accent = Color(0xFF5BA8FF), // blue
    )
    private val spamShield = ToolPalette(
        route = AppDestination.WaSpamShield.route,
        code = "M10.1",
        title = "WA Spam Shield",
        tagline = "PROTECTION CONSOLE",
        symbol = AppDestination.WaSpamShield.symbol,
        accent = Color(0xFFFF5FD2), // pink
    )
    private val hashChecker = ToolPalette(
        route = AppDestination.HashChecker.route,
        code = "M11",
        title = "Hash Checker",
        tagline = "DIGITAL VAULT",
        symbol = AppDestination.HashChecker.symbol,
        accent = Color(0xFF4ADE80), // green
    )
    private val webAudit = ToolPalette(
        route = AppDestination.WebAudit.route,
        code = "M12",
        title = "Website Audit",
        tagline = "BROWSER INSPECTOR",
        symbol = AppDestination.WebAudit.symbol,
        accent = Color(0xFFD27CFF), // purple
    )
    private val networkRecon = ToolPalette(
        route = AppDestination.NetworkRecon.route,
        code = "M14",
        title = "Network Recon",
        tagline = "NETWORK CONSOLE",
        symbol = AppDestination.NetworkRecon.symbol,
        accent = Color(0xFFFBBF24), // amber
    )
    private val apkIntelligence = ToolPalette(
        route = AppDestination.ApkIntelligence.route,
        code = "M15",
        title = "APK Intelligence",
        tagline = "PACKAGE INSPECTOR",
        symbol = AppDestination.ApkIntelligence.symbol,
        accent = Color(0xFF8FB4D9), // steel blue
    )
    private val trafficShield = ToolPalette(
        route = AppDestination.TrafficShield.route,
        code = "M17",
        title = "Traffic Shield",
        tagline = "NETWORK MONITOR · EXPERIMENTAL",
        symbol = AppDestination.TrafficShield.symbol,
        accent = Color(0xFFFB7185), // rose
    )
    private val vulnerabilityReport = ToolPalette(
        route = AppDestination.VulnerabilityReport.route,
        code = "M18",
        title = "Vulnerability Report",
        tagline = "RISK CENTER",
        symbol = AppDestination.VulnerabilityReport.symbol,
        accent = Color(0xFFF5C451), // gold
    )
    private val deviceAudit = ToolPalette(
        route = AppDestination.DeviceAudit.route,
        code = "M19",
        title = "Device Audit",
        tagline = "DEVICE POSTURE",
        symbol = AppDestination.DeviceAudit.symbol,
        accent = Color(0xFFFF9F5A), // orange
    )

    /** Every route that is rendered as a mini-app (full-screen, own toolbar, no bottom nav). */
    val all: List<ToolPalette> = listOf(
        intelligence,
        geoLab,
        portScanner,
        spamShield,
        hashChecker,
        webAudit,
        networkRecon,
        apkIntelligence,
        trafficShield,
        vulnerabilityReport,
        deviceAudit,
    )

    private val byRoute: Map<String, ToolPalette> = all.associateBy { it.route }

    fun forRoute(route: String?): ToolPalette? = if (route == null) null else byRoute[route]

    fun isToolRoute(route: String?): Boolean = forRoute(route) != null
}
