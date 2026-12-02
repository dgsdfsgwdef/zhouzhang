package app.zhouzhang.mail

import android.content.Context
import app.zhouzhang.core.readCapped
import app.zhouzhang.data.SecretBox
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import java.util.Properties
import javax.mail.Folder
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeUtility
import javax.mail.search.ComparisonTerm
import javax.mail.search.ReceivedDateTerm

data class MailAccount(
    val host: String,
    val port: Int,
    val user: String,
    val password: String,
)

data class MailAttachment(
    val fileName: String,
    val bytes: ByteArray,
    val subject: String,
    val receivedAt: Long,
)

object MailPresets {
    val list = listOf(
        Triple("QQ 邮箱", "imap.qq.com", 993),
        Triple("网易 163", "imap.163.com", 993),
        Triple("Gmail", "imap.gmail.com", 993),
        Triple("Outlook", "outlook.office365.com", 993),
    )
}

object ImapClient {

    private const val MAX_BYTES = 20 * 1024 * 1024

    /** 名字解不出来时按类型兜底认作账单 */
    private val BILL_MIME_TYPES = setOf(
        "application/zip",
        "application/x-zip-compressed",
        "text/csv",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    )

    private val TLS_PROTOCOLS: String by lazy {
        val supported = runCatching {
            javax.net.ssl.SSLContext.getDefault().supportedSSLParameters.protocols.toSet()
        }.getOrDefault(emptySet())
        val allowed = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
        if (allowed.isEmpty()) "TLSv1.2" else allowed.joinToString(" ")
    }

    private fun props(account: MailAccount) = Properties().apply {
        put("mail.store.protocol", "imaps")
        put("mail.imaps.host", account.host)
        put("mail.imaps.port", account.port.toString())
        put("mail.imaps.ssl.enable", "true")
        put("mail.imaps.ssl.checkserveridentity", "true")
        put("mail.imaps.ssl.protocols", TLS_PROTOCOLS)
        put("mail.imaps.connectiontimeout", "15000")
        put("mail.imaps.timeout", "20000")
        put("mail.imaps.writetimeout", "15000")
        put("mail.mime.decodefilename", "true")
        put("mail.mime.encodefilename", "true")
        put("mail.mime.charset", "UTF-8")
    }

    fun test(account: MailAccount) {
        val session = Session.getInstance(props(account))
        val store = session.getStore("imaps")
        try {
            store.connect(account.host, account.port, account.user, account.password)
        } finally {
            runCatching { store.close() }
        }
    }

    fun fetchBills(
        account: MailAccount,
        sinceDays: Int = 45,
        maxAttachments: Int = 12,
    ): List<MailAttachment> {
        val session = Session.getInstance(props(account))
        val store = session.getStore("imaps")
        store.connect(account.host, account.port, account.user, account.password)

        val out = ArrayList<MailAttachment>()
        try {
            val inbox = store.getFolder("INBOX")
            inbox.open(Folder.READ_ONLY)
            try {
                val since = Date(System.currentTimeMillis() - sinceDays * 86_400_000L)

                // 先按日期搜。部分服务器对 SEARCH 支持不完整，搜空了就退回「最近 N 封」。
                val found = runCatching {
                    inbox.search(ReceivedDateTerm(ComparisonTerm.GE, since))
                }.getOrNull()?.filterNotNull().orEmpty()

                val ordered = (if (found.isNotEmpty()) found else {
                    val count = runCatching { inbox.messageCount }.getOrDefault(0)
                    val from = maxOf(1, count - 60)
                    (from..count).mapNotNull { runCatching { inbox.getMessage(it) }.getOrNull() }
                }).sortedByDescending { runCatching { it.receivedDate?.time }.getOrNull() ?: 0L }

                for (msg in ordered) {
                    if (out.size >= maxAttachments) break
                    val subject = runCatching { msg.subject }.getOrNull() ?: ""
                    val from = runCatching {
                        (msg.from?.firstOrNull() as? InternetAddress)?.address
                    }.getOrNull() ?: ""
                    if (!looksLikeBill(from, subject)) continue

                    val at = runCatching { msg.receivedDate?.time }.getOrNull() ?: 0L
                    val before = out.size
                    collect(msg, subject, at, out, maxAttachments)

                    // 微信的账单邮件没有附件，正文里是一个下载链接
                    if (out.size == before) {
                        val link = findDownloadLink(msg)
                        if (link != null) {
                            val bytes = download(link)
                            if (bytes != null) {
                                out.add(MailAttachment("微信账单.zip", bytes, subject, at))
                            }
                        }
                    }
                }
            } finally {
                runCatching { inbox.close(false) }
            }
        } finally {
            runCatching { store.close() }
        }
        return out
    }

