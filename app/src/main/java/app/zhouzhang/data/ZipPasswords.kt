package app.zhouzhang.data

import android.content.Context
import app.zhouzhang.core.ParseResult
import app.zhouzhang.core.Parser

/**
 * 账单压缩包的解压码。
 *
 * 现实情况是**一次导出一个密码**：微信每次申请都生成新的 6 位码，支付宝也是。
 * 只存一个的话，两家交替导入时会互相覆盖，每次都要重输——后台自动收信更是直接失败。
 * 所以这里存一小组（最多 5 个，最近用的在前），解析时逐个试。
 *
 * 复用旧的 `zip_password` 键：旧值本身就是一个密码，读出来天然是单元素列表。
 */
object ZipPasswords {

    private const val KEY = "zip_password"
    private const val MAX = 5

    fun all(context: Context): List<String> =
        SecretBox.get(context, KEY)
            ?.split("\n")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

    /** 记住一个密码，去重后最近用的排最前 */
    fun remember(context: Context, password: String) {
        if (password.isBlank()) return
        val merged = (listOf(password.trim()) + all(context).filter { it != password.trim() })
            .take(MAX)
        SecretBox.put(context, KEY, merged.joinToString("\n"))
    }

    fun clear(context: Context) = SecretBox.remove(context, KEY)
}

/**
 * 用已保存的密码逐个尝试解析。
 *
 * 传了 explicit 就只用它（用户刚在弹窗里输的），否则依次试存的那些。
 * 未加密的文件第一次就会成功，不会白跑。
 */
fun parseBill(
    context: Context,
    bytes: ByteArray,
    fileName: String,
    explicit: String? = null,
): ParseResult {
    if (!explicit.isNullOrEmpty()) return Parser.parse(bytes, fileName, explicit)

    val candidates = ZipPasswords.all(context)
    if (candidates.isEmpty()) return Parser.parse(bytes, fileName, null)

    var last: ParseResult? = null
    for (pwd in candidates) {
        val result = Parser.parse(bytes, fileName, pwd)
        if (!result.needsPassword) return result
        last = result
    }
    return last ?: Parser.parse(bytes, fileName, null)
}
