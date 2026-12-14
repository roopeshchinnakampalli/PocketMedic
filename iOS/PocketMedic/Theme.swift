import SwiftUI

/// Colors and shared styles from the PocketMedic design mockups.
enum Theme {
    static let teal = Color(hex: 0x0F6E66)
    static let tealDark = Color(hex: 0x0B5C55)
    static let tealTint = Color(hex: 0xE3EFEC)
    static let ink = Color(hex: 0x14211F)
    static let muted = Color(hex: 0x4F5D5A)
    static let ground = Color(hex: 0xF5F6F3)
    static let line = Color(hex: 0xE1E5E1)
    static let warnFill = Color(hex: 0xFDF1E4)
    static let warnText = Color(hex: 0x7A3D06)
    static let voiceGround = Color(hex: 0x0F2E2B)
    static let voiceAccent = Color(hex: 0x7FD1C3)
    static let voiceMuted = Color(hex: 0xBFE0DA)

    static let disclaimer = "For information only, not a diagnosis. In an emergency, call 911."
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255)
    }
}

/// The small "On-device · Offline" pill.
struct OfflineBadge: View {
    var dark = false
    var body: some View {
        Label("On-device · Offline", systemImage: "lock.fill")
            .font(.caption.weight(.semibold))
            .labelStyle(.titleAndIcon)
            .padding(.horizontal, 10).padding(.vertical, 6)
            .background(dark ? Color.white.opacity(0.1) : Theme.tealTint, in: Capsule())
            .foregroundStyle(dark ? Theme.voiceMuted : Theme.tealDark)
    }
}
