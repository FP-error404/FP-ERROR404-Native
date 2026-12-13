package com.fperror404.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fperror404.app.ui.navigation.AppDestination
import com.fperror404.app.ui.navigation.appDestinations
import com.fperror404.app.ui.intelligence.IpIntelligenceRoute
import com.fperror404.app.ui.dashboard.DashboardHubScreen
import com.fperror404.app.ui.geolab.GeoLabRoute
import com.fperror404.app.ui.portscanner.PortScannerRoute
import com.fperror404.app.ui.spamshield.SpamShieldRoute
import com.fperror404.app.ui.hashchecker.HashCheckerRoute
import com.fperror404.app.ui.webaudit.WebAuditRoute
import com.fperror404.app.ui.prank.M13PrankScreen
import com.fperror404.app.ui.prank.M13PrankEffectsOverlay

@Composable
fun FPError404App() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                appDestinations.forEach { destination ->
                    NavigationBarItem(
                        selected = currentDestination
                            ?.hierarchy
                            ?.any { it.route == destination.route } == true,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.startDestinationId) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Text(
                                text = destination.symbol,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        label = { Text(destination.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.Overview.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(AppDestination.Overview.route) {
                DashboardHubScreen(
                    onOpenIpIntelligence = {
                        navController.navigate(AppDestination.Intelligence.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenGeoLab = {
                        navController.navigate(AppDestination.GeoLab.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenPortScanner = {
                        navController.navigate(AppDestination.PortScanner.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenWaSpamShield = {
                        navController.navigate(AppDestination.WaSpamShield.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenHashChecker = {
                        navController.navigate(AppDestination.HashChecker.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenWebAudit = {
                        navController.navigate(AppDestination.WebAudit.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenM13Prank = {
                        navController.navigate(AppDestination.M13Prank.route) {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(AppDestination.Intelligence.route) {
                IpIntelligenceRoute()
            }
            composable(AppDestination.GeoLab.route) {
                GeoLabRoute(onBack = { navController.popBackStack() })
            }
            composable(AppDestination.PortScanner.route) {
                PortScannerRoute()
            }
            composable(AppDestination.WaSpamShield.route) {
                SpamShieldRoute(onBack = { navController.popBackStack() })
            }
            composable(AppDestination.HashChecker.route) {
                HashCheckerRoute()
            }
            composable(AppDestination.WebAudit.route) {
                WebAuditRoute()
            }
            composable(AppDestination.M13Prank.route) {
                M13PrankScreen()
            }
            composable(AppDestination.Settings.route) {
                SettingsScreen()
            }
        }
        }
        M13PrankEffectsOverlay()
    }
}

@Composable
private fun SettingsScreen() {
    ScreenContainer(
        title = "Settings",
        subtitle = "NEON PINK CYBERPUNK",
    ) {
        StatusCard(
            title = "Version",
            value = "1.3.0 · M13",
            detail = "Neon Pink Cyberpunk theme, IP Intelligence, Geo Lab, TCP Port Scanner, WA Spam Shield, SHA-256 File Integrity Checker, Website Audit, and Remote Prank Controller.",
        )
        StatusCard(
            title = "Execution Mode",
            value = "LOCAL-FIRST · FOREGROUND LOCATION",
            detail = "Geo Lab uses foreground-only location. WA Spam Shield filters WhatsApp notifications locally after explicit notification access is enabled.",
        )
        StatusCard(
            title = "Build Pipeline",
            value = "GITHUB ACTIONS",
            detail = "Debug APK is generated by the cloud CI workflow.",
        )
    }
}

@Composable
private fun ScreenContainer(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        content()
    }
}

@Composable
private fun StatusCard(
    title: String,
    value: String,
    detail: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
