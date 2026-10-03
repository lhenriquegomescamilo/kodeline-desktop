import CryptoKit
import Foundation
import KodelineKit

// Ed25519 over the installer's SHA-256 (hex, as text), with the release key the app carries: the
// macOS side of KodelineReleases' check (the JVM app uses java.security for the same).
final class CryptoKitReleaseSignatures: KodelineReleaseSignatures {
    // X.509 SubjectPublicKeyInfo of an Ed25519 key: a 12-byte header, then the 32-byte key.
    private let key: Curve25519.Signing.PublicKey?

    init(publicKey: String = AppleGraph.companion.releasePublicKey) {
        key = Data(base64Encoded: publicKey).flatMap { spki in
            spki.count == 44 ? try? Curve25519.Signing.PublicKey(rawRepresentation: spki.suffix(32)) : nil
        }
    }

    func verify(sha256: String, signature: String) -> Bool {
        guard let key, let signature = Data(base64Encoded: signature) else { return false }
        return key.isValidSignature(signature, for: Data(sha256.utf8))
    }
}
