package com.aman4india.bitchat.ui.settings

import androidx.lifecycle.ViewModel
import com.aman4india.bitchat.domain.repository.InternetRelay
import com.aman4india.bitchat.domain.repository.InternetRelayState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class InternetDeliveryViewModel @Inject constructor(private val relay: InternetRelay) : ViewModel() {
    val state: StateFlow<InternetRelayState> = relay.state

    fun setEnabled(enabled: Boolean) = relay.setEnabled(enabled)
}
