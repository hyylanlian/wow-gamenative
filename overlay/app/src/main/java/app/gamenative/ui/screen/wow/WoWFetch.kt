package app.gamenative.ui.screen.wow

import app.gamenative.utils.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * Small download helper for the WoW module (add-on sources, driver archives, self-update). Upstream's
 * `Net` owns the clients; this only adds the progress-reporting file download the module needs and the
 * old fork kept on its own copy of `Net`.
 */
object WoWFetch {

    suspend fun file(url: String, dest: File, onProgress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        val tmp = File(dest.absolutePath + ".part")
        try {
            Net.http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val body = response.body ?: error("empty body")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0) onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            check(tmp.renameTo(dest)) { "could not move the download into ${dest.name}" }
            onProgress(1f)
        } finally {
            tmp.delete()
        }
    }
}
