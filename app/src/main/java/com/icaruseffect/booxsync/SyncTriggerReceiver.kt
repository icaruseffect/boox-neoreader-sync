package com.icaruseffect.booxsync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Wakes on ACTION_SCREEN_OFF — the moment a reading session typically ends and
 * NeoReader flushes progress — and on ACTION_USER_PRESENT (unlock), so pulled
 * remote positions ride along there too. Queues a network-gated sync, but only
 * when auto-sync is enabled. Android delivers both actions to manifest receivers
 * even when the app is not running, so this works from the background. The queued
 * run still honors "network only" and "push only on change" via SyncWorker/SyncRunner.
 */
class SyncTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_SCREEN_OFF && action != Intent.ACTION_USER_PRESENT) return
        if (!SyncConfig.get(context).autoSyncEnabled) return
        SyncWorker.enqueueTriggeredSync(context)
    }
}