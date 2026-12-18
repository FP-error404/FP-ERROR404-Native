package com.fperror404.app.ui.dashboard

import com.fperror404.app.traffic.TrafficShieldRuntimeState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fperror404.app.R

private val Night = Color(0xFF090614)
private val Panel = Color(0xFF160E29)
private val Pink = Color(0xFFFF4FD8)
private val Violet = Color(0xFFB66BFF)
private val Cyan = Color(0xFF4CEBFF)
private val Online = Color(0xFF55E8B5)

private enum class ModuleGlyph(val symbol: String) {
    Network("⌘"),
    Port("◎"),
    Shield("◈"),
    FileHash("#"),
    Web("⌁"),
    Geo("⌖"),
    Prank("✧"),
    Recon("◇"),
    Apk("⬡"),
    Traffic("≈"),
    VulnReport("▦"),
}

/** Immutable UI contract consumed by the skippable LazyVerticalGrid item. */
@Immutable
private data class ModuleItem(
    val id: String,
    val title: String,
    val code: String,
    val description: String,
    val glyph: ModuleGlyph,
    val accent: Color,
    val wide: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun DashboardHubScreen(
    onOpenIpIntelligence: () -> Unit,
    onOpenGeoLab: () -> Unit,
    onOpenDeviceAudit: () -> Unit,
    onOpenPortScanner: () -> Unit,
    onOpenWaSpamShield: () -> Unit,
    onOpenHashChecker: () -> Unit,
    onOpenWebAudit: () -> Unit,
    onOpenM13Prank: () -> Unit,
    onOpenNetworkRecon: () -> Unit,
    onOpenApkIntelligence: () -> Unit,
    onOpenTrafficShield: () -> Unit,
    onOpenVulnerabilityReport: () -> Unit,
) {
    val gridState = rememberLazyGridState()

    // Each group is memoized against its navigation callbacks so module records remain stable.
    val primaryModules = remember(
        onOpenIpIntelligence,
        onOpenPortScanner,
        onOpenWaSpamShield,
        onOpenHashChecker,
        onOpenWebAudit,
    ) {
        listOf(
            ModuleItem(
                id = "ip-intelligence",
                title = "IP Intelligence",
                code = "M04.2 · AVAILABLE",
                description = "Inspect IP address, country, city, ISP, and timezone.",
                glyph = ModuleGlyph.Network,
                accent = Violet,
                onClick = onOpenIpIntelligence,
            ),
            ModuleItem(
                id = "port-scanner",
                title = "Port Scanner",
                code = "M08 · AVAILABLE",
                description = "Check common TCP ports on a host you are authorized to assess.",
                glyph = ModuleGlyph.Port,
                accent = Cyan,
                onClick = onOpenPortScanner,
            ),
            ModuleItem(
                id = "wa-spam-shield",
                title = "WA Spam Shield",
                code = "M10.1 · AVAILABLE",
                description = "Screen suspicious WhatsApp notification bursts locally.",
                glyph = ModuleGlyph.Shield,
                accent = Pink,
                onClick = onOpenWaSpamShield,
            ),
            ModuleItem(
                id = "hash-file-integrity",
                title = "Hash & File Integrity",
                code = "M11 · AVAILABLE",
                description = "Generate SHA-256 fingerprints and verify file integrity.",
                glyph = ModuleGlyph.FileHash,
                accent = Cyan,
                onClick = onOpenHashChecker,
            ),
            ModuleItem(
                id = "website-audit",
                title = "Website Audit",
                code = "M12 · AVAILABLE",
                description = "Review HTTPS and key browser security headers for a website you own or are authorized to assess.",
                glyph = ModuleGlyph.Web,
                accent = Violet,
                wide = true,
                onClick = onOpenWebAudit,
            ),
        )
    }
    val vulnerabilityModule = remember(onOpenVulnerabilityReport) {
        listOf(
            ModuleItem(
                id = "vulnerability-report",
                title = "Vulnerability Report",
                code = "M18 · AVAILABLE",
                description = "Aggregated, risk-scored findings from every scanner module.",
                glyph = ModuleGlyph.VulnReport,
                accent = Pink,
                wide = true,
                onClick = onOpenVulnerabilityReport,
            ),
        )
    }
    val expansionModules = remember(
        onOpenNetworkRecon,
        onOpenApkIntelligence,
        onOpenTrafficShield,
    ) {
        listOf(
            ModuleItem(
                id = "network-recon",
                title = "Network Recon",
                code = "M14 · AVAILABLE",
                description = "Map devices and open ports on your own local network.",
                glyph = ModuleGlyph.Recon,
                accent = Cyan,
                onClick = onOpenNetworkRecon,
            ),
            ModuleItem(
                id = "apk-intelligence",
                title = "APK Intelligence",
                code = "M15 · AVAILABLE",
                description = "Inspect an installed app's permissions and exported components.",
                glyph = ModuleGlyph.Apk,
                accent = Violet,
                onClick = onOpenApkIntelligence,
            ),
            ModuleItem(
                id = "traffic-shield",
                title = "Traffic Shield",
                code = "M17 · EXPERIMENTAL",
                description = "DNS-only local VPN that blocks known ad/tracking domains. Not yet verified on a real device.",
                glyph = ModuleGlyph.Traffic,
                accent = Pink,
                wide = true,
                onClick = onOpenTrafficShield,
            ),
        )
    }
    val utilityModules = remember(onOpenGeoLab, onOpenDeviceAudit, onOpenM13Prank) {
        listOf(
            ModuleItem(
                id = "geo-lab",
                title = "Geo Lab",
                code = "M06 · AVAILABLE",
                description = "Consent-based device location and local history.",
                glyph = ModuleGlyph.Geo,
                accent = Cyan,
                onClick = onOpenGeoLab,
            ),
            ModuleItem(
                id = "device-audit",
                title = "Device Audit",
                code = "M19 · AVAILABLE",
                description = "Real device posture checks with evidence: screen lock, patch, debugging, accessibility, VPN.",
                glyph = ModuleGlyph.Geo,
                accent = Cyan,
                onClick = onOpenDeviceAudit,
            ),
            ModuleItem(
                id = "remote-prank-controller",
                title = "Remote Prank Controller (RPC)",
                code = "RPC · CONSENT-BASED",
                description = "Separate local Wi-Fi pairing session with recipient-side stop control.",
                glyph = ModuleGlyph.Prank,
                accent = Pink,
                onClick = onOpenM13Prank,
            ),
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(Night)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            item(
                key = "dashboard-header",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "dashboard-header",
            ) {
                DashboardHeader()
            }
            item(
                key = "dashboard-hero",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "dashboard-hero",
            ) {
                DashboardHero()
            }
            item(
                key = "module-hub-heading",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section-heading",
            ) {
                SectionHeading(
                    title = "MODULE HUB",
                    subtitle = "Advanced security tools · pilih modul untuk mulai",
                    trailing = "11 MODULES",
                )
            }
            items(
                items = primaryModules,
                key = { it.id },
                span = { if (it.wide) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { if (it.wide) "module-wide" else "module-standard" },
            ) { module ->
                ModuleCard(item = module, modifier = Modifier.fillMaxWidth())
            }
            item(
                key = "quick-stats",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "quick-stats",
            ) {
                QuickStatsCard()
            }
            items(
                items = vulnerabilityModule,
                key = { it.id },
                span = { GridItemSpan(maxLineSpan) },
                contentType = { "module-wide" },
            ) { module ->
                ModuleCard(item = module, modifier = Modifier.fillMaxWidth())
            }
            item(
                key = "recon-expansion-heading",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section-heading",
            ) {
                SectionHeading(
                    title = "RECON & EXPANSION",
                    subtitle = "Newer modules · still maturing",
                )
            }
            items(
                items = expansionModules,
                key = { it.id },
                span = { if (it.wide) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { if (it.wide) "module-wide" else "module-standard" },
            ) { module ->
                ModuleCard(item = module, modifier = Modifier.fillMaxWidth())
            }
            item(
                key = "more-tools-heading",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "section-heading",
            ) {
                SectionHeading(
                    title = "MORE TOOLS",
                    subtitle = "Local utilities and controlled demos",
                )
            }
            items(
                items = utilityModules,
                key = { it.id },
                contentType = { "module-standard" },
            ) { module ->
                ModuleCard(item = module, modifier = Modifier.fillMaxWidth())
            }
            item(
                key = "dashboard-footer",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "dashboard-footer",
            ) {
                Text(
                    text = "LOCAL-FIRST PLATFORM  ·  MODULE STATUS IS SHOWN HONESTLY",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 8.dp),
                    color = Color(0xFF9D8FB4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.65.sp,
                )
            }
        }

        // Drawing is isolated in its own Canvas; animation is suspended during grid motion.
        SakuraParticleEffect(
            modifier = Modifier.fillMaxSize(),
            isPaused = gridState.isScrollInProgress,
        )
    }
}

@Composable
private fun DashboardHeader() {
    val reduceMotion = com.fperror404.app.ui.design.rememberReduceMotion()
    val pulse = rememberInfiniteTransition(label = "sakura-dashboard-status")
    val statusScale by pulse.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_250),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sakura-status-pulse",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.sakura_logo),
            contentDescription = "FP-ERROR404 Sakura logo",
            modifier = Modifier.size(40.dp),
            contentScale = ContentScale.Fit,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "FP-ERROR404",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "SAKURA CYBER INTELLIGENCE M14+",
                color = Pink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.45.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xFF211436),
            border = androidx.compose.foundation.BorderStroke(1.dp, Violet.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .scale(if (reduceMotion) 1f else statusScale)
                        .clip(CircleShape)
                        .background(Online),
                )
                Text(
                    text = "HUB READY",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .border(1.5.dp, Pink.copy(alpha = 0.9f), CircleShape)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(Panel),
            )
            Image(
                painter = painterResource(id = R.drawable.sakura_avatar),
                contentDescription = "Sakura anime avatar",
                modifier = Modifier
                    .size(39.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun DashboardHero() {
    val heroMotion = rememberInfiniteTransition(label = "sakura-hero-motion")
    val heroZoom by heroMotion.animateFloat(
        initialValue = 1f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_200),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sakura-hero-zoom",
    )
    val heroGlow by heroMotion.animateFloat(
        initialValue = 0.52f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sakura-hero-glow",
    )
    val heroHorizontalOverlay = remember {
        Brush.horizontalGradient(
            0f to Color.Transparent,
            0.38f to Color(0x16080514),
            0.58f to Color(0x9A090614),
            1f to Color(0xE8090614),
        )
    }
    val heroVerticalOverlay = remember {
        Brush.verticalGradient(
            0f to Color(0x08090614),
            0.58f to Color.Transparent,
            1f to Color(0xAA090614),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(248.dp)
            .clip(RoundedCornerShape(25.dp))
            .border(1.2.dp, Pink.copy(alpha = heroGlow), RoundedCornerShape(25.dp)),
    ) {
        Image(
            painter = painterResource(id = R.drawable.sakura_cyber_hero),
            contentDescription = "Pink-haired Sakura anime guardian in a moonlit Japanese garden with a pagoda castle",
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = -heroZoom
                    scaleY = heroZoom
                },
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(heroHorizontalOverlay),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(heroVerticalOverlay),
        )
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.57f)
                .padding(end = 14.dp, start = 4.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = "SAKURA INTELLIGENCE PLATFORM",
                color = Cyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.75.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Welcome Back, Master!",
                color = Color.White,
                fontSize = 19.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = "Explore the tools and secure your digital world.",
                color = Color(0xFFE0D6F1),
                fontSize = 10.sp,
                lineHeight = 14.sp,
            )
            Spacer(modifier = Modifier.height(1.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xB8140B27))
                    .border(1.dp, Violet.copy(alpha = 0.85f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text = "✦", color = Pink, fontSize = 12.sp)
                Text(
                    text = "FP-ERROR404  ·  COMMAND CENTER M14+",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectionHeading(
    title: String,
    subtitle: String,
    trailing: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.25.sp,
            )
            Text(text = subtitle, color = Color(0xFFB8A9CC), fontSize = 10.sp)
        }
        if (trailing != null) {
            Text(
                text = trailing,
                color = Pink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

@Composable
private fun ModuleCard(
    item: ModuleItem,
    modifier: Modifier = Modifier,
) {
    val (statusLabel, statusColor) = moduleStatus(item.id)
    val cardShape = remember { RoundedCornerShape(19.dp) }
    val borderBrush = remember(item.accent) {
        Brush.linearGradient(
            colors = listOf(
                item.accent.copy(alpha = 0.92f),
                item.accent.copy(alpha = 0.38f),
                Pink.copy(alpha = 0.72f),
            ),
        )
    }
    val backgroundBrush = remember(item.accent) {
        Brush.linearGradient(
            colors = listOf(
                lerp(Panel, item.accent, 0.18f),
                Color(0xFF160E29),
                Color(0xFF0C091A),
            ),
        )
    }
    val rememberedClick = remember(item.onClick) { { item.onClick() } }

    Card(
        modifier = modifier
            .height(if (item.wide) 128.dp else 168.dp)
            .drawWithCache {
                val strokeWidth = 1.dp.toPx()
                val cornerRadius = 19.dp.toPx()
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(
                        brush = borderBrush,
                        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                        size = Size(size.width - strokeWidth, size.height - strokeWidth),
                        cornerRadius = CornerRadius(cornerRadius),
                        style = Stroke(width = strokeWidth),
                    )
                }
            }
            .clickable(role = Role.Button, onClick = rememberedClick),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundBrush),
        ) {
            if (item.wide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    ModuleIcon(glyph = item.glyph, accent = item.accent, size = 42)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = item.code,
                            color = item.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.description,
                            color = Color(0xFFC9BED9),
                            fontSize = 11.sp,
                            lineHeight = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "↗",
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(item.accent.copy(alpha = 0.18f))
                            .border(1.dp, item.accent.copy(alpha = 0.8f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        color = item.accent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ModuleIcon(glyph = item.glyph, accent = item.accent, size = 37)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusColor),
                            )
                            Text(
                                text = statusLabel,
                                color = statusColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Text(
                        text = item.code,
                        color = item.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.25.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp,
                    )
                    Text(
                        text = item.description,
                        color = Color(0xFFC9BED9),
                        fontSize = 11.sp,
                        lineHeight = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "ENTER MODULE  ↗",
                        modifier = Modifier.align(Alignment.End),
                        color = item.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.25.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleIcon(
    glyph: ModuleGlyph,
    accent: Color,
    size: Int,
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.17f))
            .border(1.dp, accent.copy(alpha = 0.82f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph.symbol,
            color = accent,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun QuickStatsCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF170E2A),
        border = androidx.compose.foundation.BorderStroke(1.dp, Pink.copy(alpha = 0.82f)),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF28113E), Color(0xFF130B24), Color(0xFF0C0A1A)),
                    ),
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "QUICK STATS",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "Platform overview · configured modules",
                    color = Color(0xFFC5B6D8),
                    fontSize = 10.sp,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatItem(value = "11", label = "MODULES", color = Pink, icon = "✦")
                StatDivider()
                StatItem(value = "05", label = "SECURITY", color = Cyan, icon = "⌑")
                StatDivider()
                StatItem(value = "LOCAL", label = "FIRST", color = Violet, icon = "⌂")
                StatDivider()
                StatItem(value = "M14+", label = "EDITION", color = Color(0xFFFFC46B), icon = "✧")
            }
        }
    }
}

@Composable
private fun StatDivider() {
    Box(
        modifier = Modifier
            .size(width = 1.dp, height = 42.dp)
            .background(Violet.copy(alpha = 0.42f)),
    )
}

@Composable
private fun StatItem(
    value: String,
    label: String,
    color: Color,
    icon: String,
) {
    Column(
        modifier = Modifier.padding(horizontal = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(text = icon, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(text = value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Text(text = label, color = Color(0xFFCFC2E0), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

/** Status read from the device, not a fixed "ONLINE" label. */
@Composable
private fun moduleStatus(id: String): Pair<String, Color> {
    val context = LocalContext.current
    val vpnRunning = TrafficShieldRuntimeState.isRunning.collectAsState().value
    val waiting = Color(0xFFFFC857)
    val container = (context.applicationContext as com.fperror404.app.FPError404Application).container
    val dbHealthy = container.databaseHealthy.collectAsState().value
    return when (id) {
        // READY hanya bila database benar-benar terbuka dan lolos quick_check.
        "ip-intelligence", "port-scanner", "website-audit", "vulnerability-report",
        "network-recon", "apk-intelligence",
        -> when (dbHealthy) {
            true -> "READY" to Online
            false -> "DB ERROR" to Color(0xFFFF5C7A)
            null -> "CHECKING" to Color(0xFFB0A8C0)
        }
        "traffic-shield" -> if (vpnRunning) "RUNNING" to Online else "STOPPED" to waiting
        "wa-spam-shield" -> {
            val listeners = android.provider.Settings.Secure
                .getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            if (context.packageName + "/" in listeners) "READY" to Online else "NEEDS ACCESS" to waiting
        }
        "geo-lab" -> if (
            context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) "READY" to Online else "NEEDS ACCESS" to waiting
        "device-audit" -> "ON DEMAND" to Online
        // Belum ada pemeriksaan untuk modul ini, jadi jangan diklaim siap.
        else -> "UNCHECKED" to Color(0xFFB0A8C0)
    }
}
