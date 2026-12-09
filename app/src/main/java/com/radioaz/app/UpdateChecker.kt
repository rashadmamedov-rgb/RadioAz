package com.radioaz.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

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

    @Volatile
    private var activeActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var pendingInstallApkPath: String? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    fun clearStaleUpdateIfInstalled(context: Context) {
        val curInfo = availableUpdate ?: return
        val currentVer = getCurrentVersionName(context)
        if (compareVersions(curInfo.versionName, currentVer) <= 0) {
            availableUpdate = null
        }
    }

    fun resumePendingInstallIfNeeded(activity: Activity) {
        activeActivityRef = WeakReference(activity)
        val path = pendingInstallApkPath ?: return
        val file = File(path)
        if (!file.exists() || file.length() <= 100_000L) {
            pendingInstallApkPath = null
            return
        }
        if (canInstallUnknownApks(activity)) {
            pendingInstallApkPath = null
            mainHandler.postDelayed({
                installApkFile(activity.applicationContext, file)
            }, 300L)
        }
    }

    private fun canInstallUnknownApks(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun promptUnknownSourcesPermission(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        if (context.packageManager.canRequestPackageInstalls()) return true

        pendingInstallApkPath = apkFile.absolutePath
        val act = activeActivityRef?.get()
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        mainHandler.post {
            Toast.makeText(
                act ?: context,
                tr(
                    context,
                    "APK quraşdırmaq üçün naməlum mənbələrə icazə verin",
                    "Разрешите установку из неизвестных источников для обновления",
                    "Allow installing from unknown sources to update"
                ),
                Toast.LENGTH_LONG
            ).show()
            try {
                if (act != null && !act.isFinishing && !act.isDestroyed) {
                    act.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                } else {
                    context.startActivity(settingsIntent)
                }
            } catch (_: Exception) {
                openFileInTotalCommanderOrManager(context, apkFile)
            }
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

    private fun cleanupOldApks(context: Context) {
        val dirs = listOfNotNull(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            context.getExternalFilesDir(null),
            context.cacheDir,
            File(context.cacheDir, "updates")
        )
        dirs.forEach { dir ->
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".apk", ignoreCase = true)) {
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

    private fun showDownloadProgressDialog(
        activity: Activity,
        info: ReleaseUpdateInfo,
        dm: DownloadManager,
        downloadId: Long,
        onDismissed: () -> Unit
    ): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val d = activity.resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, (10 * d).toInt())
        }
        val statusTv = TextView(activity).apply {
            text = tr(
                activity,
                "Yükləmə hazırlanır...",
                "Подготовка загрузки...",
                "Preparing download..."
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

        var active = true
        val pollRunnable = object : Runnable {
            override fun run() {
                if (!active) return
                try {
                    val cursor = dm.query(DownloadManager.Query().setFilterById(downloadId))
                    if (cursor != null && cursor.moveToFirst()) {
                        val bytesIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                        val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                        val soFar = if (bytesIdx >= 0) cursor.getLong(bytesIdx) else 0L
                        val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                        val soFarMb = soFar / (1024.0 * 1024.0)
                        if (total > 0L) {
                            val pct = ((soFar * 100L) / total).toInt().coerceIn(0, 100)
                            val totalMb = total / (1024.0 * 1024.0)
                            progressBar.isIndeterminate = false
                            progressBar.progress = pct
                            statusTv.text = tr(
                                activity,
                                "RadioAz ${info.versionName} yüklənir...",
                                "Скачивание RadioAz ${info.versionName}...",
                                "Downloading RadioAz ${info.versionName}..."
                            )
                            sizeTv.text = String.format(Locale.US, "%d%%  (%.1f / %.1f MB)", pct, soFarMb, totalMb)
                        } else {
                            statusTv.text = tr(
                                activity,
                                "RadioAz ${info.versionName} yüklənir...",
                                "Скачивание RadioAz ${info.versionName}...",
                                "Downloading RadioAz ${info.versionName}..."
                            )
                            sizeTv.text = String.format(Locale.US, "%.1f MB", soFarMb)
                        }
                    }
                    cursor?.close()
                } catch (_: Exception) {
                }
                if (active) {
                    mainHandler.postDelayed(this, 250L)
                }
            }
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(tr(activity, "Yeniləmə yüklənir", "Загрузка обновления", "Downloading update"))
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(tr(activity, "Ləğv et", "Отмена", "Cancel")) { _, _ ->
                active = false
                mainHandler.removeCallbacks(pollRunnable)
                try {
                    dm.remove(downloadId)
                } catch (_: Exception) {
                }
                onDismissed()
            }
            .create()

        dialog.setOnDismissListener {
            active = false
            mainHandler.removeCallbacks(pollRunnable)
        }

        try {
            dialog.show()
            mainHandler.post(pollRunnable)
        } catch (_: Exception) {
            return null
        }
        return dialog
    }

    private fun waitForStableApkAndInstall(
        context: Context,
        apkFile: File,
        lastSize: Long = -1L,
        attemptsLeft: Int = 10
    ) {
        if (!apkFile.exists()) {
            if (attemptsLeft > 0) {
                mainHandler.postDelayed({
                    waitForStableApkAndInstall(context, apkFile, lastSize, attemptsLeft - 1)
                }, 250L)
            } else {
                openFileInTotalCommanderOrManager(context, apkFile)
            }
            return
        }

        val curSize = apkFile.length()
        if (curSize > 100_000L && (curSize == lastSize || attemptsLeft <= 4)) {
            installApkFile(context, apkFile)
            return
        }

        if (attemptsLeft > 0) {
            mainHandler.postDelayed({
                waitForStableApkAndInstall(context, apkFile, curSize, attemptsLeft - 1)
            }, 250L)
        } else if (curSize > 100_000L) {
            installApkFile(context, apkFile)
        } else {
            openFileInTotalCommanderOrManager(context, apkFile)
        }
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

        cleanupOldApks(appContext)
        val appDownloadsDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val expectedFile = File(appDownloadsDir, fileName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
            pendingInstallApkPath = expectedFile.absolutePath
        }

        try {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(info.apkUrl)).apply {
                setTitle("RadioAz ${info.versionName}")
                setDescription(tr(appContext, "Yeniləmə yüklənir...", "Загрузка обновления...", "Downloading update..."))
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setMimeType("application/vnd.android.package-archive")
                setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, fileName)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
            }

            val downloadId = dm.enqueue(request)
            var finished = false
            var progressDialog: AlertDialog? = null

            val finishDownloadIfReady = {
                if (!finished) {
                    finished = true
                    try {
                        progressDialog?.dismiss()
                    } catch (_: Exception) {
                    }
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor = dm.query(query)
                    var success = false
                    var localUriStr: String? = null
                    if (cursor != null && cursor.moveToFirst()) {
                        val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                        if (statusIdx >= 0 && cursor.getInt(statusIdx) == DownloadManager.STATUS_SUCCESSFUL) {
                            success = true
                        }
                        if (uriIdx >= 0) {
                            localUriStr = cursor.getString(uriIdx)
                        }
                    }
                    cursor?.close()

                    if (!success) {
                        Toast.makeText(
                            appContext,
                            tr(appContext, "Yeniləmə yüklənmədi", "Не удалось скачать обновление", "Failed to download update"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val resolvedFile = resolveDownloadedApkFile(appContext, expectedFile, localUriStr)
                        if (resolvedFile != null) {
                            waitForStableApkAndInstall(appContext, resolvedFile)
                        } else {
                            waitForStableApkAndInstall(appContext, expectedFile)
                        }
                    }
                }
            }

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                    if (id != downloadId) return
                    try {
                        appContext.unregisterReceiver(this)
                    } catch (_: Exception) {
                    }
                    mainHandler.post { finishDownloadIfReady() }
                }
            }

            val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(receiver, filter)
            }

            // Страховочный опрос статуса DownloadManager на случай, если broadcast придёт с задержкой
            val statusWatcher = object : Runnable {
                override fun run() {
                    if (finished) return
                    try {
                        val cursor = dm.query(DownloadManager.Query().setFilterById(downloadId))
                        if (cursor != null && cursor.moveToFirst()) {
                            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else -1
                            cursor.close()
                            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                                try {
                                    appContext.unregisterReceiver(receiver)
                                } catch (_: Exception) {
                                }
                                finishDownloadIfReady()
                                return
                            }
                            if (status == DownloadManager.STATUS_FAILED) {
                                try {
                                    appContext.unregisterReceiver(receiver)
                                } catch (_: Exception) {
                                }
                                finishDownloadIfReady()
                                return
                            }
                        } else {
                            cursor?.close()
                        }
                    } catch (_: Exception) {
                    }
                    if (!finished) {
                        mainHandler.postDelayed(this, 600L)
                    }
                }
            }

            progressDialog = showDownloadProgressDialog(activity, info, dm, downloadId) {
                if (!finished) {
                    finished = true
                    mainHandler.removeCallbacks(statusWatcher)
                    try {
                        appContext.unregisterReceiver(receiver)
                    } catch (_: Exception) {
                    }
                }
            }
            mainHandler.postDelayed(statusWatcher, 800L)
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)))
            } catch (_: Exception) {
            }
        }
    }

    private fun resolveDownloadedApkFile(
        context: Context,
        expectedFile: File,
        localUriStr: String?
    ): File? {
        if (expectedFile.exists() && expectedFile.length() > 100_000L) {
            return expectedFile
        }
        if (!localUriStr.isNullOrBlank()) {
            try {
                val uri = Uri.parse(localUriStr)
                if ("file".equals(uri.scheme, ignoreCase = true) && !uri.path.isNullOrBlank()) {
                    val f = File(uri.path!!)
                    if (f.exists() && f.length() > 100_000L) return f
                }
            } catch (_: Exception) {
            }
        }
        val downloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        return downloads?.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) && it.length() > 100_000L }
            ?.maxByOrNull { it.lastModified() }
    }

    fun installApkFile(context: Context, apkFile: File) {
        try {
            if (!promptUnknownSourcesPermission(context, apkFile)) {
                return
            }

            val authority = "${context.packageName}.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }

            val resolved = context.packageManager.queryIntentActivities(
                installIntent,
                PackageManager.MATCH_DEFAULT_ONLY
            )
            for (info in resolved) {
                val targetPkg = info.activityInfo?.packageName ?: continue
                context.grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val act = activeActivityRef?.get()
            if (act != null && !act.isFinishing && !act.isDestroyed) {
                act.startActivity(installIntent)
            } else {
                val newTaskIntent = Intent(installIntent).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(newTaskIntent)
            }
            pendingInstallApkPath = null
        } catch (_: Exception) {
            openFileInTotalCommanderOrManager(context, apkFile)
        }
    }

    private fun openFileInTotalCommanderOrManager(context: Context, apkFile: File) {
        try {
            val authority = "${context.packageName}.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }
            context.startActivity(installIntent)
            return
        } catch (_: Exception) {
        }

        try {
            val authority = "${context.packageName}.fileprovider"
            val apkUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)
            val tcIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "*/*")
                setPackage("com.ghisler.android.TotalCommander")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = ClipData.newRawUri("RadioAz APK", apkUri)
            }
            context.grantUriPermission(
                "com.ghisler.android.TotalCommander",
                apkUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            context.startActivity(tcIntent)
        } catch (_: Exception) {
            mainHandler.post {
                Toast.makeText(
                    context,
                    tr(
                        context,
                        "Faylı Total Commander ilə açın: ${apkFile.name}",
                        "Откройте скачанный APK через Total Commander: ${apkFile.name}",
                        "Open downloaded APK via Total Commander: ${apkFile.name}"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun getCurrentVersionName(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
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
