package com.fperror404.domain.model

/** One Android permission declared by an inspected app (M15). */
data class ApkPermission(
    val name: String,
    val isDangerous: Boolean,
    val isGranted: Boolean,
) {
    init {
        require(name.isNotBlank()) { "Permission name must not be blank." }
    }
}

enum class ApkComponentType {
    ACTIVITY,
    SERVICE,
    RECEIVER,
    PROVIDER,
}

/**
 * How well a permission actually protects an exported component. A permission name alone proves
 * little: a `normal` permission is handed to any app that asks, so it barely guards anything.
 */
enum class ApkGuardStrength {
    /** No permission on the component (or on one direction of a provider). */
    UNGUARDED,

    /** Guarded only by a `normal`-level permission that any installed app can request. */
    WEAK_PERMISSION,

    /** Guarded by a `dangerous`-level permission: the user must grant it at runtime. */
    DANGEROUS_PERMISSION,

    /** Guarded by a `signature` permission: only apps signed with the same key qualify. */
    SIGNATURE_PROTECTED,

    /** A permission is set, but its protection level could not be read (custom or OEM permission). */
    UNKNOWN,
    ;

    companion object {
        /**
         * One strength for a component guarded by several permissions (a provider's read and write
         * permissions). It is the weakest link: a known-weak permission wins over an unreadable one,
         * and an unreadable one wins over a strong one, so uncertainty never reads as "strong".
         */
        fun weakestOf(strengths: Collection<ApkGuardStrength>): ApkGuardStrength {
            if (strengths.isEmpty()) return UNGUARDED
            return strengths.minByOrNull { it.weakness } ?: UNGUARDED
        }

        // Lower number = weaker protection.
        private val ApkGuardStrength.weakness: Int
            get() = when (this) {
                UNGUARDED -> 0
                WEAK_PERMISSION -> 1
                UNKNOWN -> 2
                DANGEROUS_PERMISSION -> 3
                SIGNATURE_PROTECTED -> 4
            }
    }
}

/** One manifest component exported from an inspected app (M15). */
data class ApkExportedComponent(
    val name: String,
    val type: ApkComponentType,
    /** True when every way into the component is guarded by a permission. */
    val hasPermissionGuard: Boolean,
    /**
     * For providers, which operations ("READ", "WRITE") have no permission. A provider can guard
     * one direction and leave the other open, so a single yes/no cannot describe it.
     */
    val unguardedOperations: List<String> = emptyList(),
    val guardLevel: String? = null,
    /**
     * How strong the guard is. Defaults to what [hasPermissionGuard] alone can tell: open, or
     * guarded by something whose strength is not known.
     */
    val guardStrength: ApkGuardStrength =
        if (hasPermissionGuard) ApkGuardStrength.UNKNOWN else ApkGuardStrength.UNGUARDED,
    /** Caveats the scan saw but did not evaluate, e.g. a provider's path-level permissions. */
    val notes: List<String> = emptyList(),
) {
    init {
        require(name.isNotBlank()) { "Component name must not be blank." }
    }
}

/** Static-analysis summary of one installed app, built entirely from on-device PackageManager data. */
data class ApkIntelligenceReport(
    val packageName: String,
    val appLabel: String,
    val versionName: String?,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val targetSdkVersion: Int,
    val permissions: List<ApkPermission>,
    val exportedComponents: List<ApkExportedComponent>,
) {
    init {
        require(packageName.isNotBlank()) { "Package name must not be blank." }
        require(appLabel.isNotBlank()) { "App label must not be blank." }
    }

    val dangerousPermissionCount: Int get() = permissions.count { it.isDangerous }
    val unguardedExportedComponentCount: Int get() = exportedComponents.count { !it.hasPermissionGuard }

    /** Exported components behind only a `normal` permission that any app can request. */
    val weaklyGuardedExportedComponentCount: Int
        get() = exportedComponents.count {
            it.hasPermissionGuard && it.guardStrength == ApkGuardStrength.WEAK_PERMISSION
        }
}
