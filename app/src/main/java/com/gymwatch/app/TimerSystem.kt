package com.gymwatch.app

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.*

object TimerStore {
    private const val PREFS = "gymwatch_timer_prefs"

    data class State(
        var exId: String = "",
        var exName: String = "",
        var mode: String = "rest",
        var state: String = "idle",
        var totalMs: Long = 60000L,
        var endWallMs: Long = 0L,
        var startWallMs: Long = 0L,
        var pausedMs: Long = 60000L,
        var alertFired: Boolean = false
    )

    fun load(ctx: Context): State {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return State(
            exId = p.getString("exId", "") ?: "",
            exName = p.getString("exName", "") ?: "",
            mode = p.getString("mode", "rest") ?: "rest",
            state = p.getString("state", "idle") ?: "idle",
            totalMs = p.getLong("totalMs", 60000L),
            endWallMs = p.getLong("endWallMs", 0L),
            startWallMs = p.getLong("startWallMs", 0L),
            pausedMs = p.getLong("pausedMs", 60000L),
            alertFired = p.getBoolean("alertFired", false)
        )
    }

    fun save(ctx: Context, s: State) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("exId", s.exId)
            .putString("exName", s.exName)
            .putString("mode", s.mode)
            .putString("state", s.state)
            .putLong("totalMs", s.totalMs)
            .putLong("endWallMs", s.endWallMs)
            .putLong("startWallMs", s.startWallMs)
            .putLong("pausedMs", s.pausedMs)
            .putBoolean("alertFired", s.alertFired)
            .apply()
    }

    fun clear(ctx: Context) = save(ctx, State())

    fun triggerAlert(ctx: Context) {
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GymWatch::Alert")?.acquire(3500L)
        } catch (_: Exception) {}

        try {
            val vib = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            val pat = longArrayOf(0, 300, 120, 300, 120, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib?.vibrate(VibrationEffect.createWaveform(pat, -1))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(pat, -1)
            }
        } catch (_: Exception) {}

        try {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, 85)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
            Handler(Looper.getMainLooper()).postDelayed({ try { tg.release() } catch (_: Exception) {} }, 450)
        } catch (_: Exception) {}
    }

    fun scheduleAlarm(ctx: Context, triggerAtWallMs: Long) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = alarmPendingIntent(ctx)
            val showPi = PendingIntent.getActivity(
                ctx, 2, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtWallMs, showPi), pi)
            } catch (_: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pi)
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pi)
                }
            }
        } catch (_: Exception) {}
    }

    fun cancelAlarm(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(alarmPendingIntent(ctx))
        } catch (_: Exception) {}
    }

    private fun alarmPendingIntent(ctx: Context): PendingIntent {
        return PendingIntent.getBroadcast(
            ctx, 1001, Intent(ctx, TimerAlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun startFgService(ctx: Context, text: String) {
        try {
            val i = Intent(ctx, TimerService::class.java).putExtra("msg", text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        } catch (_: Exception) {}
    }

    fun stopFgService(ctx: Context) {
        try { ctx.stopService(Intent(ctx, TimerService::class.java)) } catch (_: Exception) {}
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val s = TimerStore.load(context)
        if (s.state != "running" || s.alertFired) return
        if (s.mode == "rest") {
            s.state = "finished"
            s.pausedMs = 0L
            s.alertFired = true
            TimerStore.save(context, s)
            TimerStore.triggerAlert(context)
            TimerStore.stopFgService(context)
        } else if (s.mode == "cardio") {
            s.alertFired = true
            TimerStore.save(context, s)
            TimerStore.triggerAlert(context)
        }
    }
}

class TimerService : Service() {
    private val chId = "gymwatch_timer_ch"
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val msg = intent?.getStringExtra("msg") ?: "Allenamento in corso"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm?.getNotificationChannel(chId) == null) {
                nm?.createNotificationChannel(NotificationChannel(chId, "GymWatch Timer", NotificationManager.IMPORTANCE_LOW))
            }
        }
        val tapPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, chId)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        val notif = builder
            .setContentTitle("GymWatch")
            .setContentText(msg)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(tapPi)
            .setOngoing(true)
            .build()
        startForeground(101, notif)
        return START_NOT_STICKY
    }
}
