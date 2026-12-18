package com.fperror404.app.ui.webaudit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fperror404.app.ui.design.ExpandableSection
import com.fperror404.app.ui.design.ScoreRing
import com.fperror404.app.ui.design.ToolEmptyState
import com.fperror404.app.ui.design.ToolStatusStrip
import com.fperror404.app.ui.design.ToolTab
import com.fperror404.app.ui.design.ToolTabBar

private val AuditGreen = Color(0xFF39E98B)
private val AuditAmber = Color(0xFFFFC857)
private val AuditRed = Color(0xFFFF5A78)
private val AuditPink = Color(0xFFFF65D9)
private val AuditBlue = Color(0xFF67B7FF)

/**
 * Sections of the Website Audit mini-app. SCAN is the form and run state; every other tab reads
 * the finished report. [category] is the check category a tab covers, used for its issue badge.
 */
private enum class AuditTab(val label: String, val category: String?) {
    SCAN("Scan", null),
    OVERVIEW("Overview", null),
    TLS("TLS", "TLS"),
    DNS("DNS", "DNS & Email"),
    HEADERS("Headers", "Headers"),
    COOKIES("Cookies", "Cookies"),
}

/** Number of failed or needs-review checks in a tab's category; null when there is nothing to flag. */
private fun issueBadge(report: WebAuditReport?, tab: AuditTab): String? {
    val category = tab.category ?: return null
    val count = report?.checks.orEmpty().count {
        it.category == category && (it.status == WebCheckStatus.FAIL || it.status == WebCheckStatus.WARNING)
    }
    return if (count > 0) count.toString() else null
}

