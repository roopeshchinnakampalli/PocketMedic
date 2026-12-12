import AVFoundation
import UIKit
import SwiftUI

/// Runs the live camera preview and takes photos.
final class CameraController: NSObject, ObservableObject, AVCapturePhotoCaptureDelegate {
    let session = AVCaptureSession()
    @Published var flashOn = false
    @Published var isAvailable = true
    private let output = AVCapturePhotoOutput()
    private let queue = DispatchQueue(label: "pocketmedic.camera")
    private var position: AVCaptureDevice.Position = .back
    private var configured = false
    private var onPhoto: ((UIImage?) -> Void)?

    func start() {
        AVCaptureDevice.requestAccess(for: .video) { granted in
            guard granted else { DispatchQueue.main.async { self.isAvailable = false }; return }
            self.queue.async {
                if !self.configured { self.configure() }
                if !self.session.isRunning { self.session.startRunning() }
            }
        }
    }

    func stop() { queue.async { if self.session.isRunning { self.session.stopRunning() } } }

    func switchCamera() {
        position = position == .back ? .front : .back
        queue.async {
            self.session.beginConfiguration()
            self.session.inputs.forEach { self.session.removeInput($0) }
            self.addInput()
            self.session.commitConfiguration()
        }
    }

    func capture(_ completion: @escaping (UIImage?) -> Void) {
        onPhoto = completion
        queue.async {
            let settings = AVCapturePhotoSettings()
            if self.output.supportedFlashModes.contains(.on) { settings.flashMode = self.flashOn ? .on : .off }
            self.output.capturePhoto(with: settings, delegate: self)
        }
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        let image = photo.fileDataRepresentation().flatMap(UIImage.init(data:))
        DispatchQueue.main.async { self.onPhoto?(image); self.onPhoto = nil }
    }

    private func configure() {
        session.beginConfiguration()
        session.sessionPreset = .photo
        addInput()
        if session.canAddOutput(output) { session.addOutput(output) }
        session.commitConfiguration()
        configured = true
    }

    private func addInput() {
        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: position),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input) else {
            DispatchQueue.main.async { self.isAvailable = false }
            return
        }
        session.addInput(input)
    }
}

/// Shows the live camera feed.
struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var previewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.previewLayer.session = session
        view.previewLayer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ uiView: PreviewView, context: Context) {}
}
