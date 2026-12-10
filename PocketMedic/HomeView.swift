import SwiftUI

struct HomeView: View {
    @EnvironmentObject var store: ChatStore
    @Binding var path: [Route]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    Text("PocketMedic").font(.system(size: 22, weight: .bold))
                    Spacer()
                    OfflineBadge()
                }
                Text("What would you like to check?")
                    .font(.system(size: 28, weight: .bold))
                    .fixedSize(horizontal: false, vertical: true)

                Button { path.append(.camera) } label: {
                    VStack(alignment: .leading, spacing: 14) {
                        Image(systemName: "camera")
                            .font(.system(size: 24, weight: .medium))
                            .frame(width: 52, height: 52)
                            .background(Color.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 16))
                        Text("Point the camera").font(.system(size: 20, weight: .bold))
                        Text("Show a wound, rash or symptom and ask about it.")
                            .font(.system(size: 15)).opacity(0.9)
                            .multilineTextAlignment(.leading)
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(22)
                    .background(Theme.teal, in: RoundedRectangle(cornerRadius: 22))
                }
                .buttonStyle(.plain)

                HStack(spacing: 12) {
                    shortcut("Talk", "Ask out loud, hear the answer", "mic") { path.append(.voice(nil)) }
                    shortcut("Chat", "Type a health question", "bubble.left") {
                        let s = store.newSession(title: "New chat")
                        path.append(.chat(s.id))
                    }
                }

                if !store.sessions.isEmpty {
                    Text("RECENT").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.muted)
                        .padding(.top, 4)
                    ForEach(store.sessions) { session in
                        RecentRow(session: session) { path.append(.chat(session.id)) }
                    }
                }

                Text(Theme.disclaimer)
                    .font(.caption).foregroundStyle(Theme.muted)
                    .frame(maxWidth: .infinity).multilineTextAlignment(.center)
                    .padding(.top, 8)
            }
            .padding(20)
        }
        .background(Theme.ground)
        .foregroundStyle(Theme.ink)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { path.append(.diagnostics) } label: { Image(systemName: "gauge.with.dots.needle.33percent") }
                    .accessibilityLabel("Model diagnostics")
            }
        }
        .toolbar(.visible, for: .navigationBar)
    }

    private func shortcut(_ title: String, _ subtitle: String, _ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 10) {
                Image(systemName: icon).font(.system(size: 22, weight: .medium)).foregroundStyle(Theme.teal)
                Text(title).font(.system(size: 16, weight: .semibold))
                Text(subtitle).font(.system(size: 13)).foregroundStyle(Theme.muted)
                    .multilineTextAlignment(.leading)
            }
            .frame(maxWidth: .infinity, minHeight: 120, alignment: .topLeading)
            .padding(18)
            .background(.white, in: RoundedRectangle(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18).stroke(Theme.line))
        }
        .buttonStyle(.plain)
    }
}

private struct RecentRow: View {
    @ObservedObject var session: ChatSession
    let open: () -> Void
    var body: some View {
        Button(action: open) {
            HStack(spacing: 12) {
                Group {
                    if let img = session.thumbnail {
                        Image(uiImage: img).resizable().scaledToFill()
                    } else {
                        Image(systemName: "bubble.left").foregroundStyle(Theme.teal)
                    }
                }
                .frame(width: 44, height: 44)
                .background(Theme.tealTint)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                VStack(alignment: .leading, spacing: 2) {
                    Text(session.title).font(.system(size: 15, weight: .semibold)).lineLimit(1)
                    Text("\(session.created.formatted(date: .omitted, time: .shortened)) · \(session.questionCount) question\(session.questionCount == 1 ? "" : "s")")
                        .font(.system(size: 13)).foregroundStyle(Theme.muted)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Theme.muted)
            }
            .padding(12)
            .background(.white, in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }
}
