package com.aman4india.bitchat.data.nostr

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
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

    private companion object {
        const val PRIVATE_KEY = "private_key"
        const val INTERNET_ENABLED = "internet_enabled"
    }
}
