import UIKit

/// Saves chats and their photos inside the app's own sandbox, in Application Support/History.
/// The folder is excluded from iCloud and device backups, and iOS deletes it when the app is uninstalled.
enum HistoryStore {
    private struct StoredMessage: Codable {
        let id: UUID
        let role: String
        let text: String
        let hasImage: Bool
    }

    private struct StoredSession: Codable {
        let id: UUID
        let created: Date
        let title: String
        let messages: [StoredMessage]
    }

    private static let fm = FileManager.default

    static var root: URL {
        let base = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        var dir = base.appendingPathComponent("History", isDirectory: true)
        if !fm.fileExists(atPath: dir.path) {
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)
        return dir
    }

    private static func folder(for id: UUID) -> URL {
        root.appendingPathComponent(id.uuidString, isDirectory: true)
    }

    /// Writes one chat. Photos are written once and kept as small JPEGs.
    @MainActor
    static func save(_ session: ChatSession) {
        guard !session.messages.isEmpty else { return }
        let dir = folder(for: session.id)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        for m in session.messages {
            guard let img = m.image else { continue }
            let url = dir.appendingPathComponent("\(m.id.uuidString).jpg")
            if !fm.fileExists(atPath: url.path), let data = downscaled(img).jpegData(compressionQuality: 0.8) {
                try? data.write(to: url, options: [.atomic, .completeFileProtectionUnlessOpen])
            }
        }
        let stored = StoredSession(
            id: session.id, created: session.created, title: session.title,
            messages: session.messages.map {
                StoredMessage(id: $0.id, role: $0.role == .user ? "user" : "assistant", text: $0.text, hasImage: $0.image != nil)
            })
        if let data = try? JSONEncoder().encode(stored) {
            try? data.write(to: dir.appendingPathComponent("chat.json"), options: [.atomic, .completeFileProtectionUnlessOpen])
        }
    }

    /// Reads every saved chat, newest first.
    @MainActor
    static func loadAll() -> [ChatSession] {
        let dirs = (try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)) ?? []
        let sessions: [ChatSession] = dirs.compactMap { dir in
            guard let data = try? Data(contentsOf: dir.appendingPathComponent("chat.json")),
                  let stored = try? JSONDecoder().decode(StoredSession.self, from: data) else { return nil }
            let messages = stored.messages.map { m -> ChatMessage in
                let image = m.hasImage ? UIImage(contentsOfFile: dir.appendingPathComponent("\(m.id.uuidString).jpg").path) : nil
                return ChatMessage(id: m.id, role: m.role == "user" ? .user : .assistant, text: m.text, image: image)
            }
            return ChatSession(id: stored.id, created: stored.created, title: stored.title, messages: messages)
        }
        return sessions.sorted { $0.created > $1.created }
    }

    static func delete(_ id: UUID) {
        try? fm.removeItem(at: folder(for: id))
    }

    static func deleteAll() {
        try? fm.removeItem(at: root)
    }

    private static func downscaled(_ image: UIImage, maxSide: CGFloat = 1280) -> UIImage {
        let side = max(image.size.width, image.size.height)
        guard side > maxSide else { return image }
        let scale = maxSide / side
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
    }
}
