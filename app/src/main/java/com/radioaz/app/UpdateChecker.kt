package com.radioaz.app

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class ReleaseUpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val releaseNotes: String = ""
)

object UpdateChecker {

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/rashadmamedov-rgb/RadioAz/releases"
    private const val ACTION_INSTALL_RESULT = "com.radioaz.app.PACKAGE_INSTALL_RESULT"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var availableUpdate: ReleaseUpdateInfo? = null
        private set

    @Volatile
    private var isDownloading = false

    @Volatile
    private var pendingApkFile: File? = null

    @Volatile
    private var pendingUpdateInfo: ReleaseUpdateInfo? = null

    @Volatile
    private var userPromptOpened = false

    private var currentActivity: Activity? = null
    private var installReceiverRegistered = false
    private var fallbackTimerRunnable: Runnable? = null

    private val installResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = context ?: return
            if (intent?.action != ACTION_INSTALL_RESULT) return

            cancelFallbackTimer()

            val status = intent.getIntExtra(
                PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE
            )
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    }
                    if (confirmIntent != null) {
                        try {
                            userPromptOpened = true
                            val act = currentActivity
                            if (act != null && !act.isFinishing && !act.isDestroyed) {
                                act.startActivity(confirmIntent)
                            } else {
                                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ctx.startActivity(confirmIntent)
                            }
                        } catch (_: Exception) {
                            val fallbackFile = pendingApkFile
                            if (fallbackFile != null && fallbackFile.exists()) {
                                launchActionViewInstaller(currentActivity ?: ctx, fallbackFile)
                            }
                        }
                    }
                }

                PackageInstaller.STATUS_SUCCESS -> {
                    clearDownloadedApks(ctx)
                    availableUpdate = null
                    pendingApkFile = null
                    pendingUpdateInfo = null
                    userPromptOpened = false
                }

                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    userPromptOpened = false
                }

                PackageInstaller.STATUS_FAILURE -> {
                    userPromptOpened = false
                    val fallbackFile = pendingApkFile
                    if (fallbackFile != null && fallbackFile.exists() && fallbackFile.length() > 100_000L) {
                        launchActionViewInstaller(currentActivity ?: ctx, fallbackFile)
                    } else if (!message.isNullOrBlank()) {
                        postToast(ctx, message)
                    }
                }

                else -> {
                    userPromptOpened = false
                    if (!message.isNullOrBlank()) {
                        postToast(ctx, message)
                    }
                }
            }
        }
    }

    fun attachActivity(activity: Activity) {
        currentActivity = activity
        ensureInstallReceiver(activity.applicationContext)
        clearStaleUpdateIfInstalled(activity.applicationContext)
    }

    private fun ensureInstallReceiver(appContext: Context) {
        if (installReceiverRegistered) return
        try {
            val filter = IntentFilter(ACTION_INSTALL_RESULT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(
                    installResultReceiver,
                    filter,
                    Context.RECEIVER_EXPORTED
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.registerReceiver(installResultReceiver, filter)
            }
            installReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun normalizeVersionString(raw: String): String {
        var v = raw.trim()
        v = v.replace(Regex("^[vV]\\d+[-_]"), "")
        v = v.removePrefix("v").removePrefix("V").trim()
        return v
    }

    fun clearStaleUpdateIfInstalled(context: Context) {
        val info = availableUpdate ?: return
        val currentVersion = getInstalledVersionName(context)
        if (compareVersions(currentVersion, info.versionName) >= 0) {
            availableUpdate = null
            pendingApkFile = null
            pendingUpdateInfo = null
            clearDownloadedApks(context)
        }
    }

    fun resumePendingInstallIfNeeded(context: Context) {
        val file = pendingApkFile ?: return
        if (!file.exists() || file.length() <= 100_000L) {
            pendingApkFile = null
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        ) {
            pendingApkFile = null
            installApkFile(context, file)
        }
    }

    fun checkForUpdates(
        context: Context,
        silentIfUpToDate: Boolean = true,
        onUpdateAvailable: ((ReleaseUpdateInfo) -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        ensureInstallReceiver(appContext)
        clearStaleUpdateIfInstalled(appContext)

        executor.execute {
            try {
                val conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "RadioAz-Android")
                }

                val responseCode = conn.responseCode
                if (responseCode !in 200..299) {
                    conn.disconnect()
                    if (!silentIfUpToDate) {
                        postToast(appContext, "GitHub API: HTTP $responseCode")
                    }
                    return@execute
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val latestRelease = parseLatestApkRelease(body)
                if (latestRelease == null) {
                    if (!silentIfUpToDate) {
                        postToast(appContext, "APK в релизах не найден")
                    }
                    return@execute
                }

                val currentVersion = getInstalledVersionName(appContext)
                if (compareVersions(latestRelease.versionName, currentVersion) > 0) {
                    availableUpdate = latestRelease
                    mainHandler.post {
                        onUpdateAvailable?.invoke(latestRelease)
                    }
                } else {
                    availableUpdate = null
                    if (!silentIfUpToDate) {
                        postToast(appContext, "Установлена актуальная версия ($currentVersion)")
                    }
                }
            } catch (e: Exception) {
                if (!silentIfUpToDate) {
                    postToast(appContext, "Ошибка проверки обновлений: ${e.message ?: "сеть"}")
                }
            }
        }
    }

    fun startDownloadAndInstall(context: Context, info: ReleaseUpdateInfo) {
        val appContext = context.applicationContext
        ensureInstallReceiver(appContext)
        pendingUpdateInfo = info

        if (isDownloading) {
            postToast(appContext, "Загрузка уже идёт, подождите...")
            return
        }

        isDownloading = true
        postToast(appContext, "Скачивание ${info.versionName}...")

        executor.execute {
            try {
                val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
                val targetFile = File(updatesDir, "RadioAz-${info.versionName}.apk")
                val tempFile = File(updatesDir, "RadioAz-${info.versionName}.apk.part")

                val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "RadioAz-Android")
                }

                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP $code при скачивании APK")
                }

                conn.inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                conn.disconnect()

                if (!tempFile.exists() || tempFile.length() < 100_000L) {
                    tempFile.delete()
                    throw IllegalStateException("Скачанный файл повреждён или пуст")
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                isDownloading = false
                mainHandler.post {
                    installApkFile(currentActivity ?: context, targetFile)
                }
            } catch (e: Exception) {
                isDownloading = false
                postToast(appContext, "Ошибка загрузки: ${e.message ?: "неизвестно"}")
            }
        }
    }

    fun installApkFile(context: Context, apkFile: File) {
        val targetContext = currentActivity ?: context
        val appContext = context.applicationContext
        ensureInstallReceiver(appContext)

        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            postToast(appContext, "Файл APK не найден или повреждён")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            pendingApkFile = apkFile
            postToast(appContext, "Разрешите установку из этого источника")
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                )
                if (currentActivity != null) {
                    currentActivity?.startActivity(intent)
                } else {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(intent)
                }
            } catch (_: Exception) {
                launchActionViewInstaller(targetContext, apkFile)
            }
            return
        }

        try {
            userPromptOpened = false
            installViaPackageInstallerSession(appContext, apkFile)
            scheduleFallbackTimer(targetContext, apkFile)
        } catch (_: Exception) {
            launchActionViewInstaller(targetContext, apkFile)
        }
    }

    private fun scheduleFallbackTimer(context: Context, apkFile: File) {
        cancelFallbackTimer()
        val r = Runnable {
            if (!userPromptOpened && apkFile.exists()) {
                launchActionViewInstaller(currentActivity ?: context, apkFile)
            }
        }
        fallbackTimerRunnable = r
        mainHandler.postDelayed(r, 1800L)
    }

    private fun cancelFallbackTimer() {
        fallbackTimerRunnable?.let { mainHandler.removeCallbacks(it) }
        fallbackTimerRunnable = null
    }

    private fun installViaPackageInstallerSession(appContext: Context, apkFile: File) {
        val packageInstaller = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            if (apkFile.length() > 0L) {
                setSize(apkFile.length())
            }
        }

        val sessionId = packageInstaller.createSession(params)
        var session: PackageInstaller.Session? = null
        try {
            session = packageInstaller.openSession(sessionId)
            session.openWrite(apkFile.name, 0L, apkFile.length()).use { out ->
                FileInputStream(apkFile).use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    session.fsync(out)
                }
            }

            pendingApkFile = apkFile
            val statusIntent = Intent(ACTION_INSTALL_RESULT).apply {
                setPackage(appContext.packageName)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                sessionId,
                statusIntent,
                flags
            )
            session.commit(pendingIntent.intentSender)
        } catch (e: Exception) {
            try {
                packageInstaller.abandonSession(sessionId)
            } catch (_: Exception) {
            }
            throw e
        } finally {
            try {
                session?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun launchActionViewInstaller(context: Context, apkFile: File) {
        cancelFallbackTimer()
        try {
            val appCtx = context.applicationContext
            val authority = "${appCtx.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(appCtx, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            postToast(
                context.applicationContext,
                "Ошибка установщика: ${e.message ?: "не удалось открыть APK"}"
            )
        }
    }

    private fun clearDownloadedApks(context: Context) {
        val dirs = mutableListOf<File>()
        dirs.add(File(context.cacheDir, "updates"))
        dirs.add(context.cacheDir)
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { dirs.add(it) }
        context.getExternalFilesDir(null)?.let { dirs.add(it) }

        dirs.forEach { dir ->
            dir.listFiles()?.forEach { f ->
                if (f.isFile && (f.name.endsWith(".apk", true) || f.name.endsWith(".part", true))) {
                    try {
                        f.delete()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private fun parseLatestApkRelease(jsonArrayText: String): ReleaseUpdateInfo? {
        val releases = JSONArray(jsonArrayText)
        for (i in 0 until releases.length()) {
            val obj = releases.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tagName = obj.optString("tag_name", "").trim()
            val name = obj.optString("name", "").trim()
            val rawVersion = if (tagName.isNotEmpty()) tagName else name
            val versionName = normalizeVersionString(rawVersion)
            if (versionName.isEmpty()) continue

            val assets = obj.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val assetName = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "")
                if (assetName.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    val notes = obj.optString("body", "")
                    return ReleaseUpdateInfo(
                        versionName = versionName,
                        versionCode = 0,
                        apkUrl = downloadUrl,
                        releaseNotes = notes
                    )
                }
            }
        }
        return null
    }

    private fun getInstalledVersionName(context: Context): String {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            normalizeVersionString(pInfo.versionName ?: "0.0.0")
        } catch (_: Exception) {
            "0.0.0"
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val cleanA = normalizeVersionString(a)
        val cleanB = normalizeVersionString(b)
        val partsA = cleanA.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val partsB = cleanB.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun postToast(context: Context, text: String) {
        mainHandler.post {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
        }
    }
}
