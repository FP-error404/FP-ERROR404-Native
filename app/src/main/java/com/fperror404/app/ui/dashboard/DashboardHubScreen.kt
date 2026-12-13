package com.fperror404.app.ui.dashboard

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fperror404.app.R
import com.fperror404.app.ui.theme.Secondary

private enum class ModuleGlyph {
    Network,
    Geo,
    Shield,
    FileHash,
    Web,
}

@Composable
fun DashboardHubScreen(
    onOpenIpIntelligence: () -> Unit,
    onOpenGeoLab: () -> Unit,
    onOpenPortScanner: () -> Unit,
    onOpenWaSpamShield: () -> Unit,
    onOpenHashChecker: () -> Unit,
    onOpenWebAudit: () -> Unit,
    onOpenM13Prank: () -> Unit,
) {
    var selectedTabIndex by remember { mutableStateOf(0) }
    val pulse = rememberInfiniteTransition(label = "dashboard-status-pulse")
    val statusScale by pulse.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_450),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dashboard-status-scale",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Decorative layer stays behind all interactive dashboard content.
        SakuraParticleEffect(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            DashboardHeader(statusScale = statusScale)
            DashboardHero()

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "MODULE HUB",
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (selectedTabIndex == 0) {
                        "Defensive tools and intelligence modules"
                    } else {
                        "Fun experiences and local simulations"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = Color(0xFF151020),
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = Color(0xFF77717F),
                    text = {
                        Text(
                            text = "CYBER OPS",
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                        )
                    },
                )
                Tab(
                    selected = selectedTabIndex == 1,
                    onClick = { selectedTabIndex = 1 },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = Color(0xFF77717F),
                    text = {
                        Text(
                            text = "PRANK LAB",
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                        )
                    },
                )
            }

            if (selectedTabIndex == 0) {
                ModuleCard(
                    title = "IP Intelligence",
                    eyebrow = "M04.2 · AVAILABLE",
                    description = "Validate IP addresses and inspect country, city, ISP, and timezone metadata.",
                    glyph = ModuleGlyph.Network,
                    accent = MaterialTheme.colorScheme.primary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenIpIntelligence,
                )
                ModuleCard(
                    title = "Port Scanner",
                    eyebrow = "M08 · AVAILABLE",
                    description = "Check five common TCP ports on an authorized host.",
                    glyph = ModuleGlyph.Shield,
                    accent = MaterialTheme.colorScheme.tertiary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenPortScanner,
                )
                ModuleCard(
                    title = "WA Spam Shield",
                    eyebrow = "M10.1 · AVAILABLE",
                    description = "Screens oversized, burst, and Zalgo-like WhatsApp notifications locally.",
                    glyph = ModuleGlyph.Shield,
                    accent = MaterialTheme.colorScheme.primary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenWaSpamShield,
                )
                ModuleCard(
                    title = "Hash & File Integrity",
                    eyebrow = "M11 · AVAILABLE",
                    description = "Generate local SHA-256 fingerprints for files and verify file integrity.",
                    glyph = ModuleGlyph.FileHash,
                    accent = MaterialTheme.colorScheme.secondary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenHashChecker,
                )
                ModuleCard(
                    title = "Website Audit",
                    eyebrow = "M12 · AVAILABLE",
                    description = "Review HTTPS and key browser security headers for an authorized website.",
                    glyph = ModuleGlyph.Web,
                    accent = MaterialTheme.colorScheme.tertiary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenWebAudit,
                )
            } else {
                ModuleCard(
                    title = "Geo Lab",
                    eyebrow = "M06 · AVAILABLE",
                    description = "Consent-based device location capture and local history.",
                    glyph = ModuleGlyph.Geo,
                    accent = MaterialTheme.colorScheme.primary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenGeoLab,
                )
                ModuleCard(
                    title = "M13 Remote Prank Controller",
                    eyebrow = "M13 · LOCAL WI-FI DEMO",
                    description = "Consent-based local prank demo with pairing token, heartbeat timeout, and target-side PANIC STOP.",
                    glyph = ModuleGlyph.Shield,
                    accent = MaterialTheme.colorScheme.primary,
                    badge = "OPEN MODULE",
                    available = true,
                    featured = true,
                    onClick = onOpenM13Prank,
                )
            }

            Text(
                text = "LOCAL-FIRST PLATFORM  ·  MODULE STATUS IS SHOWN HONESTLY",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.45.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun DashboardHeader(statusScale: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.sakura_logo),
                contentDescription = "Neon cyberpunk flower logo",
                modifier = Modifier.size(42.dp),
                contentScale = ContentScale.Fit,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "FP-ERROR404",
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.7).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "SECURITY INTELLIGENCE PLATFORM",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .scale(statusScale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Text(
                text = "HUB ONLINE",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun DashboardHero() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(122.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.sakura_banner),
                contentDescription = "Neon cyberpunk cherry blossom banner",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0x66FF10F0),
                                Color(0x4400FFFF),
                                Color(0x990B0914),
                            ),
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(
                text = "NEON PINK CYBERPUNK  /  COMMAND CENTER M13",
                color = Secondary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.0.sp,
            )
            Text(
                text = "Your intelligence,\none workspace.",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                lineHeight = 31.sp,
            )
            Text(
                text = "Pick a module. Inspect, verify, and protect your local environment.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ModuleCard(
    modifier: Modifier = Modifier,
    title: String,
    eyebrow: String,
    description: String,
    glyph: ModuleGlyph,
    accent: Color,
    badge: String,
    available: Boolean,
    featured: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .then(
                if (available) Modifier.clickable(
                    role = Role.Button,
                    onClick = onClick,
                ) else Modifier,
            ),
        shape = RoundedCornerShape(21.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = accent.copy(alpha = if (available) 0.68f else 0.32f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (available) 5.dp else 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(if (featured) 17.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (featured) 12.dp else 9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                ModuleIcon(
                    glyph = glyph,
                    accent = accent,
                    size = if (featured) 54.dp else 44.dp,
                )
                StatusBadge(
                    text = badge,
                    accent = accent,
                    available = available,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = eyebrow,
                    color = accent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.55.sp,
                )
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = if (featured) MaterialTheme.typography.titleLarge
                    else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 18.sp,
                    maxLines = if (featured) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (available) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ENTER MODULE  ↗",
                        color = accent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    accent: Color,
    available: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = if (available) 0.16f else 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.25.sp,
        )
    }
}

@Composable
private fun ModuleIcon(
    glyph: ModuleGlyph,
    accent: Color,
    size: androidx.compose.ui.unit.Dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(17.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.08f)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * 0.56f)) {
            val canvasSize = this.size
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            when (glyph) {
                ModuleGlyph.Network -> {
                    val a = androidx.compose.ui.geometry.Offset(canvasSize.width * 0.22f, canvasSize.height * 0.28f)
                    val b = androidx.compose.ui.geometry.Offset(canvasSize.width * 0.76f, canvasSize.height * 0.24f)
                    val c = androidx.compose.ui.geometry.Offset(canvasSize.width * 0.50f, canvasSize.height * 0.75f)
                    drawLine(accent, a, b, strokeWidth = stroke.width)
                    drawLine(accent, a, c, strokeWidth = stroke.width)
                    drawLine(accent, b, c, strokeWidth = stroke.width)
                    drawCircle(accent, radius = canvasSize.minDimension * 0.10f, center = a)
                    drawCircle(accent, radius = canvasSize.minDimension * 0.10f, center = b)
                    drawCircle(accent, radius = canvasSize.minDimension * 0.10f, center = c)
                }
                ModuleGlyph.Geo -> {
                    val pin = Path().apply {
                        moveTo(canvasSize.width * 0.50f, canvasSize.height * 0.88f)
                        cubicTo(
                            canvasSize.width * 0.40f, canvasSize.height * 0.70f,
                            canvasSize.width * 0.17f, canvasSize.height * 0.48f,
                            canvasSize.width * 0.17f, canvasSize.height * 0.34f,
                        )
                        cubicTo(
                            canvasSize.width * 0.17f, canvasSize.height * 0.12f,
                            canvasSize.width * 0.83f, canvasSize.height * 0.12f,
                            canvasSize.width * 0.83f, canvasSize.height * 0.34f,
                        )
                        cubicTo(
                            canvasSize.width * 0.83f, canvasSize.height * 0.48f,
                            canvasSize.width * 0.60f, canvasSize.height * 0.70f,
                            canvasSize.width * 0.50f, canvasSize.height * 0.88f,
                        )
                        close()
                    }
                    drawPath(pin, accent, style = stroke)
                    drawCircle(
                        color = accent,
                        radius = canvasSize.minDimension * 0.10f,
                        center = androidx.compose.ui.geometry.Offset(canvasSize.width * 0.50f, canvasSize.height * 0.35f),
                        style = stroke,
                    )
                }
                ModuleGlyph.Shield -> {
                    val shield = Path().apply {
                        moveTo(canvasSize.width * 0.50f, canvasSize.height * 0.08f)
                        lineTo(canvasSize.width * 0.84f, canvasSize.height * 0.22f)
                        lineTo(canvasSize.width * 0.79f, canvasSize.height * 0.62f)
                        quadraticTo(
                            canvasSize.width * 0.70f, canvasSize.height * 0.82f,
                            canvasSize.width * 0.50f, canvasSize.height * 0.92f,
                        )
                        quadraticTo(
                            canvasSize.width * 0.30f, canvasSize.height * 0.82f,
                            canvasSize.width * 0.21f, canvasSize.height * 0.62f,
                        )
                        lineTo(canvasSize.width * 0.16f, canvasSize.height * 0.22f)
                        close()
                    }
                    drawPath(shield, accent, style = stroke)
                    drawLine(
                        accent,
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.36f, canvasSize.height * 0.50f),
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.64f, canvasSize.height * 0.50f),
                        strokeWidth = stroke.width,
                    )
                    drawLine(
                        accent,
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.50f, canvasSize.height * 0.36f),
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.50f, canvasSize.height * 0.64f),
                        strokeWidth = stroke.width,
                    )
                }
                ModuleGlyph.FileHash -> {
                    val document = Path().apply {
                        moveTo(canvasSize.width * 0.24f, canvasSize.height * 0.10f)
                        lineTo(canvasSize.width * 0.62f, canvasSize.height * 0.10f)
                        lineTo(canvasSize.width * 0.78f, canvasSize.height * 0.27f)
                        lineTo(canvasSize.width * 0.78f, canvasSize.height * 0.90f)
                        lineTo(canvasSize.width * 0.24f, canvasSize.height * 0.90f)
                        close()
                    }
                    drawPath(document, accent, style = stroke)
                    drawLine(
                        accent,
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.62f, canvasSize.height * 0.10f),
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.62f, canvasSize.height * 0.28f),
                        strokeWidth = stroke.width,
                    )
                    drawLine(
                        accent,
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.62f, canvasSize.height * 0.28f),
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.78f, canvasSize.height * 0.28f),
                        strokeWidth = stroke.width,
                    )
                    drawLine(
                        accent,
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.35f, canvasSize.height * 0.52f),
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.67f, canvasSize.height * 0.52f),
                        strokeWidth = stroke.width,
                    )
                    drawLine(
                        accent,
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.35f, canvasSize.height * 0.68f),
                        androidx.compose.ui.geometry.Offset(canvasSize.width * 0.67f, canvasSize.height * 0.68f),
                        strokeWidth = stroke.width,
                    )
                }
                ModuleGlyph.Web -> {
                    drawCircle(
                        color = accent,
                        radius = canvasSize.minDimension * 0.40f,
                        style = stroke,
                    )
                    drawOval(
                        color = accent,
                        topLeft = androidx.compose.ui.geometry.Offset(
                            canvasSize.width * 0.32f,
                            canvasSize.height * 0.10f,
                        ),
                        size = androidx.compose.ui.geometry.Size(
                            canvasSize.width * 0.36f,
                            canvasSize.height * 0.80f,
                        ),
                        style = stroke,
                    )
                    drawLine(
                        color = accent,
                        start = androidx.compose.ui.geometry.Offset(
                            canvasSize.width * 0.10f,
                            canvasSize.height * 0.50f,
                        ),
                        end = androidx.compose.ui.geometry.Offset(
                            canvasSize.width * 0.90f,
                            canvasSize.height * 0.50f,
                        ),
                        strokeWidth = stroke.width,
                    )
                }
            }
        }
    }
}
