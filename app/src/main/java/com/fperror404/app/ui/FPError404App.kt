package com.fperror404.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fperror404.app.ui.apkintel.ApkIntelligenceRoute
import com.fperror404.app.ui.crash.CrashHubScreen
import com.fperror404.app.ui.design.MotionTokens
import com.fperror404.app.ui.design.ToolPalettes
import com.fperror404.app.ui.dashboard.DashboardHubScreen
import com.fperror404.app.ui.dashboard.HomeDashboardScreen
import com.fperror404.app.ui.deviceaudit.DeviceAuditRoute
import com.fperror404.app.ui.geolab.GeoLabRoute
import com.fperror404.app.ui.hashchecker.HashCheckerRoute
import com.fperror404.app.ui.intelligence.IpIntelligenceRoute
import com.fperror404.app.ui.navigation.AppDestination
import com.fperror404.app.ui.navigation.appDestinations
import com.fperror404.app.ui.networkrecon.NetworkReconRoute
import com.fperror404.app.ui.portscanner.PortScannerRoute
import com.fperror404.app.ui.prank.M13PrankEffectsOverlay
import com.fperror404.app.ui.prank.M13PrankScreen
import com.fperror404.app.ui.shell.SystemBarsEffect
import com.fperror404.app.ui.shell.ToolShell
import com.fperror404.app.ui.spamshield.SpamShieldRoute
import com.fperror404.app.ui.traffic.TrafficShieldRoute
import com.fperror404.app.ui.vulnreport.VulnerabilityReportRoute
import com.fperror404.app.ui.webaudit.WebAuditRoute

