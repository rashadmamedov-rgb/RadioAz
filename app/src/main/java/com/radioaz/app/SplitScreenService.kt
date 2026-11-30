package com.radioaz.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class SplitScreenService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SplitScreenService? = null

        fun isRunning(): Boolean = instance != null

        fun triggerSplitAndLaunch(targetIntent: Intent): Boolean {
            val svc = instance ?: return false
            val ok = svc.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            if (ok) {
                Handler(Looper.getMainLooper()).postDelayed({
                    try {
                        targetIntent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
                        )
                        svc.startActivity(targetIntent)
                    } catch (_: Exception) {
                    }
                }, 450L)
            }
            return ok
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
}
