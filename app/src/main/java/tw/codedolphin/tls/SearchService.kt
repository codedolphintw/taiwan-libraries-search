package tw.codedolphin.tls

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * 查詢進行中的前景服務：本身不查任何東西，只讓系統在使用者切去別的 App 時不要停掉查詢。
 * 查詢仍在 [MainActivity] 裡跑。公開的函式只在主執行緒呼叫。
 */
class SearchService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(ONGOING_ID, ongoing(this, intent?.getStringExtra(TEXT).orEmpty()), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            active = true
        } catch (e: Exception) {
            android.util.Log.w("SearchService", "foreground ${e.javaClass.simpleName}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Android 15 起這類服務有每日時數上限，到了要自己收掉。 */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
    }

    override fun onDestroy() {
        active = false
        super.onDestroy()
    }

    companion object {
        private const val ONGOING_ID = 1
        private const val DONE_ID = 2
        private const val ONGOING_CHANNEL = "searching"
        private const val DONE_CHANNEL = "done"
        private const val TEXT = "text"
        private var active = false

        fun start(context: Context, text: String) {
            try {
                context.startService(Intent(context, SearchService::class.java).putExtra(TEXT, text))
            } catch (e: IllegalStateException) {
                // App 不在前景時系統不准啟動：查詢照跑，只是沒有背景保護
                android.util.Log.w("SearchService", "start ${e.javaClass.simpleName}")
            }
        }

        fun update(context: Context, text: String) {
            if (active) manager(context).notify(ONGOING_ID, ongoing(context, text))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SearchService::class.java))
        }

        /** 查完而使用者不在畫面上時通知一次；沒給通知權限系統會自己丟掉。 */
        fun done(context: Context, text: String) {
            val notice = builder(context, DONE_CHANNEL, "查詢完成", NotificationManager.IMPORTANCE_DEFAULT, text)
                .setAutoCancel(true)
                .build()
            manager(context).notify(DONE_ID, notice)
        }

        fun clearDone(context: Context) {
            manager(context).cancel(DONE_ID)
        }

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

        private fun ongoing(context: Context, text: String): Notification =
            builder(context, ONGOING_CHANNEL, "查詢進行中", NotificationManager.IMPORTANCE_LOW, text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()

        private fun builder(context: Context, channel: String, name: String, importance: Int, text: String): Notification.Builder {
            manager(context).createNotificationChannel(NotificationChannel(channel, name, importance))
            val open = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_menu_search)
                .setContentTitle(name)
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
    }
}
