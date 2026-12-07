package com.tuusuario.musicplayer.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tuusuario.musicplayer.MainActivity
import com.tuusuario.musicplayer.data.LocalMusicScanner

class NewMusicWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = context.getSharedPreferences("music_prefs", Context.MODE_PRIVATE)
        val lastCheckSec = prefs.getLong("last_scan_sec", System.currentTimeMillis() / 1000L)

        val allSongs = LocalMusicScanner.getAllSongs(context)
        val newSongs = allSongs.filter { it.dateAddedSec > lastCheckSec }

        if (newSongs.isNotEmpty()) {
            sendNotification(newSongs.size, newSongs.first().title)
            val maxTimestamp = newSongs.maxOf { it.dateAddedSec }
            prefs.edit().putLong("last_scan_sec", maxTimestamp).apply()
        }

        return Result.success()
    }

    private fun sendNotification(count: Int, firstTitle: String) {
        val channelId = "new_music_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Música nueva detectada",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (count == 1) {
            "Se agregó: $firstTitle"
        } else {
            "Se agregaron $count canciones nuevas (ej. $firstTitle)"
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("¡Nueva música en tu dispositivo!")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(1001, notification)
        }
    }
}
