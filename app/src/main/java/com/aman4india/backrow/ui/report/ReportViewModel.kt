package com.aman4india.backrow.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.domain.model.User
import com.aman4india.backrow.domain.repository.MessageRepository
import com.aman4india.backrow.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReportViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository
) : ViewModel() {
    /** Null for someone who was removed from this phone. */
    suspend fun find(userId: String): User? = userRepository.findPeer(userId)

    fun block(userId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            messageRepository.setBlocked(userId, true)
            onDone()
        }
    }
}
