package app.zhouzhang.data

import android.content.Context

class DbKeyException(message: String, cause: Throwable? = null) : Exception(message, cause)

object DbKey {

    private const val PREFS = "zz_secure"
    private const val PREF_KEY = "db_passphrase"

    fun passphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(PREF_KEY, null)

        if (stored == null) {
            val raw = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            val ok = prefs.edit().putString(PREF_KEY, KeystoreCipher.wrap(raw)).commit()
            if (!ok) throw DbKeyException("数据库口令写入失败，已中止创建数据库")
            return raw
        }

        return try {
            KeystoreCipher.unwrap(stored)
        } catch (e: Exception) {
            throw DbKeyException("数据库密钥无法解封，可能设备密钥已被清除", e)
        }
    }
}
