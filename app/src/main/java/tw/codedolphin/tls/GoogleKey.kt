package tw.codedolphin.tls

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 使用者自己的 Google Books API key。用 Android Keystore 的 AES 金鑰加密後存在手機上。
 * 換手機時備份還原的密文解不開，[get] 回 null，[saved] 仍是 true（畫面請使用者重貼）。
 * 只在主執行緒用。
 */
object GoogleKey {
    private const val STORE = "google_key_v1"
    private const val FIELD = "sealed"
    private const val ALIAS = "google_books_key"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    private var loaded = false
    private var value: String? = null

    private fun prefs(context: Context) = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    fun saved(context: Context) = prefs(context).contains(FIELD)

    /** 沒設定或解不開回 null。 */
    fun get(context: Context): String? {
        if (!loaded) {
            loaded = true
            value = prefs(context).getString(FIELD, null)?.let { open(it) }
        }
        return value
    }

    /** 存起來；[key] 空白就清掉。加密失敗回 false，原本存的不動。 */
    fun set(context: Context, key: String): Boolean {
        val plain = key.trim()
        val edit = prefs(context).edit()
        if (plain.isEmpty()) edit.remove(FIELD)
        else edit.putString(FIELD, seal(plain) ?: return false)
        edit.apply()
        loaded = true
        value = plain.ifEmpty { null }
        return true
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    private fun seal(plain: String): String? = try {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        val data = cipher.doFinal(plain.toByteArray())
        Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(data, Base64.NO_WRAP)
    } catch (e: Exception) {
        android.util.Log.w("GoogleKey", "seal ${e.javaClass.simpleName}")
        null
    }

    private fun open(sealed: String): String? = try {
        val (iv, data) = sealed.split(":", limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv)) }
        String(cipher.doFinal(data))
    } catch (e: Exception) {
        android.util.Log.w("GoogleKey", "open ${e.javaClass.simpleName}")
        null
    }
}
