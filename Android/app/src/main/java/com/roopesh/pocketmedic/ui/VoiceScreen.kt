package com.roopesh.pocketmedic.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.roopesh.pocketmedic.data.ChatSession
import com.roopesh.pocketmedic.data.ChatStore
import com.roopesh.pocketmedic.model.ModelService
import kotlinx.coroutines.flow.first

private enum class VoicePhase { LISTENING, THINKING, SPEAKING }

/** Hands-free mode: speak a question, hear the answer. */
@Composable
fun VoiceScreen(
    session: ChatSession?,
    store: ChatStore,
    model: ModelService,
    back: () -> Unit,
    openChat: (String) -> Unit,
) {
    val context = LocalContext.current
    val speech = remember { SpeechListener(context) }
    var phase by remember { mutableStateOf(VoicePhase.LISTENING) }
    var active by remember { mutableStateOf(session) }
    var heard by remember { mutableStateOf("") }
    var micAllowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }

    fun ask(text: String) {
        if (text.isBlank()) return
        heard = text
        phase = VoicePhase.THINKING
        val s = active ?: store.newSession(ChatStore.title(text, hasPhoto = false))
        active = s
        store.send(s, text, null, model)
    }

    fun listen() {
        Speaker.stop()
        phase = VoicePhase.LISTENING
        speech.start { ask(it) }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micAllowed = ok
        if (ok) listen() else speech.problem = "Allow the microphone in Settings to talk to PocketMedic."
    }

    LaunchedEffect(Unit) {
        if (micAllowed) listen() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    // When the answer is done, read it aloud.
    LaunchedEffect(phase, active) {
        val s = active ?: return@LaunchedEffect
        if (phase != VoicePhase.THINKING) return@LaunchedEffect
        snapshotFlow { s.isAnswering }.first { !it }
        phase = VoicePhase.SPEAKING
        s.lastAnswer?.let { Speaker.speak(it) }
    }
    DisposableEffect(Unit) {
        onDispose {
            Speaker.stop()
            speech.release()
        }
    }

    val mainText = when (phase) {
        VoicePhase.LISTENING -> if (speech.transcript.isEmpty()) "Ask your question…" else "“${speech.transcript}”"
        VoicePhase.THINKING -> "“$heard”"
        VoicePhase.SPEAKING -> (active?.lastAnswer ?: "").take(220)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.voiceGround)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 30.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { Speaker.stop(); speech.release(); back() },
                modifier = Modifier.size(44.dp).background(Color.White.copy(alpha = 0.1f), CircleShape),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            Text("Voice · Offline", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.voiceMuted)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(44.dp))
        }

        Text(
            when (phase) { VoicePhase.LISTENING -> "LISTENING"; VoicePhase.THINKING -> "THINKING"; VoicePhase.SPEAKING -> "ANSWER" },
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Palette.voiceMuted,
            modifier = Modifier.padding(top = 40.dp),
        )
        Text(
            mainText, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            textAlign = TextAlign.Center, lineHeight = 30.sp, modifier = Modifier.widthIn(max = 320.dp),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.height(90.dp),
        ) {
            speech.levels.forEach { level ->
                val h by animateDpAsState((level * 90).coerceAtLeast(14f).dp, tween(100), label = "level")
                Spacer(Modifier.width(6.dp).height(h).background(Palette.voiceAccent, RoundedCornerShape(50)))
            }
        }

        val problem = speech.problem
        if (problem != null) {
            Text(problem, fontSize = 14.sp, color = Palette.voiceMuted, textAlign = TextAlign.Center)
        } else if (session?.latestImage != null) {
            Text("Using your photo from this check for context", fontSize = 14.sp, color = Palette.voiceMuted)
        }

        Spacer(Modifier.weight(1f))

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val listening = phase == VoicePhase.LISTENING && speech.isListening
            IconButton(
                enabled = phase != VoicePhase.THINKING,
                onClick = {
                    when {
                        listening -> speech.stop() // The final words arrive and are sent.
                        !micAllowed -> permission.launch(Manifest.permission.RECORD_AUDIO)
                        else -> listen()
                    }
                },
                modifier = Modifier.size(88.dp).background(Color.White, CircleShape),
            ) {
                Icon(
                    when {
                        phase == VoicePhase.THINKING -> Icons.Filled.HourglassTop
                        listening -> Icons.Filled.Stop
                        else -> Icons.Filled.Mic
                    },
                    contentDescription = if (listening) "Stop and ask" else "Ask a question",
                    tint = Palette.voiceGround,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                when {
                    phase == VoicePhase.THINKING -> "Working it out on your phone…"
                    listening -> "Tap to stop. The answer is read aloud."
                    else -> "Tap to ask another question."
                },
                fontSize = 14.sp, color = Palette.voiceMuted,
            )
            val s = active
            if (s != null && phase == VoicePhase.SPEAKING) {
                TextButton(onClick = { Speaker.stop(); openChat(s.id) }) {
                    Text("Open as chat", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.voiceAccent)
                }
            }
        }
    }
}
