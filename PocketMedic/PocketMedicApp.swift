import SwiftUI

@main
struct PocketMedicApp: App {
    @StateObject private var model = ModelService()
    var body: some Scene {
        WindowGroup {
            SpikeView()
                .environmentObject(model)
        }
    }
}
