package app.zhouzhang.mail

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.zhouzhang.R
import app.zhouzhang.core.Parser
import app.zhouzhang.data.BillStore
import app.zhouzhang.data.SecretBox
import java.util.concurrent.TimeUnit

/**
 * 后台自动收信。
 *
 * 每 6 小时查一次邮箱（系统会合并唤醒，实际间隔可能更长），有网且电量不低时才跑。
 * 不设「立刻执行」：用户手动点「立即收信」走的是前台路径，这里只负责兜底。
 */
object AutoSync {

    private const val PREFS = "zz_auto"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_AT = "last_at"
    private const val KEY_LAST_RESULT = "last_result"

    private const val WORK_NAME = "mail_auto_sync"
    private const val CHANNEL_ID = "auto_sync"
    private const val NOTIFY_ID = 1001

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) schedule(context) else cancel(context)
    }

    /**
     * 启动时补一次注册。
     * WorkManager 的任务队列存在它自己的库里，理论上不会丢；但应用被强制停止、
     * 数据被清理、或系统重置任务时，开关还开着而任务没了，就会出现「设置了却从不执行」。
     * enqueueUniquePeriodicWork + UPDATE 是幂等的，重复调用没有副作用。
     */
    fun ensureScheduled(context: Context) {
        if (isEnabled(context)) schedule(context)
    }

    fun lastSyncAt(context: Context): Long = prefs(context).getLong(KEY_LAST_AT, 0L)

    fun lastResult(context: Context): String? = prefs(context).getString(KEY_LAST_RESULT, null)

    fun markSynced(context: Context, result: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_AT, System.currentTimeMillis())
            .putString(KEY_LAST_RESULT, result)
            .apply()
    }

    /**
     * 上次同步到现在隔了几天，往前多留 2 天重叠。
     * 重叠是故意的：邮件到达时间和服务端接收时间可能差几分钟，宁可重复下载也不要漏。
     * 重复的账单会被唯一索引挡掉，不会重复入库。
     */
    fun sinceDays(context: Context): Int {
        val last = lastSyncAt(context)
        if (last == 0L) return 45
        val days = ((System.currentTimeMillis() - last) / 86_400_000L).toInt() + 2
        return days.coerceIn(2, 45)
    }

    private fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<MailSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    fun notifyImported(context: Context, added: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "自动收信",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "后台导入账单后的提示" }
            )
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("周账")
            .setContentText("自动导入 $added 条账单")
            .setAutoCancel(true)
            .build()

        runCatching { manager.notify(NOTIFY_ID, notification) }
    }
}

class MailSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!AutoSync.isEnabled(context)) return Result.success()

        val account = MailConfig.load(context) ?: return Result.success()

        return try {
            val attachments = ImapClient.fetchBills(account, sinceDays = AutoSync.sinceDays(context))
            if (attachments.isEmpty()) {
                AutoSync.markSynced(context, "没有新账单")
                return Result.success()
            }

            val store = BillStore.get(context)
            val password = SecretBox.get(context, "zip_password")
            var added = 0
            var needPassword = 0
            var failed = 0

            for (a in attachments) {
                val result = Parser.parse(a.bytes, a.fileName, password)
                when {
                    // 后台问不了密码，跳过让用户下次手动收
                    result.needsPassword -> needPassword++
                    result.error != null -> failed++
                    else -> added += store.insertAll(result.bills).first
                }
            }

            val summary = when {
                added > 0 -> "自动导入 $added 条"
                needPassword > 0 -> "$needPassword 个附件有密码，需手动收信"
                failed > 0 -> "$failed 个附件无法解析"
                else -> "没有新账单"
            }
            AutoSync.markSynced(context, summary)
            if (added > 0) AutoSync.notifyImported(context, added)

            Result.success()
        } catch (e: Exception) {
            AutoSync.markSynced(context, "收信失败：${e.message ?: e.javaClass.simpleName}")
            // 网络抖动交给系统退避重试，别把周期任务本身取消
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }
}
