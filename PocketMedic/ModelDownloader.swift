import Foundation

/// Downloads MedGemma 2 the first time the app opens. Uses a background session so the
/// download keeps going if the person switches apps, and resumes after a dropped connection.
@MainActor
final class ModelDownloader: NSObject, ObservableObject {
    /// Where testers get the model. A public copy shared under the HAI-DEF terms, so no login is needed.
    static let sourceURL = URL(string: "https://huggingface.co/roopeshc/pocketmedic-medgemma-2-e4b/resolve/main/medgemma-2-e4b-it.litertlm")!
    static let termsURL = URL(string: "https://developers.google.com/health-ai-developer-foundations/terms")!
    static let expectedBytes: Int64 = 4_692_606_976
    static let sessionID = "com.roopeshc.pocketmedic.model-download"

    enum Phase: Equatable { case idle, downloading, finishing, failed(String) }

    @Published var phase: Phase = .idle
    @Published var receivedBytes: Int64 = 0
    @Published var totalBytes: Int64 = ModelDownloader.expectedBytes
    /// True when a stopped download can carry on from where it left off.
    @Published private(set) var canResume = false

    private var session: URLSession!
    private var task: URLSessionDownloadTask?
    private var resumeData: Data? { didSet { canResume = resumeData != nil } }
    private let destination: URL
    private let onFinished: () -> Void

    var fraction: Double { totalBytes > 0 ? Double(receivedBytes) / Double(totalBytes) : 0 }

    init(destination: URL, onFinished: @escaping () -> Void) {
        self.destination = destination
        self.onFinished = onFinished
        super.init()
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionID)
        config.isDiscretionary = false
        config.sessionSendsLaunchEvents = true
        session = URLSession(configuration: config, delegate: self, delegateQueue: .main)
        // Pick up a download that was already running when the app was last closed.
        session.getAllTasks { tasks in
            Task { @MainActor in
                if let running = tasks.compactMap({ $0 as? URLSessionDownloadTask }).first(where: { $0.state == .running }) {
                    self.task = running
                    self.phase = .downloading
                }
            }
        }
    }

    /// Free space check: the model needs about 4.7 GB plus room to unpack.
    static var hasEnoughSpace: Bool {
        let home = URL(fileURLWithPath: NSHomeDirectory())
        let free = (try? home.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]))?
            .volumeAvailableCapacityForImportantUsage ?? 0
        return free > expectedBytes + 1_000_000_000
    }

    func start() {
        guard Self.hasEnoughSpace else {
            phase = .failed("Your iPhone needs about 6 GB free. Free up some space, then try again.")
            return
        }
        if let data = resumeData {
            task = session.downloadTask(withResumeData: data)
            resumeData = nil
        } else {
            task = session.downloadTask(with: Self.sourceURL)
        }
        phase = .downloading
        task?.resume()
    }

    func cancel() {
        task?.cancel(byProducingResumeData: { data in
            Task { @MainActor in self.resumeData = data }
        })
        task = nil
        phase = .idle
    }
}

extension ModelDownloader: URLSessionDownloadDelegate {
    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                                totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        Task { @MainActor in
            self.receivedBytes = totalBytesWritten
            if totalBytesExpectedToWrite > 0 { self.totalBytes = totalBytesExpectedToWrite }
        }
    }

    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        // The temporary file is deleted when this returns, so move it now.
        let status = (downloadTask.response as? HTTPURLResponse)?.statusCode ?? 0
        let fm = FileManager.default
        var error: String?
        if status != 200 {
            error = status == 401 || status == 403 || status == 404
                ? "The model download isn't available right now (status \(status)). Try again later."
                : "The download server answered with status \(status). Try again later."
        } else {
            let dest = MainActor.assumeIsolated { self.destination }
            do {
                if fm.fileExists(atPath: dest.path) { try fm.removeItem(at: dest) }
                try fm.moveItem(at: location, to: dest)
            } catch let e {
                error = "Couldn't save the model: \(e.localizedDescription)"
            }
        }
        MainActor.assumeIsolated {
            if let error { self.receivedBytes = 0; self.phase = .failed(error) } else { self.phase = .finishing; self.onFinished() }
        }
    }

    nonisolated func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error = error as NSError? else { return }
        let data = error.userInfo[NSURLSessionDownloadTaskResumeData] as? Data
        Task { @MainActor in
            if error.code == NSURLErrorCancelled, self.phase == .idle { return }
            self.resumeData = data
            self.phase = .failed(data != nil
                ? "The download stopped (\(error.localizedDescription)). Tap Resume to carry on where it left off."
                : "The download failed: \(error.localizedDescription)")
        }
    }
}
