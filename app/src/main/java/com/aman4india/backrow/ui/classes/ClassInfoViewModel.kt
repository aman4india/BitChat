package com.aman4india.backrow.ui.classes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.data.nostr.IdentityStore
import com.aman4india.backrow.domain.model.ClassCode
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.backrow.domain.model.isRunBy
import com.aman4india.backrow.domain.repository.GroupRepository
import com.aman4india.backrow.domain.repository.MessageRepository
import com.aman4india.backrow.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ClassMember(val id: String, val name: String, val detail: String = "", val canRemove: Boolean = false)

data class ClassInfoState(
    val name: String = "",
    /** Spaced out for reading aloud. Empty once we are no longer in the class. */
    val code: String = "",
    val link: String = "",
    val members: List<ClassMember> = emptyList(),
    val canManage: Boolean = false
)

@HiltViewModel
class ClassInfoViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    userRepository: UserRepository,
    groupRepository: GroupRepository,
    private val messageRepository: MessageRepository,
    private val identity: IdentityStore
) : ViewModel() {
    private val groupId: String = savedStateHandle.get<String>("groupId").orEmpty()

    val state: StateFlow<ClassInfoState> = combine(
        groupRepository.observeGroup(groupId).filterNotNull(),
        groupRepository.observeGroupMemberIds(groupId),
        userRepository.observeLocalUser().filterNotNull(),
        userRepository.getPeers()
    ) { group, memberIds, me, peers ->
        val code = group.classCode ?: return@combine ClassInfoState(name = group.name)
        val names = peers.associate { it.id to it.name }
        val canManage = group.isRunBy(me.id, memberIds)
        val others = memberIds.filter { it != me.id }.map { id ->
            ClassMember(id, names[id] ?: DEFAULT_DISPLAY_NAME, if (id == group.createdByUserId) "Started this class" else "", canManage)
        }
        ClassInfoState(
            name = group.name,
            code = ClassCode.display(code),
            link = ClassLink(code, group.name, me.id, identity.keys.publicHex).toString(),
            members = listOf(ClassMember(me.id, me.name, "You")) + others.sortedBy { it.name.lowercase() },
            canManage = canManage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ClassInfoState())

    fun makeNewCode() {
        viewModelScope.launch { messageRepository.renewClassCode(groupId) }
    }

    fun remove(memberId: String) {
        viewModelScope.launch { messageRepository.removeFromClass(groupId, memberId) }
    }
}
