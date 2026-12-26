package com.nuvio.tv.quest

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Compose's [Dialog], and in the VR theater the same thing on the theater's screen: Android would open Compose's own on
 * the headset's display, which nobody sees in VR. The shared dialogs import it as `Dialog`.
 */
@Composable
fun HostDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) {
    if (!QuestVr.on) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties, content = content)
        return
    }
    val view = LocalView.current
    val parent = rememberCompositionContext()
    val dismiss by rememberUpdatedState(onDismissRequest)
    val current by rememberUpdatedState(content)
    DisposableEffect(view) {
        val dialog = QuestDialog(view, parent, properties, { dismiss() }) { current() }
        val shown = runCatching { dialog.show() }.onFailure { android.util.Log.e("NuvioVR", "dialog", it) }.isSuccess
        if (shown) QuestVr.dialogs += dialog
        onDispose {
            QuestVr.dialogs -= dialog
            dialog.close()
        }
    }
}

class QuestDialog(
    from: View,
    parent: CompositionContext,
    properties: DialogProperties,
    private val dismissed: () -> Unit,
    content: @Composable () -> Unit,
) : ComponentDialog(TheaterContext(from.context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)) {
    private val layout: DialogLayout

    init {
        val window = checkNotNull(window)
        window.requestFeature(Window.FEATURE_NO_TITLE)
        window.setBackgroundDrawable(ColorDrawable(0))
        window.setType(QuestVr.windowType)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.6f)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        layout = DialogLayout(context, window)
        layout.setViewTreeLifecycleOwner(from.findViewTreeLifecycleOwner())
        layout.setViewTreeViewModelStoreOwner(from.findViewTreeViewModelStoreOwner())
        layout.setViewTreeSavedStateRegistryOwner(from.findViewTreeSavedStateRegistryOwner())
        layout.setParentCompositionContext(parent)
        layout.body = {
            var bounds by remember { mutableStateOf(Rect.Zero) }
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { if (properties.dismissOnClickOutside && !bounds.contains(it)) dismissed() }
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    (if (properties.usePlatformDefaultWidth) Modifier.widthIn(max = 560.dp) else Modifier)
                        .onGloballyPositioned { bounds = it.boundsInParent() }
                ) { content() }
            }
        }
        setContentView(layout, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setCanceledOnTouchOutside(false)
        onBackPressedDispatcher.addCallback(this) { if (properties.dismissOnBackPress) dismissed() }
    }

    fun close() {
        layout.disposeComposition()
        runCatching { dismiss() }
    }
}

/** Holds a dialog's content; screens look for its window through [DialogWindowProvider], as with Compose's own. */
private class DialogLayout(context: Context, override val window: Window) : AbstractComposeView(context), DialogWindowProvider {
    var body: @Composable () -> Unit by mutableStateOf({})

    @Composable
    override fun Content() = body()
}
