import SwiftUI
import LiteRTLM

struct ChatMessage: Identifiable {
    enum Role { case user, assistant }
    let id = UUID()
    let role: Role
    var text: String
    var image: UIImage?
}

/// One check: a photo or question plus its follow-ups, backed by one model conversation.
@MainActor
final class ChatSession: ObservableObject, Identifiable {
    let id = UUID()
    let created = Date()
    @Published var title: String
    @Published var messages: [ChatMessage] = []
    @Published var isAnswering = false
    private var conversation: Conversation?

    init(title: String) { self.title = title }

    var thumbnail: UIImage? { messages.first(where: { $0.image != nil })?.image }
    var questionCount: Int { messages.filter { $0.role == .user }.count }
    var lastAnswer: String? { messages.last(where: { $0.role == .assistant })?.text }
    var latestImage: UIImage? { messages.last(where: { $0.image != nil })?.image }

    /// Sends a question (and optional photo) and streams the answer into the chat.
    func send(_ text: String, image: UIImage?, model: ModelService) async {
        let question = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !question.isEmpty || image != nil else { return }
        messages.append(ChatMessage(role: .user, text: question, image: image))
        messages.append(ChatMessage(role: .assistant, text: ""))
        let index = messages.count - 1
        isAnswering = true
        defer { isAnswering = false }
        do {
            if conversation == nil { conversation = try await model.makeConversation() }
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

/// Keeps this run's checks in memory. Saving history to disk comes later.
@MainActor
final class ChatStore: ObservableObject {
    @Published private(set) var sessions: [ChatSession] = []

    func newSession(title: String) -> ChatSession {
        let s = ChatSession(title: title)
        sessions.insert(s, at: 0)
        return s
    }

    func session(_ id: ChatSession.ID) -> ChatSession? { sessions.first { $0.id == id } }

    static func title(for question: String, hasPhoto: Bool) -> String {
        let q = question.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return hasPhoto ? "Photo check" : "New chat" }
        return q.count > 40 ? String(q.prefix(40)) + "…" : q
    }
}
