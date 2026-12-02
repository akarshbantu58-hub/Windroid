package com.example.data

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
import com.example.MainActivity
import com.example.R

class WindroidNotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_ALERTS = "windroid_alerts"
        private const val NOTIF_ID_ISO_SCAN = 1001
        private const val NOTIF_ID_VM_ERROR = 1002
        private const val NOTIF_ID_RESOURCE = 1003
        private const val NOTIF_ID_VM_STATUS = 1004
    }

    init {
        ensureChannel()
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyIsoScanResult(isoCount: Int, firstIsoName: String?, folderLabel: String) {
        if (isoCount > 0 && !firstIsoName.isNullOrBlank()) {
            val extra = if (isoCount > 1) " (+${isoCount - 1} more)" else ""
            postNotification(
                id = NOTIF_ID_ISO_SCAN,
                title = "Windows ISO Detected",
                body = "Found $firstIsoName$extra in $folderLabel.",
                highPriority = false
            )
        } else {
            postNotification(
                id = NOTIF_ID_ISO_SCAN,
                title = "ISO Folder Scanned",
                body = "No .iso files found in $folderLabel.",
                highPriority = false
            )
        }
    }

    fun notifyVmError(title: String, detail: String) {
        postNotification(
            id = NOTIF_ID_VM_ERROR,
            title = title,
            body = detail,
            highPriority = true
        )
    }

    fun notifyResourceWarning(title: String, detail: String) {
        postNotification(
            id = NOTIF_ID_RESOURCE,
            title = title,
            body = detail,
            highPriority = false
        )
    }

    fun notifyVmStatus(title: String, detail: String) {
        postNotification(
            id = NOTIF_ID_VM_STATUS,
            title = title,
            body = detail,
            highPriority = false
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ALERTS,
                "Windroid 11 VM & ISO Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts for auto-detected Windows ISOs, VM status, and host RAM/storage warnings."
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postNotification(
        id: Int,
        title: String,
        body: String,
        highPriority: Boolean
    ) {
        if (!hasNotificationPermission()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }
}
