package io.github.pavunraj5331576ui.rootrack;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

public class ReminderReceiver extends BroadcastReceiver {
    public static final String CHANNEL_ID = "rootrack_reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            scheduleAll(context);
            return;
        }
        NotificationManager nm = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Expense reminders",
                    NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        Notification notification = builder
                .setContentTitle("RooTrack")
                .setContentText("Add today's expenses — know where your money goes.")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build();
        nm.notify((int) (System.currentTimeMillis() % 100000), notification);
        scheduleAll(context);
    }

    public static Set<String> reminderTimes(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(
                "settings", Context.MODE_PRIVATE);
        return new HashSet<>(prefs.getStringSet(
                "reminder_times", new HashSet<>()));
    }

    public static void scheduleAll(Context context) {
        android.app.AlarmManager am = (android.app.AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        // Cancel every previous slot first so removed times
        // never leave a ghost alarm firing.
        for (int slot = 0; slot < 12; slot++) {
            Intent old = new Intent(context, ReminderReceiver.class);
            PendingIntent pending = PendingIntent.getBroadcast(
                    context, 1000 + slot, old,
                    PendingIntent.FLAG_NO_CREATE
                            | PendingIntent.FLAG_IMMUTABLE);
            if (pending != null) {
                am.cancel(pending);
                pending.cancel();
            }
        }
        int index = 0;
        for (String time : reminderTimes(context)) {
            String[] parts = time.split(":");
            if (parts.length != 2) continue;
            int hour;
            int minute;
            try {
                hour = Integer.parseInt(parts[0]);
                minute = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            Calendar next = Calendar.getInstance();
            next.set(Calendar.HOUR_OF_DAY, hour);
            next.set(Calendar.MINUTE, minute);
            next.set(Calendar.SECOND, 0);
            next.set(Calendar.MILLISECOND, 0);
            if (next.getTimeInMillis() <= System.currentTimeMillis()) {
                next.add(Calendar.DAY_OF_MONTH, 1);
            }
            Intent intent = new Intent(context, ReminderReceiver.class);
            PendingIntent pending = PendingIntent.getBroadcast(
                    context, 1000 + index, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            try {
                am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP,
                        next.getTimeInMillis(), pending);
            } catch (SecurityException ignored) {
                am.set(android.app.AlarmManager.RTC_WAKEUP,
                        next.getTimeInMillis(), pending);
            }
            index++;
        }
    }
}
