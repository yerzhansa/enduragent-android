package icu.enduragent.android.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import icu.enduragent.android.ChatDock
import icu.enduragent.android.Chrome
import icu.enduragent.android.ShellIntent
import icu.enduragent.android.ShellSnapshot
import icu.enduragent.android.theme.MessagesTokens
import icu.enduragent.android.theme.MintButton
import icu.enduragent.android.theme.MintOutlinedButton
import icu.enduragent.coach.PendingProposal
import icu.enduragent.coach.Role
import icu.enduragent.coach.SlashCommand

@Composable
fun ChatScreen(
    snapshot: ShellSnapshot,
    onIntent: (ShellIntent) -> Unit,
    onMenu: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MessagesTokens.Canvas)
            .imePadding(),
    ) {
        ChatBar(onMenu = onMenu, onNewChat = { onIntent(ShellIntent.NewChat) })
        Transcript(snapshot = snapshot, modifier = Modifier.weight(1f))
        snapshot.errorLine?.let { line ->
            Text(
                text = line,
                color = MessagesTokens.Error,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when (val dock = snapshot.chat.dock) {
            is ChatDock.Composer -> ComposerDock(
                dock = dock,
                suggestions = snapshot.chat.slashSuggestions,
                onIntent = onIntent,
            )
            is ChatDock.Confirm -> ConfirmCard(
                pending = dock.pending,
                onIntent = onIntent,
            )
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun ChatBar(onMenu: () -> Unit, onNewChat: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MessagesTokens.Bar)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMenu, modifier = Modifier.testTag("chat.menu")) {
            Icon(
                imageVector = MenuBars,
                contentDescription = Chrome.MENU,
                tint = MessagesTokens.Mint,
            )
        }
        Text(
            text = Chrome.COACH,
            color = MessagesTokens.OnCanvas,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNewChat) {
            Icon(
                imageVector = NewChatPlus,
                contentDescription = Chrome.NEW_CHAT,
                tint = MessagesTokens.Mint,
            )
        }
    }
}

@Composable
private fun Transcript(snapshot: ShellSnapshot, modifier: Modifier) {
    val chat = snapshot.chat
    val listState = rememberLazyListState()
    LaunchedEffect(
        chat.transcript.size,
        chat.streamingText,
        chat.isWaitingForCoach,
        chat.confirmLine,
    ) {
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.scrollToItem(last)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (chat.transcript.isEmpty()) {
            item {
                Text(
                    text = Chrome.hello(chat.greetingFirstName),
                    color = MessagesTokens.OnCanvas,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(chat.transcript) { message ->
            when (message.role) {
                Role.User -> UserPill(message.text)
                Role.Assistant -> CoachPill(message.text)
            }
        }
        if (chat.streamingText.isNotEmpty()) {
            item { CoachPill(chat.streamingText) }
        }
        if (chat.isWaitingForCoach) {
            item {
                Text(
                    text = Chrome.WORKING,
                    color = MessagesTokens.OnCanvas.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                )
            }
        }
        chat.confirmLine?.let { line ->
            item {
                Text(
                    text = line,
                    color = MessagesTokens.OnCanvas,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MessagesTokens.Sheet, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun UserPill(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(modifier = Modifier.fillMaxWidth(0.86f), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = MessagesTokens.Mint,
                contentColor = MessagesTokens.OnUserPill,
                shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
            ) {
                Text(
                    text = text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun CoachPill(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Box(modifier = Modifier.fillMaxWidth(0.86f), contentAlignment = Alignment.CenterStart) {
            Surface(
                color = MessagesTokens.CoachPill,
                contentColor = MessagesTokens.OnCanvas,
                shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp),
            ) {
                Text(
                    text = text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun ComposerDock(
    dock: ChatDock.Composer,
    suggestions: List<SlashCommand>,
    onIntent: (ShellIntent) -> Unit,
) {
    if (dock.slashListVisible) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            suggestions.forEach { command ->
                TextButton(
                    onClick = { onIntent(ShellIntent.FillSlash(command)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = command.token,
                        color = MessagesTokens.OnCanvas,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = dock.draft,
            onValueChange = { onIntent(ShellIntent.EditComposer(it)) },
            textStyle = TextStyle(color = MessagesTokens.OnCanvas, fontSize = 16.sp),
            cursorBrush = SolidColor(MessagesTokens.Mint),
            modifier = Modifier
                .weight(1f)
                .background(MessagesTokens.Composer, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("chat.composer"),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onIntent(ShellIntent.Send) }),
            decorationBox = { inner ->
                Box {
                    if (dock.draft.isEmpty()) {
                        Text(
                            text = Chrome.MESSAGE,
                            color = MessagesTokens.OnCanvas.copy(alpha = 0.45f),
                            fontSize = 16.sp,
                        )
                    }
                    inner()
                }
            },
        )
        Button(
            onClick = { onIntent(ShellIntent.Send) },
            modifier = Modifier
                .size(48.dp)
                .testTag("chat.send"),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MessagesTokens.Mint,
                contentColor = MessagesTokens.OnUserPill,
            ),
        ) {
            Icon(
                imageVector = SendArrow,
                contentDescription = Chrome.SEND,
                tint = MessagesTokens.OnUserPill,
            )
        }
    }
    Text(
        text = Chrome.DISCLAIMER,
        color = MessagesTokens.OnCanvas.copy(alpha = 0.62f),
        fontSize = 11.sp,
        lineHeight = 15.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun ConfirmCard(pending: PendingProposal, onIntent: (ShellIntent) -> Unit) {
    Surface(
        color = MessagesTokens.Sheet,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 14.dp)) {
            Text(
                text = pending.description.ifEmpty { pending.summary },
                color = MessagesTokens.OnCanvas,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            )
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MintOutlinedButton(
                    text = Chrome.CANCEL,
                    onClick = { onIntent(ShellIntent.CancelPending) },
                )
                MintButton(
                    text = Chrome.ADD_TO_CALENDAR,
                    onClick = { onIntent(ShellIntent.AddToCalendar) },
                )
            }
        }
    }
}

private val MenuBars: ImageVector = ImageVector.Builder(
    name = "MenuBars",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(3f, 6f)
        horizontalLineToRelative(18f)
        verticalLineToRelative(2f)
        horizontalLineTo(3f)
        close()
        moveTo(3f, 11f)
        horizontalLineToRelative(18f)
        verticalLineToRelative(2f)
        horizontalLineTo(3f)
        close()
        moveTo(3f, 16f)
        horizontalLineToRelative(18f)
        verticalLineToRelative(2f)
        horizontalLineTo(3f)
        close()
    }
}.build()

private val NewChatPlus: ImageVector = ImageVector.Builder(
    name = "NewChatPlus",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(19f, 13f)
        horizontalLineToRelative(-6f)
        verticalLineToRelative(6f)
        horizontalLineToRelative(-2f)
        verticalLineToRelative(-6f)
        horizontalLineTo(5f)
        verticalLineToRelative(-2f)
        horizontalLineToRelative(6f)
        verticalLineTo(5f)
        horizontalLineToRelative(2f)
        verticalLineToRelative(6f)
        horizontalLineToRelative(6f)
        verticalLineToRelative(2f)
        close()
    }
}.build()

private val SendArrow: ImageVector = ImageVector.Builder(
    name = "SendArrow",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(2.01f, 21f)
        lineTo(23f, 12f)
        lineTo(2.01f, 3f)
        lineTo(2f, 10f)
        lineToRelative(15f, 2f)
        lineToRelative(-15f, 2f)
        close()
    }
}.build()
