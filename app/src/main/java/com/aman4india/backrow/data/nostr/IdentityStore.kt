package com.aman4india.backrow.data.nostr

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** This phone's key pair and whether internet delivery is on. The private key never leaves the phone. */
@Singleton
class IdentityStore @Inject constructor(@ApplicationContext context: Context) {
    // Backed up only together with the profile, and only encrypted. See res/xml/backup_rules.xml.
    private val preferences = context.getSharedPreferences("identity", Context.MODE_PRIVATE)

    val keys: KeyPair by lazy {
        preferences.getString(PRIVATE_KEY, null)?.let { KeyPair(it.hexToBytes()) }
            ?: KeyPair.generate().also {
                preferences.edit().putString(PRIVATE_KEY, it.privateKey.toHex()).commit()
            }
    }

    var internetEnabled: Boolean
        get() = preferences.getBoolean(INTERNET_ENABLED, true)
        set(value) = preferences.edit().putBoolean(INTERNET_ENABLED, value).apply()

    private val _invite by lazy { MutableStateFlow(preferences.getString(INVITE, null) ?: createInvite()) }

    /** Whoever has it, from our friend link, is accepted as a friend. */
    val invite: StateFlow<String> get() = _invite

    fun renewInvite() {
        _invite.value = createInvite()
    }

    private fun createInvite(): String = ByteArray(16).also(SecureRandom()::nextBytes).toHex().also {
        preferences.edit().putString(INVITE, it).apply()
    }

    private companion object {
        const val INVITE = "invite"
        const val PRIVATE_KEY = "private_key"
        const val INTERNET_ENABLED = "internet_enabled"
    }
}
