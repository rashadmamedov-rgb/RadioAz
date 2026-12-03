package com.radioaz.app

import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object UpdateChecker {
    private const val REPO_OWNER = "rashadmamedov-rgb"
    private const val REPO_NAME = "RadioAz"
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun checkForUpdates(context: Context, silentIfUpToDate: Boolean = true) {
        val currentVersion = getCurrentVersionName(context)
        executor.execute {
            try {
                val apiUrl = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
                val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "RadioAz-Updater")
                }
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(text)
                    val tag = json.optString("tag_name", "").removePrefix("v").removePrefix("V").trim()
                    val notes = json.optString("body", "").trim()
                    val assets = json.optJSONArray("assets")
                    var apkUrl: String? = null
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val item = assets.optJSONObject(i) ?: continue
                            val name = item.optString("name", "")
                            val dl = item.optString("browser_download_url", "")
                            if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                                apkUrl = dl
                                break
                            }
                        }
                    }
                    conn.disconnect()

                    val hasUpdate = tag.isNotBlank() && compareVersions(tag, currentVersion) > 0 && apkUrl != null
                    mainHandler.post {
                        if (hasUpdate && apkUrl != null) {
                            showUpdateDialog(context, tag, notes, apkUrl)
                        } else if (!silentIfUpToDate) {
                            Toast.makeText(
                                context,
                                "Установлена актуальная версия ($currentVersion)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    return@execute
                }
                conn.disconnect()
            } catch (_: Exception) {
            }

            if (!silentIfUpToDate) {
                mainHandler.post {
                    Toast.makeText(
                        context,
                        "Не удалось проверить обновления",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun getCurrentVersionName(context: Context): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.5.6"
        } catch (_: Exception) {
            "1.5.6"
        }
    }

    private fun compareVersions(remote: String, local: String): Int {
        val rParts = remote.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val lParts = local.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }

    private fun showUpdateDialog(context: Context, versionName: String, notes: String, apkUrl: String) {
        if (context is android.app.Activity && (context.isFinishing || context.isDestroyed)) return
        val curVer = getCurrentVersionName(context)
        val header = "Доступна новая версия $versionName (текущая: $curVer)."
        val msg = if (notes.isNotBlank()) {
            header + "\n\n" + notes
        } else {
            "$header Скачать и установить?"
        }
        AlertDialog.Builder(context)
            .setTitle("Обновление RadioAz $versionName")
            .setMessage(msg)
            .setPositiveButton("Обновить") { _, _ ->
                downloadAndInstall(context, versionName, apkUrl)
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun downloadAndInstall(context: Context, versionName: String, apkUrl: String) {
        val progress = if (context is android.app.Activity && !context.isFinishing) {
            ProgressDialog(context).apply {
                setTitle("Скачивание RadioAz $versionName")
                setMessage("Загрузка обновления...")
                setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
                max = 100
                progress = 0
                setCancelable(false)
                show()
            }
        } else null

        executor.execute {
            try {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                val outFile = File(updatesDir, "RadioAz-$versionName.apk")
                val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                }
                if (conn.responseCode == 200) {
                    val total = conn.contentLength.coerceAtLeast(0)
                    var readTotal = 0L
                    conn.inputStream.use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                readTotal += n
                                if (total > 0) {
                                    val pct = ((readTotal * 100) / total).toInt().coerceIn(0, 100)
                                    mainHandler.post { progress?.progress = pct }
                                }
                            }
                            output.flush()
                        }
                    }
                    conn.disconnect()

                    mainHandler.post {
                        progress?.dismiss()
                        installApk(context, outFile)
                    }
                    return@execute
                }
                conn.disconnect()
            } catch (_: Exception) {
            }

            mainHandler.post {
                progress?.dismiss()
                Toast.makeText(
                    context,
                    "Ошибка загрузки обновления",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun installApk(context: Context, apkFile: File) {
        try {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Не удалось запустить установщик: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
