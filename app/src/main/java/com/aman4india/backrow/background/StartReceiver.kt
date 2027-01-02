package com.aman4india.backrow.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Turns BackRow back on after the phone restarts or the app is updated. */
@AndroidEntryPoint
class StartReceiver : BroadcastReceiver() {
    @Inject lateinit var settings: BackgroundSettings

    override fun onReceive(context: Context, intent: Intent) {
        val isExpected = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (isExpected && settings.enabled.value) BackgroundService.start(context)
    }
}
