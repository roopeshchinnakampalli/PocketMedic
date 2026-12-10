import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Step 1 test screen: load the model, ask about one photo, and show the numbers.
struct SpikeView: View {
    @EnvironmentObject var model: ModelService
    @State private var question = "What do you see, and should I see a doctor?"
    @State private var image: UIImage?
    @State private var photoItem: PhotosPickerItem?
    @State private var showCamera = false
    @State private var showImporter = false

    private let teal = Color(red: 0.06, green: 0.43, blue: 0.40)

    var body: some View {
        NavigationStack {
            Form {
                modelSection
                if model.state == .loaded { askSection }
                statsSection
                if !model.log.isEmpty {
                    Section("Log") {
                        ForEach(model.log, id: \.self) { Text($0).font(.caption.monospaced()) }
                    }
                }
            }
            .navigationTitle("PocketMedic test")
            .tint(teal)
            .sheet(isPresented: $showCamera) { CameraPicker(image: $image).ignoresSafeArea() }
            .fileImporter(isPresented: $showImporter, allowedContentTypes: [.data]) { result in
                if case .success(let url) = result { model.importModel(from: url) }
            }
            .onChange(of: photoItem) { _, item in
                Task {
                    if let data = try? await item?.loadTransferable(type: Data.self) {
                        image = UIImage(data: data)
                    }
                }
            }
        }
    }

    @ViewBuilder private var modelSection: some View {
        Section("Model") {
            switch model.state {
            case .noModel:
                Text("Model file not found. Copy **\(ModelService.modelFileName)** into PocketMedic using Finder (iPhone > Files), or pick it from the Files app.")
                Button("Pick model from Files") { showImporter = true }
                Button("Check again") { model.refreshModelPresence() }
            case .ready:
                Toggle("Use GPU (Metal)", isOn: $model.useGPU)
                Picker("Context size", selection: $model.maxTokens) {
                    Text("2,048").tag(2048)
                    Text("4,096").tag(4096)
                    Text("8,192").tag(8192)
                }
                Button("Load MedGemma 2") { Task { await model.load() } }
            case .loading:
                HStack { ProgressView(); Text("Loading model…") }
            case .loaded:
                Label("Model loaded", systemImage: "checkmark.circle.fill").foregroundStyle(teal)
                Button("Unload", role: .destructive) { model.unload() }
            case .failed(let msg):
                Text(msg).foregroundStyle(.red)
                Button("Try again") { model.refreshModelPresence() }
            }
        }
    }

    @ViewBuilder private var askSection: some View {
        Section("Ask about a photo") {
            if let image {
                Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 220)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            }
            HStack {
                Button { showCamera = true } label: { Label("Camera", systemImage: "camera") }
                    .buttonStyle(.bordered)
                PhotosPicker(selection: $photoItem, matching: .images) {
                    Label("Photos", systemImage: "photo")
                }.buttonStyle(.bordered)
                if image != nil {
                    Button("Clear") { image = nil }.buttonStyle(.borderless)
                }
            }
            TextField("Your question", text: $question, axis: .vertical)
            Button {
                Task { await model.ask(question, image: image) }
            } label: {
                if model.isGenerating { HStack { ProgressView(); Text("Thinking…") } } else { Text("Ask") }
            }
            .disabled(model.isGenerating || question.isEmpty)
            if !model.answer.isEmpty {
                Text(model.answer).textSelection(.enabled)
            }
        }
    }

    private var statsSection: some View {
        Section("Measurements") {
            stat("Memory now", String(format: "%.0f MB", model.currentMB))
            stat("Peak memory", String(format: "%.0f MB", model.peakMB))
            stat("Headroom before iOS kills the app", String(format: "%.0f MB", model.headroomMB))
            stat("Load time", model.loadSeconds.map { String(format: "%.1f s", $0) } ?? "–")
            stat("Time to first words", model.firstTokenSeconds.map { String(format: "%.1f s", $0) } ?? "–")
            stat("Speed (approx. tokens/s)", model.chunksPerSecond.map { String(format: "%.1f", $0) } ?? "–")
        }
    }

    private func stat(_ label: String, _ value: String) -> some View {
        HStack { Text(label); Spacer(); Text(value).monospacedDigit().foregroundStyle(.secondary) }
    }
}