@Composable
fun FPError404App() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val selectedBottomRoute = when (currentRoute) {
        AppDestination.Home.route -> AppDestination.Home.route
        AppDestination.Crash.route -> AppDestination.Crash.route
        AppDestination.Info.route -> AppDestination.Info.route
        AppDestination.Rpc.route -> AppDestination.Rpc.route
        AppDestination.Tools.route,
        AppDestination.Intelligence.route,
        AppDestination.GeoLab.route,
        AppDestination.PortScanner.route,
        AppDestination.WaSpamShield.route,
        AppDestination.HashChecker.route,
        AppDestination.WebAudit.route,
        AppDestination.NetworkRecon.route,
        AppDestination.ApkIntelligence.route,
        AppDestination.TrafficShield.route,
        AppDestination.DeviceAudit.route,
        AppDestination.VulnerabilityReport.route -> AppDestination.Tools.route
        else -> AppDestination.Home.route
    }

    // Tools run as full-screen mini-apps: own toolbar, no primary bottom navigation.
    val inTool = ToolPalettes.isToolRoute(currentRoute)
    SystemBarsEffect(visible = inTool)

    val goBack: () -> Unit = remember(navController) {
        {
            if (!navController.popBackStack()) {
                navController.navigate(AppDestination.Home.route) { launchSingleTop = true }
            }
        }
    }

    // Back from a module returns to the screen that opened it; Back on a primary
    // tab is left to Android's normal activity behavior.
    BackHandler(enabled = currentRoute != null && currentRoute != AppDestination.Home.route &&
        currentRoute != AppDestination.Crash.route && currentRoute != AppDestination.Info.route &&
        currentRoute != AppDestination.Tools.route && currentRoute != AppDestination.Rpc.route
    ) {
        goBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            // MainActivity hides the system bars on primary tabs; ToolShell pads for them in tools.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                AnimatedVisibility(
                    visible = !inTool,
                    enter = expandVertically(tween(MotionTokens.BOTTOM_BAR_MS)) +
                        fadeIn(tween(MotionTokens.BOTTOM_BAR_MS)),
                    exit = shrinkVertically(tween(MotionTokens.BOTTOM_BAR_MS)) +
                        fadeOut(tween(MotionTokens.BOTTOM_BAR_MS)),
                ) {
                    SakuraBottomNavigation(
                        selectedRoute = selectedBottomRoute,
                        onSelect = { route ->
                            navController.navigate(route) {
                                popUpTo(navController.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = AppDestination.Home.route,
                modifier = Modifier.padding(innerPadding),
                enterTransition = { toolAwareEnter() },
                exitTransition = { toolAwareExit() },
                popEnterTransition = { toolAwarePopEnter() },
                popExitTransition = { toolAwarePopExit() },
            ) {
                composable(AppDestination.Home.route) {
                    HomeDashboardScreen(
                        onOpenTools = { navController.navigate(AppDestination.Tools.route) { launchSingleTop = true } },
                        onOpenNetworkRecon = { navController.navigate(AppDestination.NetworkRecon.route) { launchSingleTop = true } },
                        onOpenApkIntelligence = { navController.navigate(AppDestination.ApkIntelligence.route) { launchSingleTop = true } },
                        onOpenTrafficShield = { navController.navigate(AppDestination.TrafficShield.route) { launchSingleTop = true } },
                        onOpenVulnerabilityReport = { navController.navigate(AppDestination.VulnerabilityReport.route) { launchSingleTop = true } },
                    )
                }
                composable(AppDestination.Crash.route) {
                    CrashHubScreen()
                }
                composable(AppDestination.Info.route) {
                    InfoScreen()
                }
                composable(AppDestination.Tools.route) {
                    DashboardHubScreen(
                        onOpenIpIntelligence = { navController.navigate(AppDestination.Intelligence.route) { launchSingleTop = true } },
                        onOpenGeoLab = { navController.navigate(AppDestination.GeoLab.route) { launchSingleTop = true } },
                        onOpenDeviceAudit = { navController.navigate(AppDestination.DeviceAudit.route) { launchSingleTop = true } },
                        onOpenPortScanner = { navController.navigate(AppDestination.PortScanner.route) { launchSingleTop = true } },
                        onOpenWaSpamShield = { navController.navigate(AppDestination.WaSpamShield.route) { launchSingleTop = true } },
                        onOpenHashChecker = { navController.navigate(AppDestination.HashChecker.route) { launchSingleTop = true } },
                        onOpenWebAudit = { navController.navigate(AppDestination.WebAudit.route) { launchSingleTop = true } },
                        onOpenM13Prank = { navController.navigate(AppDestination.Rpc.route) { launchSingleTop = true } },
                        onOpenNetworkRecon = { navController.navigate(AppDestination.NetworkRecon.route) { launchSingleTop = true } },
                        onOpenApkIntelligence = { navController.navigate(AppDestination.ApkIntelligence.route) { launchSingleTop = true } },
                        onOpenTrafficShield = { navController.navigate(AppDestination.TrafficShield.route) { launchSingleTop = true } },
                        onOpenVulnerabilityReport = { navController.navigate(AppDestination.VulnerabilityReport.route) { launchSingleTop = true } },
                    )
                }
                composable(AppDestination.Rpc.route) {
                    // RPC remains its own page and keeps the existing M13 pairing flow.
                    M13PrankScreen()
                }
                composable(AppDestination.Intelligence.route) {
                    ToolHost(AppDestination.Intelligence.route, goBack) { IpIntelligenceRoute() }
                }
                composable(AppDestination.GeoLab.route) {
                    ToolHost(AppDestination.GeoLab.route, goBack) { GeoLabRoute() }
                }
                composable(AppDestination.DeviceAudit.route) {
                    ToolHost(AppDestination.DeviceAudit.route, goBack) { DeviceAuditRoute() }
                }
                composable(AppDestination.PortScanner.route) {
                    ToolHost(AppDestination.PortScanner.route, goBack) { PortScannerRoute() }
                }
                composable(AppDestination.WaSpamShield.route) {
                    ToolHost(AppDestination.WaSpamShield.route, goBack) { SpamShieldRoute() }
                }
                composable(AppDestination.HashChecker.route) {
                    ToolHost(AppDestination.HashChecker.route, goBack) { HashCheckerRoute() }
                }
                composable(AppDestination.WebAudit.route) {
                    ToolHost(AppDestination.WebAudit.route, goBack) { WebAuditRoute() }
                }
                composable(AppDestination.NetworkRecon.route) {
                    ToolHost(AppDestination.NetworkRecon.route, goBack) { NetworkReconRoute() }
                }
                composable(AppDestination.ApkIntelligence.route) {
                    ToolHost(AppDestination.ApkIntelligence.route, goBack) { ApkIntelligenceRoute() }
                }
                composable(AppDestination.TrafficShield.route) {
                    ToolHost(AppDestination.TrafficShield.route, goBack) { TrafficShieldRoute() }
                }
                composable(AppDestination.VulnerabilityReport.route) {
                    ToolHost(AppDestination.VulnerabilityReport.route, goBack) { VulnerabilityReportRoute() }
                }
            }
        }
        M13PrankEffectsOverlay()
    }
}

/** Wraps a tool in its mini-app shell (toolbar + accent). Routes without a palette render plain. */
@Composable
private fun ToolHost(route: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val palette = ToolPalettes.forRoute(route)
    if (palette == null) {
        content()
    } else {
        ToolShell(palette = palette, onBack = onBack, content = content)
    }
}

// Opening a tool: the tool slides in a short distance while fading in, the screen underneath
// fades out. Everything else (primary tab switches) is a quick cross-fade.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.toolAwareEnter(): EnterTransition =
    if (ToolPalettes.isToolRoute(targetState.destination.route)) {
        fadeIn(tween(MotionTokens.TOOL_ENTER_MS)) + slideInHorizontally(
            animationSpec = tween(MotionTokens.TOOL_ENTER_MS),
            initialOffsetX = { fullWidth -> fullWidth / MotionTokens.TOOL_SLIDE_DIVISOR },
        )
    } else {
        fadeIn(tween(MotionTokens.TAB_FADE_MS))
    }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.toolAwareExit(): ExitTransition =
    if (ToolPalettes.isToolRoute(targetState.destination.route)) {
        fadeOut(tween(MotionTokens.UNDERLAY_FADE_MS))
    } else {
        fadeOut(tween(MotionTokens.TAB_FADE_MS))
    }

// Closing a tool: the screen underneath fades back in, the tool slides out and fades.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.toolAwarePopEnter(): EnterTransition =
    fadeIn(tween(MotionTokens.TAB_FADE_MS))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.toolAwarePopExit(): ExitTransition =
    if (ToolPalettes.isToolRoute(initialState.destination.route)) {
        fadeOut(tween(MotionTokens.TOOL_EXIT_MS)) + slideOutHorizontally(
            animationSpec = tween(MotionTokens.TOOL_EXIT_MS),
            targetOffsetX = { fullWidth -> fullWidth / MotionTokens.TOOL_SLIDE_DIVISOR },
        )
    } else {
        fadeOut(tween(MotionTokens.TAB_FADE_MS))
    }

@Composable
private fun SakuraBottomNavigation(
    selectedRoute: String?,
    onSelect: (String) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color(0xFF0A0714),
        shadowElevation = 14.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF4B1D67).copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            appDestinations.forEach { destination ->
                val selected = selectedRoute == destination.route
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.13f else 1f,
                    animationSpec = tween(durationMillis = 220),
                    label = "bottom-nav-${destination.route}",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { onSelect(destination.route) }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 54.dp, height = 34.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (selected) Color(0xFF35134B) else Color.Transparent)
                            .border(
                                width = if (selected) 1.dp else 0.dp,
                                color = if (selected) Color(0xFFFF4FD8).copy(alpha = 0.48f) else Color.Transparent,
                                shape = RoundedCornerShape(15.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = destination.symbol,
                            modifier = Modifier.scale(iconScale),
                            color = if (selected) Color(0xFFFF64DD) else Color(0xFF9B8DAF),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = destination.label,
                        color = if (selected) Color(0xFFFF8BE8) else Color(0xFF9B8DAF),
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(width = if (selected) 30.dp else 8.dp, height = 2.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color(0xFFFF4FD8) else Color.Transparent),
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090614))
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("INFO", color = Color(0xFFFF65D9), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
        Text("Sakura Cyber Intelligence", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        InfoCard(
            title = "Application",
            value = "FP-ERROR404 · 1.4.1 · M18",
            detail = "Neon Pink Cyberpunk UI. Local-first security utilities for authorized devices and networks.",
        )
        InfoCard(
            title = "Execution model",
            value = "Permission-based",
            detail = "Modules use only the Android permissions needed for their features. Notification-based protection can inspect notifications only after the user grants Notification Access.",
        )
        InfoCard(
            title = "Crash & RPC",
            value = "Separate modules",
            detail = "Crash alerts require the recipient to install the app and explicitly accept a session. RPC retains its own pairing flow, controls, and stop mechanism.",
        )
        InfoCard(
            title = "Build pipeline",
            value = "GitHub Actions",
            detail = "CI runs unit tests, Android Lint, and debug/release APK validation. A successful CI run is still required before treating an APK as verified.",
        )
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun InfoCard(title: String, value: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color(0xFF171027),
        shape = RoundedCornerShape(17.dp),
    ) {
        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title.uppercase(), color = Color(0xFFB78AFF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Color(0xFFB9AEC9), fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}
