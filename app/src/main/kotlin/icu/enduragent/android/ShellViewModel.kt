package icu.enduragent.android

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import icu.enduragent.coach.OpenRouterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ShellViewModel : ViewModel() {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(ShellSnapshot.initial())
    private val shell = Shell(livePhoneGraph(openRouter = debugOpenRouterKey())).also { host ->
        host.onSnapshot = { _state.value = it }
        _state.value = host.state()
    }
    val state: StateFlow<ShellSnapshot> = _state.asStateFlow()

    init {
        if (shell.state().route == ShellRoute.Chat) {
            dispatch(ShellIntent.Appear)
        }
    }

    fun dispatch(intent: ShellIntent) {
        viewModelScope.launch(Dispatchers.Default) {
            mutex.withLock {
                shell.dispatch(intent)
                _state.value = shell.state()
            }
        }
    }
}

private fun debugOpenRouterKey(): OpenRouterKey? {
    val key = BuildConfig.OPENROUTER_API_KEY
    return if (key.isNotEmpty()) OpenRouterKey(key) else null
}
