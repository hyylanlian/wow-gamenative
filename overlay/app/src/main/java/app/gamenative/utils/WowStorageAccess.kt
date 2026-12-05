package app.gamenative.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import timber.log.Timber

/**
 * Android 11+ All-files access. The permission must be declared in the manifest or the
 * Settings toggle is missing entirely; request() then falls back to the app's details page.
 */
object WowStorageAccess {
    fun isGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    fun request(context: Context): Boolean {
        val app = context.applicationContext
        val packageUri = Uri.parse("package:${app.packageName}")
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri))
                add(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
        }
        candidates.forEach { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                app.startActivity(intent)
                return true
            } catch (e: Exception) {
                Timber.tag("WowStorageAccess").w(e, "Cannot open %s", intent.action)
            }
        }
        return false
    }
}
