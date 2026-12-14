package at.noodlefun.checklist.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object ApkDownloader {

    /**
     * Laedt die APK in den App-Cache, prueft die SHA-256-Summe und gibt die fertige Datei zurueck.
     * [onProgress] liefert 0..1 (null, wenn die Dateigroesse unbekannt ist).
     */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "noodlefun-checklist-${info.versionCode}.apk")
        val part = File(dir, target.name + ".part")

        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            useCaches = false
        }
        try {
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var lastPercent = -1

            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        ensureActive()
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(done.toFloat() / total.toFloat())
                            }
                        } else if (lastPercent != -2) {
                            lastPercent = -2
                            onProgress(null)
                        }
                    }
                }
            }

            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (info.sha256 != null && hex != info.sha256) {
                part.delete()
                throw IOException("Pruefsumme stimmt nicht")
            }
            if (!part.renameTo(target)) {
                part.delete()
                throw IOException("Datei konnte nicht gespeichert werden")
            }
            target
        } finally {
            conn.disconnect()
        }
    }
}
