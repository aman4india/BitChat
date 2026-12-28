package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class User(
    @PrimaryKey val id: String, // Random UUID, or the Nearby endpoint id until the peer identifies itself
    val endpointId: String? = null,
    val name: String,
    val age: Int,
    val about: String,
    val profilePictureUri: String?,
    val shareProfileDuringDiscovery: Boolean = true,
    val isLocalUser: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis()
)
