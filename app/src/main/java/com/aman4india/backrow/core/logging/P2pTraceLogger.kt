package com.aman4india.backrow.core.logging

import android.util.Log

object P2pTraceLogger {
    private const val TAG = "BackRowP2pTrace"

    fun debug(event: String, details: String) {
        Log.d(TAG, "$event | $details")
    }

    fun info(event: String, details: String) {
        Log.i(TAG, "$event | $details")
    }

    fun warn(event: String, details: String, error: Throwable? = null) {
        if (error == null) {
            Log.w(TAG, "$event | $details")
        } else {
            Log.w(TAG, "$event | $details", error)
        }
    }
}

