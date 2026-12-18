package com.fperror404.app.ui.apkintel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fperror404.domain.model.ApkExportedComponent
import com.fperror404.domain.model.ApkGuardStrength
import com.fperror404.domain.model.ApkIntelligenceReport

@Composable
fun ApkIntelligenceScreen(
    state: ApkIntelligenceUiState,
    onIncludeSystemAppsChanged: (Boolean) -> Unit,
    onSelectApp: (String) -> Unit,
    onBackToList: () -> Unit,
) {
    val report = state.report
    if (report != null) {
        ApkReportDetail(report = report, onBack = onBackToList)
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = "APK Intelligence",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "M15 · INSTALLED APP ANALYSIS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Pick an app to see its dangerous permissions and exported components, " +
                    "read entirely from Android's own PackageManager. Nothing is decompiled.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.includeSystemApps, onCheckedChange = onIncludeSystemAppsChanged)
            Text(
                text = "Include system apps",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = "Without special system permission, Android limits which installed apps are " +
                "visible here, which may be fewer than Settings → Apps shows.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (state.isLoadingApps) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp))
        } else {
            // weight(1f) keeps the list inside the remaining space, so the analyzing indicator
            // and error message below it are never pushed off-screen by a long app list.
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = state.apps, key = { it.packageName }) { app ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectApp(app.packageName) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = app.appLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (state.isAnalyzing) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp))
        }

        state.errorMessage?.let { message ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(14.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun ApkReportDetail(report: ApkIntelligenceReport, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextButton(onClick = onBack) { Text("← BACK TO APP LIST") }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = report.appLabel,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "${report.packageName} · v${report.versionName ?: "?"} (${report.versionCode}) · targetSdk ${report.targetSdkVersion}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (report.isSystemApp) {
                Text(
                    text = "SYSTEM APP",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }

        SectionCard(
            title = "PERMISSIONS (${report.permissions.size}) · ${report.dangerousPermissionCount} dangerous",
        ) {
            if (report.permissions.isEmpty()) {
                Text("No permissions declared.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            report.permissions.forEach { permission ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = permission.name.substringAfterLast('.'),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (permission.isDangerous) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(
                        text = if (permission.isGranted) "GRANTED" else "NOT GRANTED",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionCard(
            title = "EXPORTED COMPONENTS (${report.exportedComponents.size}) · " +
                "${report.unguardedExportedComponentCount} open · " +
                "${report.weaklyGuardedExportedComponentCount} weakly guarded",
        ) {
            if (report.exportedComponents.isEmpty()) {
                Text("No exported components.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            report.exportedComponents.forEach { component ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = component.name.substringAfterLast('.'),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = component.type.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = guardStrengthLabel(component),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when (component.guardStrength) {
                            ApkGuardStrength.UNGUARDED -> MaterialTheme.colorScheme.error
                            ApkGuardStrength.WEAK_PERMISSION -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                component.notes.forEach { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Text(
            text = "An exported, unguarded component can be reached by other apps on the device. " +
                "That is not automatically a vulnerability — many are intentional — but it is worth a " +
                "second look, especially on apps you did not write.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun guardStrengthLabel(component: ApkExportedComponent): String = when (component.guardStrength) {
    ApkGuardStrength.UNGUARDED -> if (component.unguardedOperations.isEmpty()) {
        "OPEN"
    } else {
        "OPEN · ${component.unguardedOperations.joinToString(" + ")}"
    }
    ApkGuardStrength.WEAK_PERMISSION -> "WEAK · NORMAL PERMISSION"
    ApkGuardStrength.DANGEROUS_PERMISSION -> "DANGEROUS-LEVEL PERMISSION"
    ApkGuardStrength.SIGNATURE_PROTECTED -> "SIGNATURE PROTECTED"
    ApkGuardStrength.UNKNOWN -> "GUARDED · STRENGTH UNKNOWN"
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            content()
        }
    }
}
