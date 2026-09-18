package icu.enduragent.android.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import icu.enduragent.android.Chrome
import icu.enduragent.android.ConnectSnapshot
import icu.enduragent.android.ShellIntent
import icu.enduragent.android.theme.MessagesTokens
import icu.enduragent.android.theme.MintButton
import icu.enduragent.android.theme.MintTextButton
import icu.enduragent.coach.WellnessDay
import kotlin.math.roundToInt

@Composable
fun ConnectScreen(connect: ConnectSnapshot, onIntent: (ShellIntent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MessagesTokens.Canvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MessagesTokens.Bar)
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = Chrome.CONNECT,
                color = MessagesTokens.OnCanvas,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            BasicTextField(
                value = connect.keyField,
                onValueChange = { onIntent(ShellIntent.EditConnectKey(it)) },
                singleLine = true,
                textStyle = TextStyle(
                    color = MessagesTokens.OnCanvas,
                    fontSize = 16.sp,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("connect.apiKey"),
                decorationBox = { inner ->
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                        ) {
                            if (connect.keyField.isEmpty()) {
                                Text(
                                    text = Chrome.API_KEY_HINT,
                                    color = MessagesTokens.OnCanvas.copy(alpha = 0.45f),
                                    fontSize = 16.sp,
                                )
                            }
                            inner()
                        }
                        HorizontalDivider(color = MessagesTokens.Outline)
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            MintButton(
                text = Chrome.CONNECT,
                onClick = { onIntent(ShellIntent.SubmitIntervalsKey) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("connect.connect"),
            )
            Text(
                text = connect.error.orEmpty(),
                color = MessagesTokens.Error,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .height(18.dp),
            )
            if (!connect.accepted) {
                MintTextButton(
                    text = Chrome.SKIP_FOR_NOW,
                    onClick = { onIntent(ShellIntent.SkipConnect) },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("connect.skip"),
                )
            }
            if (connect.accepted) {
                connect.athlete?.let { athlete ->
                    Text(
                        text = athlete.name,
                        color = MessagesTokens.OnCanvas,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
                    )
                }
                connect.todayWellness?.let { WellnessStrip(it) }
                MintButton(
                    text = Chrome.CONTINUE,
                    onClick = { onIntent(ShellIntent.ContinueConnect) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun WellnessStrip(day: WellnessDay) {
    Row(modifier = Modifier.fillMaxWidth()) {
        WellnessCell(Modifier.weight(1f), whole(day.fitness), Chrome.FITNESS)
        WellnessCell(Modifier.weight(1f), whole(day.fatigue), Chrome.FATIGUE)
        WellnessCell(Modifier.weight(1f), whole(day.form), Chrome.FORM)
    }
}

@Composable
private fun WellnessCell(modifier: Modifier, value: String, label: String) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = MessagesTokens.OnCanvas,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = label.uppercase(),
            color = MessagesTokens.OnCanvas.copy(alpha = 0.7f),
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private fun whole(value: Double?): String =
    value?.roundToInt()?.toString() ?: "–"
