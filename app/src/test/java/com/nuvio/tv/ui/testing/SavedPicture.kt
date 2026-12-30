package com.nuvio.tv.ui.testing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/**
 * Compares the page, with the menu or dialog over it, with its saved picture in src/test/resources/page-pictures.
 * Use made-up data and fixed times, and nothing from the network.
 *
 * Meant to change it? Delete the picture and run the test: it saves the new one and fails once. Look at it before committing it.
 */
fun ComposeContentTestRule.assertLooksAsSaved(name: String) {
    var now = halfSize()
    val file = "${name.lowercase().replace(' ', '-')}.png"
    val saved = File("src/test/resources/page-pictures", file)
    if (!saved.exists()) {
        save(now, saved)
        fail("There was no picture of $file: saved one. Look at it, commit it, and run this again.")
    }
    val before = BitmapFactory.decodeFile(saved.path)
    val new = File("build/page-pictures", file)
    var changed = changedDots(before, now)
    // Icons are read in the background: on a busy machine one wasn't there yet. A real change is still there after the wait.
    var waits = 0
    while (changed > MOST_CHANGED && waits++ < MOST_WAITS) {
        Thread.sleep(100)
        waitForIdle()
        now = halfSize()
        changed = changedDots(before, now)
    }
    if (changed > MOST_CHANGED) save(now, new)
    assertTrue("$file: $changed dots changed. Compare ${saved.path} with ${new.path}", changed <= MOST_CHANGED)
}

/** Every window on the screen in one picture, at half its size: small to keep, and a smoother edge is no change. */
private fun ComposeContentTestRule.halfSize(): Bitmap {
    val views = onAllNodes(isRoot()).fetchSemanticsNodes().map { (it.root as ViewRootForTest).view }
    return runOnUiThread {
        val whole = Bitmap.createBitmap(views.first().width, views.first().height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(whole)
        canvas.drawColor(Color.BLACK)
        views.forEachIndexed { i, view ->
            if (i > 0) canvas.drawColor(0x99000000.toInt()) // The dim Android puts behind a dialog
            view.draw(canvas)
        }
        Bitmap.createScaledBitmap(whole, whole.width / 2, whole.height / 2, true)
    }
}

private fun changedDots(before: Bitmap, now: Bitmap): Int {
    if (before.width != now.width || before.height != now.height) return Int.MAX_VALUE
    val a = IntArray(before.width * before.height)
    val b = IntArray(a.size)
    before.getPixels(a, 0, before.width, 0, 0, before.width, before.height)
    now.getPixels(b, 0, now.width, 0, 0, now.width, now.height)
    return a.indices.count { i -> listOf(0, 8, 16).any { abs((a[i] shr it and 0xFF) - (b[i] shr it and 0xFF)) > CLEARLY } }
}

private fun save(picture: Bitmap, to: File) {
    to.parentFile?.mkdirs()
    to.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

private const val CLEARLY = 12 // Less than this in a colour is not a change anyone sees
private const val MOST_CHANGED = 60
private const val MOST_WAITS = 20
