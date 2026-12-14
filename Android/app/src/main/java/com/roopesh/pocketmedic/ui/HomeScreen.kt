package com.roopesh.pocketmedic.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roopesh.pocketmedic.data.ChatSession
import com.roopesh.pocketmedic.data.ChatStore
import com.roopesh.pocketmedic.model.ModelService
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun HomeScreen(
    store: ChatStore,
    model: ModelService,
    openCamera: () -> Unit,
    openChat: (String) -> Unit,
    openVoice: () -> Unit,
    openDiagnostics: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<ChatSession?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val saved = store.savedSessions

    Box(Modifier.fillMaxSize().background(Palette.ground), contentAlignment = Alignment.TopCenter) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PocketMedic", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                Spacer(Modifier.weight(1f))
                OfflineBadge()
                IconButton(onClick = openDiagnostics) {
                    Icon(Icons.Outlined.Speed, contentDescription = "Model diagnostics", tint = Palette.teal)
                }
            }
            Text("What would you like to check?", fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp, color = Palette.ink)

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Palette.teal)
                    .clickable(onClick = openCamera)
                    .padding(22.dp),
            ) {
                Box(
                    Modifier.size(52.dp).background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.PhotoCamera, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
                Text("Point the camera", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Show a wound, rash or symptom and ask about it.", fontSize = 15.sp, color = Color.White.copy(alpha = 0.9f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Shortcut("Talk", "Ask out loud, hear the answer", Icons.Outlined.Mic, Modifier.weight(1f), openVoice)
                Shortcut("Chat", "Type a health question", Icons.AutoMirrored.Outlined.Chat, Modifier.weight(1f)) {
                    openChat(store.newSession("New chat").id)
                }
            }

            if (saved.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text("RECENT", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.muted)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { confirmDeleteAll = true }) {
                        Text("Delete all", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.warnText)
                    }
                }
                saved.forEach { session ->
                    RecentRow(session, open = { openChat(session.id) }, delete = { pendingDelete = session })
                }
                Text(
                    "Saved only on this phone. Long-press a chat to delete it. Uninstalling the app deletes all chats.",
                    fontSize = 12.sp, color = Palette.muted,
                )
            }

            Text(
                Palette.DISCLAIMER, fontSize = 12.sp, color = Palette.muted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }

    pendingDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this chat and its photos?") },
            confirmButton = {
                TextButton(onClick = { store.delete(s, model); pendingDelete = null }) {
                    Text("Delete chat", color = Palette.warnText)
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Delete all chats and photos from this phone?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { store.deleteAll(model); confirmDeleteAll = false }) {
                    Text("Delete all chats", color = Palette.warnText)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Shortcut(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .heightIn(min = 120.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, Palette.line, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Icon(icon, null, tint = Palette.teal, modifier = Modifier.size(24.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.ink)
        Text(subtitle, fontSize = 13.sp, color = Palette.muted)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentRow(session: ChatSession, open: () -> Unit, delete: () -> Unit) {
    val created = Date(session.created)
    val today = Calendar.getInstance().let { now ->
        val c = Calendar.getInstance().apply { time = created }
        now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)
    }
    val whenText = if (today) DateFormat.getTimeInstance(DateFormat.SHORT).format(created)
    else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(created)
    val count = session.questionCount

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .combinedClickable(onClick = open, onLongClick = delete, onLongClickLabel = "Delete chat")
            .padding(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Palette.tealTint),
            contentAlignment = Alignment.Center,
        ) {
            val thumb = session.thumbnail
            if (thumb != null) {
                Image(thumb.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.AutoMirrored.Outlined.Chat, null, tint = Palette.teal)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(session.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.ink)
            Text("$whenText · $count question${if (count == 1) "" else "s"}", fontSize = 13.sp, color = Palette.muted)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.muted)
    }
}
