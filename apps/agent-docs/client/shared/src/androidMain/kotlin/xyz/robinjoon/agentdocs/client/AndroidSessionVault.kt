package xyz.robinjoon.agentdocs.client

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okio.ByteString.Companion.encodeUtf8

internal actual fun platformSessionVault(directory: String): SessionVault = AndroidSessionVault(File(directory))

private class AndroidSessionVault(private val root: File) : SessionVault {
    private val file = File(root, "session.v1")
    private val alias = "xyz.robinjoon.agentdocs.session." + root.absolutePath.encodeUtf8().sha256().hex()

    override fun read(): String? {
        val bytes = try {
            file.readBytes()
        } catch (error: FileNotFoundException) {
            if (Files.notExists(file.toPath())) return null
            throw error
        }
        check(bytes.size >= IV_SIZE + 16) { "저장된 세션을 읽을 수 없습니다." }
        val key = checkNotNull(keyStore().getKey(alias, null) as SecretKey?) { "세션 키를 사용할 수 없습니다." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV_SIZE))
        val plain = cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE)
        return try {
            plain.decodeToString(throwOnInvalidSequence = true)
        } finally {
            plain.fill(0)
        }
    }

    override fun write(value: String) {
        Files.createDirectories(root.toPath())
        val key = keyStore().getKey(alias, null) as SecretKey? ?: createKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_SIZE)
        val plain = value.encodeToByteArray()
        val encrypted = try {
            cipher.doFinal(plain)
        } finally {
            plain.fill(0)
        }
        val temporary = File.createTempFile("session-", ".tmp", root)
        try {
            FileOutputStream(temporary).use {
                it.write(cipher.iv)
                it.write(encrypted)
                it.fd.sync()
            }
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary.toPath())
        }
    }

    override fun clear() {
        Files.deleteIfExists(file.toPath())
        keyStore().deleteEntry(alias)
    }

    private fun keyStore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
