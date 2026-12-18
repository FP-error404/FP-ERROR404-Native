package com.fperror404.app.ui.apkintel

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.fperror404.domain.model.ApkComponentType
import com.fperror404.domain.model.ApkExportedComponent
import com.fperror404.domain.model.ApkGuardStrength
import com.fperror404.domain.model.ApkIntelligenceReport
import com.fperror404.domain.model.ApkPermission

/** One installed app, as shown in the picker before a full report is built. */
data class InstalledAppEntry(
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
)

/**
 * Builds a static-analysis summary of an installed app using only [PackageManager] — the same
 * public data `adb shell dumpsys package` or Android Settings already shows. It never decompiles
 * code, reads another app's private files, or extracts secrets from app binaries.
 */
class ApkIntelligenceAnalyzer(private val context: Context) {
    private val packageManager: PackageManager = context.packageManager

    /**
     * Installed apps this app is allowed to see. Without `QUERY_ALL_PACKAGES`, Android's package
     * visibility rules mean only apps this app declares an interest in (see `<queries>` in the
     * manifest) and a handful of system apps are visible; this list may be shorter than what
     * Settings → Apps shows.
     */
    fun listInstalledApps(includeSystemApps: Boolean): List<InstalledAppEntry> =
        installedApplications()
            .filter { includeSystemApps || !it.isSystemApp() }
            .map { info ->
                InstalledAppEntry(
                    packageName = info.packageName,
                    appLabel = packageManager.getApplicationLabel(info).toString(),
                    isSystemApp = info.isSystemApp(),
                )
            }
            .sortedBy { it.appLabel.lowercase() }

