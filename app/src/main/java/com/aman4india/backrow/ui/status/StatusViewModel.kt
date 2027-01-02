package com.aman4india.backrow.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.domain.repository.StatusRepository
import com.aman4india.backrow.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One person's statuses, oldest first, the order they are shown in. */
data class StatusThread(
    val userId: String,
    val name: String,
    val photoUri: String?,
    val isMine: Boolean,
    val statuses: List<Status>
)

data class StatusState(
    val mine: StatusThread? = null,
    val others: List<StatusThread> = emptyList(),
    val isLoading: Boolean = true
)

@HiltViewModel
class StatusViewModel @Inject constructor(
    private val statusRepository: StatusRepository,
    userRepository: UserRepository
) : ViewModel() {

    val state: StateFlow<StatusState> = combine(
        statusRepository.observeRecent(),
        userRepository.getPeers(),
        userRepository.observeLocalUser()
    ) { statuses, peers, localUser ->
        val byUser = statuses.groupBy { it.userId }
        StatusState(
            mine = localUser?.let {
                StatusThread(it.id, it.name, it.profilePictureUri, true, byUser[it.id].orEmpty().sortedBy(Status::createdAt))
            },
            others = peers.mapNotNull { peer ->
                byUser[peer.id]?.let { StatusThread(peer.id, peer.name, null, false, it.sortedBy(Status::createdAt)) }
            }.sortedByDescending { it.statuses.last().createdAt },
            isLoading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatusState())

    fun post(text: String) {
        viewModelScope.launch { statusRepository.post(text) }
    }

    fun delete(statusId: String) {
        viewModelScope.launch { statusRepository.delete(statusId) }
    }
}
