package com.roopesh.pocketmedic.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roopesh.pocketmedic.model.ModelDownloader
import com.roopesh.pocketmedic.model.ModelService
import kotlinx.coroutines.launch

/** First launch: get the MedGemma 2 file onto the phone and load it. */
@Composable
fun SetupScreen(model: ModelService) {
    val state by model.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importProgress by remember { mutableFloatStateOf(0f) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                model.importModel(uri) { importProgress = it }
                importing = false
                model.loadIfNeeded()
            }
        }
    }

    val title = when (state) {
        ModelService.State.Loading -> "Getting the health model ready"
        is ModelService.State.Failed -> "The health model didn't load"
        else -> "Download the health model once"
    }

    Box(Modifier.fillMaxSize().background(Palette.ground), contentAlignment = Alignment.TopCenter) {
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
                .padding(top = 40.dp),
        ) {
            Box(
                Modifier.size(64.dp).background(Palette.teal, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Download, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Palette.ink, lineHeight = 34.sp)
            Text(
                "PocketMedic runs entirely on your phone. Once the health model is on your phone, your photos and " +
                    "questions never leave it, even without signal.",
                fontSize = 16.sp, color = Palette.muted,
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(18.dp))
                    .border(1.dp, Palette.line, RoundedCornerShape(18.dp))
                    .padding(18.dp),
            ) {
                when {
                    importing -> {
                        Text("Copying the model into PocketMedic…", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(progress = { importProgress }, modifier = Modifier.fillMaxWidth())
                    }
                    state == ModelService.State.Loading -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Loading MedGemma 2…", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text("This takes a little while the first time.", fontSize = 13.sp, color = Palette.muted)
                    }
                    state is ModelService.State.Failed -> {
                        Text((state as ModelService.State.Failed).message, fontSize = 14.sp, color = Palette.warnText)
                        Button(onClick = { model.refreshModelPresence(); scope.launch { model.loadIfNeeded() } }) {
                            Text("Try again")
                        }
                        TextButton(onClick = { model.modelFile.delete(); model.refreshModelPresence() }) {
                            Text("Download the model again", color = Palette.tealDark, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    state == ModelService.State.Ready -> {
                        Text("MedGemma 2 is on this phone.", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Button(onClick = { scope.launch { model.load() } }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text("Load MedGemma 2")
                        }
                    }
                    else -> DownloadCard(model.downloader, pickFromFiles = { picker.launch(arrayOf("*/*")) })
                }
            }

            Text(
                Palette.DISCLAIMER, fontSize = 12.sp, color = Palette.muted,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** One-tap download with progress, shown the first time the app opens. */
@Composable
private fun DownloadCard(downloader: ModelDownloader, pickFromFiles: () -> Unit) {
    val phase by downloader.phase.collectAsStateWithLifecycle()
    val progress by downloader.progress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var accepted by remember { mutableStateOf(prefs.getBoolean("acceptedModelTerms", false)) }
    fun gb(bytes: Long) = "%.1f GB".format(bytes / 1_000_000_000.0)

    Text("MedGemma 2 · about 4.7 GB", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    when (val p = phase) {
        is ModelDownloader.Phase.Downloading, ModelDownloader.Phase.Finishing -> {
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth()) {
                Text(
                    if (p == ModelDownloader.Phase.Finishing) "Finishing…" else "${gb(progress.received)} of ${gb(progress.total)}",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Text("${(progress.fraction * 100).toInt()}%", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                (p as? ModelDownloader.Phase.Downloading)?.waitingReason
                    ?: "You can use other apps while this downloads. It carries on in the background.",
                fontSize = 13.sp, color = Palette.muted,
            )
            if (p is ModelDownloader.Phase.Downloading) {
                TextButton(onClick = { downloader.cancel() }) {
                    Text("Cancel download", color = Palette.tealDark, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        else -> {
            if (p is ModelDownloader.Phase.Failed) Text(p.message, fontSize = 14.sp, color = Palette.warnText)
            Text(
                "It downloads once, then PocketMedic works fully offline. Wi-Fi is best.",
                fontSize = 14.sp, color = Palette.muted,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = accepted, onCheckedChange = {
                    accepted = it
                    prefs.edit { putBoolean("acceptedModelTerms", it) }
                })
                Text(
                    buildAnnotatedString {
                        append("I agree to the ")
                        withLink(
                            LinkAnnotation.Url(
                                ModelDownloader.TERMS_URL,
                                TextLinkStyles(SpanStyle(color = Palette.tealDark, textDecoration = TextDecoration.Underline)),
                            )
                        ) { append("Health AI Developer Foundations terms") }
                        append(" that cover MedGemma.")
                    },
                    fontSize = 14.sp,
                )
            }
            Button(
                onClick = { downloader.start() },
                enabled = accepted,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text("Download MedGemma 2") }
            TextButton(onClick = pickFromFiles, modifier = Modifier.fillMaxWidth()) {
                Text("Already have the file? Pick it from Files", color = Palette.tealDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
