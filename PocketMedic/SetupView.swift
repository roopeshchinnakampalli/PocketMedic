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
        default: return "Add the health model once"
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
            default:
                Text("MedGemma 2 · about 4.7 GB").font(.system(size: 15, weight: .semibold))
                Text("Copy **\(ModelService.modelFileName)** to the phone: connect it to your Mac, open Finder › your iPhone › Files › PocketMedic, and drag the file in. Or pick it from the Files app.")
                    .font(.system(size: 14)).foregroundStyle(Theme.muted)
                Button { showImporter = true } label: { Text("Pick model from Files").frame(maxWidth: .infinity) }
                    .buttonStyle(.borderedProminent).controlSize(.large).foregroundStyle(.white)
                Button("I've copied it, check again") { Task { await model.loadIfNeeded() } }
                    .font(.system(size: 15, weight: .semibold)).foregroundStyle(Theme.tealDark)
                    .frame(maxWidth: .infinity)
            }
        }
        .padding(18)
        .background(.white, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(Theme.line))
    }
}
