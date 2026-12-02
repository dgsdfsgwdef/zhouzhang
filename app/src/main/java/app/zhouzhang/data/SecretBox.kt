package app.zhouzhang.data

import android.content.Context

object SecretBox {

    private const val PREFS = "zz_secure"

    private fun key(name: String) = "secret_$name"

    private fun purpose(name: String) = "zhouzhang/secret/$name"

    fun put(context: Context, name: String, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(key(name), KeystoreCipher.wrapText(value, purpose(name)))
            .apply()
    }

    fun get(context: Context, name: String): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(key(name), null) ?: return null

        val value = runCatching {
            KeystoreCipher.unwrapText(stored, purpose(name))
        }.getOrNull() ?: return null

        if (!KeystoreCipher.isCurrentFormat(stored)) {
            runCatching {
                prefs.edit()
                    .putString(key(name), KeystoreCipher.wrapText(value, purpose(name)))
                    .apply()
            }
        }
        return value
    }

    fun remove(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(key(name))
            .apply()
    }
}
