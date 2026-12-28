package com.nuvio.tv.core.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IconChoiceTest {

    @Test
    fun `a pack choice round trips`() {
        val choice = IconChoice.fromPack("com.example.pack", "netflix_banner")
        assertEquals("com.example.pack" to "netflix_banner", IconChoice.parse(choice))
    }

    @Test
    fun `system and unknown choices are not pack choices`() {
        assertNull(IconChoice.parse(IconChoice.SYSTEM))
        assertNull(IconChoice.parse(null))
        assertNull(IconChoice.parse("iconpack:onlyone"))
        assertNull(IconChoice.parse("iconpack::drawable"))
    }

    @Test
    fun `the key changes with the pack and with the apps own choice`() {
        val base = IconChoice.key(null, null)
        assertNotEquals(base, IconChoice.key("com.example.pack", null))
        assertNotEquals(base, IconChoice.key(null, IconChoice.SYSTEM))
        assertNotEquals(IconChoice.key("a", "b"), IconChoice.key("b", "a"))
    }

    @Test
    fun `Nuvio Launcher Icons is used until something else is chosen`() {
        val own = IconPackManager.DEFAULT_PACK
        assertEquals(own, IconChoice.pack(null) { it == own })
        assertNull("not installed", IconChoice.pack(null) { false })
        assertNull("the apps' own icons were chosen", IconChoice.pack("") { true })
        assertEquals("com.example.pack", IconChoice.pack("com.example.pack") { true })
    }

    @Test
    fun `an app's own icons are offered first, then those named after it`() {
        val every = listOf("netflix", "netflix_icon", "my_sky", "sky_news", "sky", "sky_icon", "skyline")
        assertEquals(listOf("sky", "sky_icon", "my_sky", "sky_news"), IconChoice.firstFor("Sky", "sky", every))
        assertEquals(listOf("netflix", "netflix_icon"), IconChoice.firstFor("Netflix", null, every))
        assertEquals(emptyList<String>(), IconChoice.firstFor("Other", null, every))
    }

    @Test
    fun `choices survive being saved with the label codec`() {
        val saved = mapOf(
            "com.netflix.ninja" to IconChoice.fromPack("com.example.pack", "netflix"),
            "com.plexapp.android" to IconChoice.SYSTEM
        )
        assertEquals(saved, AppLabels.decode(AppLabels.encode(saved)))
    }
}
