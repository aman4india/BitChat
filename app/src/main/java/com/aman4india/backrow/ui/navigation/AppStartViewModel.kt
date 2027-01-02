package com.aman4india.backrow.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppStartState(
    val isLoading: Boolean = true,
    val startDestination: String = Screen.Profile.route
)

@HiltViewModel
class AppStartViewModel @Inject constructor(
    private val userRepository: UserRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AppStartState())
    val state: StateFlow<AppStartState> = _state.asStateFlow()

    init {
        resolveStartDestination()
    }

    private fun resolveStartDestination() {
        viewModelScope.launch {
            val hasLocalProfile = userRepository.getLocalUser() != null
            _state.update {
                it.copy(
                    isLoading = false,
                    startDestination = if (hasLocalProfile) {
                        Screen.ChatList.route
                    } else {
                        Screen.Profile.route
                    }
                )
            }
        }
    }
}

