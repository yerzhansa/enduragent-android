package icu.enduragent.android.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object MessagesTokens {
    val Mint = Color(0xFF006A60)
    val Canvas = Color(0xFFF4FBF9)
    val Bar = Color(0xFFD6E6E3)
    val OnCanvas = Color(0xFF151D1C)
    val CoachPill = Color(0xFFDCE8E5)
    val Sheet = Color(0xFFE6F2EF)
    val Outline = Color(0xFF6F7977)
    val Error = Color(0xFFB3261E)
    val BuyFill = Color(0xFF9FF2E6)
    val OnBuyFill = Color(0xFF00201C)
    val Composer = Color.White
    val OnUserPill = Color.White
}

@Composable
fun EnduragentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = MessagesTokens.Mint,
            onPrimary = MessagesTokens.OnUserPill,
            background = MessagesTokens.Canvas,
            onBackground = MessagesTokens.OnCanvas,
            surface = MessagesTokens.Canvas,
            onSurface = MessagesTokens.OnCanvas,
            surfaceContainerLow = MessagesTokens.Sheet,
            surfaceContainerHigh = MessagesTokens.Bar,
            outline = MessagesTokens.Outline,
            error = MessagesTokens.Error,
        ),
        content = content,
    )
}

@Composable
fun MintButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MessagesTokens.Mint,
            contentColor = MessagesTokens.OnUserPill,
            disabledContainerColor = MessagesTokens.Mint.copy(alpha = 0.38f),
            disabledContentColor = MessagesTokens.OnUserPill,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        Text(text)
    }
}

@Composable
fun MintOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MessagesTokens.Mint),
        border = BorderStroke(1.dp, MessagesTokens.Outline),
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        Text(text)
    }
}

@Composable
fun MintTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(onClick = onClick, modifier = modifier.height(40.dp)) {
        Text(text, color = MessagesTokens.Mint)
    }
}
