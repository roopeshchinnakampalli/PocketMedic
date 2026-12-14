package com.roopesh.pocketmedic.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roopesh.pocketmedic.model.ModelService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Load time, memory and speed of MedGemma 2 on this phone, plus settings to try if memory is tight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(model: ModelService, back: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val stats by model.stats.collectAsStateWithLifecycle()
    val log by model.log.collectAsStateWithLifecycle()
    val gpu by model.useGpu.collectAsStateWithLifecycle()
    val tokens by model.maxTokens.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf("Describe this picture. Is anything here a health concern?") }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var answer by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            image = withContext(Dispatchers.IO) {
                runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, _, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }.getOrNull()
            }
        }
    }
    fun f(v: Double?, unit: String) = v?.let { "%.1f %s".format(it, unit) } ?: "–"

    Scaffold(
        containerColor = Palette.ground,
        topBar = {
            TopAppBar(
                title = { Text("Model diagnostics") },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Card {
                Text(model.deviceSummary, fontWeight = FontWeight.SemiBold)
                Text("State: ${state::class.simpleName}" + ((state as? ModelService.State.Failed)?.let { " – ${it.message}" } ?: ""))
                Metric("Load time", f(stats.loadSeconds, "s"))
                Metric("First words after", f(stats.firstTokenSeconds, "s"))
                Metric("Speed", f(stats.tokensPerSecond, "tokens/s"))
                Metric("App memory now", "%.0f MB".format(stats.currentMB))
                Metric("App memory peak", "%.0f MB".format(stats.peakMB))
                Metric("Free on phone", "%.0f of %.0f MB".format(stats.availableMB, stats.totalMB))
            }

            Card {
                Text("Settings (applied on next load)", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Use GPU", Modifier.weight(1f))
                    Switch(checked = gpu, onCheckedChange = { model.useGpu.value = it })
                }
                Text("Context size")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2048, 4096, 8192).forEach { n ->
                        FilterChip(selected = tokens == n, onClick = { model.maxTokens.value = n }, label = { Text("%,d".format(n)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state == ModelService.State.Loaded) {
                        OutlinedButton(onClick = { model.unload() }) { Text("Unload") }
                    }
                    Button(
                        enabled = state != ModelService.State.Loading && state != ModelService.State.NoModel,
                        onClick = { model.reload() },
                    ) { Text(if (state == ModelService.State.Loaded) "Reload" else "Load MedGemma 2") }
                }
            }

            Card {
                Text("Quick test", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(question, { question = it }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(if (image == null) "Add photo" else "Photo added") }
                    Button(
                        enabled = !running && state == ModelService.State.Loaded,
                        onClick = {
                            running = true
                            answer = ""
                            scope.launch {
                                try {
                                    val conv = model.conversationFor("diagnostics-${System.nanoTime()}", emptyList())
                                    model.stream(question, image, conv).collect { answer += it }
                                } catch (t: Throwable) {
                                    answer += "\n\n[Error: ${t.message ?: t}]"
                                } finally {
                                    running = false
                                }
                            }
                        },
                    ) { Text(if (running) "Answering…" else "Ask") }
                }
                if (answer.isNotEmpty()) Text(answer, fontSize = 14.sp)
            }

            Card {
                Text("Log", fontWeight = FontWeight.SemiBold)
                log.take(40).forEach { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Palette.muted) }
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
    ) { content() }
}

@Composable
private fun Metric(label: String, value: String) {
    Row {
        Text(label, color = Palette.muted, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
