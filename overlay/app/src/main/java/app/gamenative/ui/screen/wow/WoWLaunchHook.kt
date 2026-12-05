package app.gamenative.ui.screen.wow

import android.content.Context
import app.gamenative.ui.screen.wow.auth.BattleNetBrowserLogin
import com.winlator.container.Container

/**
 * Launch-time decision for the dedicated container: a browser sign-in replaces the direct command,
 * everything else keeps the command XServerScreen resolved.
 */
object WoWLaunchHook {

    /** The container id this app owns; upstream's own containers must not be touched. */
    const val CONTAINER_ID = "CUSTOM_GAME_9420"

    fun wrap(context: Context, appId: String, container: Container, directCommand: String): String {
        if (appId != CONTAINER_ID && container.id != CONTAINER_ID) return directCommand
        if (!BattleNetBrowserLogin.enabled(context)) return directCommand
        return BattleNetBrowserLogin.start(context, container)
    }
}
