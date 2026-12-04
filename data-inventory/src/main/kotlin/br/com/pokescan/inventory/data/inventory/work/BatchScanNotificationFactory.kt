package br.com.pokescan.inventory.data.inventory.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BatchScanNotificationFactory @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun create(progress: Int, total: Int, failed: Int): ForegroundInfo {
        createChannelIfNeeded()
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("PokéScan Inventory")
            .setContentText("Processando lote: $progress/$total • falhas: $failed")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), progress.coerceAtMost(total.coerceAtLeast(1)), total == 0)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    /** Atualização de preços (MYP Cards) em segundo plano, com barra de progresso. */
    fun createPriceUpdate(done: Int, total: Int, current: String?): ForegroundInfo {
        createChannelIfNeeded()
        val text = buildString {
            append("Atualizando preços: $done/$total")
            if (!current.isNullOrBlank()) append(" • $current")
        }
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("PokéScan Inventory")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), done.coerceAtMost(total.coerceAtLeast(1)), total == 0)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PRICE_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(PRICE_NOTIFICATION_ID, notification)
        }
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = NotificationManagerCompat.from(context)
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Fila de processamento",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Notificações de progresso do processamento em lote"
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "pokescan_batch_scan"
        const val NOTIFICATION_ID = 4201
        const val PRICE_NOTIFICATION_ID = 4202
    }
}
