package com.radioaz.app

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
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

    private const val RELEASES_LIST_API =
        "https://api.github.com/repos/rashadmamedov-rgb/RadioAz/releases"

    private const val V2_TAG_PREFIX = "v2-"

    @Volatile
    var availableUpdate: ReleaseUpdateInfo? = null
        private set

    fun clearStaleUpdateIfInstalled(activity: Activity) {
        val curInfo = availableUpdate ?: return
        val currentVer = getCurrentVersionName(activity)
        if (compareVersions(curInfo.versionName, currentVer) <= 0) {
            availableUpdate = null
        }
    }

    private fun tr(activity: Activity, az: String, ru: String, en: String): String {
        val lang = try {
            Prefs(activity).languageCode
        } catch (_: Exception) {
            "ru"
        }
        return when (lang) {
            "az" -> az
            "en" -> en
            else -> ru
        }
    }

    private fun extractV2VersionName(tagName: String): String? {
        val trimmed = tagName.trim()
        return when {
            trimmed.startsWith(V2_TAG_PREFIX, ignoreCase = true) ->
                trimmed.substring(V2_TAG_PREFIX.length).removePrefix("v").removePrefix("V").trim()
            trimmed.startsWith("v2.", ignoreCase = true) || trimmed.startsWith("2.") ->
                trimmed.removePrefix("v").removePrefix("V").trim()
            else -> null
        }
    }

    fun checkForUpdates(
        activity: Activity,
        silentIfUpToDate: Boolean = true,
        onUpdateAvailable: ((ReleaseUpdateInfo) -> Unit)? = null
    ) {
        clearStaleUpdateIfInstalled(activity)
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            try {
                val url = "$RELEASES_LIST_API?per_page=20&ts=${System.currentTimeMillis()}"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    useCaches = false
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("User-Agent", "RadioAz-Updater-V2")
                }

                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    if (!silentIfUpToDate) {
                        mainHandler.post {
                            if (!activity.isFinishing) {
                                Toast.makeText(
                                    activity,
                                    tr(activity, "Yeniləmə tapılmadı", "Обновлений не найдено", "No updates found"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                    return@Thread
                }

                val bodyText = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val releasesArray = JSONArray(bodyText)
                val currentVer = getCurrentVersionName(activity)
                var bestUpdate: ReleaseUpdateInfo? = null

                for (rIdx in 0 until releasesArray.length()) {
                    val json = releasesArray.optJSONObject(rIdx) ?: continue
                    val isDraft = json.optBoolean("draft", false)
                    val isPrerelease = json.optBoolean("prerelease", false)
                    if (isDraft || isPrerelease) continue

                    val tagName = json.optString("tag_name", "").trim()
                    val remoteVer = extractV2VersionName(tagName) ?: continue
                    val notes = json.optString("body", "").trim()
                    val assets = json.optJSONArray("assets") ?: continue

                    var apkUrl = ""
                    for (i in 0 until assets.length()) {
                        val item = assets.optJSONObject(i) ?: continue
                        val name = item.optString("name", "")
                        val dl = item.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                            apkUrl = dl
                            break
                        }
                    }
                    if (apkUrl.isBlank()) continue

                    if (compareVersions(remoteVer, currentVer) > 0) {
                        val prevBest = bestUpdate
                        if (prevBest == null || compareVersions(remoteVer, prevBest.versionName) > 0) {
                            bestUpdate = ReleaseUpdateInfo(
                                tagName = tagName,
                                versionName = remoteVer,
                                apkUrl = apkUrl,
                                notes = notes
                            )
                        }
                    }
                }

                if (bestUpdate != null && compareVersions(bestUpdate.versionName, currentVer) > 0) {
                    val info = bestUpdate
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
                                    tr(
                                        activity,
                                        "Ən son versiya quraşdırılıb ($currentVer)",
                                        "Установлена актуальная версия ($currentVer)",
                                        "Latest version installed ($currentVer)"
                                    ),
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
                            Toast.makeText(
                                activity,
                                tr(activity, "Yeniləmə yoxlanışı xətası", "Ошибка проверки обновлений", "Update check failed"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }.start()
    }

    fun showUpdateDialog(activity: Activity, info: ReleaseUpdateInfo) {
        if (activity.isFinishing) return
        val currentVer = getCurrentVersionName(activity)
        if (compareVersions(info.versionName, currentVer) <= 0) {
            availableUpdate = null
            return
        }
        val availLabel = tr(activity, "Yeni versiya", "Доступна версия", "Available version")
        val curLabel = tr(activity, "Cari versiya", "Текущая версия", "Current version")
        val whatsNewLabel = tr(activity, "Yeniliklər", "Что нового", "What's new")

        val message = buildString {
            append("$availLabel: ${info.versionName}\n$curLabel: $currentVer")
            if (info.notes.isNotBlank()) {
                append("\n\n$whatsNewLabel:\n${info.notes.take(600)}")
            }
        }
        AlertDialog.Builder(activity)
            .setTitle(tr(activity, "RadioAz yenilənməsi", "Обновление RadioAz", "RadioAz Update"))
            .setMessage(message)
            .setPositiveButton(tr(activity, "Yenilə", "Обновить", "Update")) { _, _ ->
                startDownloadAndInstall(activity, info)
            }
            .setNegativeButton(tr(activity, "Sonra", "Позже", "Later"), null)
            .show()
    }

    fun startDownloadAndInstall(activity: Activity, info: ReleaseUpdateInfo) {
        if (activity.isFinishing) return
        val currentVer = getCurrentVersionName(activity)
        if (compareVersions(info.versionName, currentVer) <= 0) {
            availableUpdate = null
            return
        }

        val mainHandler = Handler(Looper.getMainLooper())
        @Suppress("DEPRECATION")
        val progressDialog = ProgressDialog(activity).apply {
            setTitle("${tr(activity, "Yüklənir", "Скачивание", "Downloading")} RadioAz ${info.versionName}")
            setMessage(tr(activity, "Yükləmə hazırlanır...", "Подготовка загрузки...", "Preparing download..."))
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(false)
            show()
        }

        Thread {
            try {
                val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
                updatesDir.listFiles()?.forEach { old ->
                    if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
                        old.delete()
                    }
                }
                val outFile = File(updatesDir, "RadioAz-${info.versionName}.apk")

                val sep = if (info.apkUrl.contains("?")) "&" else "?"
                val dlUrl = "${info.apkUrl}${sep}ts=${System.currentTimeMillis()}"
                val conn = (URL(dlUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    useCaches = false
                    connectTimeout = 10000
                    readTimeout = 20000
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("User-Agent", "RadioAz-Updater-V2")
                }

                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP ${conn.responseCode}")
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
                                        progressDialog.setMessage(
                                            "${tr(activity, "Yükləndi", "Загружено", "Downloaded")}: $pct%"
                                        )
                                    }
                                }
                            } else {
                                val mb = downloadedBytes / (1024.0 * 1024.0)
                                mainHandler.post {
                                    if (!activity.isFinishing && progressDialog.isShowing) {
                                        progressDialog.setMessage(
                                            "${tr(activity, "Yükləndi", "Загружено", "Downloaded")}: ${String.format("%.1f MB", mb)}"
                                        )
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }
                conn.disconnect()

                if (!outFile.exists() || outFile.length() < 100_000L) {
                    outFile.delete()
                    throw IllegalStateException("Invalid APK size")
                }

                mainHandler.post {
                    if (progressDialog.isShowing) {
                        progressDialog.dismiss()
                    }
                    if (!activity.isFinishing) {
                        availableUpdate = null
                        installApkFile(activity, outFile)
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (progressDialog.isShowing) {
                        progressDialog.dismiss()
                    }
                    if (!activity.isFinishing) {
                        Toast.makeText(
                            activity,
                            tr(activity, "Yeniləmə yüklənmədi", "Не удалось скачать обновление", "Failed to download update"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }.start()
    }

    private fun grantUriPermissionToInstallers(activity: Activity, uri: Uri, intent: Intent) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val targets = mutableSetOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )
        try {
            val resolved = activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved.forEach { targets.add(it.activityInfo.packageName) }
        } catch (_: Exception) {
        }
        for (pkg in targets) {
            try {
                activity.grantUriPermission(pkg, uri, flags)
            } catch (_: Exception) {
            }
        }
    }

    private fun installApkFile(activity: Activity, apkFile: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(
                    activity,
                    tr(
                        activity,
                        "Tətbiqlərin quraşdırılmasına icazə verin",
                        "Разрешите установку приложений для RadioAz",
                        "Allow installing unknown apps for RadioAz"
                    ),
                    Toast.LENGTH_LONG
                ).show()
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(permIntent)
                return
            }

            val authority = "${activity.packageName}.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(activity, authority, apkFile)

            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }
            grantUriPermissionToInstallers(activity, apkUri, viewIntent)

            try {
                activity.startActivity(viewIntent)
                return
            } catch (_: Exception) {
            }

            val activityViewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }
            grantUriPermissionToInstallers(activity, apkUri, activityViewIntent)

            try {
                activity.startActivity(activityViewIntent)
                return
            } catch (_: Exception) {
            }

            @Suppress("DEPRECATION")
            val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = apkUri
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                putExtra(Intent.EXTRA_RETURN_RESULT, false)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }
            grantUriPermissionToInstallers(activity, apkUri, installIntent)

            try {
                activity.startActivity(installIntent)
                return
            } catch (_: Exception) {
            }

            Toast.makeText(
                activity,
                "${tr(activity, "Quraşdırıcı açıla bilmədi", "Не удалось запустить установщик APK", "Failed to launch APK installer")}: ${apkFile.absolutePath}",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            Toast.makeText(
                activity,
                tr(activity, "Quraşdırıcı açıla bilmədi", "Не удалось запустить установщик APK", "Failed to launch APK installer"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun getCurrentVersionName(activity: Activity): String {
        return try {
            val pInfo = activity.packageManager.getPackageInfo(activity.packageName, 0)
            pInfo.versionName ?: "2.0.0"
        } catch (_: Exception) {
            "2.0.0"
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