@Composable
fun WebAuditScreen(
    state: WebAuditUiState,
    onTargetChanged: (String) -> Unit,
    onAuthorizationChanged: (Boolean) -> Unit,
    onLabModeChanged: (Boolean) -> Unit,
    onAudit: () -> Unit,
    onCancel: () -> Unit,
    onRetrySave: () -> Unit,
) {
    var selectedName by rememberSaveable { mutableStateOf(AuditTab.SCAN.name) }
    val selectedTab = AuditTab.entries.firstOrNull { it.name == selectedName } ?: AuditTab.SCAN
    val report = state.report
    val stateHolder = rememberSaveableStateHolder()
    val clipboard = LocalClipboardManager.current

    // Open the result once, at the moment an audit that was running finishes with a report.
    // Re-entering the screen or rotating the phone never forces a tab.
    var wasAuditing by remember { mutableStateOf(state.isAuditing) }
    LaunchedEffect(state.isAuditing) {
        if (wasAuditing && !state.isAuditing && state.report != null) {
            selectedName = AuditTab.OVERVIEW.name
        }
        wasAuditing = state.isAuditing
    }

    val tabs = remember(report) {
        AuditTab.entries.map { ToolTab(key = it.name, label = it.label, badge = issueBadge(report, it)) }
    }
    val goToScan = { selectedName = AuditTab.SCAN.name }

    Column(modifier = Modifier.fillMaxSize()) {
        AuditStatusStrip(state)
        ToolTabBar(tabs = tabs, selectedKey = selectedTab.name, onSelect = { selectedName = it })
        // Outside the tab bodies on purpose: the app jumps to Overview when an audit finishes, so a
        // failed save (with its retry) must be visible there too, not only on the Scan tab.
        if (report != null && state.saveStatus == WebAuditSaveStatus.FAILED) {
            SaveStatusCard(
                state = state,
                onRetrySave = onRetrySave,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // Keeps each tab's scroll position and one-shot animation flags while another tab is open.
        stateHolder.SaveableStateProvider(selectedTab.name) {
            when (selectedTab) {
                AuditTab.SCAN -> AuditList {
                    item(key = "audit-form", contentType = "form") {
                        AuditForm(
                            state = state,
                            onTargetChanged = onTargetChanged,
                            onAuthorizationChanged = onAuthorizationChanged,
                            onLabModeChanged = onLabModeChanged,
                            onAudit = onAudit,
                            onCancel = onCancel,
                        )
                    }
                    state.errorMessage?.let { message ->
                        item(key = "audit-error", contentType = "message") {
                            Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
                                Text(message, modifier = Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if (report != null && state.saveStatus == WebAuditSaveStatus.SAVED) {
                        item(key = "audit-save-status", contentType = "message") {
                            SaveStatusCard(state = state, onRetrySave = onRetrySave)
                        }
                    }
                    if (report != null) {
                        item(key = "audit-last-result", contentType = "message") {
                            LastResultCard(report = report, onOpen = { selectedName = AuditTab.OVERVIEW.name })
                        }
                    }
                    item(key = "audit-methodology", contentType = "footer") { MethodologyFooter() }
                }

                AuditTab.OVERVIEW -> AuditList {
                    if (report == null) {
                        item(key = "audit-empty-overview") { NoReportYet(state.isAuditing, goToScan, onCancel) }
                    } else {
                        item(key = "audit-overview") {
                            AuditOverview(
                                report = report,
                                onCopyJson = { clipboard.setText(AnnotatedString(report.toJsonExport())) },
                                onCopyMarkdown = { clipboard.setText(AnnotatedString(report.toMarkdownExport())) },
                            )
                        }
                        item(key = "audit-passive-recon") {
                            val reconChecks = report.checks.filter { it.category == "Passive Recon" }
                            SectionCard("PASSIVE RECON") {
                                Text("Title: ${report.advanced?.extras?.pageTitle ?: "not detected"}", style = MaterialTheme.typography.bodySmall)
                                Text("Generator: ${report.advanced?.extras?.metaGenerator ?: "not detected"}", style = MaterialTheme.typography.bodySmall)
                                Text("security.txt: ${if (report.advanced?.extras?.securityTxt.isNullOrBlank()) "not found" else "found"}", style = MaterialTheme.typography.bodySmall)
                                Text("robots.txt sensitive disallow: ${report.advanced?.extras?.robotsSensitivePaths?.joinToString().orEmpty().ifBlank { "none detected" }}", style = MaterialTheme.typography.bodySmall)
                                reconChecks.forEach { WebAuditCheckRow(it) }
                            }
                        }
                        item(key = "audit-fix-snippets") {
                            SectionCard("COPYABLE REMEDIATION SNIPPETS") {
                                report.advanced?.remediationSnippets.orEmpty().forEach { (platform, snippet) ->
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(platform, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                                            Text(snippet, modifier = Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(snippet)) }) { Text("COPY $platform FIX") }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                        item(key = "audit-methodology-overview", contentType = "footer") { MethodologyFooter() }
                    }
                }

                AuditTab.TLS -> AuditList {
                    if (report == null) {
                        item(key = "audit-empty-tls-tab") { NoReportYet(state.isAuditing, goToScan, onCancel) }
                    } else {
                        item(key = "audit-tls-summary") { TlsSummary(report.advanced?.extras?.tls) }
                        checkItems(report, "TLS", "tls", "No TLS checks are available.")
                        notesItems(report)
                    }
                }

                AuditTab.DNS -> AuditList {
                    if (report == null) {
                        item(key = "audit-empty-dns-tab") { NoReportYet(state.isAuditing, goToScan, onCancel) }
                    } else {
                        item(key = "audit-dns-summary") { DnsSummary(report.advanced?.extras?.dns) }
                        checkItems(report, "DNS & Email", "dns", "No DNS checks are available.")
                        notesItems(report)
                    }
                }

                AuditTab.HEADERS -> AuditList {
                    if (report == null) {
                        item(key = "audit-empty-headers-tab") { NoReportYet(state.isAuditing, goToScan, onCancel) }
                    } else {
                        item(key = "audit-header-intro") { SectionTitle("HEADERS · CSP · CORS · CROSS-ORIGIN") }
                        checkItems(report, "Headers", "header", "No header checks are available.")
                        notesItems(report)
                    }
                }

                AuditTab.COOKIES -> AuditList {
                    if (report == null) {
                        item(key = "audit-empty-cookies-tab") { NoReportYet(state.isAuditing, goToScan, onCancel) }
                    } else {
                        item(key = "audit-cookie-summary") {
                            SectionCard("COOKIE INVENTORY") {
                                val cookies = report.advanced?.extras?.cookies.orEmpty()
                                if (cookies.isEmpty()) Text("No Set-Cookie header was observed on the inspected response.", style = MaterialTheme.typography.bodySmall)
                                cookies.forEach { cookie ->
                                    Text(cookie.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Flags: ${cookie.flags.joinToString().ifBlank { "none" }}", style = MaterialTheme.typography.bodySmall)
                                    Text("Issues: ${cookie.issues.joinToString().ifBlank { "none" }}", style = MaterialTheme.typography.bodySmall, color = if (cookie.issues.isEmpty()) AuditGreen else AuditAmber)
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                        checkItems(report, "Cookies", "cookie", "No cookie checks are available.")
                        notesItems(report)
                    }
                }
            }
        }
    }
}

/** Scrolling body shared by every tab: one lazy list per tab keeps long check lists cheap. */
@Composable
private fun AuditList(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

private fun LazyListScope.checkItems(report: WebAuditReport, category: String, keyPrefix: String, emptyText: String) {
    val filtered = report.checks.filter { it.category == category }
    if (filtered.isEmpty()) {
        item(key = "audit-empty-$keyPrefix") { Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    items(filtered, key = { "$keyPrefix-${it.name}" }) { WebAuditCheckRow(it) }
}

private fun LazyListScope.notesItems(report: WebAuditReport) {
    itemsIndexed(report.notes, key = { index, note -> "audit-note-$index-${note.hashCode()}" }) { _, note ->
        Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
            Text(note, modifier = Modifier.padding(13.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NoReportYet(isAuditing: Boolean, onGoToScan: () -> Unit, onCancel: () -> Unit) {
    if (isAuditing) {
        ToolEmptyState(
            title = "Audit in progress",
            message = "The result appears here as soon as the audit finishes.",
            actionLabel = "CANCEL AUDIT",
            onAction = onCancel,
        )
    } else {
        ToolEmptyState(
            title = "No audit yet",
            message = "Run an audit from the Scan tab to see this section.",
            actionLabel = "GO TO SCAN",
            onAction = onGoToScan,
        )
    }
}

/** State of the whole mini-app in one line; every word comes from real state, nothing is simulated. */
@Composable
private fun AuditStatusStrip(state: WebAuditUiState) {
    val report = state.report
    when {
        state.isAuditing -> ToolStatusStrip(
            state = "Auditing",
            color = MaterialTheme.colorScheme.primary,
            detail = state.stage ?: "starting",
        )
        report != null -> {
            val grade = report.advanced?.grade ?: gradeForScore(report.score)
            val coverage = report.advanced?.let { " · coverage ${it.coveragePercent}%" }.orEmpty()
            ToolStatusStrip(
                state = "Result",
                color = gradeColor(grade),
                detail = "${report.targetUrl} · grade $grade$coverage",
            )
        }
        state.errorMessage != null -> ToolStatusStrip(
            state = "Error",
            color = AuditRed,
            detail = "see the Scan tab",
        )
        else -> ToolStatusStrip(
            state = "Ready",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            detail = "passive checks only",
        )
    }
}

@Composable
private fun AuditForm(
    state: WebAuditUiState,
    onTargetChanged: (String) -> Unit,
    onAuthorizationChanged: (Boolean) -> Unit,
    onLabModeChanged: (Boolean) -> Unit,
    onAudit: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(
                "TLS, DNS/email, cookies, browser policies, redirects, and public metadata. No exploit, brute force, or state-changing probes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.target,
                onValueChange = onTargetChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Target URL") },
                placeholder = { Text("https://example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                enabled = !state.isAuditing,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.authorized, onCheckedChange = onAuthorizationChanged, enabled = !state.isAuditing)
                Text(
                    "Saya memiliki target ini atau izin eksplisit untuk mengauditnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.labMode, onCheckedChange = onLabModeChanged, enabled = !state.isAuditing)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Lab mode: izinkan IP privat/localhost", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text("Aktifkan hanya untuk lab terisolasi milik sendiri.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Button(
                onClick = onAudit,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isAuditing && state.target.isNotBlank() && state.authorized,
            ) {
                if (state.isAuditing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Auditing…")
                } else Text("AUDIT WEBSITE")
            }
            if (state.isAuditing) {
                state.stage?.let { stage ->
                    Text(
                        stage + "…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("CANCEL AUDIT") }
            }
            Text(
                "Guardrails aktif: timeout 10 detik per request, batas 45 detik untuk seluruh audit, satu request berjalan pada satu waktu, maksimum 5 redirect per URL, body sample maksimum 256 KiB, HTTPS only untuk inspeksi halaman.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Privasi: pada mode normal, nama host target dikirim ke Cloudflare DNS-over-HTTPS (cloudflare-dns.com) untuk pemeriksaan DNS/email. Lab mode tidak mengirimnya.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SaveStatusCard(state: WebAuditUiState, onRetrySave: () -> Unit, modifier: Modifier = Modifier) {
    val failed = state.saveStatus == WebAuditSaveStatus.FAILED
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (failed) {
                    "Report ini hanya ada di layar: gagal disimpan ke riwayat temuan" +
                        (state.saveError?.let { " ($it)" } ?: "") + "."
                } else {
                    "Report disimpan ke riwayat temuan."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (failed) {
                OutlinedButton(onClick = onRetrySave) { Text("COBA SIMPAN LAGI") }
            }
        }
    }
}

/** Shortcut back to the finished audit when the user is on the Scan tab. */
@Composable
private fun LastResultCard(report: WebAuditReport, onOpen: () -> Unit) {
    val grade = report.advanced?.grade ?: gradeForScore(report.score)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(grade, style = MaterialTheme.typography.headlineMedium, color = gradeColor(grade), fontWeight = FontWeight.ExtraBold)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("LAST AUDIT", style = MaterialTheme.typography.labelSmall, color = AuditPink, fontWeight = FontWeight.Bold)
                Text(report.targetUrl, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("Score ${report.score}/100", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("OPEN →", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MethodologyFooter() {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("METHODOLOGY", style = MaterialTheme.typography.labelMedium, color = AuditPink, fontWeight = FontWeight.Bold)
        Text(
            "Passive checks only. DNS is queried through Cloudflare DoH JSON; DKIM detection tests common selectors and is heuristic. DNSSEC status reflects the DoH resolver AD flag. Robots.txt is public metadata, not access control. A grade summarizes observed controls and does not certify the site as secure.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AuditOverview(
    report: WebAuditReport,
    onCopyJson: () -> Unit,
    onCopyMarkdown: () -> Unit,
) {
    val advanced = report.advanced
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("OVERALL GRADE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                Surface(color = gradeColor(advanced?.grade ?: gradeForScore(report.score)).copy(alpha = 0.16f), shape = RoundedCornerShape(22.dp)) {
                    Text(advanced?.grade ?: gradeForScore(report.score), modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp), style = MaterialTheme.typography.displayMedium, color = gradeColor(advanced?.grade ?: gradeForScore(report.score)), fontWeight = FontWeight.ExtraBold)
                }
                val ringColor = gradeColor(advanced?.grade ?: gradeForScore(report.score))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ScoreRing(
                            value = report.score,
                            color = ringColor,
                            replayKey = "audit-score-${report.targetUrl}",
                            size = 104.dp,
                            strokeWidth = 8.dp,
                            numberSize = 30.sp,
                            caption = "security score",
                        )
                        Text("SCORE / 100", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Coverage is how much of the audit actually ran; it is not part of the score.
                    advanced?.let { suite ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ScoreRing(
                                value = suite.coveragePercent,
                                color = if (suite.coveragePercent < 70) AuditAmber else MaterialTheme.colorScheme.secondary,
                                replayKey = "audit-coverage-${report.targetUrl}",
                                size = 72.dp,
                                strokeWidth = 6.dp,
                                numberSize = 17.sp,
                                caption = "audit coverage percent",
                            )
                            Text("COVERAGE %", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                advanced?.let { suite ->
                    Text("Coverage ${suite.coveragePercent}% of scored controls evaluated", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (suite.coveragePercent < 70) {
                        Text("Partial audit: treat this grade as provisional.", style = MaterialTheme.typography.labelSmall, color = AuditAmber, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(report.targetUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                report.httpStatusCode?.let { Text("HTTP STATUS: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeverityCount("HIGH", report.highCount, AuditRed, Modifier.weight(1f))
            SeverityCount("MEDIUM", report.mediumCount, AuditAmber, Modifier.weight(1f))
            SeverityCount("LOW", report.lowCount, AuditGreen, Modifier.weight(1f))
        }
        SectionCard("CATEGORY SCORE · DONUT") {
            CategoryDonut(advanced?.categoryScores.orEmpty())
            advanced?.categoryScores?.forEach { (category, score) ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(category, style = MaterialTheme.typography.bodySmall)
                    Text("$score/100", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
            }
        }
        SectionCard("PRIORITY RECOMMENDATION") {
            Text(priorityRecommendation(report.checks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("TLS: ${advanced?.extras?.tls?.protocol ?: "not available"} · DNSSEC: ${advanced?.extras?.dns?.dnssecAuthenticated?.toString() ?: "unknown"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCopyJson, modifier = Modifier.weight(1f)) { Text("COPY JSON") }
            OutlinedButton(onClick = onCopyMarkdown, modifier = Modifier.weight(1f)) { Text("COPY MARKDOWN") }
        }
    }
}

@Composable
private fun CategoryDonut(scores: Map<String, Int>) {
    val values = scores.values.toList()
    val colors = listOf(AuditGreen, AuditBlue, AuditAmber, AuditPink, AuditRed)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        BoxPlaceholderDonut(values, colors)
    }
}

@Composable
private fun BoxPlaceholderDonut(values: List<Int>, colors: List<Color>) {
    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center, modifier = Modifier.size(156.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 24.dp.toPx()
            val total = values.sum().takeIf { it > 0 } ?: 1
            var start = -90f
            values.forEachIndexed { index, score ->
                val sweep = score.toFloat() / total * 360f
                drawArc(
                    color = colors[index % colors.size],
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        Text("${values.average().takeIf { !it.isNaN() }?.toInt() ?: 0}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun TlsSummary(tls: TlsInspection?) {
    SectionCard("TLS CERTIFICATE INSPECTOR") {
        if (tls == null) {
            Text("TLS details are unavailable. Confirm the target uses HTTPS and is reachable.", style = MaterialTheme.typography.bodySmall)
        } else {
            Text("Subject: ${tls.subject}", style = MaterialTheme.typography.bodySmall)
            Text("Issuer: ${tls.issuer}", style = MaterialTheme.typography.bodySmall)
            Text("Validity: ${tls.validFrom} → ${tls.validUntil}", style = MaterialTheme.typography.bodySmall)
            Text("Expiry: ${tls.daysUntilExpiry} days remaining", style = MaterialTheme.typography.bodySmall, color = if (tls.daysUntilExpiry <= 30) AuditAmber else AuditGreen)
            Text("Protocol: ${tls.protocol}", style = MaterialTheme.typography.bodySmall)
            Text("Cipher: ${tls.cipherSuite}", style = MaterialTheme.typography.bodySmall)
            Text("Certificate trusted: ${tls.certificateTrusted}; hostname match: ${tls.hostnameMatches}", style = MaterialTheme.typography.bodySmall)
            Text("SAN: ${tls.subjectAlternativeNames.joinToString().ifBlank { "none" }}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DnsSummary(dns: DnsInspection?) {
    SectionCard("DNS & EMAIL · DOH JSON") {
        if (dns == null) Text("DNS-over-HTTPS data is unavailable.", style = MaterialTheme.typography.bodySmall)
        else {
            Text("Domain: ${dns.host}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            Text("DNSSEC AD flag: ${dns.dnssecAuthenticated?.toString() ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
            dns.records.forEach { (type, records) ->
                Text(type, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(records.joinToString().ifBlank { "No answer observed" }, style = MaterialTheme.typography.bodySmall)
            }
            Text("DKIM selector test is heuristic: ${dns.dkimSelectorsChecked.joinToString()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = AuditPink, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
}

@Composable
private fun SeverityCount(label: String, count: Int, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold)
            Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun WebAuditCheckRow(check: WebAuditCheck) {
    var expanded by remember(check.name, check.status, check.value) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val statusColor = when (check.status) {
        WebCheckStatus.PASS -> AuditGreen
        WebCheckStatus.WARNING -> AuditAmber
        WebCheckStatus.FAIL -> AuditRed
        WebCheckStatus.NOT_CHECKED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val severityColor = when (check.severity) {
        WebAuditSeverity.HIGH -> AuditRed
        WebAuditSeverity.MEDIUM -> AuditAmber
        WebAuditSeverity.LOW -> AuditGreen
        WebAuditSeverity.INFO -> MaterialTheme.colorScheme.secondary
    }
    Card(modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(check.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text("${check.category.uppercase()} · ${check.severity.name} SEVERITY", style = MaterialTheme.typography.labelSmall, color = severityColor, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(check.status.name.replace('_', ' '), style = MaterialTheme.typography.labelMedium, color = statusColor, fontWeight = FontWeight.ExtraBold)
                    Text(if (expanded) "HIDE DETAILS −" else "DETAILS +", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
                }
            }
            // The 9 dp gap lives inside the panel so a collapsed row has no trailing space.
            ExpandableSection(expanded = expanded) {
                Column(modifier = Modifier.padding(top = 9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("OBSERVED VALUE\n${check.value}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("IMPACT / RISK\n${check.impact}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("HOW TO FIX\n${check.remediation}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(check.remediation)) }) { Text("COPY FIX") }
                }
            }
        }
    }
}

private fun gradeColor(grade: String): Color = when {
    grade.startsWith("A") -> AuditGreen
    grade.startsWith("B") -> AuditBlue
    grade.startsWith("C") -> AuditAmber
    grade == "D" -> AuditPink
    grade == "N/A" -> AuditAmber
    else -> AuditRed
}
