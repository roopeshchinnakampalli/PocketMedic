import AVFoundation
import Speech

/// Listens to the microphone and turns speech into text on the device.
@MainActor
final class SpeechService: ObservableObject {
    @Published var transcript = ""
    @Published var levels: [CGFloat] = Array(repeating: 0.1, count: 9)
    @Published var isListening = false
    @Published var problem: String?

    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))
    private let audioEngine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    func start() async {
        transcript = ""
        problem = nil
        let speechOK = await Self.requestSpeechAuthorization()
        let micOK = await AVAudioApplication.requestRecordPermission()
        guard speechOK, micOK else { problem = "Allow microphone and speech recognition in Settings to talk to PocketMedic."; return }
        guard let recognizer, recognizer.isAvailable else { problem = "Speech recognition isn't available right now."; return }

        do {
            let audio = AVAudioSession.sharedInstance()
            try audio.setCategory(.playAndRecord, mode: .measurement, options: [.duckOthers, .defaultToSpeaker])
            try audio.setActive(true, options: .notifyOthersOnDeactivation)

            let request = SFSpeechAudioBufferRecognitionRequest()
            request.shouldReportPartialResults = true
            if recognizer.supportsOnDeviceRecognition { request.requiresOnDeviceRecognition = true }
            self.request = request

            let input = audioEngine.inputNode
            let format = input.outputFormat(forBus: 0)
            input.removeTap(onBus: 0)
            input.installTap(onBus: 0, bufferSize: 1024, format: format,
                             block: Self.makeTap(request: request) { [weak self] level in
                Task { @MainActor in self?.push(level) }
            })
            audioEngine.prepare()
            try audioEngine.start()
            isListening = true

            task = recognizer.recognitionTask(with: request, resultHandler: Self.makeResultHandler { [weak self] text, done in
                Task { @MainActor in
                    if let text { self?.transcript = text }
                    if done { self?.finishAudio() }
                }
            })
        } catch {
            problem = "Couldn't start the microphone: \(error.localizedDescription)"
            finishAudio()
        }
    }

    /// Stops listening and returns what was heard.
    func stop() -> String {
        request?.endAudio()
        finishAudio()
        return transcript
    }

    private func finishAudio() {
        if audioEngine.isRunning { audioEngine.stop() }
        audioEngine.inputNode.removeTap(onBus: 0)
        task?.cancel()
        task = nil
        request = nil
        isListening = false
        levels = Array(repeating: 0.1, count: levels.count)
    }

    private func push(_ level: CGFloat) {
        levels.removeFirst()
        levels.append(level)
    }

    // These run on audio and speech threads, so they are built outside the main actor.
    nonisolated private static func requestSpeechAuthorization() async -> Bool {
        await withCheckedContinuation { c in
            SFSpeechRecognizer.requestAuthorization { c.resume(returning: $0 == .authorized) }
        }
    }

    nonisolated private static func makeTap(request: SFSpeechAudioBufferRecognitionRequest,
                                            onLevel: @escaping @Sendable (CGFloat) -> Void) -> AVAudioNodeTapBlock {
        { buffer, _ in
            request.append(buffer)
            onLevel(rms(buffer))
        }
    }

    nonisolated private static func makeResultHandler(_ handle: @escaping @Sendable (String?, Bool) -> Void)
        -> (SFSpeechRecognitionResult?, Error?) -> Void {
        { result, error in
            handle(result?.bestTranscription.formattedString, error != nil || (result?.isFinal ?? false))
        }
    }

    nonisolated private static func rms(_ buffer: AVAudioPCMBuffer) -> CGFloat {
        guard let data = buffer.floatChannelData?[0] else { return 0.1 }
        let n = Int(buffer.frameLength)
        guard n > 0 else { return 0.1 }
        var sum: Float = 0
        for i in 0..<n { sum += data[i] * data[i] }
        let rms = sqrt(sum / Float(n))
        return CGFloat(min(1, max(0.08, rms * 12)))
    }
}
