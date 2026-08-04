package com.aman4india.bitchat.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val userRepository: UserRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    init {
        loadProfile()
    }

    private fun loadProfile() {
        viewModelScope.launch {
            userRepository.getLocalUser()?.let { user ->
                _state.update { it.copy(
                    name = user.name,
                    age = user.age.toString(),
                    about = user.about,
                    profilePictureUri = user.profilePictureUri,
                    shareProfileDuringDiscovery = user.shareProfileDuringDiscovery
                ) }
            }
        }
    }

    fun onNameChange(name: String) {
        _state.update { it.copy(name = name) }
    }

    fun onAgeChange(age: String) {
        if (age.isEmpty() || age.all { it.isDigit() }) {
            _state.update { it.copy(age = age) }
        }
    }

    fun onAboutChange(about: String) {
        _state.update { it.copy(about = about) }
    }

    fun onProfilePictureSelected(uri: String?) {
        _state.update { it.copy(profilePictureUri = uri) }
    }

    fun onDiscoveryPrivacyChange(share: Boolean) {
        _state.update { it.copy(shareProfileDuringDiscovery = share) }
    }

    fun saveProfile() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val currentState = _state.value
            val user = User(
                id = userRepository.getLocalUser()?.id ?: UUID.randomUUID().toString(),
                name = currentState.name,
                age = currentState.age.toIntOrNull() ?: 0,
                about = currentState.about,
                profilePictureUri = currentState.profilePictureUri,
                shareProfileDuringDiscovery = currentState.shareProfileDuringDiscovery,
                isLocalUser = true
            )
            userRepository.saveLocalUser(user)
            _state.update { it.copy(isLoading = false, isSaved = true) }
        }
    }
}
