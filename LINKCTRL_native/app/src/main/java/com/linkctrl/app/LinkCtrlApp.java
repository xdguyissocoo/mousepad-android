package com.linkctrl.app;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;

public class LinkCtrlApp extends Application {
    public static final String CH_SERVICE = "linkctrl_service";
    public static final String CH_EVENTS = "linkctrl_events";

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            NotificationChannel svc = new NotificationChannel(CH_SERVICE, "LINKCTRL Service", NotificationManager.IMPORTANCE_LOW);
            svc.setDescription("Keeps LINKCTRL active for local connections");
            NotificationChannel ev = new NotificationChannel(CH_EVENTS, "LINKCTRL Events", NotificationManager.IMPORTANCE_HIGH);
            ev.setDescription("Connection and security alerts");
            nm.createNotificationChannel(svc);
            nm.createNotificationChannel(ev);
        }
    }
}
