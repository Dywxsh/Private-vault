import XCTest
import UIKit
import CryptoKit
@testable import AstraVault

final class StorageTests: XCTestCase {
    func testRoundTrip() async throws {
        let root = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let key = SymmetricKey(size: .bits256)
        let store = try Storage(root: root, key: key)
        let original = UIGraphicsImageRenderer(size: CGSize(width: 20, height: 15)).pngData { ctx in
            ctx.cgContext.setFillColor(UIColor.blue.cgColor)
            ctx.fill(CGRect(x: 0, y: 0, width: 20, height: 15))
        }
        for _ in 0..<3 { try await store.add(original, name: "Pantai.png") }
        let photos = await store.all()
        XCTAssertEqual(photos.map(\.name), ["Pantai (2).png", "Pantai (1).png", "Pantai.png"])
        let photo = try XCTUnwrap(photos.first)
        try await store.toggle(photo)
        let reopened = try Storage(root: root, key: key)
        let updated = await reopened.all()
        XCTAssertEqual(updated.first?.favorite, true)
        let exported = try await reopened.original(photo)
        XCTAssertEqual(original, exported)
        let thumb = try await reopened.preview(photo, pixels: 10)
        XCTAssertLessThanOrEqual(thumb.width, 10)
        let index = try Data(contentsOf: root.appending(path: "index"))
        XCTAssertNil(index.range(of: Data("Pantai".utf8)))
        let onDisk = try Data(contentsOf: root.appending(path: photo.id.uuidString))
        XCTAssertNotEqual(onDisk, original)
        XCTAssertThrowsError(try Storage(root: root, key: SymmetricKey(size: .bits256)))
        do {
            try await store.add(Data("invalid".utf8), name: "invalid.jpg")
            XCTFail("Invalid image was accepted")
        } catch VaultError.image {}
        let after = await store.all()
        XCTAssertEqual(after, updated)
    }
}
