package icu.enduragent.android

import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.app.Application
import icu.enduragent.coach.OpenRouterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

class ShellViewModel(application: Application) : AndroidViewModel(application) {
    private val mutex = Mutex()
    private val secrets = AndroidSecretStore.encrypted(application)
    private val attempts = EncryptedGrantAttemptStore.encrypted(application)
    private val http = OkHttpClient()
    private val _state = MutableStateFlow(ShellSnapshot.initial())
    private val shell = Shell(
        livePhoneGraph(
            secrets = secrets,
            starterMint = IntegrityStarterMint(
                attestor = PlayIntegrityAttestor(application, BuildConfig.PLAY_CLOUD_PROJECT_NUMBER),
                grants = IntegrityGrantClient(http, CreditsWorker.TESTFLIGHT),
                secrets = secrets,
                attempts = attempts,
            ),
            openRouter = debugOpenRouterKey(),
        ),
    ).also { host ->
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
