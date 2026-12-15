package com.moonglish.app.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Cifra textos curtos (token, identificadores) antes de irem para o disco. */
interface SecretCipher {
    fun encrypt(plain: String): String

    /** Devolve `null` quando não dá para decifrar (chave perdida, dado de outro aparelho). */
    fun decrypt(encoded: String): String?
}

/**
 * AES-256-GCM com a chave no Android Keystore, que não sai do aparelho. O que vai para o disco é
 * `base64(iv + texto cifrado)`. É o "DataStore cifrado" que o contrato pede para o
 * `installation_id` e o token (a security-crypto do Jetpack foi descontinuada).
 */
class KeystoreSecretCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : SecretCipher {
    private val key: SecretKey by lazy { existingKey() ?: newKey() }

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }

    override fun decrypt(encoded: String): String? =
        try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            if (bytes.size <= IV_LENGTH_BYTES) {
                null
            } else {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    key,
                    GCMParameterSpec(TAG_LENGTH_BITS, bytes, 0, IV_LENGTH_BYTES),
                )
                String(cipher.doFinal(bytes, IV_LENGTH_BYTES, bytes.size - IV_LENGTH_BYTES), Charsets.UTF_8)
            }
        } catch (invalid: GeneralSecurityException) {
            null
        } catch (invalid: IllegalArgumentException) {
            null
        }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun newKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "moonglish_learner_session"

        /**
         * Apaga a chave [keyAlias] do Keystore (conta excluída, S-27): o que ela cifrou fica ilegível, e a próxima sessão
         * nasce com uma chave nova. Sem Keystore (ou sem a chave), não faz nada.
         */
        fun deleteKey(keyAlias: String = DEFAULT_KEY_ALIAS) {
            try {
                KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(keyAlias)
            } catch (unavailable: GeneralSecurityException) {
                // Sem Keystore neste aparelho: não há chave para apagar.
            } catch (unavailable: IOException) {
                // Keystore ilegível: os dados cifrados já foram apagados com os arquivos.
            } catch (unavailable: ProviderException) {
                // Falha do Keystore em alguns aparelhos: idem.
            }
        }

        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH_BYTES = 12
        private const val TAG_LENGTH_BITS = 128
        private const val KEY_SIZE_BITS = 256
    }
}
