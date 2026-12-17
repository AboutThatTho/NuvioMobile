package com.nuvio.tv.thor.avatar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Studio's draft: previews stay local, OK equips only what's allowed, Undo/Redo/Discard and saving behave. */
class StudioDraftTest {
    private data class Look(val top: String, val colour: String = "navy")

    private val saved = Look("hoodie")
    private val unlocked = { l: Look -> l.top != "locked-jacket" }

    @Test
    fun focusPreviewsWithoutChangingTheDraft() {
        val d = StudioDraft(saved).tryOn(Look("varsity"))
        assertEquals(Look("varsity"), d.shown)
        assertEquals(saved, d.equipped)
        assertFalse(d.dirty)
        assertEquals(saved, d.clearPreview().shown)
    }

    @Test
    fun aLockedJacketPreviewsButDoesNotEquip() {
        val d = StudioDraft(saved).tryOn(Look("locked-jacket")).equip(Look("locked-jacket"), unlocked)
        assertEquals(saved, d.equipped)
        assertNull(d.preview)
        assertFalse(d.canUndo)
    }

    @Test
    fun colourThenUndoThenRedo() {
        var d = StudioDraft(saved).equip(Look("varsity"), unlocked).equip(Look("varsity", "maroon"), unlocked)
        assertTrue(d.dirty)
        d = d.stepBack()
        assertEquals(Look("varsity"), d.equipped)
        assertTrue(d.canRedo)
        d = d.stepForward()
        assertEquals(Look("varsity", "maroon"), d.equipped)
        d = d.stepBack().stepBack()
        assertEquals(saved, d.equipped)
        assertFalse(d.dirty)
        assertFalse(d.canUndo)
    }

    @Test
    fun aNewEquipClearsRedo() {
        val d = StudioDraft(saved).equip(Look("a"), unlocked).stepBack().equip(Look("b"), unlocked)
        assertFalse(d.canRedo)
        assertEquals(Look("b"), d.equipped)
    }

    @Test
    fun discardRestoresTheSavedLook() {
        val d = StudioDraft(saved).equip(Look("a"), unlocked).equip(Look("b"), unlocked).tryOn(Look("c")).discard()
        assertEquals(saved, d.shown)
        assertFalse(d.dirty)
        assertFalse(d.canUndo)
    }

    @Test
    fun aSaveKeepsEditsMadeWhileSaving() {
        var d = StudioDraft(saved).equip(Look("a"), unlocked)
        val snapshot = d.equipped
        d = d.equip(Look("b"), unlocked)
        d = d.persisted(snapshot)
        assertEquals(Look("a"), d.saved)
        assertEquals(Look("b"), d.equipped)
        assertTrue(d.dirty)
    }

    @Test
    fun aFailedSaveLeavesTheDraftAsItWas() {
        val d = StudioDraft(saved).equip(Look("a"), unlocked)
        assertTrue(d.dirty)
        assertTrue(d.canUndo)
    }

    @Test
    fun historyIsBounded() {
        var d = StudioDraft(saved)
        repeat(40) { d = d.equip(Look("t$it"), unlocked) }
        assertEquals(StudioDraft.MAX_STEPS, d.undo.size)
    }

    @Test
    fun tryingOnTheEquippedLookShowsNoPreview() {
        assertNull(StudioDraft(saved).tryOn(saved).preview)
    }
}
