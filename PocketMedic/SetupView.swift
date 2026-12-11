import SwiftUI
import UniformTypeIdentifiers

/// First launch: get the MedGemma 2 file onto the phone and load it.
struct SetupView: View {
    @EnvironmentObject var model: ModelService
    @State private var showImporter = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Image(systemName: "arrow.down.to.line")
                    .font(.system(size: 28, weight: .semibold)).foregroundStyle(.white)
                    .frame(width: 64, height: 64)
                    .background(Theme.teal, in: RoundedRectangle(cornerRadius: 20))
                Text(title).font(.system(size: 28, weight: .bold))
                Text("PocketMedic runs entirely on your iPhone. Once the health model is on your phone, your photos and questions never leave it, even without signal.")
                    .font(.system(size: 16)).foregroundStyle(Theme.muted)

                statusCard

                Text(Theme.disclaimer).font(.caption).foregroundStyle(Theme.muted)
                    .frame(maxWidth: .infinity).multilineTextAlignment(.center)
            }
            .padding(24).padding(.top, 40)
            .frame(maxWidth: 560)
            .frame(maxWidth: .infinity)
        }
        .background(Theme.ground)
        .foregroundStyle(Theme.ink)
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.data]) { result in
            if case .success(let url) = result {
                model.importModel(from: url)
                Task { await model.loadIfNeeded() }
            }
        }
    }

    private var title: String {
        switch model.state {
        case .loading: return "Getting the health model ready"
        case .failed: return "The health model didn't load"
        default: return "Download the health model once"
        }
    }

    @ViewBuilder private var statusCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            switch model.state {
            case .loading:
                HStack { ProgressView(); Text("Loading MedGemma 2…").font(.system(size: 15, weight: .semibold)) }
                Text("This takes a little while the first time.").font(.system(size: 13)).foregroundStyle(Theme.muted)
            case .failed(let message):
                Text(message).font(.system(size: 14)).foregroundStyle(Theme.warnText)
                Button("Try again") { model.refreshModelPresence(); Task { await model.loadIfNeeded() } }
                    .buttonStyle(.borderedProminent).foregroundStyle(.white)
                Button("Download the model again") {
                    try? FileManager.default.removeItem(at: model.modelURL)
                    model.refreshModelPresence()
                }
                .font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.tealDark)
            default:
                DownloadCard(downloader: model.downloader, pickFromFiles: { showImporter = true })
            }
        }
        .padding(18)
        .background(.white, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(Theme.line))
    }
}

/// One-tap download with progress, shown the first time the app opens.
private struct DownloadCard: View {
    @EnvironmentObject var model: ModelService
    @ObservedObject var downloader: ModelDownloader
    let pickFromFiles: () -> Void
    @AppStorage("acceptedModelTerms") private var acceptedTerms = false

    private func gb(_ bytes: Int64) -> String { String(format: "%.1f GB", Double(bytes) / 1_000_000_000) }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("MedGemma 2 · about 4.7 GB").font(.system(size: 15, weight: .semibold))
            switch downloader.phase {
            case .downloading, .finishing:
                ProgressView(value: downloader.fraction).tint(Theme.teal)
                HStack {
                    Text(downloader.phase == .finishing ? "Finishing…" : "\(gb(downloader.receivedBytes)) of \(gb(downloader.totalBytes))")
                    Spacer()
                    Text("\(Int(downloader.fraction * 100))%").monospacedDigit()
                }
                .font(.system(size: 14, weight: .semibold))
                Text("You can use other apps while this downloads. It carries on in the background.")
                    .font(.system(size: 13)).foregroundStyle(Theme.muted)
                if downloader.phase == .downloading {
                    Button("Pause") { downloader.cancel() }
                        .font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.tealDark)
                }
            case .idle, .failed:
                if case .failed(let message) = downloader.phase {
                    Text(message).font(.system(size: 14)).foregroundStyle(Theme.warnText)
                }
                Text("It downloads once, then PocketMedic works fully offline. Wi-Fi is best.")
                    .font(.system(size: 14)).foregroundStyle(Theme.muted)
                Toggle(isOn: $acceptedTerms) {
                    Text("I agree to the [Health AI Developer Foundations terms](\(ModelDownloader.termsURL.absoluteString)) that cover MedGemma.")
                        .font(.system(size: 14)).tint(Theme.tealDark)
                }
                .toggleStyle(CheckboxStyle())
                Button { downloader.start() } label: {
                    Text(downloader.canResume ? "Resume download" : "Download MedGemma 2").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent).controlSize(.large)
                .foregroundStyle(acceptedTerms ? Color.white : Theme.muted)
                .disabled(!acceptedTerms)
                Button("Already have the file? Pick it from Files", action: pickFromFiles)
                    .font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.tealDark)
                    .frame(maxWidth: .infinity)
            }
        }
    }
}

private struct CheckboxStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        // Only the box toggles, so the link in the label still opens.
        HStack(alignment: .center, spacing: 4) {
            Button { configuration.isOn.toggle() } label: {
                Image(systemName: configuration.isOn ? "checkmark.square.fill" : "square")
                    .font(.system(size: 22)).foregroundStyle(Theme.teal)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(configuration.isOn ? "Agreed to terms" : "Agree to terms")
            configuration.label.multilineTextAlignment(.leading)
        }
    }
}