    /**
     * The flags-object overloads of these PackageManager calls only exist from API 33 (Tiramisu).
     * minSdk here is 26, so every call below is gated and falls back to the pre-33 int-flag
     * overloads (`@Suppress("DEPRECATION")`: the old overloads are deprecated in favor of the new
     * ones, not removed — they are exactly what still has to run on API 26–32).
     */
    @Suppress("DEPRECATION")
    private fun installedApplications(): List<ApplicationInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            packageManager.getInstalledApplications(0)
        }

    fun analyze(packageName: String): ApkIntelligenceReport {
        val packageInfo = packageInfoWithComponents(packageName)
        val applicationInfo = packageInfo.applicationInfo
            ?: throw PackageManager.NameNotFoundException(packageName)

        return ApkIntelligenceReport(
            packageName = packageInfo.packageName,
            appLabel = packageManager.getApplicationLabel(applicationInfo).toString(),
            versionName = packageInfo.versionName,
            versionCode = compatibleVersionCode(packageInfo),
            isSystemApp = applicationInfo.isSystemApp(),
            targetSdkVersion = applicationInfo.targetSdkVersion,
            permissions = requestedPermissions(packageInfo),
            exportedComponents = exportedComponents(packageInfo),
        )
    }

    @Suppress("DEPRECATION")
    private fun packageInfoWithComponents(packageName: String): PackageInfo {
        val intFlags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(intFlags.toLong()))
        } else {
            packageManager.getPackageInfo(packageName, intFlags)
        }
    }

    private fun requestedPermissions(packageInfo: PackageInfo): List<ApkPermission> {
        val requested = packageInfo.requestedPermissions ?: return emptyList()
        val grantedFlags = packageInfo.requestedPermissionsFlags
        return requested.mapIndexed { index, permissionName ->
            val isGranted = grantedFlags != null &&
                index < grantedFlags.size &&
                (grantedFlags[index] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            ApkPermission(
                name = permissionName,
                isDangerous = isDangerousPermission(permissionName),
                isGranted = isGranted,
            )
        }.sortedWith(compareByDescending<ApkPermission> { it.isDangerous }.thenBy { it.name })
    }

    private fun isDangerousPermission(permissionName: String): Boolean = try {
        val info = packageManager.getPermissionInfo(permissionName, 0)
        (info.protectionLevel and android.content.pm.PermissionInfo.PROTECTION_MASK_BASE) ==
            android.content.pm.PermissionInfo.PROTECTION_DANGEROUS
    } catch (_: PackageManager.NameNotFoundException) {
        // Not every permission string resolves (OEM/custom permissions); treat as not-provably-dangerous
        // rather than guessing.
        false
    }

    /**
     * A permission name alone proves little: classify how strongly it protects a component.
     * Null in, [ApkGuardStrength.UNGUARDED] out; a permission this device cannot resolve is
     * [ApkGuardStrength.UNKNOWN], never assumed strong.
     */
    private fun guardStrength(permission: String?): ApkGuardStrength {
        if (permission == null) return ApkGuardStrength.UNGUARDED
        return try {
            val info = packageManager.getPermissionInfo(permission, 0)
            when (info.protectionLevel and android.content.pm.PermissionInfo.PROTECTION_MASK_BASE) {
                android.content.pm.PermissionInfo.PROTECTION_SIGNATURE,
                // 3 is the deprecated "signatureOrSystem": still limited to same-signature or system apps.
                3,
                -> ApkGuardStrength.SIGNATURE_PROTECTED
                android.content.pm.PermissionInfo.PROTECTION_DANGEROUS -> ApkGuardStrength.DANGEROUS_PERMISSION
                android.content.pm.PermissionInfo.PROTECTION_NORMAL -> ApkGuardStrength.WEAK_PERMISSION
                else -> ApkGuardStrength.UNKNOWN
            }
        } catch (_: PackageManager.NameNotFoundException) {
            ApkGuardStrength.UNKNOWN
        }
    }

    private fun guardLabel(strength: ApkGuardStrength): String? = when (strength) {
        ApkGuardStrength.UNGUARDED -> null
        ApkGuardStrength.WEAK_PERMISSION -> "NORMAL (WEAK)"
        ApkGuardStrength.DANGEROUS_PERMISSION -> "DANGEROUS"
        ApkGuardStrength.SIGNATURE_PROTECTED -> "SIGNATURE"
        ApkGuardStrength.UNKNOWN -> "STRENGTH UNKNOWN"
    }

    private fun simpleComponent(name: String, type: ApkComponentType, permission: String?): ApkExportedComponent {
        val strength = guardStrength(permission)
        return ApkExportedComponent(
            name = name,
            type = type,
            hasPermissionGuard = permission != null,
            guardLevel = guardLabel(strength),
            guardStrength = strength,
        )
    }

    private fun exportedComponents(packageInfo: PackageInfo): List<ApkExportedComponent> {
        val activities = packageInfo.activities.orEmpty().filter { it.exported }
            .map { simpleComponent(it.name, ApkComponentType.ACTIVITY, it.permission) }
        val services = packageInfo.services.orEmpty().filter { it.exported }
            .map { simpleComponent(it.name, ApkComponentType.SERVICE, it.permission) }
        val receivers = packageInfo.receivers.orEmpty().filter { it.exported }
            .map { simpleComponent(it.name, ApkComponentType.RECEIVER, it.permission) }
        // A provider can guard reading and writing separately, so each direction is judged on its
        // own: having only one of the two permissions does not make the provider "guarded".
        val providers = packageInfo.providers.orEmpty().filter { it.exported }
            .map { provider ->
                val unguarded = buildList {
                    if (provider.readPermission == null) add("READ")
                    if (provider.writePermission == null) add("WRITE")
                }
                val directionStrengths = listOf(
                    guardStrength(provider.readPermission),
                    guardStrength(provider.writePermission),
                )
                val strength = ApkGuardStrength.weakestOf(directionStrengths)
                // Path-level permissions and URI grants change who can reach which paths. They are
                // reported, not evaluated, so a "guarded" provider is not read as fully protected.
                val notes = buildList {
                    if (provider.pathPermissions.orEmpty().isNotEmpty()) {
                        add("Has path-level permissions that this scan did not evaluate.")
                    }
                    if (provider.grantUriPermissions || provider.uriPermissionPatterns.orEmpty().isNotEmpty()) {
                        add("Can grant temporary URI access to other apps; the grant rules were not evaluated.")
                    }
                }
                ApkExportedComponent(
                    name = provider.name,
                    type = ApkComponentType.PROVIDER,
                    hasPermissionGuard = unguarded.isEmpty(),
                    unguardedOperations = unguarded,
                    guardLevel = directionStrengths.mapNotNull { guardLabel(it) }.distinct()
                        .joinToString(" / ").ifEmpty { null },
                    guardStrength = strength,
                    notes = notes,
                )
            }
        return (activities + services + receivers + providers).sortedBy { it.name }
    }

    private fun ApplicationInfo.isSystemApp(): Boolean =
        (flags and ApplicationInfo.FLAG_SYSTEM) != 0
}

private fun compatibleVersionCode(
    packageInfo: android.content.pm.PackageInfo
): Long =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        packageInfo.longVersionCode
    } else {
        legacyVersionCode(packageInfo)
    }

@Suppress("DEPRECATION")
private fun legacyVersionCode(
    packageInfo: android.content.pm.PackageInfo
): Long = packageInfo.versionCode.toLong()
