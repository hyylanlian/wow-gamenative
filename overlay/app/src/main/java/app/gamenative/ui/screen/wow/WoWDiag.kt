package app.gamenative.ui.screen.wow

import android.content.Context
import android.os.Environment
import timber.log.Timber
import java.io.File

/** Copies the client's own logs next to Download so a failed launch can be inspected without app-private access. */
object WoWDiag {
    fun snapshot(context: Context, gameRoot: File) {
        runCatching {
            val out = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "wow-diag")
            out.mkdirs()
            val candidates = listOf(
                File(gameRoot, "_forever_/Logs"),
                File(gameRoot, "_forever_/Errors"),
                File(gameRoot, "_forever_/WTF"),
                File(gameRoot, "_forever_/.build.info"),
                File(gameRoot, "Logs"),
                File(gameRoot, "Errors"),
            )
            for (src in candidates) copy(src, out)
            Timber.i("wow-diag: snapshot written to ${out.absolutePath}")
        }.onFailure { Timber.w(it, "wow-diag: snapshot failed") }
    }

    private fun copy(src: File, out: File) {
        when {
            src.isFile -> {
                if (src.length() <= 8L * 1024 * 1024) src.copyTo(File(out, src.name), overwrite = true)
            }
            src.isDirectory -> {
                val files = src.listFiles()?.sortedByDescending { it.lastModified() }?.take(20).orEmpty()
                for (f in files) if (f.isFile && f.length() <= 8L * 1024 * 1024) f.copyTo(File(out, f.name), overwrite = true)
                files.filter { it.isDirectory }.forEach { copy(it, out) }
            }
        }
    }
}
