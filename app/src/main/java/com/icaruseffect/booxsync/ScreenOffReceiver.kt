package com.icaruseffect.booxsync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Wakes on ACTION_SCREEN_OFF — the moment a reading session typically ends and
 * NeoReader flushes progress — and queues a network-gated sync, but only when
 * auto-sync is enabled. Android delivers SCREEN_OFF to manifest receivers even
 * when the app is not running, so this works from the background. The queued run
 * still honors "network only" and "push only on change" via SyncWorker/SyncRunner.
 */
class ScreenOffReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SCREEN_OFF) return
        if (!SyncConfig.get(context).autoSyncEnabled) return
        SyncWorker.enqueueTriggeredSync(context)
    }
}