    /** 从正文里找微信账单的下载链接 */
    private fun findDownloadLink(msg: Part): String? {
        val texts = ArrayList<String>()
        runCatching { gatherText(msg, texts) }
        for (body in texts) {
            val m = Regex("""https://tenpay\.wechatpay\.cn/[^\s"'<>\\]+""").find(body)
            if (m != null) return m.value
        }
        return null
    }

    private fun gatherText(part: Part, out: MutableList<String>) {
        if (out.size > 4) return
        if (part.isMimeType("multipart/*")) {
            val mp = part.content as? Multipart ?: return
            for (i in 0 until mp.count) {
                val body = runCatching { mp.getBodyPart(i) }.getOrNull() ?: continue
                gatherText(body, out)
            }
            return
        }
        if (part.isMimeType("text/html") || part.isMimeType("text/plain")) {
            val text = runCatching {
                part.inputStream.use { it.readCapped(2L * 1024 * 1024) }
            }.getOrNull() ?: return
            out.add(String(text, Charsets.UTF_8))
        }
    }

    /** 直接取链接内容；链接是带签名的临时地址，不需要 cookie */
    private fun download(url: String): ByteArray? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Zhouzhang/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.use { it.readCapped(MAX_BYTES.toLong()) }
            // 链接失效时腾讯会返回一个 HTML 页面。当成压缩包喂给解析器会得到
            // 「密码不对」，用户无论输什么都进不去，只能干瞪眼。
            if (body.size < 4 || body[0] != 0x50.toByte() || body[1] != 0x4B.toByte()) null else body
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun looksLikeBill(from: String, subject: String): Boolean {
        val text = "$from $subject".lowercase()
        return listOf(
            "wechat", "tenpay", "alipay", "微信", "支付宝", "账单", "交易明细"
        ).any { text.contains(it) }
    }

    private fun collect(
        part: Part,
        subject: String,
        at: Long,
        out: MutableList<MailAttachment>,
        max: Int,
    ) {
        if (out.size >= max) return

        if (part.isMimeType("multipart/*")) {
            val mp = part.content as? Multipart ?: return
            for (i in 0 until mp.count) {
                val body = runCatching { mp.getBodyPart(i) }.getOrNull() ?: continue
                collect(body, subject, at, out, max)
            }
            return
        }

        // 文件名可能是 RFC2047 编码（支付宝用 GB18030），先解码再判断扩展名
        val rawName = runCatching { part.fileName }.getOrNull()
        val name = if (rawName.isNullOrBlank()) null else runCatching {
            MimeUtility.decodeText(rawName)
        }.getOrDefault(rawName)

        val byName = name != null && (
                name.endsWith(".zip", true) ||
                        name.endsWith(".csv", true) ||
                        name.endsWith(".xlsx", true))

        // 名字解不出来时按 MIME 类型兜底
        val byType = runCatching {
            part.contentType?.substringBefore(';')?.trim()?.lowercase()
        }.getOrNull() in BILL_MIME_TYPES

        if (!byName && !byType) return

        val size = runCatching { part.size }.getOrDefault(-1)
        if (size > MAX_BYTES) return

        val bytes = runCatching {
            part.inputStream.use { it.readCapped(MAX_BYTES.toLong()) }
        }.getOrNull() ?: return
        if (bytes.isEmpty()) return

        out.add(MailAttachment(name ?: "账单.zip", bytes, subject, at))
    }
}

object MailConfig {

    private const val PREFS = "zz_mail"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_USER = "user"
    private const val SECRET_PASSWORD = "mail_password"

    fun save(context: Context, account: MailAccount) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_HOST, account.host)
            .putInt(KEY_PORT, account.port)
            .putString(KEY_USER, account.user)
            .apply()
        SecretBox.put(context, SECRET_PASSWORD, account.password)
    }

    fun load(context: Context): MailAccount? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val host = p.getString(KEY_HOST, null) ?: return null
        val user = p.getString(KEY_USER, null) ?: return null
        val password = SecretBox.get(context, SECRET_PASSWORD) ?: return null
        return MailAccount(host, p.getInt(KEY_PORT, 993), user, password)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        SecretBox.remove(context, SECRET_PASSWORD)
    }
}
