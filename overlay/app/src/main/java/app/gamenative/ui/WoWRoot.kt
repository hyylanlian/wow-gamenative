package app.gamenative.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.gamenative.powercontrol.PowerManager
import app.gamenative.theme.ThemeManager
import app.gamenative.ui.screen.PluviaScreen
import app.gamenative.ui.screen.wow.WoWForeverScreen
import app.gamenative.ui.screen.wow.auth.BattleNetBrowserLogin
import app.gamenative.ui.screen.wow.auth.BattleNetBrowserLoginHost
import app.gamenative.ui.screen.xserver.XServerScreen
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.ui.util.LocalSnackbarHostController
import app.gamenative.ui.util.SnackbarHostController
import app.gamenative.ui.util.SnackbarManager
import app.gamenative.utils.ContainerUtils
import timber.log.Timber

/**
 * The whole navigation graph of the dedicated WoW build: one launcher page and the X server.
 * Nothing else is reachable, so no store, login or library screen can appear.
 */
@Composable
fun WoWRoot() {
    val context = LocalContext.current
    val themeSpec by ThemeManager.activeSpec.collectAsStateWithLifecycle()
    PluviaTheme(spec = themeSpec) {
        val nav = rememberNavController()
        var launchedAppId by remember { mutableStateOf("") }
        var gameBackAction by remember { mutableStateOf<(() -> Unit)?>(null) }
        var exiting by remember { mutableStateOf(false) }
        val snackbarController = remember { SnackbarHostController() }

        LaunchedEffect(Unit) {
            SnackbarManager.messages.collect { snackbarController.hostState.showSnackbar(it) }
        }

        LaunchedEffect(Unit) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { app.gamenative.utils.WowContainerFiles.seed(context) }
                    .onFailure { Timber.w(it, "container file seed failed") }
                app.gamenative.utils.WowRunLog.startGuestLog(context)
                runCatching { app.gamenative.wow.input.WoWInputMigration.run(context) }
                    .onFailure { Timber.w(it, "legacy input layout migration failed") }
            }
        }

        LaunchedEffect(Unit) {
            app.gamenative.powercontrol.ThermalGuard.configure(
                app.gamenative.powercontrol.WoWPerfSettings.thermalGuard(context),
                app.gamenative.powercontrol.WoWPerfSettings.threshold(context),
            )
        }

        val mainHandler = remember { Handler(Looper.getMainLooper()) }
        fun onMain(block: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
        }

        fun leaveGame() {
            if (exiting) return
            exiting = true
            // Restore CPU/GPU before the window disappears; XServerScreen already tore the runtime down.
            runCatching { app.gamenative.powercontrol.WoWPerfRuntime.stop(context) }
                .onFailure { Timber.w(it, "WoW perf restore failed while leaving the game") }
            app.gamenative.powercontrol.ThermalGuard.stop()
            runCatching { PowerManager.stop() }
                .onFailure { Timber.w(it, "PowerManager.stop() failed while leaving the game") }
            BattleNetBrowserLogin.guestExited()
            gameBackAction = null
            exiting = false
        }

        CompositionLocalProvider(LocalSnackbarHostController provides snackbarController) {
            Surface(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = nav,
                        startDestination = PluviaScreen.WoWLauncher.route,
                    ) {
                        composable(route = PluviaScreen.WoWLauncher.route) {
                            WoWForeverScreen(
                                onLaunch = { appId ->
                                    Timber.i("wow: launching container %s", appId)
                                    launchedAppId = appId
                                    nav.navigate(PluviaScreen.XServer.route)
                                },
                            )
                        }
                        composable(route = PluviaScreen.XServer.route) {
                            val appId = launchedAppId
                            val hasContainer = remember(appId) {
                                appId.isNotEmpty() && ContainerUtils.hasContainer(context, appId)
                            }
                            if (!hasContainer) {
                                LaunchedEffect(appId) {
                                    Timber.w("[WoWRoot]: no container for '%s', returning to the launcher", appId)
                                    nav.popBackStack()
                                }
                                return@composable
                            }
                            val back = gameBackAction
                            BackHandler(enabled = back != null) { back?.invoke() }
                            XServerScreen(
                                appId = appId,
                                bootToContainer = false,
                                isOffline = true,
                                registerBackAction = { action -> onMain { gameBackAction = action } },
                                navigateBack = { onMain { nav.popBackStack() } },
                                onExit = { onComplete ->
                                    // Called from the guest-process watcher thread; Compose state and the
                                    // NavController must only be touched on the main thread.
                                    Timber.i("wow: guest exited, complete=%s", onComplete != null)
                                    app.gamenative.utils.WowRunLog.append("wow: guest exited")
                                    onMain {
                                        leaveGame()
                                        if (onComplete != null) {
                                            // External-intent launches supply the completion callback instead of
                                            // letting exit() call navigateBack itself; pop exactly once here.
                                            onComplete.invoke()
                                            nav.popBackStack()
                                        }
                                    }
                                },
                                onWindowMapped = null,
                                onGameLaunchError = { message -> SnackbarManager.show(message) },
                            )
                        }
                    }
                    SnackbarHost(
                        hostState = snackbarController.hostState,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        BattleNetBrowserLoginHost()
    }
}
