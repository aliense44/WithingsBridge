package pl.local.withingsbridge.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** KL is kept only as AES/GCM ciphertext protected by a non-exportable Android Keystore key. */
class LocalSecretStore private constructor(
    private val storage: KlCiphertextStorage,
    private val keyAlias: String,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) {
    constructor(context: Context) : this(
        SharedPreferencesKlCiphertextStorage(context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)),
        KEY_ALIAS,
        Unit,
    )

    internal constructor(context: Context, preferencesName: String, keyAlias: String) : this(
        SharedPreferencesKlCiphertextStorage(context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)),
        keyAlias,
        Unit,
    )

    internal constructor(storage: KlCiphertextStorage, keyAlias: String) : this(storage, keyAlias, Unit)

    /** Saves atomically and reports success only after decrypting and validating the persisted value. */
    fun save(key: CharArray): KlStoreStatus {
        if (!isValidKl(key)) return KlStoreStatus(KlStoreStage.INVALID_FORMAT)

        val encoded = try {
            encrypt(key)
        } catch (e: KlStoreFailure) {
            return KlStoreStatus(e.stage, e.exceptionType)
        } catch (e: Exception) {
            return KlStoreStatus(KlStoreStage.ENCRYPTION_FAILED, e.javaClass.simpleName)
        }

        val written = try {
            storage.write(encoded)
        } catch (e: Exception) {
            return KlStoreStatus(KlStoreStage.WRITE_FAILED, e.javaClass.simpleName)
        }
        if (!written) return KlStoreStatus(KlStoreStage.WRITE_FAILED)

        val readBack = inspect()
        return if (readBack.usable) {
            readBack
        } else {
            KlStoreStatus(
                stage = KlStoreStage.READ_BACK_FAILED,
                exceptionType = readBack.exceptionType,
                readBackStage = readBack.stage,
            )
        }
    }

    /** Cheap check that a ciphertext exists. Does not touch the Keystore, so it is safe on any thread. */
    fun hasStoredKl(): Boolean = try { storage.read() != null } catch (_: Exception) { false }

    /** Keystore operations can block on hardware-backed keys; these variants keep them off the UI thread. */
    suspend fun saveOffMain(key: CharArray): KlStoreStatus = withContext(Dispatchers.Default) { save(key) }

    suspend fun inspectOffMain(): KlStoreStatus = withContext(Dispatchers.Default) { inspect() }

    suspend fun removeOffMain() = withContext(Dispatchers.Default) { remove() }

    /** Inspects persisted state without creating or replacing a Keystore key. */
    fun inspect(): KlStoreStatus {
        val encoded = try {
            storage.read()
        } catch (e: Exception) {
            return KlStoreStatus(KlStoreStage.DECRYPTION_FAILED, e.javaClass.simpleName)
        } ?: return KlStoreStatus(KlStoreStage.NOT_SAVED)

        val key = try {
            decrypt(encoded)
        } catch (e: KlStoreFailure) {
            return KlStoreStatus(e.stage, e.exceptionType)
        } catch (e: Exception) {
            return KlStoreStatus(KlStoreStage.DECRYPTION_FAILED, e.javaClass.simpleName)
        }
        key.fill('\u0000')
        return KlStoreStatus(KlStoreStage.VERIFIED)
    }

    /** Returns a validated KL or throws a typed, secret-free error for the BLE caller. */
    fun read(): CharArray {
        val encoded = storage.read() ?: throw KlStoreFailure(KlStoreStage.NOT_SAVED)
        return decrypt(encoded)
    }

    fun remove() {
        check(storage.remove()) { "Nie udało się usunąć zapisanego szyfrogramu KL." }
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (store.containsAlias(keyAlias)) store.deleteEntry(keyAlias)
    }

    private fun encrypt(key: CharArray): String {
        val clear = ByteArray(key.size) { key[it].code.toByte() }
        try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
            val encrypted = cipher.doFinal(clear)
            val combined = cipher.iv + encrypted
            return try {
                Base64.encodeToString(combined, Base64.NO_WRAP)
            } finally {
                combined.fill(0)
                encrypted.fill(0)
            }
        } finally {
            clear.fill(0)
        }
    }

    private fun decrypt(encoded: String): CharArray {
        val combined = try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            throw KlStoreFailure(KlStoreStage.DECRYPTION_FAILED, e.javaClass.simpleName, e)
        }
        if (combined.size <= IV_LENGTH) {
            combined.fill(0)
            throw KlStoreFailure(KlStoreStage.DECRYPTION_FAILED, "InvalidStoredLength")
        }

        val iv = combined.copyOfRange(0, IV_LENGTH)
        val encrypted = combined.copyOfRange(IV_LENGTH, combined.size)
        val clear = try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getExistingKeystoreKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            cipher.doFinal(encrypted)
        } catch (e: KlStoreFailure) {
            throw e
        } catch (e: Exception) {
            throw KlStoreFailure(KlStoreStage.DECRYPTION_FAILED, e.javaClass.simpleName, e)
        } finally {
            encrypted.fill(0)
            iv.fill(0)
            combined.fill(0)
        }

        val key = CharArray(clear.size) { (clear[it].toInt() and 0xff).toChar() }
        clear.fill(0)
        if (!isValidKl(key)) {
            key.fill('\u0000')
            throw KlStoreFailure(KlStoreStage.INVALID_FORMAT, "InvalidDecryptedFormat")
        }
        return key
    }

    private fun getExistingKeystoreKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (!store.containsAlias(keyAlias)) {
            throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_MISSING, "MissingAlias")
        }
        return try {
            store.getKey(keyAlias, null) as? SecretKey
                ?: throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_MISSING, "MissingSecretKey")
        } catch (e: KlStoreFailure) {
            throw e
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, e.javaClass.simpleName, e)
        } catch (e: UnrecoverableKeyException) {
            throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, e.javaClass.simpleName, e)
        } catch (e: Exception) {
            throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, e.javaClass.simpleName, e)
        }
    }

    /** Key creation is only used for an explicit save. Reads never recreate a missing key. */
    private fun getOrCreateKeystoreKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (store.containsAlias(keyAlias)) {
            return try {
                store.getKey(keyAlias, null) as? SecretKey
                    ?: throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, "MissingSecretKey")
            } catch (e: KlStoreFailure) {
                throw e
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, e.javaClass.simpleName, e)
            } catch (e: UnrecoverableKeyException) {
                throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, e.javaClass.simpleName, e)
            } catch (e: Exception) {
                throw KlStoreFailure(KlStoreStage.KEYSTORE_KEY_UNAVAILABLE, e.javaClass.simpleName, e)
            }
        }
        val generator = KeyGenerator.getInstance("AES", ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "withings_bridge_kl_v1"
        private const val PREFERENCES_NAME = "withings_bridge_secret"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val GCM_TAG_LENGTH_BITS = 128

        /** The source WPP contract is exactly 32 ASCII characters, not a hex byte string. */
        fun isValidKl(value: CharArray): Boolean = value.size == 32 && value.all { it.code <= 0x7f }
    }
}

internal interface KlCiphertextStorage {
    fun read(): String?
    fun write(value: String): Boolean
    fun remove(): Boolean
}

private class SharedPreferencesKlCiphertextStorage(private val preferences: SharedPreferences) : KlCiphertextStorage {
    override fun read(): String? = preferences.getString(STORED_KEY, null)

    override fun write(value: String): Boolean = preferences.edit().putString(STORED_KEY, value).commit()

    override fun remove(): Boolean = preferences.edit().remove(STORED_KEY).commit()

    private companion object {
        const val STORED_KEY = "encrypted_kl"
    }
}

internal class KlStoreFailure(
    val stage: KlStoreStage,
    val exceptionType: String? = null,
    cause: Throwable? = null,
) : IllegalStateException(stage.name, cause)
