package io.kodeline.infrastructure.system

import arrow.core.Either
import io.kodeline.domain.error.SecretStoreError
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.port.SecretStore
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.writeBytes
import kotlin.io.path.writeLines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Fallback where no OS keychain adapter exists: AES-GCM with a random key kept beside the store,
// both owner-only when the file system supports POSIX permissions.
// ponytail: protects against casual reads, not against an attacker with access to the user's
// account; add Credential Manager / libsecret adapters for Windows / Linux to raise the bar.
class EncryptedFileSecretStore(private val directory: Path) : SecretStore {
    private val mutex = Mutex()
    private val keyFile = directory.resolve("secrets.key")
    private val storeFile = directory.resolve("secrets.enc")
    private val random = SecureRandom()

    override suspend fun get(key: SecretKey): Either<SecretStoreError, String?> = io { load()[key.value] }

    override suspend fun put(key: SecretKey, value: String): Either<SecretStoreError, Unit> = io { save(load() + (key.value to value)) }

    override suspend fun delete(key: SecretKey): Either<SecretStoreError, Unit> = io { save(load() - key.value) }

    private suspend fun <A> io(block: () -> A): Either<SecretStoreError, A> = withContext(Dispatchers.IO) {
        mutex.withLock {
            Either.catch(block).mapLeft { SecretStoreError.Unavailable(it.message ?: it::class.simpleName.orEmpty()) }
        }
    }

    private fun load(): Map<String, String> {
        if (!storeFile.exists()) return emptyMap()
        val key = masterKey()
        return storeFile.readLines().filter { it.contains('=') }.associate { line ->
            val (name, payload) = line.split('=', limit = 2)
            name to decrypt(key, Base64.getDecoder().decode(payload))
        }
    }

    private fun save(secrets: Map<String, String>) {
        directory.createDirectories()
        val key = masterKey()
        storeFile.writeLines(secrets.map { (name, value) -> "$name=${Base64.getEncoder().encodeToString(encrypt(key, value))}" })
        restrict(storeFile)
    }

    private fun masterKey(): SecretKeySpec {
        directory.createDirectories()
        if (!keyFile.exists()) {
            keyFile.writeBytes(ByteArray(KEY_BYTES).also(random::nextBytes))
            restrict(keyFile)
        }
        return SecretKeySpec(keyFile.readBytes(), "AES")
    }

    private fun encrypt(key: SecretKeySpec, plain: String): ByteArray {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv)) }
        return iv + cipher.doFinal(plain.toByteArray())
    }

    private fun decrypt(key: SecretKeySpec, payload: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, payload.copyOfRange(0, IV_BYTES)))
        }
        return String(cipher.doFinal(payload.copyOfRange(IV_BYTES, payload.size)))
    }

    private fun restrict(path: Path) {
        if (Files.getFileAttributeView(path, PosixFileAttributeView::class.java) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
        }
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BYTES = 32
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
