package app.gamenative.wow.input

import android.content.Context

/**
 * Adaptation-layer stand-in for DroidDeck's SessionPrefs controller selection. This app always
 * presents the Steam Deck gamepad artwork, so the controller choice is a fixed constant.
 */
object WoWDeckPrefs {
    const val CONTROLLER_DECK = "deck"
    const val CONTROLLER_XBOX360 = "xbox360"
    const val CONTROLLER_STEAM = "steamcontroller"
    const val CONTROLLER_DS4 = "dualshock4"
    const val CONTROLLER_DUALSENSE = "dualsense"

    fun steamController(context: Context): String = CONTROLLER_DECK
}
