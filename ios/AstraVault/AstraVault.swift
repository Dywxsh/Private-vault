import SwiftUI
import UniformTypeIdentifiers
import PhotosUI
import CoreTransferable

@main
struct AstraVaultApp: App {
    var body: some Scene { WindowGroup { LockScreen() } }
}

struct Mark: Shape {
    func path(in rect: CGRect) -> Path {
        let svg = UIBezierPath()
        svg.move(to: CGPoint(x:139,y:63))
        svg.addCurve(to: CGPoint(x:238,y:63), controlPoint1: CGPoint(x:160,y:24), controlPoint2: CGPoint(x:217,y:24))
        svg.addLine(to: CGPoint(x:364,y:274))
        svg.addCurve(to: CGPoint(x:290,y:344), controlPoint1: CGPoint(x:392,y:323), controlPoint2: CGPoint(x:337,y:378))
        svg.addLine(to: CGPoint(x:237,y:306))
        svg.addQuadCurve(to: CGPoint(x:141,y:306), controlPoint: CGPoint(x:188,y:273))
        svg.addLine(to: CGPoint(x:87,y:344))
        svg.addCurve(to: CGPoint(x:16,y:274), controlPoint1: CGPoint(x:42,y:376), controlPoint2: CGPoint(x:-13,y:325))
        svg.close()
        svg.move(to: CGPoint(x:162,y:99))
        svg.addQuadCurve(to: CGPoint(x:217,y:99), controlPoint: CGPoint(x:190,y:66))
        svg.addLine(to: CGPoint(x:306,y:249))
        svg.addCurve(to: CGPoint(x:265,y:280), controlPoint1: CGPoint(x:322,y:282), controlPoint2: CGPoint(x:299,y:304))
        svg.addQuadCurve(to: CGPoint(x:114,y:280), controlPoint: CGPoint(x:189,y:220))
        svg.addCurve(to: CGPoint(x:75,y:249), controlPoint1: CGPoint(x:81,y:305), controlPoint2: CGPoint(x:56,y:283))
        svg.close()
        return Path(svg.cgPath).applying(CGAffineTransform(scaleX: rect.width / 380, y: rect.height / 380))
    }
}

struct LockScreen: View {
    @Environment(\.scenePhase) private var phase
    @State private var vault: Storage?
    @State private var unlocking = false
    @State private var attempt = UUID()
    @State private var message = ""

    var body: some View {
        ZStack {
            Color(red: 0.04, green: 0.07, blue: 0.14).ignoresSafeArea()
            if let vault {
                CollectionView(store: vault) { lock() }
                    .opacity(phase == .active ? 1 : 0)
            } else {
                VStack(spacing: 18) {
                    Mark().fill(LinearGradient(colors: [.cyan, .blue], startPoint: .top, endPoint: .bottom),
                                style: FillStyle(eoFill: true)).frame(width: 96, height: 96)
                    Text("Astra Vault").font(.largeTitle.bold())
                    Text("Koleksi pribadi di perangkat ini").foregroundStyle(.secondary)
                    Button(action: unlock) {
                        Label(unlocking ? "Memeriksa…" : "Buka brankas", systemImage: "lock.open")
                            .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 8)
                    }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).disabled(unlocking)
                    if !message.isEmpty { Text(message).font(.callout) }
                    Text("Gunakan foto uji. Menghapus aplikasi atau menonaktifkan kode sandi perangkat dapat menghilangkan akses ke koleksi.")
                        .font(.footnote).foregroundStyle(.secondary)
                }.padding(30).frame(maxWidth: 420).foregroundStyle(.white).multilineTextAlignment(.center)
            }
        }.onChange(of: phase) { _, value in if value == .background { lock() } }
    }

    func lock() {
        attempt = UUID()
        vault = nil
        unlocking = false
    }

    func unlock() {
        let token = UUID()
        attempt = token
        message = ""
        unlocking = true
        Task {
            let result = await Task.detached { try Storage.open() }.result
            guard token == attempt, phase != .background else { return }
            unlocking = false
            do { vault = try result.get() }
            catch { message = error.localizedDescription }
        }
    }
}

struct OutputPhoto: FileDocument {
    static var readableContentTypes: [UTType] { [.data] }
    let bytes: Data
    init(_ bytes: Data) { self.bytes = bytes }
    init(configuration: ReadConfiguration) throws {
        guard let contents = configuration.file.regularFileContents else { throw VaultError.image }
        bytes = contents
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: bytes)
    }
}

struct CollectionView: View {
    let store: Storage
    let lock: () -> Void
    @State private var photos = [Photo]()
    @State private var query = ""
    @State private var favorites = false
    @State private var files = false
    @State private var selection = [PhotosPickerItem]()
    @State private var busy = false
    @State private var notice: String?
    @State private var output: OutputPhoto?
    @State private var exporting = false
    @State private var filename = ""

