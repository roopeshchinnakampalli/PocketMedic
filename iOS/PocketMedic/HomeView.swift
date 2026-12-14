import SwiftUI

struct HomeView: View {
    @EnvironmentObject var store: ChatStore
    /// Opens a screen: pushed on a phone-sized screen, shown beside the list on a wide one.
    let open: (Route) -> Void
    @State private var pendingDelete: ChatSession?
    @State private var confirmDeleteAll = false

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

                Button { open(.camera) } label: {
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
                    shortcut("Talk", "Ask out loud, hear the answer", "mic") { open(.voice(nil)) }
                    shortcut("Chat", "Type a health question", "bubble.left") {
                        let s = store.newSession(title: "New chat")
                        open(.chat(s.id))
                    }
                }

                if !store.savedSessions.isEmpty {
                    HStack {
                        Text("RECENT").font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.muted)
                        Spacer()
                        Button("Delete all") { confirmDeleteAll = true }
                            .font(.system(size: 13, weight: .semibold)).foregroundStyle(Theme.warnText)
                    }
                    .padding(.top, 4)
                    ForEach(store.savedSessions) { session in
                        RecentRow(session: session, open: { open(.chat(session.id)) }, delete: { pendingDelete = session })
                    }
                    Text("Saved only on this phone. Long-press a chat to delete it. Deleting the app deletes all chats.")
                        .font(.system(size: 12)).foregroundStyle(Theme.muted)
                }

                Text(Theme.disclaimer)
                    .font(.caption).foregroundStyle(Theme.muted)
                    .frame(maxWidth: .infinity).multilineTextAlignment(.center)
                    .padding(.top, 8)
            }
            .padding(20)
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
        .background(Theme.ground)
        .foregroundStyle(Theme.ink)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { open(.diagnostics) } label: { Image(systemName: "gauge.with.dots.needle.33percent") }
                    .accessibilityLabel("Model diagnostics")
            }
        }
        .toolbar(.visible, for: .navigationBar)
        .confirmationDialog("Delete this chat and its photos?", isPresented: Binding(
            get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible) {
            Button("Delete chat", role: .destructive) {
                if let s = pendingDelete { store.delete(s) }
                pendingDelete = nil
            }
        }
        .confirmationDialog("Delete all chats and photos from this phone?", isPresented: $confirmDeleteAll, titleVisibility: .visible) {
            Button("Delete all chats", role: .destructive) { store.deleteAll() }
        } message: {
            Text("This can't be undone.")
        }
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
    let delete: () -> Void
    private var when: String {
        Calendar.current.isDateInToday(session.created)
            ? session.created.formatted(date: .omitted, time: .shortened)
            : session.created.formatted(date: .abbreviated, time: .shortened)
    }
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
                    Text("\(when) · \(session.questionCount) question\(session.questionCount == 1 ? "" : "s")")
                        .font(.system(size: 13)).foregroundStyle(Theme.muted)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Theme.muted)
            }
            .padding(12)
            .background(.white, in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button("Delete chat", systemImage: "trash", role: .destructive, action: delete)
        }
    }
}
