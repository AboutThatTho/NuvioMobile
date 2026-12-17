package com.nuvio.tv.thor.avatar

/**
 * The Nuvitar Studio's working copy of a look: what's [saved], what's [equipped] in the draft, a [preview] while an
 * option has focus, and Undo/Redo. Nothing here is persisted: previews stay local, and only [equipped] is saved.
 * Plain Kotlin (tested on the JVM); [T] is an immutable look.
 */
data class StudioDraft<T : Any>(
    val saved: T,
    val equipped: T = saved,
    val preview: T? = null,
    val undo: List<T> = emptyList(),
    val redo: List<T> = emptyList(),
) {
    /** What the stage shows: the focused option if there is one, else the draft. */
    val shown: T get() = preview ?: equipped

    /** The draft differs from what's saved. */
    val dirty: Boolean get() = equipped != saved

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    /** Moving onto an option tries it on (locked ones too: looking is free). */
    fun tryOn(value: T): StudioDraft<T> = if (value == equipped) copy(preview = null) else copy(preview = value)

    fun clearPreview(): StudioDraft<T> = if (preview == null) this else copy(preview = null)

    /** OK on an option: equips it in the draft, if [allowed] (unlocked and compatible). */
    fun equip(value: T, allowed: (T) -> Boolean): StudioDraft<T> {
        if (!allowed(value) || value == equipped) return clearPreview()
        return copy(equipped = value, preview = null, undo = (undo + equipped).takeLast(MAX_STEPS), redo = emptyList())
    }

    fun stepBack(): StudioDraft<T> = undo.lastOrNull()?.let {
        copy(equipped = it, preview = null, undo = undo.dropLast(1), redo = (redo + equipped).takeLast(MAX_STEPS))
    } ?: clearPreview()

    fun stepForward(): StudioDraft<T> = redo.lastOrNull()?.let {
        copy(equipped = it, preview = null, redo = redo.dropLast(1), undo = (undo + equipped).takeLast(MAX_STEPS))
    } ?: clearPreview()

    /** Back to the saved look, with no history. */
    fun discard(): StudioDraft<T> = StudioDraft(saved)

    /**
     * A save of [snapshot] went through. Edits made while it was saving are kept (the draft may have moved on);
     * a failed save never calls this, so the draft stays as it was.
     */
    fun persisted(snapshot: T): StudioDraft<T> = copy(saved = snapshot)

    companion object {
        const val MAX_STEPS = 24
    }
}
