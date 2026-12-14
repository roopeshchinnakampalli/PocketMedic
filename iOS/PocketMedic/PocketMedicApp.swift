import SwiftUI

@main
struct PocketMedicApp: App {
    @StateObject private var model = ModelService()
    @State private var showSplash = true
    var body: some Scene {
        WindowGroup {
            ZStack {
                RootView()
                    .environmentObject(model)
                if showSplash {
                    SplashView().transition(.opacity).zIndex(1)
                }
            }
            .task {
                try? await Task.sleep(for: .seconds(1.4))
                withAnimation(.easeOut(duration: 0.4)) { showSplash = false }
            }
        }
    }
}

/// Picks up from the launch screen (same teal and logo), adds the name, then fades into the app.
struct SplashView: View {
    @State private var appeared = false
    var body: some View {
        ZStack {
            Theme.teal
            // The logo stays exactly where the launch screen drew it; the name fades in below.
            Image("LaunchLogo")
                .scaleEffect(appeared ? 1 : 0.94)
            VStack(spacing: 6) {
                Text("PocketMedic").font(.system(size: 30, weight: .bold))
                Text("Private health answers, offline").font(.system(size: 16, weight: .medium)).opacity(0.85)
            }
            .foregroundStyle(.white)
            .opacity(appeared ? 1 : 0)
            .offset(y: appeared ? 140 : 150)
        }
        // Center on the whole screen, as the launch screen does, so the logo doesn't jump.
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .ignoresSafeArea()
        .onAppear { withAnimation(.easeOut(duration: 0.6)) { appeared = true } }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("PocketMedic")
    }
}
