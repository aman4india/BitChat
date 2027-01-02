package com.aman4india.backrow.domain.repository

import kotlinx.coroutines.flow.StateFlow

data class InternetRelayState(val isEnabled: Boolean = true, val connectedRelays: Int = 0) {
    val isOnline: Boolean get() = isEnabled && connectedRelays > 0
}

/** Carries encrypted messages over the internet to people whose key we have. */
interface InternetRelay {
    val state: StateFlow<InternetRelayState>

    /** Where others reach this phone. Handed to people when we meet them. */
    val publicKey: String

    fun setEnabled(enabled: Boolean)

    /** Stays connected until cancelled. [onMessage] gets each message once, with its proven sender. */
    suspend fun run(onMessage: suspend (senderKey: String, body: String) -> Unit)

    /** Finds out which connections still work, and replaces those that don't without waiting. */
    suspend fun refresh()

    /** True once at least one relay has accepted the message. Says nothing about it being received. */
    suspend fun send(recipientKey: String, body: String): Boolean
}
