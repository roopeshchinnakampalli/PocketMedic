import SwiftUI
import AVFoundation

/// Shared text-to-speech so answers can be read aloud anywhere.
@MainActor
final class Speaker: ObservableObject {
    static let shared = Speaker()
    private let synth = AVSpeechSynthesizer()
    func speak(_ text: String) {
        synth.stopSpeaking(at: .immediate)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        let plain = text.replacingOccurrences(of: "*", with: "").replacingOccurrences(of: "#", with: "")
        synth.speak(AVSpeechUtterance(string: plain))
    }
    func stop() { synth.stopSpeaking(at: .immediate) }
}

/// The answer and follow-up chat for one check.
struct ChatView: View {
    @EnvironmentObject var model: ModelService
    @EnvironmentObject var store: ChatStore
    @ObservedObject var session: ChatSession
    @State private var confirmDelete = false
    @Binding var path: [Route]
    @State private var draft = ""
    private static let bottomID = "chat-bottom"
    private let followUps = ["How serious is this?", "What should I do now?", "When should I see a doctor?"]

    var body: some View {
        VStack(spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if session.messages.isEmpty {
                            Text("Ask a health question. Answers are worked out on this phone and never leave it.")
                                .font(.system(size: 15)).foregroundStyle(Theme.muted).padding(.top, 20)
                        }
                        ForEach(session.messages) { message in
                            MessageView(message: message, isStreaming: session.isAnswering && message.id == session.messages.last?.id)
                                .id(message.id)
                        }
                        if !session.isAnswering, session.lastAnswer != nil {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(followUps, id: \.self) { f in
                                        Button(f) { send(f) }
                                            .font(.system(size: 13, weight: .medium))
                                            .foregroundStyle(Theme.tealDark)
                                            .padding(.horizontal, 12).padding(.vertical, 8)
                                            .background(Theme.tealTint, in: Capsule())
                                    }
                                }
                            }
                        }
                    }
                    .padding(16)
                    .frame(maxWidth: 760)
                    .frame(maxWidth: .infinity)
                    Color.clear.frame(height: 1).id(Self.bottomID)
                }
                .defaultScrollAnchor(.bottom)
                .onChange(of: session.messages.last?.text) { _, _ in
                    // Follow the answer without animating each step, which made the chat jump.
                    var t = Transaction()
                    t.disablesAnimations = true
                    withTransaction(t) { proxy.scrollTo(Self.bottomID, anchor: .bottom) }
                }
                .onChange(of: session.messages.count) { _, _ in
                    withAnimation(.easeOut(duration: 0.2)) { proxy.scrollTo(Self.bottomID, anchor: .bottom) }
                }
            }
            inputBar
        }
        .background(Theme.ground)
        .foregroundStyle(Theme.ink)
        .navigationTitle(session.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 0) {
                    Text(session.title).font(.system(size: 16, weight: .bold)).lineLimit(1)
                    Text("Answered on this phone · Offline").font(.system(size: 11, weight: .semibold)).foregroundStyle(Theme.tealDark)
                }
            }
            if !session.messages.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { confirmDelete = true } label: { Image(systemName: "trash") }
                        .accessibilityLabel("Delete chat")
                        .disabled(session.isAnswering)
                }
            }
        }
        .confirmationDialog("Delete this chat and its photos?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete chat", role: .destructive) {
                store.delete(session)
                if !path.isEmpty { path.removeLast() }
            }
        }
    }

    private var inputBar: some View {
        HStack(spacing: 8) {
            Button { path.append(.camera) } label: {
                Image(systemName: "camera").frame(width: 44, height: 44).background(Color(hex: 0xF0F2EF), in: Circle())
            }
            .accessibilityLabel("Add photo")
            TextField("Ask a follow-up…", text: $draft, axis: .vertical)
                .lineLimit(1...4)
                .padding(.horizontal, 16).padding(.vertical, 11)
                .background(Theme.ground, in: RoundedRectangle(cornerRadius: 22))
                .overlay(RoundedRectangle(cornerRadius: 22).stroke(Theme.line))
                .submitLabel(.send)
                .onSubmit { send(draft) }
            if draft.isEmpty {
                Button { path.append(.voice(session.id)) } label: {
                    Image(systemName: "mic.fill").foregroundStyle(.white).frame(width: 44, height: 44).background(Theme.teal, in: Circle())
                }
                .accessibilityLabel("Talk")
            } else {
                Button { send(draft) } label: {
                    Image(systemName: "arrow.up").font(.system(size: 17, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 44, height: 44).background(Theme.teal, in: Circle())
                }
                .accessibilityLabel("Send")
                .disabled(session.isAnswering)
            }
        }
        .foregroundStyle(Theme.ink)
        .padding(.horizontal, 12).padding(.vertical, 10)
        .frame(maxWidth: 760)
        .frame(maxWidth: .infinity)
        .background(Color.white.ignoresSafeArea(edges: [.horizontal, .bottom]))
        .overlay(alignment: .top) { Divider() }
    }

    private func send(_ text: String) {
        guard !session.isAnswering, !text.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        if session.messages.isEmpty { session.title = ChatStore.title(for: text, hasPhoto: false) }
        draft = ""
        Task { await session.send(text, image: nil, model: model) }
    }
}

