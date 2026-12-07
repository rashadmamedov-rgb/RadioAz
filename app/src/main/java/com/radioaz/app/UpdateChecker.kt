package com.radioaz.app

import android.app.Activity
import android.content.Context
import android.widget.Toast

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

object LegacyExpiryGuard {
    // 2027-12-07 00:00:00 UTC+4 (Baku) == 2027-12-06 20:00:00 UTC
    const val EXPIRY_TIMESTAMP_MS: Long = 1828123200000L

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs >= EXPIRY_TIMESTAMP_MS
    }

    fun expiredMessage(context: Context): String {
        val lang = try {
            Prefs(context).languageCode
        } catch (_: Exception) {
            "ru"
        }
        return when (lang) {
            "az" -> "RadioAz 1.6.14 versiyasının istifadə müddəti başa çatıb. Zəhmət olmasa yeni versiyanı quraşdırın."
            "en" -> "RadioAz 1.6.14 has expired. Please install the new version."
            else -> "Срок действия версии RadioAz 1.6.14 истёк. Пожалуйста, установите новую версию."
        }
    }
}

object UpdateChecker {

    @Volatile
    var availableUpdate: ReleaseUpdateInfo? = null
        private set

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

    fun checkForUpdates(
        activity: Activity,
        silentIfUpToDate: Boolean = true,
        onUpdateAvailable: ((ReleaseUpdateInfo) -> Unit)? = null
    ) {
        availableUpdate = null
        if (!silentIfUpToDate && !activity.isFinishing) {
            Toast.makeText(
                activity,
                tr(
                    activity,
                    "Bu versiya üçün avtomatik yeniləmə söndürülüb",
                    "Автообновление для этой версии отключено",
                    "Auto-update is disabled for this version"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun showUpdateDialog(activity: Activity, info: ReleaseUpdateInfo) {
        // OTA disabled in 1.6.14 final
    }

    fun startDownloadAndInstall(activity: Activity, info: ReleaseUpdateInfo) {
        // OTA disabled in 1.6.14 final
    }
}
