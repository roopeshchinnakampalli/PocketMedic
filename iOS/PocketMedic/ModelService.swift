import Foundation
import LiteRTLM
import UIKit

/// Loads MedGemma 2 E4B with LiteRT-LM and records the numbers we need for step 1.
enum ModelError: LocalizedError {
    case notLoaded
    var errorDescription: String? { "The health model isn't loaded yet." }
}

@MainActor
final class ModelService: ObservableObject {
    static let modelFileName = "medgemma-2-e4b-it.litertlm"

    enum State: Equatable { case noModel, ready, loading, loaded, failed(String) }

    @Published var state: State = .noModel
    @Published var answer = ""
    @Published var isGenerating = false
    @Published var log: [String] = []

    // Measurements
    @Published var loadSeconds: Double?
    @Published var firstTokenSeconds: Double?
    @Published var chunksPerSecond: Double?
    @Published var currentMB: Double = 0
    @Published var peakMB: Double = 0
    @Published var headroomMB: Double = 0

    // Settings to try if memory is too tight
    @Published var maxTokens = 4096
    #if targetEnvironment(simulator)
    @Published var useGPU = false  // The simulator has no GPU path for LiteRT-LM.
    #else
    @Published var useGPU = true
    #endif

    /// First-launch download of the model, so testers don't need a Mac or a Hugging Face account.
    lazy var downloader = ModelDownloader(destination: modelURL) { [weak self] in
        guard let self else { return }
        self.refreshModelPresence()
        Task { await self.loadIfNeeded() }
    }

    private var engine: Engine?
    private var conversation: Conversation?
    private var timer: Timer?

    static let systemPrompt = """
    You are PocketMedic, a careful health information assistant running offline on a phone. \
    Describe what you see in plain language, give simple self-care steps, and always list warning signs \
    that mean the person should see a doctor. If anything suggests an emergency (heavy bleeding, chest pain, \
    trouble breathing, signs of stroke, severe burns), tell them to call emergency services now. \
    You do not diagnose. Keep answers short.
    """

