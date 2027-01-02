package com.aman4india.backrow.ui.terms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.data.TermsSettings
import com.aman4india.backrow.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TermsViewModel @Inject constructor(
    private val settings: TermsSettings,
    private val userRepository: UserRepository
) : ViewModel() {
    fun accept(onDone: (hasProfile: Boolean) -> Unit) {
        settings.accept()
        viewModelScope.launch { onDone(userRepository.getLocalUser() != null) }
    }
}
