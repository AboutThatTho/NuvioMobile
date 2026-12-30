package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.AppSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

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
        assertEquals(ThemeColors.Crimson.secondary.seenHue(), red.secondary.seenHue(), 3f)
        val white = NuvioSkins.of(AppSkin.MATERIAL, ThemeColors.White).palette
        assertEquals(Color.hsl(SkinToneMixer.DEFAULT_HUE, .90f, .82f).seenHue(), white.secondary.seenHue(), 3f)
    }

    /** Pastel, never grey: the pages, the cards and the side menu carry the accent's colour whatever it is. */
    @Test
    fun `Material's surfaces and side menu are coloured`() {
        fun colour(c: Color) = c.convert(ColorSpaces.Oklab).let { hypot(it.green, it.blue) }
        AppTheme.entries.forEach { accent ->
            val base = ThemeColors.getColorPalette(accent)
            val skin = NuvioSkins.of(AppSkin.MATERIAL, base)
            val menu = SkinToneMixer(base).color(NuvioSkins.spec(AppSkin.MATERIAL).panel!!.fillResting.stops.single().second)
            assertTrue("$accent card ${skin.palette.backgroundCard}", colour(skin.palette.backgroundCard) > 0.035f)
            assertTrue("$accent side menu $menu", colour(menu) > 0.05f)
            assertTrue("$accent icons", contrast(skin.navIcon!!, menu) >= 4.5f)
            skin.navSelected!!.let { assertTrue("$accent page you are on", contrast(it.content, it.fill) >= 4.5f) }
        }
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

    /** A theme someone made: every colour the worst it can be. */
    @Test
    fun `a theme that would hide its words is put right`() {
        val tones = listOf(Color.White, Color.Black, Color.Yellow, Color(0xFF808080), Color(0x22FFFFFF)).map { SkinTone.Fixed(it) }
        for (surface in tones) for (text in tones) for (accent in listOf(AppTheme.WHITE, AppTheme.CRIMSON)) {
            val spec = SkinSpec(
                palette = SkinPaletteSpec(accent = text, onAccent = text, ring = surface, highlight = surface, background = surface, panel = surface, card = surface, raised = surface, field = surface),
                textSecondary = text, textTertiary = text, navFocus = SkinNavSpec(surface, text), controlFocusRing = surface, overlayButton = surface, overlayInk = text
            )
            val base = ThemeColors.getColorPalette(accent)
            val skin = NuvioSkins.resolve(AppSkin.CLASSIC, spec, base, checked = true)
            val name = "$surface $text $accent"
            val page = skin.palette.background
            val card = skin.palette.backgroundCard.compositeOver(page)
            assertEquals(name, 1f, page.alpha, 0f)
            for (s in listOf(page, card, skin.palette.focusBackground.compositeOver(card), skin.palette.menu.compositeOver(page)))
                assertTrue("$name white text on $s", contrast(Color.White, s) >= 4.4f)
            assertTrue("$name quiet text", contrast(skin.textSecondary, card) >= 4.4f)
            assertTrue("$name quietest text", contrast(skin.textTertiary, card) >= 2.9f)
            assertTrue("$name ring", contrast(skin.palette.focusRing, card) >= 2.9f)
            assertTrue("$name text on the accent", contrast(skin.palette.onSecondary, skin.palette.secondary) >= 4.4f)
            skin.navFocus!!.let { assertTrue("$name menu", contrast(it.content, it.fill) >= 4.4f && contrast(it.fill, card) >= 2.9f) }
        }
    }

    @Test
    fun `Material's chosen tab stands out from the others`() {
        val skin = NuvioSkins.of(AppSkin.MATERIAL, ThemeColors.Ocean)
        val tab = skin.navSelected!!
        assertTrue("from the others", contrast(tab.fill, skin.palette.backgroundCard) >= 2.5f)
        assertTrue("from the page", contrast(tab.fill, skin.palette.background) >= 3f)
        assertTrue("its name", contrast(tab.content, tab.fill) >= 4.5f)
        assertTrue("from the highlight", contrast(skin.navFocus!!.fill, tab.fill) >= 2.5f)
    }

    @Test
    fun `the built-in themes need nothing put right`() {
        for (id in listOf(AppSkin.GLASS, AppSkin.MATERIAL)) {
            val picked = NuvioSkins.of(id, ThemeColors.Ocean).palette
            val checked = NuvioSkins.resolve(id, NuvioSkins.spec(id), ThemeColors.Ocean, checked = true).palette
            assertEquals("$id card", picked.backgroundCard, checked.backgroundCard)
            assertEquals("$id page", picked.background, checked.background)
            assertEquals("$id accent", picked.secondary, checked.secondary)
        }
    }
}
