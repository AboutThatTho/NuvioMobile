package com.nuvio.tv.quest

import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.openParty

/** What the launcher's screens and the VR room know about each other. Everything here is used on the main thread. */
object QuestVr {
    /** The app runs inside the VR theater ([QuestVrActivity]); false everywhere else. */
    @Volatile var on: Boolean = false

    /** The window manager and window type of the theater's screen, for the launcher's own dialogs. */
    var windowManager: WindowManager? = null
    var windowType: Int = WindowManager.LayoutParams.TYPE_APPLICATION

    /** The dialogs open over the launcher, the newest last: it gets the pointer and the keys. */
    val dialogs = ArrayList<QuestDialog>()

    /** The launcher's side menu, drawn on the left tablet. */
    var menu: List<DrawerItem> = emptyList()
        private set
    var selected: String? = null
        private set
    var profileName: String = ""
        private set
    private var select: ((DrawerItem) -> Unit)? = null
    var onMenuChanged: (() -> Unit)? = null

    /** A film or channel fills the screen. */
    var watching: Boolean = false
        private set

    /** The film's own play, pause and skip ([QuestMediaKeys]); null when no film is open. */
    var playerKeys: ((android.view.KeyEvent) -> Boolean)? = null

    /** Where the film is and how long it runs, in milliseconds, and which one it is (this opening of this video from this source); null: no film, or it can't be wound (live television). */
    class Film(val at: Long, val long: Long, val id: String)
    var film: (() -> Film?)? = null
    var seekTo: ((Long) -> Unit)? = null

    /** A list or a menu of the player is open over the film: the thumbstick scrolls it and A picks from it. */
    var panelOpen: (() -> Boolean)? = null

    /** The film's subtitles: what shows now, and how large and how high. [pictures]: they come as pictures, which keep their size. */
    class Captions(val on: Boolean, val name: String, val size: Int, val height: Int, val pictures: Boolean)

    /** A size and height to look at before they are kept. */
    data class Look(val size: Int, val height: Int)

    /** What the player does with subtitles. */
    interface CaptionPlayer {
        fun now(): Captions
        fun toggle()
        /** The player's own list of tracks and languages. */
        fun list()
        fun timing()
        fun keep(look: Look)
    }

    /** Null when no film is open. */
    var captions: CaptionPlayer? = null

    /** Subtitles are shown like this while the viewer is choosing; null: as they are kept. */
    var trying by androidx.compose.runtime.mutableStateOf<Look?>(null)

    internal fun tried(style: com.nuvio.tv.data.local.SubtitleStyleSettings) = trying?.takeIf { on }?.let { style.copy(size = it.size, verticalOffset = it.height) } ?: style

    /** The sleep timer waits for the end of what plays: nothing new starts after it. */
    var stopsAtEnd: Boolean = false
        private set

    /** The viewer sleeps: nothing may start by itself. */
    var asleep: Boolean = false

    /** Called when what played is over and [stopsAtEnd] was set. */
    var onStop: (() -> Unit)? = null
    /** The player takes back a next episode that is about to start; null when no film is open. */
    var keepFromNext: (() -> Unit)? = null

    fun stopAtEnd(yes: Boolean) { stopsAtEnd = yes && on; if (stopsAtEnd) keepFromNext?.invoke() }

    /** What plays is over, or the party goes on to the next: true when the viewer wanted to stop here. */
    fun stopHere(): Boolean {
        if (!on || !stopsAtEnd) return false
        stopsAtEnd = false
        asleep = true
        onStop?.invoke()
        return true
    }

    /** The next or the previous channel; null when no channel is on. */
    var channel: ((Int) -> Unit)? = null

    /** Opens what the party watches, and starts a party for the film that is open (null: no film, or it can't have one). */
    internal var watchParty: ((com.nuvio.tv.core.party.ActiveParty) -> Unit)? = null
    var startParty: (() -> Unit)? = null

    /** The page that is open. */
    internal var route: String? = null

    fun open(item: DrawerItem) { select?.invoke(item) }
    fun goHome() { menu.firstOrNull { it.route == Screen.Home.route }?.let(::open) }

    /** Search keeps Back to itself (it goes back to the text box, for a remote): here it leads Home, as on every menu page. */
    fun backFromSearch(): Boolean {
        if (route != Screen.Search.route || dialogs.isNotEmpty()) return false
        open(menu.firstOrNull { it.route == Screen.Home.route } ?: return false)
        return true
    }

    internal fun publish(items: List<DrawerItem>, selectedRoute: String?, profile: String, watchingNow: Boolean, onSelect: (DrawerItem) -> Unit) {
        select = onSelect
        val changed = items != menu || selectedRoute != selected || profile != profileName || watchingNow != watching
        menu = items; selected = selectedRoute; profileName = profile; watching = watchingNow
        if (changed) onMenuChanged?.invoke()
    }
}

/**
 * The launcher's pages in the theater: the whole screen, with no side menu on it. The menu is on a tablet of its own
 * beside the viewer ([QuestVr.menu]). Back on a menu page goes to Home; Home is where it ends.
 */
@Composable
fun QuestScaffold(
    navController: NavHostController,
    startDestination: String,
    currentRoute: String?,
    rootRoutes: Set<String>,
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    profileName: String,
    onSelect: (DrawerItem) -> Unit,
) {
    val liveFull by com.nuvio.tv.livetv.ui.LiveTvFullscreen.active.collectAsState()
    val watching = liveFull || currentRoute?.startsWith("player/") == true || currentRoute == Screen.LiveTvMultiview.route || currentRoute == Screen.SportsMultiview.route
    SideEffect { QuestVr.watchParty = { navController.openParty(it) }; QuestVr.route = currentRoute; QuestVr.publish(drawerItems, selectedDrawerRoute, profileName, watching, onSelect) }
    Box(Modifier.fillMaxSize()) {
        com.nuvio.tv.mobile.AppPages(
            navController = navController,
            startDestination = startDestination,
            hideBuiltInHeaders = false,
            discoverInMenu = drawerItems.any { it.route == Screen.Discover.route },
        )
        BackHandler(enabled = currentRoute in rootRoutes && !liveFull) {
            drawerItems.firstOrNull { it.route == Screen.Home.route && currentRoute != Screen.Home.route }?.let(onSelect)
        }
    }
}

/** A context whose windows open on the theater's screen instead of the headset's own (which nobody sees in VR). */
internal class TheaterContext(base: Context, theme: Int) : android.view.ContextThemeWrapper(base, theme) {
    override fun getSystemService(name: String): Any? =
        if (name == Context.WINDOW_SERVICE) QuestVr.windowManager ?: super.getSystemService(name) else super.getSystemService(name)
}
