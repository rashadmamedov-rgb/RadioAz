package com.radioaz.app

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

object UpdateChecker {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/rashadmamedov-rgb/RadioAz/releases/latest"

    @Volatile
    var availableUpdate: ReleaseUpdateInfo? = null
        private set

    fun checkForUpdates(
        activity: Activity,
        silentIfUpToDate: Boolean = true,
        onUpdateAvailable: ((ReleaseUpdateInfo) -> Unit)? = null
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            try {
                val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "RadioAz-Updater")
                }

                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    if (!silentIfUpToDate) {
                        mainHandler.post {
                            if (!activity.isFinishing) {
                                Toast.makeText(activity, "Обновлений не найдено", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    return@Thread
                }

                val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(bodyText)
                val tagName = json.optString("tag_name", "").trim()
                val remoteVer = tagName.removePrefix("v").removePrefix("V").trim()
                val notes = json.optString("body", "").trim()
                val assets = json.optJSONArray("assets")

                var apkUrl = ""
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

                val currentVer = getCurrentVersionName(activity)
                val isNewer = remoteVer.isNotBlank() && apkUrl.isNotBlank() && compareVersions(remoteVer, currentVer) > 0

                if (isNewer) {
                    val info = ReleaseUpdateInfo(
                        tagName = tagName,
                        versionName = remoteVer,
                        apkUrl = apkUrl,
                        notes = notes
                    )
                    availableUpdate = info
                    mainHandler.post {
                        if (!activity.isFinishing) {
                            onUpdateAvailable?.invoke(info)
                            if (onUpdateAvailable == null) {
                                showUpdateDialog(activity, info)
                            }
                        }
                    }
                } else {
                    availableUpdate = null
                    if (!silentIfUpToDate) {
                        mainHandler.post {
                            if (!activity.isFinishing) {
                                Toast.makeText(
                                    activity,
                                    "Установлена актуальная версия ($currentVer)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                if (!silentIfUpToDate) {
                    mainHandler.post {
                        if (!activity.isFinishing) {
                            Toast.makeText(activity, "Ошибка проверки обновлений", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }.start()
    }

    fun showUpdateDialog(activity: Activity, info: ReleaseUpdateInfo) {
        if (activity.isFinishing) return
        val currentVer = getCurrentVersionName(activity)
        val message = buildString {
            append("Доступна версия: ${info.versionName}\nТекущая версия: $currentVer")
            if (info.notes.isNotBlank()) {
                append("\n\nЧто нового:\n${info.notes.take(600)}")
            }
        }
        AlertDialog.Builder(activity)
            .setTitle("Обновление RadioAz")
            .setMessage(message)
            .setPositiveButton("Обновить") { _, _ ->
                startDownloadAndInstall(activity, info)
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    fun startDownloadAndInstall(activity: Activity, info: ReleaseUpdateInfo) {
        if (activity.isFinishing) return
        val mainHandler = Handler(Looper.getMainLooper())
        @Suppress("DEPRECATION")
        val progressDialog = ProgressDialog(activity).apply {
            setTitle("Скачивание RadioAz ${info.versionName}")
            setMessage("Подготовка загрузки...")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(false)
            show()
        }

        Thread {
            try {
                val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
                val outFile = File(updatesDir, "RadioAz-${info.versionName}.apk")

                val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10000
                    readTimeout = 20000
                    setRequestProperty("User-Agent", "RadioAz-Updater")
                }

                val totalBytes = conn.contentLength.toLong()
                var downloadedBytes = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                mainHandler.post {
                                    if (!activity.isFinishing && progressDialog.isShowing) {
                                        progressDialog.progress = pct
                                        progressDialog.setMessage("Загружено: $pct%")
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }
                conn.disconnect()

                mainHandler.post {
                    if (progressDialog.isShowing) {
                        progressDialog.dismiss()
                    }
                    if (!activity.isFinishing) {
                        installApkFile(activity, outFile)
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (progressDialog.isShowing) {
                        progressDialog.dismiss()
                    }
                    if (!activity.isFinishing) {
                        Toast.makeText(activity, "Не удалось скачать обновление", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    private fun installApkFile(activity: Activity, apkFile: File) {
        try {
            val authority = "${activity.packageName}.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(activity, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(activity, "Не удалось запустить установщик APK", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getCurrentVersionName(activity: Activity): String {
        return try {
            val pInfo = activity.packageManager.getPackageInfo(activity.packageName, 0)
            pInfo.versionName ?: "1.5.6"
        } catch (_: Exception) {
            "1.5.6"
        }
    }

    private fun compareVersions(remote: String, local: String): Int {
        val rParts = remote.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val lParts = local.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }
}
