package com.roopesh.pocketmedic.model

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Debug
import android.os.Build
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** Loads MedGemma 2 E4B with LiteRT-LM and keeps the numbers shown on the diagnostics screen. */
class ModelService(private val context: Context) {

    sealed interface State {
        data object NoModel : State
        data object Ready : State
        data object Loading : State
        data object Loaded : State
        data class Failed(val message: String) : State
    }

    data class Stats(
        val loadSeconds: Double? = null,
        val firstTokenSeconds: Double? = null,
        val tokensPerSecond: Double? = null,
        val currentMB: Double = 0.0,
        val peakMB: Double = 0.0,
        val availableMB: Double = 0.0,
        val totalMB: Double = 0.0,
    )

    companion object {
        const val MODEL_FILE_NAME = "medgemma-2-e4b-it.litertlm"

        val SYSTEM_PROMPT = """
            You are PocketMedic, a careful health information assistant running offline on a phone. \
            Describe what you see in plain language, give simple self-care steps, and always list warning signs \
            that mean the person should see a doctor. If anything suggests an emergency (heavy bleeding, chest pain, \
            trouble breathing, signs of stroke, severe burns), tell them to call emergency services now. \
            You do not diagnose. Keep answers short.
        """.trimIndent().replace("\\\n", "")

        private fun sampler() = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.3)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val loadLock = Mutex()

    private val _state = MutableStateFlow<State>(State.NoModel)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _stats = MutableStateFlow(Stats())
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    /** Settings to try on the diagnostics screen if memory is too tight. */
    val useGpu = MutableStateFlow(true)
    val maxTokens = MutableStateFlow(4096)

    /** App-specific storage: no permission needed, removed with the app, and reachable over USB for testing. */
    val modelFile: File = File(context.getExternalFilesDir(null) ?: context.filesDir, MODEL_FILE_NAME)

    val downloader = ModelDownloader(context, modelFile) {
        refreshModelPresence()
        scope.launch { loadIfNeeded() }
    }

    private var engine: Engine? = null
    /** LiteRT-LM keeps one conversation at a time here; it belongs to one chat. */
    private var conversation: Conversation? = null
    private var conversationOwner: String? = null

    init {
        refreshModelPresence()
        scope.launch(Dispatchers.Default) {
            while (true) {
                sampleMemory()
                delay(1000)
            }
        }
    }

    fun refreshModelPresence() {
        if (_state.value == State.Loaded || _state.value == State.Loading) return
        _state.value = if (modelFile.exists() && modelFile.length() > 0) State.Ready else State.NoModel
    }