private struct MessageView: View {
    let message: ChatMessage
    let isStreaming: Bool
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        switch message.role {
        case .user:
            VStack(alignment: .trailing, spacing: 6) {
                if let img = message.image {
                    Image(uiImage: img).resizable().scaledToFill()
                        .frame(width: 170, height: 120).clipShape(RoundedRectangle(cornerRadius: 16))
                }
                if !message.text.isEmpty {
                    Text(message.text).font(.system(size: 15)).foregroundStyle(.white)
                        .padding(.horizontal, 14).padding(.vertical, 10)
                        .background(Theme.teal, in: UnevenRoundedRectangle(topLeadingRadius: 18, bottomLeadingRadius: 18, bottomTrailingRadius: 4, topTrailingRadius: 18))
                }
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
        case .assistant:
            VStack(alignment: .leading, spacing: 10) {
                if message.text.isEmpty {
                    HStack(spacing: 8) { ProgressView(); Text("Looking…").foregroundStyle(Theme.muted) }
                } else {
                    if Self.isUrgent(message.text) {
                        Label("This may need urgent care. If in doubt, call 911.", systemImage: "exclamationmark.triangle.fill")
                            .font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.warnText)
                            .padding(10).frame(maxWidth: .infinity, alignment: .leading)
                            .background(Theme.warnFill, in: RoundedRectangle(cornerRadius: 12))
                    }
                    Text(Self.markdown(message.text)).font(.system(size: 15)).foregroundStyle(Theme.ink)
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                if !isStreaming, !message.text.isEmpty {
                    HStack(spacing: 8) {
                        Button { Speaker.shared.speak(message.text) } label: {
                            Label("Listen", systemImage: "speaker.wave.2").font(.system(size: 13, weight: .semibold))
                                .padding(.horizontal, 12).frame(height: 36)
                                .overlay(Capsule().stroke(Theme.line))
                        }
                        .foregroundStyle(Theme.ink)
                        Text("Not a diagnosis").font(.system(size: 11)).foregroundStyle(Theme.muted)
                    }
                }
            }
            .padding(14)
            .background(.white, in: UnevenRoundedRectangle(topLeadingRadius: 18, bottomLeadingRadius: 4, bottomTrailingRadius: 18, topTrailingRadius: 18))
            .overlay(UnevenRoundedRectangle(topLeadingRadius: 18, bottomLeadingRadius: 4, bottomTrailingRadius: 18, topTrailingRadius: 18).stroke(Theme.line))
            .frame(maxWidth: sizeClass == .regular ? 560 : 340, alignment: .leading)
        }
    }

    static func markdown(_ s: String) -> AttributedString {
        (try? AttributedString(markdown: s, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace))) ?? AttributedString(s)
    }

    static func isUrgent(_ s: String) -> Bool {
        let t = s.lowercased()
        return ["call 911", "emergency services", "call emergency", "go to the emergency", "seek emergency"].contains { t.contains($0) }
    }
}
