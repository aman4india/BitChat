package com.aman4india.backrow.ui.settings

import androidx.lifecycle.ViewModel
import com.aman4india.backrow.background.BackgroundSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class BackgroundViewModel @Inject constructor(private val settings: BackgroundSettings) : ViewModel() {
    val enabled: StateFlow<Boolean> = settings.enabled

    fun setEnabled(enabled: Boolean) = settings.setEnabled(enabled)
}
