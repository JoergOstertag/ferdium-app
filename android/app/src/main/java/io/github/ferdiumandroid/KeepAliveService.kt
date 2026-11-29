package io.github.ferdiumandroid

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Optionaler Vordergrunddienst. Er tut selbst nichts, sorgt aber dafür, dass
 * Android den Prozess (und damit die Messenger-WebViews) nicht beendet –
 * Voraussetzung für Benachrichtigungen bei geschlossener App.
 * Zeigt dezent die Summe ungelesener Nachrichten.
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build(this, FerdiumApp.instance.totalUnread()), type)
        return START_STICKY
    }

    companion object {
        private const val NOTIFICATION_ID = 1

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, KeepAliveService::class.java)) }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, KeepAliveService::class.java))
        }

        fun update(ctx: Context, unread: Int) {
            if (!Notifications.canPost(ctx)) return
            try {
                NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, build(ctx, unread))
            } catch (e: SecurityException) { /* ignorieren */ }
        }

        private fun build(ctx: Context, unread: Int): Notification =
            NotificationCompat.Builder(ctx, Notifications.CHANNEL_KEEPALIVE)
                .setSmallIcon(R.drawable.ic_stat_message)
                .setContentTitle(ctx.getString(R.string.app_name))
                .setContentText(
                    if (unread > 0) ctx.resources.getQuantityString(R.plurals.unread, unread, unread)
                    else ctx.getString(R.string.keepalive_running),
                )
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(Notifications.openServiceIntent(ctx, null))
                .build()
    }
}
