package rs.sova.sova_app.digiframe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import rs.sova.sova_app.auth.AuthRepository

data class DigiFrameUiState(
    val control: FrameControl? = null,
    val status: FrameStatus? = null,
    val online: Boolean = false,
    val pending: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
)

class DigiFrameViewModel(
    private val repository: DigiFrameRepository = DigiFrameRepository(),
    private val authRepository: AuthRepository = AuthRepository(),
) : ViewModel() {

    private val sendErrors = MutableStateFlow<String?>(null)
    val sendError: StateFlow<String?> = sendErrors.asStateFlow()

    /** Re-evaluates "online" every 30 s even when no document changes. */
    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000)
        }
    }

    val uiState: StateFlow<DigiFrameUiState> =
        combine(repository.observeControl(), repository.observeStatus(), ticker) { control, status, now ->
            DigiFrameUiState(
                control = control,
                status = status,
                online = isOnline(status, now),
                pending = isPending(control, status),
                loading = false,
            )
        }
            .catch { emit(DigiFrameUiState(loading = false, error = it.localizedMessage)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DigiFrameUiState())

    fun setMode(mode: FrameMode) = send(mode = mode.id)

    fun showMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        send(mode = FrameMode.Message.id, message = trimmed)
    }

    fun showPicture(picture: FramePicture) = send(mode = FrameMode.Picture.id, picture = picture.id)

    fun setBrightness(percent: Int) = send(brightness = percent.coerceIn(0, 100))

    fun setAutoBrightness() = send(brightness = BRIGHTNESS_AUTO)

    private fun send(mode: Int? = null, message: String? = null, brightness: Int? = null, picture: Int? = null) {
        val uid = authRepository.currentUser?.uid ?: return
        val state = uiState.value
        val next = nextControl(state.control, state.status, mode, message, brightness, picture)
        viewModelScope.launch {
            try {
                repository.send(next, uid)
                sendErrors.value = null
            } catch (e: Exception) {
                sendErrors.value = e.localizedMessage ?: "Не удалось отправить команду"
            }
        }
    }
}
