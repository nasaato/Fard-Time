package com.example.fardtime;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

public class PrayerAlarmReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "prayer_reminders";
    @Override public void onReceive(Context context, Intent intent) {
        String name = intent.getStringExtra("prayerName");
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Напоминания о намазе", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Уведомления о времени намаза"); manager.createNotificationChannel(channel);
        }
        PendingIntent content = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Время намаза")
                .setContentText("Наступило время намаза " + (name == null ? "" : name))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(content);
        int prayerIndex = intent.getIntExtra("prayerIndex", 0);
        NotificationManagerCompat.from(context).notify(prayerIndex + 1, notification.build());
        if (context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("alarm_" + prayerIndex, false)) {
            android.app.AlarmManager alarms = (android.app.AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            PendingIntent next = PendingIntent.getBroadcast(context, prayerIndex, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            long tomorrow = System.currentTimeMillis() + android.app.AlarmManager.INTERVAL_DAY;
            if (Build.VERSION.SDK_INT >= 31 && alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, tomorrow, next);
            } else {
                alarms.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, tomorrow, next);
            }
        }
    }
}