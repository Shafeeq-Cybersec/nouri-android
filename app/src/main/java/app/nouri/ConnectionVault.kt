package app.nouri

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Each saved provider is opt-in. No API key is ever stored in Profile or a backup. All I/O runs off
 * the main thread. The endpoint and token are authenticated together.
 */
internal class ConnectionVault(context: Context) {
    private val record = AtomicFile(File(context.noBackupFilesDir, "coach-connection.v1"))
    private val scope = (context.packageName + ":" + ALIAS).toByteArray()

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "nouri.coach.v1"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val MAX_BYTES = 5 * 65536
        val lock = Any()
    }

    private fun store() = KeyStore.getInstance(STORE).apply { load(null) }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun save(connections: Connections) =
        synchronized(lock) {
            require(connections.sessions.isNotEmpty())
            val key = store().getKey(ALIAS, null) as? SecretKey ?: createKey()
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(scope)
            val iv = cipher.iv
            check(iv.size == IV_BYTES)
            val bytes = connections.encode()
            val sealed =
                try {
                    require(bytes.size + IV_BYTES + TAG_BITS / 8 <= MAX_BYTES)
                    iv + cipher.doFinal(bytes)
                } finally {
                    bytes.fill(0)
                }
            val output = record.startWrite()
            try {
                output.write(sealed)
                record.finishWrite(output)
            } catch (e: Exception) {
                record.failWrite(output)
                throw e
            }
            check(record.readFully().contentEquals(sealed))
        }

    fun load(): Connections? =
        synchronized(lock) {
            if (!record.baseFile.exists()) return@synchronized null
            require(
                record.baseFile.length() in
                    (IV_BYTES + TAG_BITS / 8 + 1).toLong()..MAX_BYTES.toLong()
            )
            val data = record.readFully()
            val key = checkNotNull(store().getKey(ALIAS, null) as? SecretKey)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
            cipher.updateAAD(scope)
            val bytes = cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
            try {
                Connections.decode(bytes)
            } finally {
                bytes.fill(0)
            }
        }

    fun forget() =
        synchronized(lock) {
            record.delete()
            val keys = store()
            if (keys.containsAlias(ALIAS)) keys.deleteEntry(ALIAS)
            check(!record.baseFile.exists() && !keys.containsAlias(ALIAS))
        }
}
