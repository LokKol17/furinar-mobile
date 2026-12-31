package furinar.servidor

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val APELIDO = "furinar.credenciais"
private const val CIFRA = "AES/GCM/NoPadding"
private const val TAMANHO_IV = 12

/** Cifra as credenciais com uma chave que não sai do aparelho (Android Keystore). Bloqueia. */
internal object Cofre {
    private fun chave(): SecretKey {
        val cofre = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (cofre.getKey(APELIDO, null) as? SecretKey)?.let { return it }
        val uso = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(APELIDO, uso)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    fun fechar(texto: String): String {
        val cifra = Cipher.getInstance(CIFRA).apply { init(Cipher.ENCRYPT_MODE, chave()) }
        return Base64.encodeToString(cifra.iv + cifra.doFinal(texto.toByteArray()), Base64.NO_WRAP)
    }

    /** `null` se a chave se perdeu (aparelho restaurado, por exemplo): é preciso entrar de novo. */
    fun abrir(fechado: String): String? = runCatching {
        val dados = Base64.decode(fechado, Base64.NO_WRAP)
        val cifra = Cipher.getInstance(CIFRA)
        cifra.init(Cipher.DECRYPT_MODE, chave(), GCMParameterSpec(128, dados, 0, TAMANHO_IV))
        String(cifra.doFinal(dados, TAMANHO_IV, dados.size - TAMANHO_IV))
    }.getOrNull()
}
