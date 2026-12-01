package io.github.ferdiumandroid

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.ferdiumandroid.core.ServiceConfig

/** Benachrichtigungskanäle und -anzeige. */
object Notifications {
    const val CHANNEL_MESSAGES = "messages"
    const val CHANNEL_KEEPALIVE = "keepalive"
    const val EXTRA_SERVICE_ID = "serviceId"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MESSAGES, ctx.getString(R.string.channel_messages), NotificationManager.IMPORTANCE_HIGH),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_KEEPALIVE, ctx.getString(R.string.channel_keepalive), NotificationManager.IMPORTANCE_MIN)
                .apply { setShowBadge(false) },
        )
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Öffnet die App direkt im Tab des Dienstes. */
    fun openServiceIntent(ctx: Context, serviceId: String?): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_SERVICE_ID, serviceId)
        return PendingIntent.getActivity(
            ctx, serviceId?.hashCode() ?: 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun showMessage(ctx: Context, service: ServiceConfig, title: String, body: String, tag: String) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(title.ifBlank { service.name })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSubText(service.name)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(openServiceIntent(ctx, service.id))
            .setGroup(groupKey(service.id))
            .build()
        // Gleicher Tag (z. B. gleicher Chat) ersetzt die vorherige Meldung statt zu stapeln.
        val id = (service.id + "|" + tag.ifBlank { title }).hashCode()
        // Zusammenfassung der Gruppe: Ohne sie bündelt Android die Meldungen eines
        // Dienstes nicht (setGroup allein wirkt nicht). Sie trägt den Dienstnamen und
        // öffnet ebenfalls dessen Tab; Android blendet sie nur bei ≥ 2 Meldungen ein.
        val summary = NotificationCompat.Builder(ctx, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(service.name)
            .setSubText(service.name)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(groupKey(service.id))
            .setGroupSummary(true)
            // Nur die Einzelmeldung soll klingeln, nicht zusätzlich die Zusammenfassung.
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setContentIntent(openServiceIntent(ctx, service.id))
            .build()
        try {
            val nm = NotificationManagerCompat.from(ctx)
            nm.notify(id, n)
            nm.notify(summaryId(service.id), summary)
        } catch (e: SecurityException) {
            // Berechtigung zwischenzeitlich entzogen – still ignorieren.
        }
    }

    private fun groupKey(serviceId: String) = "svc-$serviceId"

    /** Feste ID der Zusammenfassung je Dienst (wird bei jeder Meldung ersetzt, nicht gestapelt). */
    private fun summaryId(serviceId: String) = ("summary|$serviceId").hashCode()
}
