package com.mousepad.app;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    private static final String NAME = "linkctrl";
    private final SharedPreferences sp;

    public Prefs(Context ctx) { sp = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE); }

    public String deviceName() { return sp.getString("device_name", android.os.Build.MODEL); }
    public void setDeviceName(String v) { sp.edit().putString("device_name", v).apply(); }

    public boolean localModeOnly() { return sp.getBoolean("local_only", true); }
    public void setLocalModeOnly(boolean v) { sp.edit().putBoolean("local_only", v).apply(); }

    public boolean requireApproval() { return sp.getBoolean("require_approval", true); }
    public void setRequireApproval(boolean v) { sp.edit().putBoolean("require_approval", v).apply(); }

    public boolean notifications() { return sp.getBoolean("notifications", true); }
    public void setNotifications(boolean v) { sp.edit().putBoolean("notifications", v).apply(); }

    public boolean autoLock() { return sp.getBoolean("auto_lock", true); }
    public void setAutoLock(boolean v) { sp.edit().putBoolean("auto_lock", v).apply(); }

    public int port() { return sp.getInt("port", 17831); }
    public void setPort(int v) { sp.edit().putInt("port", v).apply(); }
}
