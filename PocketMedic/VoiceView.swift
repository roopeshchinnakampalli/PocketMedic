import SwiftUI

/// Hands-free mode: speak a question, hear the answer.
struct VoiceView: View {
    @EnvironmentObject var model: ModelService
    @EnvironmentObject var store: ChatStore
    let session: ChatSession?
    @Binding var path: [Route]
    @StateObject private var speech = SpeechService()
    @State private var phase: Phase = .listening
    @State private var activeSession: ChatSession?

    enum Phase { case listening, thinking, speaking }

    var body: some View {
        VStack(spacing: 24) {
            HStack {
                Button { Speaker.shared.stop(); _ = speech.stop(); path.removeLast() } label: {
                    Image(systemName: "chevron.left").font(.system(size: 18, weight: .semibold))
                        .frame(width: 44, height: 44).background(Color.white.opacity(0.1), in: Circle())
                }
                .accessibilityLabel("Back")
                Spacer()
                Text("Voice · Offline").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.voiceMuted)
                Spacer()
                Color.clear.frame(width: 44, height: 44)
            }

            Text(phaseLabel).font(.system(size: 14, weight: .semibold)).tracking(1)
                .foregroundStyle(Theme.voiceMuted).padding(.top, 40)

            Text(mainText)
                .font(.system(size: 24, weight: .semibold))
                .multilineTextAlignment(.center)
                .frame(maxWidth: 320)
                .animation(.default, value: mainText)

            HStack(alignment: .center, spacing: 6) {
                ForEach(Array(speech.levels.enumerated()), id: \.offset) { _, level in
                    Capsule().fill(Theme.voiceAccent).frame(width: 6, height: max(14, level * 90))
                }
            }
            .frame(height: 90)
            .animation(.easeOut(duration: 0.1), value: speech.levels)
            .accessibilityHidden(true)

            if let problem = speech.problem {
                Text(problem).font(.system(size: 14)).foregroundStyle(Theme.voiceMuted).multilineTextAlignment(.center)
            } else if session?.latestImage != nil {
                Text("Using your photo from this check for context").font(.system(size: 14)).foregroundStyle(Theme.voiceMuted)
            }

            Spacer()

            VStack(spacing: 14) {
                Button(action: mainAction) {
                    Image(systemName: phase == .listening ? "stop.fill" : (phase == .speaking ? "mic.fill" : "hourglass"))
                        .font(.system(size: 30))
                        .foregroundStyle(Theme.voiceGround)
                        .frame(width: 88, height: 88).background(.white, in: Circle())
                }
                .disabled(phase == .thinking)
                .accessibilityLabel(phase == .listening ? "Stop and ask" : "Ask another question")
                Text(hint).font(.system(size: 14)).foregroundStyle(Theme.voiceMuted)
                if let s = activeSession, phase == .speaking {
                    Button("Open as chat") { Speaker.shared.stop(); path.removeLast(); path.append(.chat(s.id)) }
                        .font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.voiceAccent)
                }
            }
        }
        .padding(.horizontal, 20).padding(.bottom, 30)
        .foregroundStyle(.white)
        .background(Theme.voiceGround.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .task { activeSession = session; await speech.start() }
        .onDisappear { _ = speech.stop() }
    }

    private var phaseLabel: String {
        switch phase { case .listening: "LISTENING"; case .thinking: "THINKING"; case .speaking: "ANSWER" }
    }

    private var mainText: String {
        switch phase {
        case .listening: return speech.transcript.isEmpty ? "Ask your question…" : "\u{201C}\(speech.transcript)\u{201D}"
        case .thinking: return "\u{201C}\(speech.transcript)\u{201D}"
        case .speaking: return String((activeSession?.lastAnswer ?? "").prefix(220))
        }
    }

    private var hint: String {
        switch phase {
        case .listening: "Tap to stop. The answer is read aloud."
        case .thinking: "Working it out on your phone…"
        case .speaking: "Tap to ask another question."
        }
    }

    private func mainAction() {
        switch phase {
        case .listening:
            let heard = speech.stop()
            guard !heard.isEmpty else { Task { await speech.start() }; return }
            phase = .thinking
            let s = activeSession ?? store.newSession(title: ChatStore.title(for: heard, hasPhoto: false))
            activeSession = s
            Task {
                await s.send(heard, image: nil, model: model)
                phase = .speaking
                if let answer = s.lastAnswer { Speaker.shared.speak(answer) }
            }
        case .speaking:
            Speaker.shared.stop()
            phase = .listening
            Task { await speech.start() }
        case .thinking:
            break
        }
    }
}
