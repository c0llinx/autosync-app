package com.autosync.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives alarm broadcasts to trigger sync.
 */
class SyncAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SyncForegroundService.startSync(context)
    }
}
