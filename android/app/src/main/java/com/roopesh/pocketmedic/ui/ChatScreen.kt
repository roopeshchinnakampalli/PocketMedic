package com.roopesh.pocketmedic.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roopesh.pocketmedic.data.ChatMessage
import com.roopesh.pocketmedic.data.ChatSession
import com.roopesh.pocketmedic.data.ChatStore
import com.roopesh.pocketmedic.model.ModelService

private val followUps = listOf("How serious is this?", "What should I do now?", "When should I see a doctor?")

/** The answer and follow-up chat for one check. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    session: ChatSession,
    store: ChatStore,
    model: ModelService,
    back: () -> Unit,
    openCamera: () -> Unit,
    openVoice: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val messages = session.messages
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    fun send(text: String) {
        if (session.isAnswering || text.isBlank()) return
        if (messages.isEmpty()) session.title = ChatStore.title(text, hasPhoto = false)
        draft = ""
        store.send(session, text, null, model)
    }

    // Follow the answer as it streams in.
    val lastLength = messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messages.size, lastLength) {
        if (messages.isNotEmpty()) listState.scrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1, Int.MAX_VALUE / 2)
    }

    Scaffold(
        containerColor = Palette.ground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                navigationIcon = {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                title = {
                    Column {
                        Text(session.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Answered on this phone · Offline", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Palette.tealDark)
                    }
                },
                actions = {
                    if (messages.isNotEmpty()) {
                        IconButton(onClick = { confirmDelete = true }, enabled = !session.isAnswering) {
                            Icon(Icons.Outlined.Delete, "Delete chat")
                        }
                    }
                },
            )
        },
        bottomBar = {
            InputBar(
                draft = draft,
                onDraft = { draft = it },
                busy = session.isAnswering,
                send = { send(draft) },
                openCamera = openCamera,
                openVoice = openVoice,
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    Text(
                        "Ask a health question. Answers are worked out on this phone and never leave it.",
                        fontSize = 15.sp, color = Palette.muted,
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(top = 20.dp),
                    )
                }
            }
            itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                Box(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                    MessageBubble(m, streaming = session.isAnswering && i == messages.lastIndex, wide = wide)
                }
            }
            if (!session.isAnswering && session.lastAnswer != null) {
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        followUps.forEach { f ->
                            TextButton(
                                onClick = { send(f) },
                                modifier = Modifier.background(Palette.tealTint, RoundedCornerShape(50)),
                            ) { Text(f, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Palette.tealDark) }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this chat and its photos?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    store.delete(session, model)
                    back()
                }) { Text("Delete chat", color = Palette.warnText) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun InputBar(
    draft: String,
    onDraft: (String) -> Unit,
    busy: Boolean,
    send: () -> Unit,
    openCamera: () -> Unit,
    openVoice: () -> Unit,
) {
    Column(Modifier.background(Color.White).navigationBarsPadding().imePadding()) {
        HorizontalDivider(color = Palette.line)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            IconButton(onClick = openCamera, modifier = Modifier.size(44.dp).background(Palette.field, CircleShape)) {
                Icon(Icons.Outlined.PhotoCamera, "Add photo", tint = Palette.ink)
            }
            OutlinedTextField(
                value = draft,
                onValueChange = onDraft,
                placeholder = { Text("Ask a follow-up…") },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = Palette.ground,
                    focusedContainerColor = Palette.ground,
                    unfocusedBorderColor = Palette.line,
                ),
                modifier = Modifier.weight(1f),
            )
            if (draft.isEmpty()) {
                IconButton(onClick = openVoice, modifier = Modifier.size(44.dp).background(Palette.teal, CircleShape)) {
                    Icon(Icons.Filled.Mic, "Talk", tint = Color.White)
                }
            } else {
                IconButton(
                    onClick = send,
                    enabled = !busy,
                    modifier = Modifier.size(44.dp).background(if (busy) Palette.muted else Palette.teal, CircleShape),
                ) { Icon(Icons.Filled.ArrowUpward, "Send", tint = Color.White) }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, streaming: Boolean, wide: Boolean) {
    when (message.role) {
        ChatMessage.Role.USER -> Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            message.image?.let {
                Image(
                    it.asImageBitmap(), contentDescription = "Your photo", contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 170.dp, height = 120.dp).clip(RoundedCornerShape(16.dp)),
                )
            }
            if (message.text.isNotEmpty()) {
                Text(
                    message.text, fontSize = 15.sp, color = Color.White,
                    modifier = Modifier
                        .background(Palette.teal, RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        ChatMessage.Role.ASSISTANT -> {
            val shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .widthIn(max = if (wide) 560.dp else 340.dp)
                    .background(Color.White, shape)
                    .border(1.dp, Palette.line, shape)
                    .padding(14.dp),
            ) {
                if (message.text.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Looking…", color = Palette.muted)
                    }
                } else {
                    if (isUrgent(message.text)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().background(Palette.warnFill, RoundedCornerShape(12.dp)).padding(10.dp),
                        ) {
                            Icon(Icons.Filled.Warning, null, tint = Palette.warnText, modifier = Modifier.size(18.dp))
                            Text("This may need urgent care. If in doubt, call 911.", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.warnText)
                        }
                    }
                    SelectionContainer {
                        Text(markdown(message.text), fontSize = 15.sp, color = Palette.ink, lineHeight = 21.sp)
                    }
                }
                if (!streaming && message.text.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { Speaker.speak(message.text) },
                            border = BorderStroke(1.dp, Palette.line),
                            modifier = Modifier.height(36.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, tint = Palette.ink, modifier = Modifier.size(16.dp))
                            Text("  Listen", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                        }
                        Text("Not a diagnosis", fontSize = 11.sp, color = Palette.muted)
                    }
                }
            }
        }
    }
}
