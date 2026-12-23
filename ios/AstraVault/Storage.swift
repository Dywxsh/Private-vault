import Foundation
import CryptoKit
import LocalAuthentication
import Security
import ImageIO

enum VaultError: LocalizedError {
    case access, size, image, missing
    var errorDescription: String? {
        switch self {
        case .access: return "Autentikasi gagal. Pastikan kode sandi perangkat aktif."
        case .size: return "Ukuran foto maksimal 20 MB."
        case .image: return "Foto tidak dapat dibaca atau formatnya belum didukung."
        case .missing: return "Kunci brankas tidak ditemukan. Data lama tetap disimpan."
        }
    }
}

struct Photo: Codable, Identifiable, Equatable {
    let id: UUID
    let name: String
    var favorite = false
}

enum DeviceKey {
    // Off the main thread. A new authentication context is used for every session.
    static func unlock(existing: Bool) throws -> SymmetricKey {
        let context = LAContext()
        defer { context.invalidate() }
        context.localizedReason = "Buka Astra Vault"
        let identity: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Bundle.main.bundleIdentifier ?? "com.dywxsh.astravault",
            kSecAttrAccount as String: "vault-key-v1"
        ]
        var query = identity
        query[kSecUseAuthenticationContext as String] = context
        query[kSecReturnData as String] = true
        var result: CFTypeRef?
        var status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound {
            guard !existing else { throw VaultError.missing }
            guard let policy = SecAccessControlCreateWithFlags(nil,
                kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, .userPresence, nil)
            else { throw VaultError.access }
            var item = identity
            item[kSecAttrAccessControl as String] = policy
            item[kSecValueData as String] = SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }
            guard SecItemAdd(item as CFDictionary, nil) == errSecSuccess else { throw VaultError.access }
            status = SecItemCopyMatching(query as CFDictionary, &result)
        }
        guard status == errSecSuccess, let bytes = result as? Data, bytes.count == 32 else {
            throw VaultError.access
        }
        return SymmetricKey(data: bytes)
    }
}

actor Storage {
    let root: URL
    private let key: SymmetricKey
    private var photos: [Photo]
    static let limit = 20_000_000

    static func open() throws -> Storage {
        var folder = URL.applicationSupportDirectory.appending(path: "Astra")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try folder.setResourceValues(values)
        let existing = try !FileManager.default.contentsOfDirectory(atPath: folder.path).isEmpty
        let key = try DeviceKey.unlock(existing: existing)
        return try Storage(root: folder, key: key)
    }

    init(root: URL, key: SymmetricKey) throws {
        self.root = root
        self.key = key
        let index = root.appending(path: "index")
        if FileManager.default.fileExists(atPath: index.path) {
            let data = try Self.read(index, key)
            photos = try JSONDecoder().decode([Photo].self, from: data)
        } else {
            guard try FileManager.default.contentsOfDirectory(atPath: root.path).isEmpty else {
                throw VaultError.missing
            }
            photos = []
            try Self.write(Data("[]".utf8), index, key)
        }
    }

    private static func write(_ data: Data, _ url: URL, _ key: SymmetricKey) throws {
        let sealed = try AES.GCM.seal(data, using: key, authenticating: Data(url.lastPathComponent.utf8))
        guard let box = sealed.combined else { throw VaultError.access }
        try box.write(to: url, options: [.atomic, .completeFileProtection])
    }

    private static func read(_ url: URL, _ key: SymmetricKey) throws -> Data {
        let box = try AES.GCM.SealedBox(combined: Data(contentsOf: url))
        return try AES.GCM.open(box, using: key, authenticating: Data(url.lastPathComponent.utf8))
    }

    private func commit(_ updated: [Photo]) throws {
        try Self.write(JSONEncoder().encode(updated), root.appending(path: "index"), key)
        photos = updated
    }

    func all() -> [Photo] { photos }

    func add(_ url: URL) throws {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let file = try FileHandle(forReadingFrom: url)
        defer { try? file.close() }
        guard try file.seekToEnd() <= UInt64(Self.limit) else { throw VaultError.size }
        try file.seek(toOffset: 0)
        guard let bytes = try file.read(upToCount: Self.limit + 1) else { throw VaultError.image }
        try add(bytes, name: url.lastPathComponent)
    }

    func add(_ bytes: Data, name: String) throws {
        guard bytes.count <= Self.limit else { throw VaultError.size }
        _ = try Self.decode(bytes, pixels: 80)
        let path = name as NSString
        var unique = name
        var count = 1
        while photos.contains(where: { $0.name.caseInsensitiveCompare(unique) == .orderedSame }) {
            let ext = path.pathExtension
            unique = "\(path.deletingPathExtension) (\(count))" + (ext.isEmpty ? "" : ".\(ext)")
            count += 1
        }
        let photo = Photo(id: UUID(), name: unique)
        let url = root.appending(path: photo.id.uuidString)
        try Self.write(bytes, url, key)
        do { try commit([photo] + photos) }
        catch { try? FileManager.default.removeItem(at: url); throw error }
    }

    func toggle(_ photo: Photo) throws {
        var updated = photos
        guard let i = updated.firstIndex(where: { $0.id == photo.id }) else { return }
        updated[i].favorite.toggle()
        try commit(updated)
    }

    func original(_ photo: Photo) throws -> Data {
        try Self.read(root.appending(path: photo.id.uuidString), key)
    }

    func preview(_ photo: Photo, pixels: Int) throws -> CGImage {
        try Self.decode(original(photo), pixels: pixels)
    }

    private static func decode(_ data: Data, pixels: Int) throws -> CGImage {
        let settings: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: pixels
        ]
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, settings as CFDictionary)
        else { throw VaultError.image }
        return image
    }
}
