package com.allmybatteries.helper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (context.preferences.getBoolean("sharing", true)) {
                // 1.0 always shared, including after reboot, and had no preference.
                if (!context.preferences.contains("sharing")) {
                    context.preferences.edit().putBoolean("sharing", true).apply()
                }
                context.startSharing()
            }
        }
    }
}
