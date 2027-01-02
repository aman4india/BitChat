package com.aman4india.backrow.ui.profile

data class ProfileState(
    val name: String = "",
    val about: String = "",
    val profilePictureUri: String? = null,
    val shareProfileDuringDiscovery: Boolean = false,
    val isSaving: Boolean = false
) {
    val canSave: Boolean get() = name.isNotBlank() && !isSaving
}
