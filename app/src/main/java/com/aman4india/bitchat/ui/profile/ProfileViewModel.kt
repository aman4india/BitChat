package com.aman4india.bitchat.ui.profile

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.data.media.MediaStorage
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val mediaStorage: MediaStorage
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    private val _saved = Channel<Unit>(Channel.CONFLATED)
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    init {
        viewModelScope.launch {
            userRepository.getLocalUser()?.let { user ->
                _state.value = ProfileState(
                    name = user.name,
                    age = user.age.takeIf { it > 0 }?.toString().orEmpty(),
                    about = user.about,
                    profilePictureUri = user.profilePictureUri,
                    shareProfileDuringDiscovery = user.shareProfileDuringDiscovery
                )
            }
        }
    }

    fun onNameChange(name: String) = _state.update { it.copy(name = name.take(MAX_NAME_LENGTH)) }

    fun onAgeChange(age: String) {
        if (age.length <= 3 && age.all { it in '0'..'9' }) _state.update { it.copy(age = age) }
    }

    fun onAboutChange(about: String) = _state.update { it.copy(about = about.take(MAX_ABOUT_LENGTH)) }

    fun onPictureSelected(uri: Uri) {
        viewModelScope.launch {
            mediaStorage.import(uri)?.let { stored -> _state.update { it.copy(profilePictureUri = stored.toString()) } }
        }
    }

    fun onDiscoveryPrivacyChange(share: Boolean) =
        _state.update { it.copy(shareProfileDuringDiscovery = share) }

    fun saveProfile() {
        val form = _state.value
        if (!form.canSave) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            userRepository.saveLocalUser(
                User(
                    id = userRepository.getLocalUser()?.id ?: UUID.randomUUID().toString(),
                    name = form.name.trim(),
                    age = form.age.toIntOrNull() ?: 0,
                    about = form.about.trim(),
                    profilePictureUri = form.profilePictureUri,
                    shareProfileDuringDiscovery = form.shareProfileDuringDiscovery,
                    isLocalUser = true
                )
            )
            _state.update { it.copy(isSaving = false) }
            _saved.send(Unit)
        }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 40
        const val MAX_ABOUT_LENGTH = 140
    }
}
