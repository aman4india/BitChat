package com.aman4india.backrow.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Remembers which version of the terms this person agreed to. */
@Singleton
class TermsSettings @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("terms", Context.MODE_PRIVATE)

    val isAccepted: Boolean get() = preferences.getInt(ACCEPTED, 0) >= VERSION

    fun accept() = preferences.edit().putInt(ACCEPTED, VERSION).apply()

    companion object {
        /** Raise this when the terms change in a way people have to agree to again. */
        const val VERSION = 1
        private const val ACCEPTED = "accepted_version"
    }
}
