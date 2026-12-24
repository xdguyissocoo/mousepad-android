package com.antigem.loopmac;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Notification "Stop" action. */
public class StopReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        context.stopService(new Intent(context, MacroService.class));
    }
}
