package io.github.plainfish.common

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat

object FishingPrefs {
    const val NAME = "fishing_prefs"
    const val KEY_TARGET = "target_rounds"
    const val KEY_ALERT = "alert_enabled"
    const val KEY_MODE = "bot_mode"

    fun targetRounds(ctx: Context): Int =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_TARGET, 0).coerceAtLeast(0)

    fun setTargetRounds(ctx: Context, n: Int) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putInt(KEY_TARGET, n.coerceAtLeast(0)).apply()
    }

    fun alertEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_ALERT, true)

    fun setAlertEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_ALERT, on).apply()
    }

    fun botMode(ctx: Context): String =
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString(KEY_MODE, "fishing") ?: "fishing"

    fun setBotMode(ctx: Context, mode: String) {
        val m = if (mode == "mainstory") "mainstory" else "fishing"
        ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString(KEY_MODE, m).apply()
    }

    fun isMainStory(ctx: Context): Boolean = botMode(ctx) == "mainstory"
}

object StopAlert {
    private const val CHANNEL = "fishing_stop_alert"
    private const val NOTIF_ID = 1202

    fun notifyAutoStop(ctx: Context, reason: String) {
        if (!FishingPrefs.alertEnabled(ctx)) return
        playSound(ctx)
        vibrate(ctx)
        notify(ctx, reason)
    }

    private fun playSound(ctx: Context) {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val rt = if (uri != null) RingtoneManager.getRingtone(ctx, uri) else null
            if (rt != null) {
                rt.play()
                return
            }
        } catch (_: Exception) {
        }
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 800)
        } catch (_: Exception) {
        }
    }

    private fun vibrate(ctx: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                val vm = ctx.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 280, 160, 280), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 280, 160, 280), -1)
            }
        } catch (_: Exception) {
        }
    }

    private fun notify(ctx: Context, reason: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(CHANNEL, "钓鱼停止提醒", NotificationManager.IMPORTANCE_HIGH)
                ch.enableVibration(true)
                nm.createNotificationChannel(ch)
            }
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            val pi = if (launch != null) {
                PendingIntent.getActivity(ctx, 0, launch, PendingIntent.FLAG_IMMUTABLE)
            } else null
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("普通钓鱼已停止")
                .setContentText(reason)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(NOTIF_ID, n)
        } catch (_: Exception) {
        }
    }
}
