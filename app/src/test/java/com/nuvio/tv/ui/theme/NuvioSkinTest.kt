package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import com.nuvio.tv.domain.model.AppSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NuvioSkinTest {
    @Test
    fun `every theme in the list has its own look`() {
        AppSkin.entries.forEach { assertEquals(it, NuvioSkins.of(it).id) }
    }

    @Test
    fun `a saved theme this version does not have falls back to Classic`() {
        assertEquals(AppSkin.CLASSIC, AppSkin.of(null))
        assertEquals(AppSkin.CLASSIC, AppSkin.of("SOMETHING_NEWER"))
        assertEquals(AppSkin.GLASS, AppSkin.of("GLASS"))
    }

    @Test
    fun `Classic leaves the colours as they were`() {
        assertSame(ThemeColors.Ocean, NuvioSkins.Classic.surfaces(ThemeColors.Ocean))
        assertNull(NuvioSkins.Classic.panel)
        assertNull(NuvioSkins.Classic.controlFocusRim)
        val scheme = NuvioColorScheme(ThemeColors.Ocean, amoledMode = false, amoledSurfacesMode = false)
        assertEquals(scheme.Background, scheme.Inset)
        assertEquals(NuvioPrimitives.neutral750, scheme.Border)
    }

    @Test
    fun `Glass keeps the accent colours and only changes the surfaces`() {
        val glass = NuvioSkins.Glass.surfaces(ThemeColors.Ocean)
        assertEquals(ThemeColors.Ocean.secondary, glass.secondary)
        assertEquals(ThemeColors.Ocean.focusRing, glass.focusRing)
        assertEquals(ThemeColors.Ocean.background, glass.background)
        assertTrue(glass.backgroundElevated.alpha < 1f)
    }

    @Test
    fun `pure black surfaces stay black in every theme`() {
        AppSkin.entries.forEach {
            val scheme = NuvioColorScheme(ThemeColors.Ocean, amoledMode = true, amoledSurfacesMode = true, NuvioSkins.of(it))
            assertEquals(Color.Black, scheme.BackgroundElevated)
            assertEquals(Color.Black, scheme.Background)
        }
    }
}