    /** Copies a model the person picked with the system file picker into the app's storage. */
    suspend fun importModel(uri: Uri, onProgress: (Float) -> Unit = {}) {
        try {
            withContext(Dispatchers.IO) {
                val total = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                val tmp = File(modelFile.parentFile, "$MODEL_FILE_NAME.import")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(1 shl 20)
                        var copied = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            copied += n
                            if (total > 0) onProgress(copied.toFloat() / total)
                        }
                    }
                } ?: error("Couldn't open the file.")
                modelFile.delete()
                if (!tmp.renameTo(modelFile)) error("Couldn't move the file into place.")
            }
            note("Model copied into the app.")
            refreshModelPresence()
        } catch (e: Exception) {
            _state.value = State.Failed("Copy failed: ${e.message}")
        }
    }

    suspend fun load() = loadLock.withLock {
        if (engine != null) return@withLock
        _state.value = State.Loading
        _stats.update { it.copy(peakMB = 0.0) }
        val gpu = useGpu.value
        val tokens = maxTokens.value
        note("Loading with ${if (gpu) "GPU" else "CPU"}, context $tokens tokens…")
        val start = System.nanoTime()
        try {
            val e = withContext(Dispatchers.Default) {
                Engine(
                    EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = if (gpu) Backend.GPU() else Backend.CPU(),
                        visionBackend = if (gpu) Backend.GPU() else Backend.CPU(),
                        maxNumTokens = tokens,
                        cacheDir = context.cacheDir.absolutePath,
                    )
                ).also { it.initialize() }
            }
            engine = e
            val secs = (System.nanoTime() - start) / 1e9
            _stats.update { it.copy(loadSeconds = secs) }
            _state.value = State.Loaded
            val s = _stats.value
            note("Loaded in %.1f s. Memory %.0f MB, %.0f MB free on the phone.".format(secs, s.currentMB, s.availableMB))
        } catch (t: Throwable) {
            _state.value = State.Failed("Load failed: ${t.message ?: t}")
            note("Load failed: ${t.message ?: t}")
        }
    }

    /** Loads the model if it is on the phone and not loaded yet. */
    suspend fun loadIfNeeded() {
        refreshModelPresence()
        if (_state.value == State.Ready) load()
    }

    fun unload() {
        scope.launch { unloadNow() }
    }

    /** Unloads and loads again with the current settings. Runs on its own, so leaving the screen doesn't stop it. */
    fun reload() {
        scope.launch {
            unloadNow()
            loadIfNeeded()
        }
    }

    private suspend fun unloadNow() = loadLock.withLock {
        withContext(Dispatchers.Default) {
            runCatching { conversation?.close() }
            runCatching { engine?.close() }
        }
        conversation = null
        conversationOwner = null
        engine = null
        _stats.update { it.copy(loadSeconds = null) }
        _state.value = State.NoModel
        refreshModelPresence()
        note("Model unloaded.")
    }

    /**
     * The conversation for one chat. A chat reopened from history gets its earlier turns as text,
     * so the model keeps the context.
     */
    suspend fun conversationFor(owner: String, history: List<Message>): Conversation {
        if (engine == null) loadIfNeeded()
        val e = engine ?: throw IllegalStateException("The health model isn't loaded yet.")
        conversation?.let { if (conversationOwner == owner) return it }
        return withContext(Dispatchers.Default) {
            runCatching { conversation?.close() }
            e.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(SYSTEM_PROMPT),
                    initialMessages = history,
                    samplerConfig = sampler(),
                )
            )
        }.also {
            conversation = it
            conversationOwner = owner
        }
    }

    /** Forgets the conversation of a deleted chat. */
    fun forget(owner: String) {
        if (conversationOwner != owner) return
        runCatching { conversation?.close() }
        conversation = null
        conversationOwner = null
    }

    /** Streams the answer to one question, with an optional photo, as pieces of text. */
    fun stream(question: String, image: Bitmap?, conversation: Conversation): Flow<String> = flow {
        val parts = mutableListOf<Content>()
        if (image != null) saveForModel(image)?.let { parts += Content.ImageFile(it) }
        parts += Content.Text(question)
        val start = System.nanoTime()
        var firstAt = 0L
        var chunks = 0
        conversation.sendMessageAsync(Contents.of(parts)).collect { message ->
            val piece = message.toString()
            if (piece.isEmpty()) return@collect
            if (firstAt == 0L) {
                firstAt = System.nanoTime()
                _stats.update { it.copy(firstTokenSeconds = (firstAt - start) / 1e9) }
            }
            chunks++
            emit(piece)
        }
        if (firstAt != 0L) {
            val gen = (System.nanoTime() - firstAt) / 1e9
            _stats.update { it.copy(tokensPerSecond = if (gen > 0) chunks / gen else null) }
            val s = _stats.value
            note("Answered. First words after %.1f s, about %.1f tokens/s, peak memory %.0f MB."
                .format(s.firstTokenSeconds ?: 0.0, s.tokensPerSecond ?: 0.0, s.peakMB))
        }
    }.flowOn(Dispatchers.Default)

    /** Shrinks the photo so the longest side is 1024 px and writes it as JPEG for the model. */
    private fun saveForModel(image: Bitmap): String? = runCatching {
        val maxSide = 1024f
        val scale = minOf(1f, maxSide / maxOf(image.width, image.height))
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(image, (image.width * scale).toInt(), (image.height * scale).toInt(), true)
        } else image
        val file = File(context.cacheDir, "question-${UUID.randomUUID()}.jpg")
        file.outputStream().use { resized.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        file.absolutePath
    }.getOrNull()

    private fun sampleMemory() {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        val current = info.totalPss / 1024.0
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        _stats.update {
            it.copy(
                currentMB = current,
                peakMB = maxOf(it.peakMB, current),
                availableMB = mem.availMem / 1_048_576.0,
                totalMB = mem.totalMem / 1_048_576.0,
            )
        }
    }

    private fun note(s: String) {
        val t = DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date())
        _log.update { listOf("$t  $s") + it }
    }

    /** RAM and device name, for the diagnostics screen. */
    val deviceSummary: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
}
