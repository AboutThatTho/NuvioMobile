package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.AppSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NuvioSkinTest {
    @Test
    fun `every theme in the list has its own look`() {
        AppSkin.entries.forEach { assertEquals(it, NuvioSkins.of(it, ThemeColors.Ocean).id) }
    }

    @Test
    fun `a saved theme this version does not have falls back to Classic`() {
        assertEquals(AppSkin.CLASSIC, AppSkin.of(null))
        assertEquals(AppSkin.CLASSIC, AppSkin.of("SOMETHING_NEWER"))
        assertEquals(AppSkin.GLASS, AppSkin.of("GLASS"))
    }

    @Test
    fun `Classic leaves the colours as they were`() {
        val classic = NuvioSkins.classic(ThemeColors.Ocean)
        assertSame(ThemeColors.Ocean, classic.palette)
        assertNull(classic.panel)
        assertNull(classic.controlFocusRing)
        assertFalse(classic.sideMenuPill)
        val scheme = NuvioColorScheme(ThemeColors.Ocean, amoledMode = false, amoledSurfacesMode = false)
        assertEquals(scheme.Background, scheme.Inset)
        assertEquals(NuvioPrimitives.neutral750, scheme.Border)
    }

    @Test
    fun `Glass keeps the accent colours and only changes the surfaces`() {
        val glass = NuvioSkins.of(AppSkin.GLASS, ThemeColors.Ocean).palette
        assertEquals(ThemeColors.Ocean.secondary, glass.secondary)
        assertEquals(ThemeColors.Ocean.focusRing, glass.focusRing)
        assertEquals(ThemeColors.Ocean.background, glass.background)
        assertTrue(glass.backgroundElevated.alpha < 1f)
    }

    @Test
    fun `pure black surfaces stay black in every theme`() {
        AppSkin.entries.forEach {
            val scheme = NuvioColorScheme(ThemeColors.Ocean, amoledMode = true, amoledSurfacesMode = true, NuvioSkins.of(it, ThemeColors.Ocean))
            assertEquals(Color.Black, scheme.BackgroundElevated)
            assertEquals(Color.Black, scheme.Background)
        }
    }

    @Test
    fun `Material takes its colours from the accent's hue`() {
        val red = NuvioSkins.of(AppSkin.MATERIAL, ThemeColors.Crimson).palette
        assertEquals(ThemeColors.Crimson.secondary.hue(), red.secondary.hue(), 3f)
        val white = NuvioSkins.of(AppSkin.MATERIAL, ThemeColors.White).palette
        assertEquals(SkinToneMixer.DEFAULT_HUE, white.secondary.hue(), 3f)
    }

    /** The highlight has to be seen from the sofa, and its text read, in every theme with one of its own. */
    @Test
    fun `highlights stand out and stay readable with every accent`() {
        AppSkin.entries.filter { it != AppSkin.CLASSIC }.forEach { id ->
            AppTheme.entries.forEach { accent ->
                val scheme = ThemeColors.getColorPalette(accent).let { NuvioColorScheme(it, skin = NuvioSkins.of(id, it)) }
                val name = "$id $accent"
                val card = scheme.BackgroundCard.compositeOver(scheme.Background)
                val lit = scheme.FocusBackground.compositeOver(card)
                assertTrue("$name text", contrast(Color.White, lit) >= 4.5f)
                assertTrue("$name quiet text", contrast(scheme.TextSecondary, card) >= 4.5f)
                assertTrue("$name ring", contrast(scheme.skin.controlFocusRing!!, card) >= 4.5f)
                val entry = scheme.skin.navFocus!!
                assertTrue("$name menu text", contrast(entry.content, entry.fill) >= 4.5f)
                assertTrue("$name menu", contrast(entry.fill, card) >= 4.5f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
