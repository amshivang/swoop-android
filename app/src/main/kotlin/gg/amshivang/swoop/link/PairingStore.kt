// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.link

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import gg.amshivang.swoop.core.muse.MuseJson
import gg.amshivang.swoop.core.muse.MusePairingRecord
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The pairing record (Muse tokens), encrypted with an AES-256-GCM key that never leaves the Android Keystore.
 * The file holds only the ciphertext; backups exclude it (data_extraction_rules.xml).
 */
class PairingStore(context: Context) {
    private val prefs = context.getSharedPreferences("pairing", Context.MODE_PRIVATE)
    private val _paired = MutableStateFlow(prefs.contains(BLOB))
    val paired: StateFlow<Boolean> = _paired.asStateFlow()
    private var unpersisted: MusePairingRecord? = null

    /**
     * The stored record, or null. A record that cannot be decrypted or read (permanent Keystore key loss or
     * corrupt JSON/ciphertext) is dropped and [paired] turns false: the link then waits for a new pairing instead
     * of retrying. A transient Keystore error returns null (or any in-memory rotated record) and keeps the record.
     */
    @Synchronized
    fun load(): MusePairingRecord? {
        unpersisted?.takeIf { prefs.contains(BLOB) }?.let { pending ->
            if (tryPersist(pending)) unpersisted = null
            return pending
        }
        val blob = prefs.getString(BLOB, null) ?: return null
        val bytes = try {
            Base64.decode(blob, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            clear()
            return null
        }
        if (bytes.size <= IV_BYTES) {
            clear()
            return null
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            val plain = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
            val parsed = MuseJson.parseObject(plain)?.let(MusePairingRecord::fromJson)
            if (parsed == null) clear()
            parsed
        } catch (_: AEADBadTagException) {
            clear()
            null
        } catch (_: KeyPermanentlyInvalidatedException) {
            clear()
            null
        } catch (_: UnrecoverableKeyException) {
            clear()
            null
        } catch (_: GeneralSecurityException) {
            // A transient Keystore error: preserve rotated tokens on disk for retry.
            null
        } catch (_: ProviderException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    @Synchronized
    fun save(record: MusePairingRecord): Boolean {
        if (!tryPersist(record)) {
            if (_paired.value || prefs.contains(BLOB)) {
                unpersisted = record
            }
            return false
        }
        unpersisted = null
        _paired.value = true
        return true
    }

    /** A late relay reply must never replace an existing registration. */
    @Synchronized
    fun saveNew(record: MusePairingRecord): Boolean {
        if (_paired.value || prefs.contains(BLOB)) return false
        if (!tryPersist(record)) {
            // A failed disk commit can still update the in-memory preferences.
            prefs.edit().remove(BLOB).commit()
            return false
        }
        unpersisted = null
        _paired.value = true
        return true
    }

    private fun tryPersist(record: MusePairingRecord): Boolean = try {
        persist(record)
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: ProviderException) {
        false
    } catch (_: IOException) {
        false
    }

    private fun persist(record: MusePairingRecord): Boolean {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(MuseJson.sorted(record.toJson()).encodeToByteArray())
        return prefs.edit().putString(BLOB, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()
    }

    @Synchronized
    fun clear() {
        unpersisted = null
        prefs.edit().remove(BLOB).commit()
        _paired.value = false
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "swoop.pairing"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val BLOB = "record"
    }
}
