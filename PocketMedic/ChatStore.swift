import SwiftUI
import LiteRTLM

struct ChatMessage: Identifiable {
    enum Role { case user, assistant }
    let id: UUID
    let role: Role
    var text: String
    var image: UIImage?

    init(id: UUID = UUID(), role: Role, text: String, image: UIImage? = nil) {
        self.id = id
        self.role = role
        self.text = text
        self.image = image
    }
}

/// One check: a photo or question plus its follow-ups, backed by one model conversation.
@MainActor
final class ChatSession: ObservableObject, Identifiable {
    let id: UUID
    let created: Date
    @Published var title: String { didSet { onSave?(self) } }
    @Published var messages: [ChatMessage] = []
    @Published var isAnswering = false
    private var conversation: Conversation?
    /// Set by the store so changes are written to the phone.
    var onSave: ((ChatSession) -> Void)?

    init(id: UUID = UUID(), created: Date = Date(), title: String, messages: [ChatMessage] = []) {
        self.id = id
        self.created = created
        self.title = title
        self.messages = messages
    }

    var thumbnail: UIImage? { messages.first(where: { $0.image != nil })?.image }
    var questionCount: Int { messages.filter { $0.role == .user }.count }
    var lastAnswer: String? { messages.last(where: { $0.role == .assistant })?.text }
    var latestImage: UIImage? { messages.last(where: { $0.image != nil })?.image }

    /// Sends a question (and optional photo) and streams the answer into the chat.
    func send(_ text: String, image: UIImage?, model: ModelService) async {
        let question = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !question.isEmpty || image != nil else { return }
        // Earlier turns of a chat reopened from history, so the model keeps the context.
        let history = messages.compactMap { m -> Message? in
            guard !m.text.isEmpty || m.image != nil else { return nil }
            if m.role == .assistant { return Message(m.text, role: .model) }
            let photoNote = m.image != nil ? "(I shared a photo here.) " : ""
            return Message(photoNote + m.text, role: .user)
        }
        messages.append(ChatMessage(role: .user, text: question, image: image))
        messages.append(ChatMessage(role: .assistant, text: ""))
        let index = messages.count - 1
        isAnswering = true
        onSave?(self)
        defer {
            isAnswering = false
            onSave?(self)
        }
        do {
            if conversation == nil { conversation = try await model.makeConversation(history: history) }
            let prompt = question.isEmpty ? "What do you see? Should I be worried?" : question
            // Batch tokens so the chat redraws a few times a second, not on every token.
            var pending = ""
            var lastFlush = Date.distantPast
            for try await piece in model.stream(question: prompt, image: image, in: conversation!) {
                pending += piece
                if Date().timeIntervalSince(lastFlush) > 0.1 {
                    messages[index].text += pending
                    pending = ""
                    lastFlush = Date()
                }
            }
            if !pending.isEmpty { messages[index].text += pending }
        } catch {
            messages[index].text = "Sorry, I couldn't answer that: \(error.localizedDescription)"
        }
    }
}

/// Keeps this run's checks in memory. Chats are saved on the phone by HistoryStore.
@MainActor
final class ChatStore: ObservableObject {
    @Published private(set) var sessions: [ChatSession] = []

    init() {
        sessions = HistoryStore.loadAll()
        sessions.forEach(attach)
    }

    func newSession(title: String) -> ChatSession {
        let s = ChatSession(title: title)
        attach(s)
        sessions.insert(s, at: 0)
        return s
    }

    func delete(_ session: ChatSession) {
        sessions.removeAll { $0.id == session.id }
        HistoryStore.delete(session.id)
    }

    func deleteAll() {
        sessions.removeAll()
        HistoryStore.deleteAll()
    }

    /// Chats with at least one message, for the Recent list.
    var savedSessions: [ChatSession] { sessions.filter { !$0.messages.isEmpty } }

    private func attach(_ s: ChatSession) {
        s.onSave = { session in
            // Skip a chat the person just deleted.
            guard self.sessions.contains(where: { $0.id == session.id }) else { return }
            HistoryStore.save(session)
        }
    }

    func session(_ id: ChatSession.ID) -> ChatSession? { sessions.first { $0.id == id } }

    static func title(for question: String, hasPhoto: Bool) -> String {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return hasPhoto ? "Photo check" : "New chat" }
        return q.count > 40 ? String(q.prefix(40)) + "…" : q
    }
}
