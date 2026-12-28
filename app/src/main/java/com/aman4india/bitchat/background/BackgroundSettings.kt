package com.aman4india.bitchat.background

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Whether BitChat stays connected after it is closed. */
@Singleton
class BackgroundSettings @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("background", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(preferences.getBoolean(ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(ENABLED, enabled).apply()
        _enabled.value = enabled
    }

    private companion object {
        const val ENABLED = "enabled"
    }
}
