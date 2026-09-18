package icu.enduragent.android.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import icu.enduragent.android.Chrome
import icu.enduragent.android.ShellIntent
import icu.enduragent.android.theme.MessagesTokens
import icu.enduragent.android.theme.MintButton

@Composable
fun NoticeScreen(onIntent: (ShellIntent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MessagesTokens.Canvas)
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = Chrome.NOTICE_HEALTH,
            color = MessagesTokens.OnCanvas,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 20.dp),
        )
        MintButton(
            text = Chrome.CONTINUE,
            onClick = { onIntent(ShellIntent.ContinueNotice) },
            modifier = Modifier.testTag("notice.continue"),
        )
    }
}
