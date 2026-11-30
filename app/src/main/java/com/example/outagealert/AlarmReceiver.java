package com.example.outagealert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Scheduler.scheduleNext(c);
        try {
            c.startForegroundService(new Intent(c, CheckService.class));
        } catch (RuntimeException e) {
            Notifier.show(c, 1, "Check did not run", "Open the app and tap Check now.");
        }
    }
}
