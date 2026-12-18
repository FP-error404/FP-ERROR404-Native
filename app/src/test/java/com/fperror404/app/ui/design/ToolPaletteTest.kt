package com.fperror404.app.ui.design

import com.fperror404.app.ui.navigation.AppDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPaletteTest {
    private val toolDestinations = listOf(
        AppDestination.Intelligence,
        AppDestination.GeoLab,
        AppDestination.PortScanner,
        AppDestination.WaSpamShield,
        AppDestination.HashChecker,
        AppDestination.WebAudit,
        AppDestination.NetworkRecon,
        AppDestination.ApkIntelligence,
        AppDestination.TrafficShield,
        AppDestination.VulnerabilityReport,
        AppDestination.DeviceAudit,
    )

    private val primaryTabs = listOf(
        AppDestination.Home,
        AppDestination.Crash,
        AppDestination.Info,
        AppDestination.Tools,
        AppDestination.Rpc,
    )

    @Test
    fun everyToolDestinationHasItsOwnPalette() {
        toolDestinations.forEach { destination ->
            val palette = ToolPalettes.forRoute(destination.route)
            assertNotNull("Missing palette for ${destination.route}", palette)
            assertEquals(destination.route, palette!!.route)
            assertEquals(destination.symbol, palette.symbol)
        }
        assertEquals(toolDestinations.size, ToolPalettes.all.size)
    }

    @Test
    fun primaryTabsAreNotMiniApps() {
        primaryTabs.forEach { destination ->
            assertFalse("${destination.route} must keep the bottom navigation", ToolPalettes.isToolRoute(destination.route))
            assertNull(ToolPalettes.forRoute(destination.route))
        }
    }

    @Test
    fun unknownOrMissingRoutesAreNotTools() {
        assertNull(ToolPalettes.forRoute(null))
        assertNull(ToolPalettes.forRoute("does_not_exist"))
        assertFalse(ToolPalettes.isToolRoute(null))
    }

    @Test
    fun accentColoursAndCodesAreUniquePerTool() {
        assertEquals(ToolPalettes.all.size, ToolPalettes.all.map { it.accent }.toSet().size)
        assertEquals(ToolPalettes.all.size, ToolPalettes.all.map { it.code }.toSet().size)
        assertEquals(ToolPalettes.all.size, ToolPalettes.all.map { it.route }.toSet().size)
    }

    @Test
    fun paletteTextIsNeverBlank() {
        ToolPalettes.all.forEach { palette ->
            assertTrue(palette.title.isNotBlank())
            assertTrue(palette.code.isNotBlank())
            assertTrue(palette.tagline.isNotBlank())
            assertTrue(palette.symbol.isNotBlank())
        }
    }
}
