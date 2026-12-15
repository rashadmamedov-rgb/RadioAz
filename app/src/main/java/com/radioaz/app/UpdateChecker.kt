package com.radioaz.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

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
    private const val UPDATES_SUBDIR = "updates"

    @Volatile
    var availableUpdate: ReleaseUpdateInfo? = null
        private set

    @Volatile
    private var activeActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var pendingInstallApkPath: String? = null

    @Volatile
    private var awaitingUnknownSourcesReturn: Boolean = false

    private val unknownSourcesPromptedPaths: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    private val mainHandler = Handler(Looper.getMainLooper())

    fun attachActivity(activity: Activity) {
        activeActivityRef = WeakReference(activity)
    }

    private fun getCacheUpdatesDir(context: Context): File {
        val dir = File(context.cacheDir, UPDATES_SUBDIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun getExternalDownloadsUpdatesDir(context: Context): File? {
        return try {
            val baseDownloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null
            if (!baseDownloads.exists() && !baseDownloads.mkdirs()) {
                return null
            }
            if (!baseDownloads.canWrite()) {
                return null
            }
            baseDownloads
        } catch (_: Exception) {
            null
        }
    }

    private fun getUpdatesDir(context: Context): File {
        return getExternalDownloadsUpdatesDir(context) ?: getCacheUpdatesDir(context)
    }

    fun clearStaleUpdateIfInstalled(context: Context) {
        val curInfo = availableUpdate ?: return
        val currentVer = getCurrentVersionName(context)
        if (compareVersions(curInfo.versionName, currentVer) <= 0) {
            availableUpdate = null
            pendingInstallApkPath = null
            awaitingUnknownSourcesReturn = false
            unknownSourcesPromptedPaths.clear()
        }
    }

    fun resumePendingInstallIfNeeded(activity: Activity) {
        activeActivityRef = WeakReference(activity)
        clearStaleUpdateIfInstalled(activity)

        val path = pendingInstallApkPath
        if (path.isNullOrBlank()) {
            awaitingUnknownSourcesReturn = false
            return
        }

        val file = File(path)
        if (!file.exists() || file.length() <= 100_000L) {
            pendingInstallApkPath = null
            awaitingUnknownSourcesReturn = false
            return
        }

        val wasAwaiting = awaitingUnknownSourcesReturn
        awaitingUnknownSourcesReturn = false
        pendingInstallApkPath = null

        if (!canInstallUnknownApks(activity) && wasAwaiting) {
            Toast.makeText(
                activity,
                tr(
                    activity,
                    "Naməlum mənbələrdən quraşdırma icazəsi verilmədi — quraşdırıcı açılır",
                    "Разрешение не подтверждено — запускаем установщик",
                    "Permission not confirmed — launching installer"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }

        mainHandler.postDelayed({
            if (!activity.isFinishing && !activity.isDestroyed) {
                launchApkInstallerDirectly(activity, file)
            } else {
                launchApkInstallerDirectly(activity.applicationContext, file)
            }
        }, 200L)
    }

    private fun canInstallUnknownApks(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.packageManager.canRequestPackageInstalls()
            } catch (_: Exception) {
                true
            }
        } else {
            true
        }
    }

    private fun resolveApkContentUri(context: Context, apkFile: File): Uri? {
        val authority = "${context.packageName}.fileprovider"
        return try {
            FileProvider.getUriForFile(context, authority, apkFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun prepareUnknownSourcesOrProceed(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        if (canInstallUnknownApks(context)) {
            awaitingUnknownSourcesReturn = false
            return true
        }

        val absPath = apkFile.absolutePath
        if (unknownSourcesPromptedPaths.contains(absPath)) {
            awaitingUnknownSourcesReturn = false
            return true
        }
        unknownSourcesPromptedPaths.add(absPath)

        pendingInstallApkPath = absPath
        awaitingUnknownSourcesReturn = true

        val act = if (context is Activity) context else activeActivityRef?.get()
        val host: Context = if (act != null && !act.isFinishing && !act.isDestroyed) act else context
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            if (host !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        var settingsOpened = false
        try {
            val canOpenSettings = context.packageManager.resolveActivity(
                settingsIntent,
                PackageManager.MATCH_DEFAULT_ONLY
            ) != null
            if (canOpenSettings) {
                host.startActivity(settingsIntent)
                settingsOpened = true
            }
        } catch (_: Exception) {
            settingsOpened = false
        }

        if (!settingsOpened) {
            awaitingUnknownSourcesReturn = false
            pendingInstallApkPath = null
            return true
        }

        mainHandler.post {
            Toast.makeText(
                host,
                tr(
                    context,
                    "APK quraşdırmaq üçün naməlum mənbələrə icazə verin",
                    "Разрешите установку из неизвестных источников для обновления",
                    "Allow installing from unknown sources to update"
                ),
                Toast.LENGTH_LONG
            ).show()
        }
        return false
    }

    private fun tr(context: Context, az: String, ru: String, en: String): String {
        val lang = try {
            Prefs(context).languageCode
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

    private fun cleanupOldApks(context: Context, keepFileName: String? = null) {
        val dirs = listOfNotNull(
            getExternalDownloadsUpdatesDir(context),
            getCacheUpdatesDir(context),
            context.cacheDir,
            context.externalCacheDir?.let { File(it, UPDATES_SUBDIR) },
            context.externalCacheDir
        ).distinct()

        dirs.forEach { dir ->
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".apk", ignoreCase = true) && file.name != keepFileName) {
                    try {
                        file.delete()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun checkForUpdates(
        activity: Activity,
        silentIfUpToDate: Boolean = true,
        onUpdateAvailable: ((ReleaseUpdateInfo) -> Unit)? = null
    ) {
        activeActivityRef = WeakReference(activity)
        clearStaleUpdateIfInstalled(activity)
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
        activeActivityRef = WeakReference(activity)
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

    private fun createProgressDialog(
        activity: Activity,
        info: ReleaseUpdateInfo,
        onCancel: () -> Unit
    ): Triple<AlertDialog?, ProgressBar?, Pair<TextView?, TextView?>> {
        if (activity.isFinishing || activity.isDestroyed) {
            return Triple(null, null, null to null)
        }
        val d = activity.resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, (10 * d).toInt())
        }
        val statusTv = TextView(activity).apply {
            text = tr(
                activity,
                "RadioAz ${info.versionName} yüklənir...",
                "Скачивание RadioAz ${info.versionName}...",
                "Downloading RadioAz ${info.versionName}..."
            )
            textSize = 15f
        }
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (12 * d).toInt()
            }
        }
        val sizeTv = TextView(activity).apply {
            text = "0%"
            textSize = 14f
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * d).toInt()
            }
        }
        box.addView(statusTv)
        box.addView(progressBar)
        box.addView(sizeTv)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(tr(activity, "Yeniləmə yüklənir", "Загрузка обновления", "Downloading update"))
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(tr(activity, "Ləğv et", "Отмена", "Cancel")) { _, _ ->
                onCancel()
            }
            .create()

        try {
            dialog.show()
        } catch (_: Exception) {
            return Triple(null, null, null to null)
        }
        return Triple(dialog, progressBar, statusTv to sizeTv)
    }

    fun startDownloadAndInstall(activity: Activity, info: ReleaseUpdateInfo) {
        if (activity.isFinishing) return
        activeActivityRef = WeakReference(activity)
        val currentVer = getCurrentVersionName(activity)
        if (compareVersions(info.versionName, currentVer) <= 0) {
            availableUpdate = null
            return
        }

        val appContext = activity.applicationContext
        val fileName = "RadioAz-v2-${info.versionName}.apk"
        val primaryDir = getUpdatesDir(appContext)
        val fallbackDir = getCacheUpdatesDir(appContext)
        val primaryTargetFile = File(primaryDir, fileName)
        val fallbackTargetFile = File(fallbackDir, fileName)

        val existingApk = when {
            primaryTargetFile.exists() && primaryTargetFile.length() > 100_000L -> primaryTargetFile
            fallbackTargetFile.exists() && fallbackTargetFile.length() > 100_000L -> fallbackTargetFile
            else -> null
        }
        if (existingApk != null) {
            installApkFile(activity, existingApk)
            return
        }

        val cancelled = AtomicBoolean(false)
        var progressDialog: AlertDialog? = null
        var progressBar: ProgressBar? = null
        var sizeTv: TextView? = null

        val triple = createProgressDialog(activity, info) {
            cancelled.set(true)
            pendingInstallApkPath = null
            awaitingUnknownSourcesReturn = false
            unknownSourcesPromptedPaths.remove(primaryTargetFile.absolutePath)
            unknownSourcesPromptedPaths.remove(fallbackTargetFile.absolutePath)
            try {
                primaryTargetFile.delete()
            } catch (_: Exception) {
            }
            try {
                fallbackTargetFile.delete()
            } catch (_: Exception) {
            }
        }
        progressDialog = triple.first
        progressBar = triple.second
        sizeTv = triple.third.second

        Thread {
            val activeDir = if (primaryDir.canWrite()) primaryDir else fallbackDir
            val tmpFile = File(activeDir, "$fileName.part")
            var conn: HttpURLConnection? = null
            try {
                cleanupOldApks(appContext)
                if (tmpFile.exists()) {
                    tmpFile.delete()
                }

                conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    useCaches = false
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "RadioAz-Updater-V2")
                }

                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }

                val totalBytes = conn.contentLengthLong
                var downloadedBytes = 0L
                val buffer = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            if (cancelled.get()) break
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                val soFarMb = downloadedBytes / (1024.0 * 1024.0)
                                val totalMb = totalBytes / (1024.0 * 1024.0)
                                mainHandler.post {
                                    if (!cancelled.get()) {
                                        progressBar?.isIndeterminate = false
                                        progressBar?.progress = pct
                                        sizeTv?.text = String.format(
                                            Locale.US,
                                            "%d%%  (%.1f / %.1f MB)",
                                            pct,
                                            soFarMb,
                                            totalMb
                                        )
                                    }
                                }
                            } else {
                                val soFarMb = downloadedBytes / (1024.0 * 1024.0)
                                mainHandler.post {
                                    if (!cancelled.get()) {
                                        sizeTv?.text = String.format(Locale.US, "%.1f MB", soFarMb)
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }

                conn.disconnect()
                conn = null

                mainHandler.post {
                    try {
                        progressDialog?.dismiss()
                    } catch (_: Exception) {
                    }
                }

                if (cancelled.get()) {
                    tmpFile.delete()
                    pendingInstallApkPath = null
                    awaitingUnknownSourcesReturn = false
                    return@Thread
                }

                if (!tmpFile.exists() || tmpFile.length() <= 100_000L) {
                    tmpFile.delete()
                    throw IllegalStateException("Downloaded APK is empty or incomplete")
                }

                val finalTargetFile = publishDownloadedApk(
                    primaryTarget = primaryTargetFile,
                    fallbackTarget = fallbackTargetFile,
                    tmpFile = tmpFile
                )

                mainHandler.post {
                    val currentAct = activeActivityRef?.get()
                    if (currentAct != null && !currentAct.isFinishing && !currentAct.isDestroyed) {
                        installApkFile(currentAct, finalTargetFile)
                    } else {
                        installApkFile(appContext, finalTargetFile)
                    }
                }
            } catch (e: Exception) {
                pendingInstallApkPath = null
                awaitingUnknownSourcesReturn = false
                try {
                    conn?.disconnect()
                } catch (_: Exception) {
                }
                try {
                    tmpFile.delete()
                } catch (_: Exception) {
                }
                mainHandler.post {
                    try {
                        progressDialog?.dismiss()
                    } catch (_: Exception) {
                    }
                    if (!cancelled.get()) {
                        Toast.makeText(
                            appContext,
                            tr(
                                appContext,
                                "Yeniləmə yüklənmədi: ${e.message ?: "xəta"}",
                                "Ошибка загрузки обновления: ${e.message ?: "ошибка"}",
                                "Download failed: ${e.message ?: "error"}"
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }.start()
    }

    private fun publishDownloadedApk(
        primaryTarget: File,
        fallbackTarget: File,
        tmpFile: File
    ): File {
        var savedPrimary = false
        try {
            primaryTarget.parentFile?.mkdirs()
            if (primaryTarget.exists()) {
                primaryTarget.delete()
            }
            tmpFile.copyTo(primaryTarget, overwrite = true)
            savedPrimary = primaryTarget.exists() && primaryTarget.length() > 100_000L
        } catch (_: Exception) {
            savedPrimary = false
        }

        var savedFallback = false
        try {
            fallbackTarget.parentFile?.mkdirs()
            if (fallbackTarget.exists()) {
                fallbackTarget.delete()
            }
            if (!savedPrimary && tmpFile.renameTo(fallbackTarget)) {
                savedFallback = fallbackTarget.exists() && fallbackTarget.length() > 100_000L
            } else {
                tmpFile.copyTo(fallbackTarget, overwrite = true)
                savedFallback = fallbackTarget.exists() && fallbackTarget.length() > 100_000L
            }
        } catch (_: Exception) {
            savedFallback = false
        }

        try {
            if (tmpFile.exists()) tmpFile.delete()
        } catch (_: Exception) {
        }

        return when {
            savedPrimary -> primaryTarget
            savedFallback -> fallbackTarget
            else -> throw IllegalStateException("Failed to save APK to primary or fallback directory")
        }
    }

    fun installApkFile(context: Context, apkFile: File) {
        try {
            if (!apkFile.exists() || apkFile.length() <= 100_000L) {
                pendingInstallApkPath = null
                awaitingUnknownSourcesReturn = false
                throw IllegalStateException("APK file missing or invalid: ${apkFile.absolutePath}")
            }

            if (!prepareUnknownSourcesOrProceed(context, apkFile)) {
                return
            }

            launchApkInstallerDirectly(context, apkFile)
        } catch (e: Exception) {
            mainHandler.post {
                Toast.makeText(
                    context,
                    tr(
                        context,
                        "Quraşdırıcı xətası: ${e.javaClass.simpleName}: ${e.message ?: ""}",
                        "Ошибка установщика: ${e.javaClass.simpleName}: ${e.message ?: ""}",
                        "Installer error: ${e.javaClass.simpleName}: ${e.message ?: ""}"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun launchApkInstallerDirectly(context: Context, apkFile: File) {
        val apkUri: Uri = resolveApkContentUri(context, apkFile)
            ?: throw IllegalStateException("FileProvider URI not resolved for ${apkFile.absolutePath}")

        val act = if (context is Activity) context else activeActivityRef?.get()
        val launchHost: Context = if (act != null && !act.isFinishing && !act.isDestroyed) act else context

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (launchHost !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            clipData = ClipData.newRawUri("RadioAz APK", apkUri)
        }

        val resolved = try {
            context.packageManager.queryIntentActivities(installIntent, 0)
        } catch (_: Exception) {
            emptyList()
        }

        for (info in resolved) {
            val targetPkg = info.activityInfo?.packageName ?: continue
            try {
                context.grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }

        pendingInstallApkPath = null
        awaitingUnknownSourcesReturn = false

        try {
            launchHost.startActivity(installIntent)
        } catch (_: Exception) {
            val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.applicationContext.startActivity(fallbackIntent)
        }
    }

    private fun getCurrentVersionName(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "2.1.55"
        } catch (_: Exception) {
            "2.1.55"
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
