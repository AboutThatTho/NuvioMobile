package com.nuvio.tv.launcher

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.model.KeyPath
import com.airbnb.lottie.value.LottieValueCallback
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppIconOption

/**
 * The start-up animation for each app icon colour. Every animation holds the word LAUNCHER twice:
 * white (layer "LAUNCHER", shown by default) and in the icon's colours (layer "LAUNCHER_COLOR",
 * hidden). [applyLauncherColour] swaps which one shows.
 */
object AppIconSplash {
    const val PREFS = "livetv_app_icon"
    const val KEY_LAUNCHER_FOLLOWS_COLOUR = "launcher_follows_icon_color"

    @RawRes
    fun animation(option: AppIconOption): Int = when (option) {
        AppIconOption.ORIGINAL -> R.raw.splash
        AppIconOption.ARCTIC_BLUE -> R.raw.splash_arctic_blue
        AppIconOption.EMERALD -> R.raw.splash_emerald
        AppIconOption.ROSE_GOLD -> R.raw.splash_rose_gold
        AppIconOption.COPPER -> R.raw.splash_copper
        AppIconOption.GRAPHITE -> R.raw.splash_graphite
    }

    @DrawableRes
    fun logo(option: AppIconOption): Int = when (option) {
        AppIconOption.ORIGINAL -> R.drawable.ic_splash_logo
        AppIconOption.ARCTIC_BLUE -> R.drawable.ic_splash_logo_arctic_blue
        AppIconOption.EMERALD -> R.drawable.ic_splash_logo_emerald
        AppIconOption.ROSE_GOLD -> R.drawable.ic_splash_logo_rose_gold
        AppIconOption.COPPER -> R.drawable.ic_splash_logo_copper
        AppIconOption.GRAPHITE -> R.drawable.ic_splash_logo_graphite
    }

    fun launcherFollowsColour(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LAUNCHER_FOLLOWS_COLOUR, false)

    /** The colour picked in Appearance > App icon (saved when it is picked). */
    fun selectedOption(context: Context): AppIconOption =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("color", null)
            ?.let { name -> AppIconOption.entries.firstOrNull { it.name == name } }
            ?: AppIconOption.ORIGINAL

    /** The start-up animation for the chosen icon colour and LAUNCHER setting. */
    internal fun launchAnimation(context: Context) = selectedOption(context).let {
        com.nuvio.tv.ui.components.LaunchAnimationState(animation(it), logo(it), launcherFollowsColour(context))
    }

    fun applyLauncherColour(lottie: LottieDrawable, coloured: Boolean) =
        setOpacities(coloured) { layer, value -> lottie.addValueCallback(KeyPath(layer), LottieProperty.TRANSFORM_OPACITY, LottieValueCallback(value)) }

    fun applyLauncherColour(view: LottieAnimationView, coloured: Boolean) =
        setOpacities(coloured) { layer, value -> view.addValueCallback(KeyPath(layer), LottieProperty.TRANSFORM_OPACITY, LottieValueCallback(value)) }

    private inline fun setOpacities(coloured: Boolean, set: (String, Int) -> Unit) {
        set("LAUNCHER", if (coloured) 0 else 100)
        set("LAUNCHER_COLOR", if (coloured) 100 else 0)
    }
}
