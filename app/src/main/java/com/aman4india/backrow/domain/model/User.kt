package com.aman4india.backrow.domain.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: String, // Random UUID, or the Nearby endpoint id until the peer identifies itself
    val endpointId: String? = null,
    val name: String,
    val about: String,
    val profilePictureUri: String?,
    val shareProfileDuringDiscovery: Boolean = false,
    val isLocalUser: Boolean = false,
    /** 0 for people we only know through a shared group. */
    val lastSeen: Long = System.currentTimeMillis(),
    /** Public key for encrypted messages over the internet. */
    val relayKey: String? = null,
    /** True when they gave us the key themselves, rather than someone in a shared group. */
    @ColumnInfo(defaultValue = "0") val relayKeyFromOwner: Boolean = false,
    /** The secret from their link, sent along until their phone shows that it has added us too. */
    val pendingInvite: String? = null,
    /** Kept rather than deleted, so that they are recognised when they try again. */
    @ColumnInfo(defaultValue = "0") val isBlocked: Boolean = false,
    /** Someone we added or wrote to, and so may recognise us nearby. */
    @ColumnInfo(defaultValue = "0") val isContact: Boolean = false
)
