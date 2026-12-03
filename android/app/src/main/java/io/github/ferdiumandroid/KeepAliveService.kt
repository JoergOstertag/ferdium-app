package io.github.ferdiumandroid

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.ferdiumandroid.core.LoginHints

/**
 * Optionaler Vordergrunddienst. Er tut selbst nichts, sorgt aber dafür, dass
 * Android den Prozess (und damit die Messenger-WebViews) nicht beendet –
 * Voraussetzung für Benachrichtigungen bei geschlossener App.
 * Zeigt dezent die Summe ungelesener Nachrichten.
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    private val handler = Handler(Looper.getMainLooper())

    /** Beendet den Dienst, sobald weder Dauerbetrieb noch eine Anmeldung ihn braucht. */
    private val stopCheck = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (LoginHints.keepAliveNeeded(FerdiumApp.instance.settings.keepAlive, now, loginUntil)) {
                handler.postDelayed(this, (loginUntil - now).coerceIn(1_000, LoginHints.LOGIN_KEEPALIVE_MS))
            } else {
                stopSelf()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build(this, FerdiumApp.instance.totalUnread()), type)
        // Nur vorübergehend (Anmeldung)? Dann Ende einplanen. Nach einem Neustart
        // durch START_STICKY ist loginUntil 0 → ohne Dauerbetrieb sofort Schluss.
        handler.removeCallbacks(stopCheck)
        if (!FerdiumApp.instance.settings.keepAlive) handler.post(stopCheck)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(stopCheck)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 1

        /** Ende der vorübergehenden Laufzeit für eine Anmeldung (`elapsedRealtime`). */
        @Volatile
        private var loginUntil = 0L

        /**
         * Hält die App für [LoginHints.LOGIN_KEEPALIVE_MS] wach, während man in
         * der Ziel-App (WhatsApp, Telegram) den Code eingibt. Nur aus dem
         * Vordergrund aufrufen (Startbeschränkung für Vordergrunddienste).
         */
        fun startForLogin(ctx: Context) {
            loginUntil = SystemClock.elapsedRealtime() + LoginHints.LOGIN_KEEPALIVE_MS
            start(ctx)
        }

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
