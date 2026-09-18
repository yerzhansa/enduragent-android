package icu.enduragent.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import icu.enduragent.android.chat.ChatScreen
import icu.enduragent.android.onboarding.ConnectScreen
import icu.enduragent.android.onboarding.NoticeScreen
import icu.enduragent.android.onboarding.StarterScreen
import icu.enduragent.android.sheets.CreditsSheet
import icu.enduragent.android.sheets.HistorySheet
import icu.enduragent.android.sheets.MenuPickerSheet
import icu.enduragent.android.theme.MessagesTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShellHost(snapshot: ShellSnapshot, onIntent: (ShellIntent) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val productSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val menuSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(snapshot.sheet, snapshot.route) {
        if (snapshot.sheet != null || snapshot.route != ShellRoute.Chat) {
            menuOpen = false
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true },
    ) {
        when (snapshot.route) {
            ShellRoute.Notice -> NoticeScreen(onIntent)
            ShellRoute.Connect -> ConnectScreen(snapshot.connect, onIntent)
            ShellRoute.Starter -> StarterScreen(snapshot.starter, onIntent)
            ShellRoute.Chat -> ChatScreen(
                snapshot = snapshot,
                onIntent = onIntent,
                onMenu = { menuOpen = true },
            )
        }
    }
    val sheet = snapshot.sheet
    if (sheet != null) {
        ModalBottomSheet(
            onDismissRequest = { onIntent(ShellIntent.DismissSheet) },
            sheetState = productSheetState,
            containerColor = MessagesTokens.Sheet,
        ) {
            when (sheet) {
                ShellSheet.Credits -> CreditsSheet(snapshot.credits, onIntent)
                ShellSheet.History -> HistorySheet(snapshot.history, onIntent)
            }
        }
    } else if (menuOpen) {
        ModalBottomSheet(
            onDismissRequest = { menuOpen = false },
            sheetState = menuSheetState,
            containerColor = MessagesTokens.Sheet,
        ) {
            MenuPickerSheet(
                onIntent = onIntent,
                onDismiss = { menuOpen = false },
            )
        }
    }
}