    var modelURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent(Self.modelFileName)
    }

    init() {
        refreshModelPresence()
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.sampleMemory() }
        }
    }

    func refreshModelPresence() {
        if case .loaded = state { return }
        let exists = FileManager.default.fileExists(atPath: modelURL.path)
        if exists {
            // Keep the 4.7 GB model out of iCloud and computer backups; it can be downloaded again.
            var url = modelURL
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? url.setResourceValues(values)
        }
        state = exists ? .ready : .noModel
    }

    /// Copies a model picked in the Files app into the app's Documents folder.
    func importModel(from url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        do {
            if FileManager.default.fileExists(atPath: modelURL.path) {
                try FileManager.default.removeItem(at: modelURL)
            }
            try FileManager.default.copyItem(at: url, to: modelURL)
            note("Model copied into the app.")
            refreshModelPresence()
        } catch {
            state = .failed("Copy failed: \(error.localizedDescription)")
        }
    }

    func load() async {
        state = .loading
        peakMB = 0
        let start = Date()
        note("Loading with \(useGPU ? "GPU" : "CPU"), context \(maxTokens) tokens…")
        do {
            let config = try EngineConfig(
                modelPath: modelURL.path,
                backend: useGPU ? .gpu : .cpu(),
                visionBackend: useGPU ? .gpu : .cpu(),
                maxNumTokens: maxTokens,
                cacheDir: NSTemporaryDirectory()
            )
            let engine = Engine(engineConfig: config)
            try await engine.initialize()
            let sampler = try SamplerConfig(topK: 40, topP: 0.95, temperature: 0.3)
            let conv = try await engine.createConversation(with: ConversationConfig(
                systemMessage: Message(Self.systemPrompt),
                samplerConfig: sampler
            ))
            self.engine = engine
            self.conversation = conv
            loadSeconds = Date().timeIntervalSince(start)
            state = .loaded
            note(String(format: "Loaded in %.1f s. Memory %.0f MB, headroom %.0f MB.", loadSeconds!, currentMB, headroomMB))
        } catch {
            state = .failed("Load failed: \(error)")
            note("Load failed: \(error)")
        }
    }

    /// Loads the model if it is on the phone and not loaded yet.
    func loadIfNeeded() async {
        refreshModelPresence()
        if state == .ready { await load() }
    }

    /// Starts a fresh conversation for a new check, with the safety instructions.
    func makeConversation(history: [Message] = []) async throws -> Conversation {
        if engine == nil { await loadIfNeeded() }
        guard let engine else { throw ModelError.notLoaded }
        let sampler = try SamplerConfig(topK: 40, topP: 0.95, temperature: 0.3)
        return try await engine.createConversation(with: ConversationConfig(
            systemMessage: Message(Self.systemPrompt),
            initialMessages: history,
            samplerConfig: sampler
        ))
    }

    /// Streams the answer to one question, with an optional photo, as pieces of text.
    func stream(question: String, image: UIImage?, in conversation: Conversation) -> AsyncThrowingStream<String, Error> {
        AsyncThrowingStream { continuation in
            let task = Task { @MainActor in
                var contents: [Content] = []
                if let image, let path = Self.saveForModel(image) {
                    contents.append(Content.imageFile(path))
                }
                contents.append(Content.text(question))
                do {
                    for try await chunk in conversation.sendMessageStream(Message(contents: contents)) {
                        continuation.yield(chunk.toString)
                    }
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    func unload() {
        conversation = nil
        engine = nil
        loadSeconds = nil
        refreshModelPresence()
        note("Model unloaded.")
    }

    func ask(_ question: String, image: UIImage?) async {
        guard let conversation else { return }
        answer = ""
        firstTokenSeconds = nil
        chunksPerSecond = nil
        isGenerating = true
        defer { isGenerating = false }

        var contents: [Content] = []
        if let image, let path = Self.saveForModel(image) {
            contents.append(Content.imageFile(path))
        }
        contents.append(Content.text(question))

        let start = Date()
        var firstAt: Date?
        var chunks = 0
        do {
            for try await chunk in conversation.sendMessageStream(Message(contents: contents)) {
                if firstAt == nil {
                    firstAt = Date()
                    firstTokenSeconds = firstAt!.timeIntervalSince(start)
                }
                chunks += 1
                answer += chunk.toString
            }
            if let firstAt {
                let genTime = Date().timeIntervalSince(firstAt)
                chunksPerSecond = genTime > 0 ? Double(chunks) / genTime : nil
            }
            note(String(format: "Answered. First words after %.1f s, about %.1f tokens/s, peak memory %.0f MB.",
                        firstTokenSeconds ?? 0, chunksPerSecond ?? 0, peakMB))
        } catch {
            answer += "\n\n[Error: \(error)]"
            note("Generation failed: \(error)")
        }
    }

    /// Shrinks the photo so the longest side is 1024 px and writes it as JPEG for the model.
    static func saveForModel(_ image: UIImage) -> String? {
        let maxSide: CGFloat = 1024
        let scale = min(1, maxSide / max(image.size.width, image.size.height))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let resized = UIGraphicsImageRenderer(size: size).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
        guard let data = resized.jpegData(compressionQuality: 0.85) else { return nil }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("question-\(UUID().uuidString).jpg")
        do { try data.write(to: url); return url.path } catch { return nil }
    }

    private func sampleMemory() {
        currentMB = MemoryMonitor.footprintMB()
        headroomMB = MemoryMonitor.availableMB()
        peakMB = max(peakMB, currentMB)
    }

    private func note(_ s: String) {
        let t = DateFormatter.localizedString(from: Date(), dateStyle: .none, timeStyle: .medium)
        log.insert("\(t)  \(s)", at: 0)
    }
}
