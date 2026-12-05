package app.gamenative.utils

import android.content.Context
import android.os.Environment
import timber.log.Timber
import java.io.File

/**
 * 1.4.2's modern variant downloads container patterns/extras from downloads.gamenative.app the first
 * time a container starts, synchronously inside XServerScreen. With restricted networks that call
 * blocks the UI and the process is killed. Seed the downloader's cache from files the user already
 * has (Download/wow-container-files), or from bundled assets when present.
 */
object WowContainerFiles {
    private const val ASSET_DIR = "wow_container_files"
    private val FILES = listOf(
        "container_pattern_common_20260821.tzst",
        "container_pattern_gamenative.tzst",
        "extras.tzst",
    )
    private const val IMAGE_FS = "imagefs_bionic.txz"

    /**
     * Never delete the image tree: Wine's dosdevices contain symlinks to / and /storage and a recursive
     * delete follows them. Removing only the version stamp makes ImageFsInstaller rebuild it with its
     * symlink-aware FileUtils.delete.
     */
    fun invalidateImageFsIfIncomplete(context: Context) {
        val imageFs = File(context.filesDir, "imagefs")
        if (File(imageFs, "usr/lib/libvulkan.so.1").exists()) return
        val version = File(imageFs, ".img_version")
        if (version.exists() && version.delete()) {
            Timber.i("imagefs: removed version stamp; installer will rebuild safely")
        }
    }

    fun seed(context: Context): Int {
        val cache = File(context.filesDir, "assets/container_files").apply { mkdirs() }
        val externalDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "wow-container-files",
        )
        var copied = 0
        for (name in FILES) {
            val dest = File(cache, name)
            if (dest.isFile && dest.length() > 0L) continue
            val external = File(externalDir, name)
            val ok = runCatching {
                val tmp = File(cache, "$name.part")
                val source = when {
                    external.isFile && external.length() > 0L -> external
                    else -> {
                        context.assets.open("$ASSET_DIR/$name").use { input ->
                            tmp.outputStream().use { input.copyTo(it) }
                        }
                        null
                    }
                }
                if (source != null) {
                    source.inputStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                }
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                true
            }.onFailure { Timber.w(it, "failed to seed %s from %s", name, externalDir) }.getOrDefault(false)
            if (ok) copied++
        }
        // The bionic runtime archive lives next to the imagefs, not in the container_files cache.
        val imageFsDest = File(context.filesDir, IMAGE_FS)
        val imageFsSrc = File(externalDir, IMAGE_FS)
        if (imageFsSrc.isFile && imageFsSrc.length() > 0 && (!imageFsDest.isFile || imageFsDest.length() != imageFsSrc.length())) {
            runCatching {
                imageFsSrc.inputStream().use { input -> imageFsDest.outputStream().use { input.copyTo(it) } }
                copied++
            }.onFailure { Timber.w(it, "failed to seed %s", IMAGE_FS) }
        }
        val cached = FILES.joinToString { "$it=${File(cache, it).length()}" }
        Timber.i("seed: copied=%d external=%s cache=%s [%s] imagefs=%d", copied, externalDir.absolutePath, cache.absolutePath, cached, imageFsDest.length())
        return copied
    }
}
