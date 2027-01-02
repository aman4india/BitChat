package com.aman4india.backrow.ui.classes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.cleanClassName
import com.aman4india.backrow.domain.repository.MessageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ClassesState(
    val code: String = "",
    val newName: String = "",
    /** A class whose code was scanned or link opened, waiting for a yes. */
    val found: ClassLink? = null
)

@HiltViewModel
class ClassesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val messageRepository: MessageRepository
) : ViewModel() {
    private val _state = MutableStateFlow(ClassesState())
    val state: StateFlow<ClassesState> = _state.asStateFlow()

    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices: Flow<String> = _notices.receiveAsFlow()

    /** The class to open, or null when nobody has let us in yet. */
    private val _done = Channel<String?>(Channel.BUFFERED)
    val done: Flow<String?> = _done.receiveAsFlow()

    init {
        savedStateHandle.get<String>("link")?.takeIf { it.isNotBlank() }?.let(::onScanned)
    }

    fun onCodeChange(code: String) = _state.update { it.copy(code = code.uppercase().take(20)) }

    fun onNameChange(name: String) = _state.update { it.copy(newName = cleanClassNameWhileTyping(name)) }

    fun onScanned(text: String) = lookUp(text, "That isn't a BackRow class code.")

    fun onPasted(text: String) =
        lookUp(text, "No class link copied. Copy the message your classmate sent you, then try again.")

    private fun lookUp(text: String, notFound: String) {
        val link = ClassLink.find(text)
        if (link == null) _notices.trySend(notFound) else _state.update { it.copy(found = link) }
    }

    fun joinTyped() {
        val link = ClassLink.find(_state.value.code)
        if (link == null) {
            _notices.trySend("That code isn't right. It has 9 letters and numbers, and never 0, O, 1, I or L.")
        } else {
            join(link)
        }
    }

    fun joinFound() {
        val link = _state.value.found ?: return
        dismiss()
        join(link)
    }

    private fun join(link: ClassLink) {
        viewModelScope.launch { _done.send(messageRepository.joinClass(link)) }
    }

    fun create() {
        val name = cleanClassName(_state.value.newName).ifBlank { return }
        viewModelScope.launch { messageRepository.createClass(name)?.let { _done.send(it) } }
    }

    fun dismiss() = _state.update { it.copy(found = null) }

    /** Keeps a space at the end, which [cleanClassName] would take away before the next word. */
    private fun cleanClassNameWhileTyping(name: String) = name.replace('\n', ' ').take(40)
}
