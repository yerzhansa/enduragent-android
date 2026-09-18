package icu.enduragent.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import icu.enduragent.android.theme.EnduragentTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: ShellViewModel = viewModel()
            val snapshot by vm.state.collectAsStateWithLifecycle()
            EnduragentTheme {
                ShellHost(snapshot = snapshot, onIntent = vm::dispatch)
            }
        }
    }
}
