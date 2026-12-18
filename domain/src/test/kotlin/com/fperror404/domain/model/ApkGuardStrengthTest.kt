package com.fperror404.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ApkGuardStrengthTest {
    @Test
    fun `no permissions at all means unguarded`() {
        assertEquals(ApkGuardStrength.UNGUARDED, ApkGuardStrength.weakestOf(emptyList()))
    }

    @Test
    fun `the weakest permission decides`() {
        assertEquals(
            ApkGuardStrength.WEAK_PERMISSION,
            ApkGuardStrength.weakestOf(
                listOf(ApkGuardStrength.SIGNATURE_PROTECTED, ApkGuardStrength.WEAK_PERMISSION),
            ),
        )
        assertEquals(
            ApkGuardStrength.UNGUARDED,
            ApkGuardStrength.weakestOf(
                listOf(ApkGuardStrength.SIGNATURE_PROTECTED, ApkGuardStrength.UNGUARDED),
            ),
        )
    }

    @Test
    fun `an unreadable permission is never reported as strong`() {
        assertEquals(
            ApkGuardStrength.UNKNOWN,
            ApkGuardStrength.weakestOf(
                listOf(ApkGuardStrength.SIGNATURE_PROTECTED, ApkGuardStrength.UNKNOWN),
            ),
        )
        assertEquals(
            ApkGuardStrength.WEAK_PERMISSION,
            ApkGuardStrength.weakestOf(
                listOf(ApkGuardStrength.UNKNOWN, ApkGuardStrength.WEAK_PERMISSION),
            ),
        )
    }

    @Test
    fun `strength defaults follow hasPermissionGuard`() {
        val open = ApkExportedComponent("A", ApkComponentType.ACTIVITY, hasPermissionGuard = false)
        val guarded = ApkExportedComponent("B", ApkComponentType.ACTIVITY, hasPermissionGuard = true)
        assertEquals(ApkGuardStrength.UNGUARDED, open.guardStrength)
        assertEquals(ApkGuardStrength.UNKNOWN, guarded.guardStrength)
    }

    @Test
    fun `report counts weakly guarded components separately from open ones`() {
        val report = ApkIntelligenceReport(
            packageName = "p", appLabel = "P", versionName = null, versionCode = 1,
            isSystemApp = false, targetSdkVersion = 34, permissions = emptyList(),
            exportedComponents = listOf(
                ApkExportedComponent("A", ApkComponentType.SERVICE, hasPermissionGuard = false),
                ApkExportedComponent(
                    "B", ApkComponentType.SERVICE, hasPermissionGuard = true,
                    guardStrength = ApkGuardStrength.WEAK_PERMISSION,
                ),
                ApkExportedComponent(
                    "C", ApkComponentType.SERVICE, hasPermissionGuard = true,
                    guardStrength = ApkGuardStrength.SIGNATURE_PROTECTED,
                ),
            ),
        )
        assertEquals(1, report.unguardedExportedComponentCount)
        assertEquals(1, report.weaklyGuardedExportedComponentCount)
    }
}
