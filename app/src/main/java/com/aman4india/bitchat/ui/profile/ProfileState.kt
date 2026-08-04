package com.aman4india.bitchat.ui.profile

data class ProfileState(
    val name: String = "",
    val age: String = "",
    val about: String = "",
    val profilePictureUri: String? = null,
    val shareProfileDuringDiscovery: Boolean = true,
    val isLoading: Boolean = false,
    val isSaved: Boolean = false
)
