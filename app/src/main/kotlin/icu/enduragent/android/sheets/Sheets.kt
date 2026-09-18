package icu.enduragent.android.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import icu.enduragent.android.ChatSummary
import icu.enduragent.android.Chrome
import icu.enduragent.android.CreditsBuy
import icu.enduragent.android.CreditsSnapshot
import icu.enduragent.android.ShellIntent
import icu.enduragent.android.ShellSheet
import icu.enduragent.android.theme.MessagesTokens

@Composable
fun MenuPickerSheet(onIntent: (ShellIntent) -> Unit, onDismiss: () -> Unit) {
    Column(modifier = Modifier.padding(bottom = 24.dp)) {
        SheetRow(Chrome.CREDITS, "menu.credits") {
            onDismiss()
            onIntent(ShellIntent.OpenSheet(ShellSheet.Credits))
        }
        SheetRow(Chrome.HISTORY, "menu.history") {
            onDismiss()
            onIntent(ShellIntent.OpenSheet(ShellSheet.History))
        }
    }
}

@Composable
fun CreditsSheet(credits: CreditsSnapshot, onIntent: (ShellIntent) -> Unit) {
    LaunchedEffect(Unit) { onIntent(ShellIntent.LoadCredits) }
    val buyReason = when (val buy = credits.buy) {
        is CreditsBuy.Disabled -> buy.reason
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Text(
            text = Chrome.CREDITS,
            color = MessagesTokens.OnCanvas,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        credits.balance?.let { held ->
            Text(
                text = "${held.units} ${Chrome.CREDITS}",
                color = MessagesTokens.OnCanvas,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        credits.catalog?.packs?.forEach { pack ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${pack.credits.units} ${Chrome.CREDITS}",
                    color = MessagesTokens.OnCanvas,
                    fontSize = 16.sp,
                )
                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.testTag("credits.buy"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = MessagesTokens.BuyFill.copy(alpha = 0.38f),
                        disabledContentColor = MessagesTokens.OnBuyFill,
                    ),
                ) {
                    Text(Chrome.BUY, fontSize = 13.sp)
                }
            }
        }
        Text(
            text = buyReason,
            color = MessagesTokens.OnCanvas.copy(alpha = 0.78f),
            fontSize = 14.sp,
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag("credits.note"),
        )
    }
}

@Composable
fun HistorySheet(history: List<ChatSummary>, onIntent: (ShellIntent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Text(
            text = Chrome.HISTORY,
            color = MessagesTokens.OnCanvas,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        history.forEach { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onIntent(ShellIntent.OpenChat(item.id))
                        onIntent(ShellIntent.DismissSheet)
                    }
                    .padding(vertical = 14.dp),
            ) {
                Text(
                    text = item.title.ifEmpty { Chrome.NEW_CHAT },
                    color = MessagesTokens.OnCanvas,
                    fontSize = 16.sp,
                )
                Text(
                    text = item.civilDate.toString(),
                    color = MessagesTokens.OnCanvas.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun SheetRow(label: String, tag: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = MessagesTokens.OnCanvas,
        fontSize = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    )
}