    var filtered: [Photo] {
        photos.filter { (!favorites || $0.favorite) && (query.isEmpty || $0.name.localizedCaseInsensitiveContains(query)) }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                Picker("Koleksi", selection: $favorites) {
                    Text("Semua • \(photos.count)").tag(false)
                    Text("Favorit").tag(true)
                }.pickerStyle(.segmented).padding(.bottom, 10)
                if filtered.isEmpty {
                    ContentUnavailableView(photos.isEmpty ? "Brankas masih kosong" : "Tidak ada foto",
                        systemImage: "photo.stack", description: Text(photos.isEmpty
                            ? "Tambahkan foto dari Foto atau File. Salinan asli tetap tersimpan." : "Periksa pencarian atau filter favorit."))
                        .padding(.top, 50)
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 136), spacing: 14)], spacing: 18) {
                    ForEach(filtered) { photo in
                        VStack(spacing: 6) {
                            NavigationLink {
                                Preview(store: store, photo: photo, full: true)
                                    .navigationTitle(photo.name).navigationBarTitleDisplayMode(.inline)
                                    .toolbar {
                                        Button("Ekspor", systemImage: "square.and.arrow.up") { export(photo) }
                                    }
                            } label: {
                                Color.secondary.opacity(0.12).aspectRatio(1, contentMode: .fit)
                                    .overlay { Preview(store: store, photo: photo, full: false) }
                                    .clipShape(RoundedRectangle(cornerRadius: 20))
                            }.accessibilityLabel(photo.name)
                            HStack {
                                Text(photo.name).font(.caption).lineLimit(1).truncationMode(.middle)
                                Spacer()
                                Button {
                                    Task {
                                        do { try await store.toggle(photo); photos = await store.all() }
                                        catch { notice = error.localizedDescription }
                                    }
                                } label: {
                                    Image(systemName: photo.favorite ? "heart.fill" : "heart").frame(width: 44,height: 44)
                                }.accessibilityLabel(photo.favorite ? "Hapus dari favorit" : "Jadikan favorit")
                            }
                        }
                    }
                }
            }.padding(.horizontal).background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("Astra Vault")
            .searchable(text: $query, prompt: "Cari foto")
            .toolbar { Button("Kunci", systemImage: "lock.fill", action: lock) }
            .safeAreaInset(edge: .bottom) {
                HStack(spacing: 28) {
                    PhotosPicker(selection: $selection, maxSelectionCount: 10, matching: .images, preferredItemEncoding: .current) {
                        Label("Foto", systemImage: "photo.badge.plus")
                    }
                    Divider().frame(height: 24)
                    Button("File", systemImage: "folder.badge.plus") { files = true }
                    if busy { ProgressView() }
                }.font(.headline).padding(.horizontal, 28).frame(height: 60)
                    .background(.regularMaterial, in: Capsule()).padding(.bottom, 8).disabled(busy)
            }
        }
        .task { photos = await store.all() }
        .fileImporter(isPresented: $files, allowedContentTypes: [.image], allowsMultipleSelection: true) { result in
            do {
                let urls = try result.get()
                runImport(urls) { try await store.add($0) }
            } catch { notice = error.localizedDescription }
        }
        .onChange(of: selection) { _, items in
            guard !items.isEmpty else { return }
            selection = []
            runImport(items) { item in
                guard let data = try await item.loadTransferable(type: Data.self) else { throw VaultError.image }
                let ext = item.supportedContentTypes.first?.preferredFilenameExtension ?? "jpg"
                try await store.add(data, name: "Foto.\(ext)")
            }
        }
        .fileExporter(isPresented: $exporting, document: output,
            contentType: UTType(filenameExtension: (filename as NSString).pathExtension) ?? .data,
            defaultFilename: filename) { result in
                output = nil
                if case .failure(let error) = result { notice = error.localizedDescription }
            }
        .alert("Astra Vault", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
            Button("Tutup") { notice = nil }
        } message: { Text(notice ?? "") }
    }

    func runImport<T>(_ items: [T], add: @escaping (T) async throws -> Void) {
        busy = true
        Task {
            var failed = 0
            var reason = ""
            for item in items {
                do { try await add(item) }
                catch { failed += 1; reason = error.localizedDescription }
                photos = await store.all()
            }
            busy = false
            if failed > 0 { notice = "\(failed) foto gagal diimpor. \(reason)" }
        }
    }

    func export(_ photo: Photo) {
        Task {
            do {
                output = OutputPhoto(try await store.original(photo))
                filename = photo.name
                exporting = true
            } catch { notice = error.localizedDescription }
        }
    }
}

struct Preview: View {
    let store: Storage
    let photo: Photo
    let full: Bool
    @State private var picture: CGImage?
    @State private var failed = false
    var body: some View {
        Group {
            if let picture {
                Image(decorative: picture, scale: 1).resizable().aspectRatio(contentMode: full ? .fit : .fill)
            } else if failed {
                Label("Gagal dibuka", systemImage: "exclamationmark.triangle")
            } else { ProgressView() }
        }.task(id: photo.id) {
            do { picture = try await store.preview(photo, pixels: full ? 2400 : 400) }
            catch { failed = true }
        }
    }
}
