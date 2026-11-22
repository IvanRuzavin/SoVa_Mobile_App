package rs.sova.sova_app.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import rs.sova.sova_app.auth.AuthRepository
import rs.sova.sova_app.auth.shortName

data class ChatUiState(
    val messages: List<Message> = emptyList(),
    val myUserId: String = "",
    val loading: Boolean = true,
    val error: String? = null,
)

class ChatViewModel(
    private val chatRepository: ChatRepository = ChatRepository(),
    private val authRepository: AuthRepository = AuthRepository(),
) : ViewModel() {

    private val errors = MutableStateFlow<String?>(null)
    val sendError: StateFlow<String?> = errors.asStateFlow()

    val uiState: StateFlow<ChatUiState> = chatRepository.observeMessages()
        .map { ChatUiState(messages = it, myUserId = authRepository.currentUser?.uid.orEmpty(), loading = false) }
        .catch { emit(ChatUiState(loading = false, error = it.localizedMessage)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    fun send(text: String) {
        val user = authRepository.currentUser ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            try {
                chatRepository.send(trimmed, user.uid, user.shortName())
                errors.value = null
            } catch (e: Exception) {
                errors.value = e.localizedMessage ?: "Не удалось отправить"
            }
        }
    }
}
