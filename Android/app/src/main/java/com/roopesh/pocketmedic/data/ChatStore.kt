package com.roopesh.pocketmedic.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ai.edge.litertlm.Message
import com.roopesh.pocketmedic.model.ModelService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: Role,
    val text: String,
    val image: Bitmap? = null,
) {
    enum class Role { USER, ASSISTANT }
}

/** One check: a photo or question plus its follow-ups. */
class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val created: Long = System.currentTimeMillis(),
    title: String,
    messages: List<ChatMessage> = emptyList(),
) {
    var title by mutableStateOf(title)
    val messages = mutableStateListOf<ChatMessage>().apply { addAll(messages) }
    var isAnswering by mutableStateOf(false)
        internal set

    val thumbnail: Bitmap? get() = messages.firstOrNull { it.image != null }?.image
    val questionCount: Int get() = messages.count { it.role == ChatMessage.Role.USER }
    val lastAnswer: String? get() = messages.lastOrNull { it.role == ChatMessage.Role.ASSISTANT }?.text
    val latestImage: Bitmap? get() = messages.lastOrNull { it.image != null }?.image
}

/** Keeps the chats in memory and saves them on the phone with [HistoryStore]. */
class ChatStore(context: Context) {
    private val history = HistoryStore(File(context.filesDir, "history"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val sessions = mutableStateListOf<ChatSession>().apply { addAll(history.loadAll()) }

    /** Chats with at least one message, for the Recent list. */
    val savedSessions: List<ChatSession> get() = sessions.filter { it.messages.isNotEmpty() }

    fun session(id: String): ChatSession? = sessions.firstOrNull { it.id == id }

    fun newSession(title: String): ChatSession = ChatSession(title = title).also { sessions.add(0, it) }

    fun delete(session: ChatSession, model: ModelService) {
        sessions.removeAll { it.id == session.id }
        model.forget(session.id)
        history.markDeleted(listOf(session.id))
        scope.launch(Dispatchers.IO) { history.delete(session.id) }
    }

    fun deleteAll(model: ModelService) {
        val ids = sessions.map { it.id }
        ids.forEach { model.forget(it) }
        sessions.clear()
        history.markDeleted(ids)
        scope.launch(Dispatchers.IO) { history.deleteAll() }
    }

    fun rename(session: ChatSession, title: String) {
        session.title = title
        save(session)
    }

    /**
     * Sends a question (and optional photo) and streams the answer into the chat. Runs in the store's
     * scope so the answer keeps coming if the person leaves the screen.
     */
    fun send(session: ChatSession, text: String, image: Bitmap?, model: ModelService) {
        val question = text.trim()
        if (session.isAnswering || (question.isEmpty() && image == null)) return
        // Earlier turns, for a chat reopened from history, so the model keeps the context.
        val past = session.messages.filter { it.text.isNotEmpty() || it.image != null }.map { m ->
            if (m.role == ChatMessage.Role.ASSISTANT) Message.model(m.text)
            else Message.user((if (m.image != null) "(I shared a photo here.) " else "") + m.text)
        }
        session.messages += ChatMessage(role = ChatMessage.Role.USER, text = question, image = image)
        session.messages += ChatMessage(role = ChatMessage.Role.ASSISTANT, text = "")
        val index = session.messages.lastIndex
        session.isAnswering = true
        save(session)
        scope.launch {
            try {
                val conversation = model.conversationFor(session.id, past)
                val prompt = question.ifEmpty { "What do you see? Should I be worried?" }
                // Batch tokens so the chat redraws a few times a second, not on every token.
                val pending = StringBuilder()
                var lastFlush = 0L
                model.stream(prompt, image, conversation).collect { piece ->
                    pending.append(piece)
                    val now = System.currentTimeMillis()
                    if (now - lastFlush > 100 && index < session.messages.size) {
                        val m = session.messages[index]
                        session.messages[index] = m.copy(text = m.text + pending)
                        pending.clear()
                        lastFlush = now
                    }
                }
                if (pending.isNotEmpty() && index < session.messages.size) {
                    val m = session.messages[index]
                    session.messages[index] = m.copy(text = m.text + pending)
                }
            } catch (t: Throwable) {
                if (index < session.messages.size) {
                    session.messages[index] = session.messages[index].copy(
                        text = "Sorry, I couldn't answer that: ${t.message ?: t}"
                    )
                }
            } finally {
                session.isAnswering = false
                save(session)
            }
        }
    }

    private fun save(session: ChatSession) {
        if (sessions.none { it.id == session.id } || session.messages.isEmpty()) return
        val snapshot = HistoryStore.Snapshot(session.id, session.created, session.title, session.messages.toList())
        scope.launch(Dispatchers.IO) { history.save(snapshot) }
    }

    companion object {
        fun title(question: String, hasPhoto: Boolean): String {
            val q = question.trim()
            if (q.isEmpty()) return if (hasPhoto) "Photo check" else "New chat"
            return if (q.length > 40) q.take(40) + "…" else q
        }
    }
}

/**
 * Saves chats and their photos in the app's private storage (files/history). Backup is turned off for
 * the app, and Android deletes the folder when the app is uninstalled.
 */
class HistoryStore(private val root: File) {
    data class Snapshot(val id: String, val created: Long, val title: String, val messages: List<ChatMessage>)

    private fun folder(id: String) = File(root, id)
    /** Chats deleted this run, so a save that was already queued can't bring one back. */
    private val deleted = mutableSetOf<String>()

    @Synchronized
    fun markDeleted(ids: List<String>) {
        deleted += ids
    }

    @Synchronized
    fun save(s: Snapshot) {
        if (s.id in deleted) return
        val dir = folder(s.id).apply { mkdirs() }
        for (m in s.messages) {
            val img = m.image ?: continue
            val file = File(dir, "${m.id}.jpg")
            if (!file.exists()) file.outputStream().use { downscaled(img).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        }
        val json = JSONObject()
            .put("id", s.id)
            .put("created", s.created)
            .put("title", s.title)
            .put("messages", JSONArray().apply {
                s.messages.forEach { m ->
                    put(JSONObject()
                        .put("id", m.id)
                        .put("role", if (m.role == ChatMessage.Role.USER) "user" else "assistant")
                        .put("text", m.text)
                        .put("hasImage", m.image != null))
                }
            })
        val tmp = File(dir, "chat.json.tmp")
        tmp.writeText(json.toString())
        tmp.renameTo(File(dir, "chat.json"))
    }

    /** Reads every saved chat, newest first. */
    fun loadAll(): List<ChatSession> {
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            runCatching {
                val json = JSONObject(File(dir, "chat.json").readText())
                val arr = json.getJSONArray("messages")
                val messages = (0 until arr.length()).map { i ->
                    val m = arr.getJSONObject(i)
                    val id = m.getString("id")
                    ChatMessage(
                        id = id,
                        role = if (m.getString("role") == "user") ChatMessage.Role.USER else ChatMessage.Role.ASSISTANT,
                        text = m.getString("text"),
                        image = if (m.optBoolean("hasImage")) BitmapFactory.decodeFile(File(dir, "$id.jpg").path) else null,
                    )
                }
                ChatSession(json.getString("id"), json.getLong("created"), json.getString("title"), messages)
            }.getOrNull()
        }.sortedByDescending { it.created }
    }

    @Synchronized
    fun delete(id: String) {
        folder(id).deleteRecursively()
    }

    @Synchronized
    fun deleteAll() {
        root.deleteRecursively()
    }

    private fun downscaled(image: Bitmap, maxSide: Int = 1280): Bitmap {
        val side = maxOf(image.width, image.height)
        if (side <= maxSide) return image
        val scale = maxSide.toFloat() / side
        return Bitmap.createScaledBitmap(image, (image.width * scale).toInt(), (image.height * scale).toInt(), true)
    }
}
