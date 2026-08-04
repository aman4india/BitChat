package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: String, // Bluetooth MAC or Firebase UID
    val endpointId: String? = null,
    val name: String,
    val age: Int,
    val about: String,
    val profilePictureUri: String?,
    val shareProfileDuringDiscovery: Boolean = true,
    val isLocalUser: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis()
)
