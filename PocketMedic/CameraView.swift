import SwiftUI
import PhotosUI

/// Point the camera at a wound or symptom, optionally type a question, and take the photo.
struct CameraView: View {
    @EnvironmentObject var model: ModelService
    @EnvironmentObject var store: ChatStore
    @Binding var path: [Route]
    @StateObject private var camera = CameraController()
    @State private var question = ""
    @State private var photoItem: PhotosPickerItem?
    @State private var capturing = false
    private let suggestions = ["Is this infected?", "How serious is this?", "How do I clean it?"]

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if camera.isAvailable {
                CameraPreview(session: camera.session).ignoresSafeArea()
            } else {
                Text("Camera not available. Choose a photo instead.")
                    .foregroundStyle(.white.opacity(0.8)).padding()
            }
            RoundedRectangle(cornerRadius: 28)
                .stroke(Color.white.opacity(0.75), style: StrokeStyle(lineWidth: 2, dash: [8, 6]))
                .frame(width: 280, height: 280)
                .offset(y: -90)
                .allowsHitTesting(false)

            VStack {
                HStack {
                    circleButton("chevron.left", "Back") { path.removeLast() }
                    Spacer()
                    Text("Fill the frame · Use good light")
                        .font(.system(size: 13, weight: .semibold))
                        .padding(.horizontal, 12).padding(.vertical, 8)
                        .background(.black.opacity(0.45), in: Capsule())
                    Spacer()
                    circleButton(camera.flashOn ? "bolt.fill" : "bolt.slash", "Flash") { camera.flashOn.toggle() }
                }
                .padding(.horizontal, 16)
                Spacer()
                controls
            }
            .foregroundStyle(.white)
        }
        .toolbar(.hidden, for: .navigationBar)
        .onAppear { camera.start() }
        .onDisappear { camera.stop() }
        .onChange(of: photoItem) { _, item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self), let img = UIImage(data: data) {
                    ask(with: img)
                }
            }
        }
    }

    private var controls: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Your question (optional)").font(.system(size: 13, weight: .semibold)).foregroundStyle(.white.opacity(0.75))
            TextField("", text: $question, prompt: Text("e.g. Is this cut infected?").foregroundStyle(.white.opacity(0.5)))
                .font(.system(size: 15, weight: .medium))
                .padding(.horizontal, 14).frame(height: 48)
                .background(Color.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 14))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(suggestions, id: \.self) { s in
                        Button(s) { question = s }
                            .font(.system(size: 13))
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .overlay(Capsule().stroke(Color.white.opacity(0.3)))
                    }
                }
            }
            HStack {
                PhotosPicker(selection: $photoItem, matching: .images) {
                    Image(systemName: "photo.on.rectangle").font(.system(size: 20))
                        .frame(width: 48, height: 48)
                        .background(Color.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
                }
                .accessibilityLabel("Choose from photos")
                Spacer()
                Button {
                    capturing = true
                    camera.capture { img in
                        capturing = false
                        if let img { ask(with: img) }
                    }
                } label: {
                    ZStack {
                        Circle().stroke(.white, lineWidth: 4).frame(width: 76, height: 76)
                        Circle().fill(.white).frame(width: 60, height: 60)
                        if capturing { ProgressView().tint(Theme.teal) }
                    }
                }
                .accessibilityLabel("Take photo and ask")
                .disabled(capturing || !camera.isAvailable)
                Spacer()
                circleButton("arrow.triangle.2.circlepath.camera", "Switch camera") { camera.switchCamera() }
            }
            .padding(.horizontal, 20)
        }
        .padding(.horizontal, 16).padding(.top, 18).padding(.bottom, 12)
        .background(Color(red: 0.03, green: 0.05, blue: 0.04).opacity(0.82))
    }

    private func ask(with image: UIImage) {
        let session = store.newSession(title: ChatStore.title(for: question, hasPhoto: true))
        let q = question
        Task { await session.send(q, image: image, model: model) }
        path.removeLast()
        path.append(.chat(session.id))
    }

    private func circleButton(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 18, weight: .semibold))
                .frame(width: 44, height: 44)
                .background(.black.opacity(0.4), in: Circle())
        }
        .accessibilityLabel(label)
    }
}
