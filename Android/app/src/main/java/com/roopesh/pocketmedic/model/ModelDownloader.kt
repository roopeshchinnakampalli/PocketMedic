package com.roopesh.pocketmedic.model

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Downloads MedGemma 2 the first time the app opens. Android's DownloadManager does the work, so the
 * download keeps going when the person switches apps, shows in the notification shade, and picks up
 * again by itself after a dropped connection.
 */
class ModelDownloader(
    context: Context,
    private val destination: File,
    private val onFinished: () -> Unit,
) {
    companion object {
        /** Same public copy the iOS app uses, shared under the HAI-DEF terms, so no login is needed. */
        const val SOURCE_URL =
            "https://huggingface.co/roopeshc/pocketmedic-medgemma-2-e4b/resolve/main/medgemma-2-e4b-it.litertlm"
        const val TERMS_URL = "https://developers.google.com/health-ai-developer-foundations/terms"
        const val EXPECTED_BYTES = 4_692_606_976L
        private const val PREFS = "model-download"
        private const val KEY_ID = "downloadId"
    }

    sealed interface Phase {
        data object Idle : Phase
        data class Downloading(val waitingReason: String? = null) : Phase
        data object Finishing : Phase
        data class Failed(val message: String) : Phase
    }

    data class Progress(val received: Long = 0, val total: Long = EXPECTED_BYTES) {
        val fraction: Float get() = if (total > 0) (received.toDouble() / total).toFloat() else 0f
    }

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(DownloadManager::class.java)
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var poller: Job? = null
    private val partFile = File(destination.parentFile, destination.name + ".part")

    private val _phase = MutableStateFlow<Phase>(Phase.Idle)
    val phase: StateFlow<Phase> = _phase.asStateFlow()
    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    init {
        // Pick up a download that was already running when the app was last closed.
        if (prefs.getLong(KEY_ID, -1) >= 0) {
            _phase.value = Phase.Downloading()
            poll()
        }
    }

    /** The model needs about 4.7 GB plus room to spare. */
    val hasEnoughSpace: Boolean
        get() = (destination.parentFile?.usableSpace ?: 0L) > EXPECTED_BYTES + 1_000_000_000L

    fun start() {
        if (!hasEnoughSpace) {
            _phase.value = Phase.Failed("Your phone needs about 6 GB free. Free up some space, then try again.")
            return
        }
        partFile.delete()
        val request = DownloadManager.Request(Uri.parse(SOURCE_URL))
            .setTitle("PocketMedic health model")
            .setDescription("MedGemma 2, about 4.7 GB")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(partFile))
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        val id = manager.enqueue(request)
        prefs.edit { putLong(KEY_ID, id) }
        _progress.value = Progress()
        _phase.value = Phase.Downloading()
        poll()
    }

    fun cancel() {
        val id = prefs.getLong(KEY_ID, -1)
        if (id >= 0) manager.remove(id)
        prefs.edit { remove(KEY_ID) }
        poller?.cancel()
        partFile.delete()
        _progress.value = Progress()
        _phase.value = Phase.Idle
    }

    private fun poll() {
        poller?.cancel()
        poller = scope.launch {
            while (isActive) {
                val id = prefs.getLong(KEY_ID, -1)
                if (id < 0) break
                val row = withContext(Dispatchers.IO) { query(id) }
                if (row == null) {
                    prefs.edit { remove(KEY_ID) }
                    _phase.value = Phase.Failed("The download was stopped. Tap Download to start again.")
                    break
                }
                if (row.total > 0) _progress.value = Progress(row.received, row.total)
                else _progress.value = _progress.value.copy(received = row.received)
                when (row.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        prefs.edit { remove(KEY_ID) }
                        _phase.value = Phase.Finishing
                        val moved = withContext(Dispatchers.IO) {
                            destination.delete()
                            partFile.renameTo(destination)
                        }
                        if (moved) onFinished() else _phase.value = Phase.Failed("Couldn't save the model. Try again.")
                        break
                    }
                    DownloadManager.STATUS_FAILED -> {
                        prefs.edit { remove(KEY_ID) }
                        manager.remove(id)
                        _progress.value = Progress()
                        _phase.value = Phase.Failed(failureMessage(row.reason))
                        break
                    }
                    DownloadManager.STATUS_PAUSED -> _phase.value = Phase.Downloading(pauseMessage(row.reason))
                    else -> _phase.value = Phase.Downloading()
                }
                delay(500)
            }
        }
    }

    private data class Row(val status: Int, val reason: Int, val received: Long, val total: Long)

    private fun query(id: Long): Row? =
        manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return null
            Row(
                status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                received = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
            )
        }

    private fun pauseMessage(reason: Int) = when (reason) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Waiting for Wi-Fi…"
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Waiting for a connection. It carries on by itself."
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "Connection dropped. Retrying…"
        else -> "Paused. It carries on by itself."
    }

    private fun failureMessage(reason: Int) = when (reason) {
        401, 403, 404 -> "The model download isn't available right now (status $reason). Try again later."
        in 400..599 -> "The download server answered with status $reason. Try again later."
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Your phone ran out of space. Free up about 6 GB, then try again."
        DownloadManager.ERROR_CANNOT_RESUME -> "The download couldn't carry on. Tap Download to start again."
        else -> "The download failed (code $reason). Check your connection and try again."
    }
}
