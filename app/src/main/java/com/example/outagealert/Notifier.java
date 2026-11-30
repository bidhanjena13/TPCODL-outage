package com.example.outagealert;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class Notifier {
    static Notification.Builder builder(Context c, String channel, int importance) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(channel,
                channel.equals("alerts") ? "Outage alerts" : "Checking", importance));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentIntent(open);
    }

    static void show(Context c, int id, String title, String text) {
        c.getSystemService(NotificationManager.class).notify(id,
                builder(c, "alerts", NotificationManager.IMPORTANCE_HIGH)
                        .setContentTitle(title)
                        .setContentText(text)
                        .setStyle(new Notification.BigTextStyle().bigText(text))
                        .setAutoCancel(true)
                        .build());
    }
}
