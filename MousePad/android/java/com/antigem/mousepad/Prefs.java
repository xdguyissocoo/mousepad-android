package com.antigem.mousepad;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("mousepad", Context.MODE_PRIVATE);
        if (deviceId() == null) {
            String id = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            sp.edit().putString("device_id", id).apply();
        }
    }

    public String deviceId() { return sp.getString("device_id", null); }

    public String deviceName() { return sp.getString("device_name", "Phone Pad"); }
    public void setDeviceName(String n) { sp.edit().putString("device_name", n).apply(); }

    /** 0.25 .. 4.0, default 1.0 */
    public float sensitivity() { return sp.getFloat("sensitivity", 1.0f); }
    public void setSensitivity(float v) { sp.edit().putFloat("sensitivity", Math.max(0.25f, Math.min(4.0f, v))).apply(); }

    public boolean invertY() { return sp.getBoolean("invert_y", false); }
    public void setInvertY(boolean v) { sp.edit().putBoolean("invert_y", v).apply(); }

    /** true = 28-byte UDP datagrams (fastest), false = TCP line fallback */
    public boolean fastUdp() { return sp.getBoolean("fast_udp", true); }
    public void setFastUdp(boolean v) { sp.edit().putBoolean("fast_udp", v).apply(); }

    public boolean haptics() { return sp.getBoolean("haptics", true); }
    public void setHaptics(boolean v) { sp.edit().putBoolean("haptics", v).apply(); }

    public boolean keepScreenOn() { return sp.getBoolean("keep_screen_on", true); }
    public void setKeepScreenOn(boolean v) { sp.edit().putBoolean("keep_screen_on", v).apply(); }

    public boolean startFullscreen() { return sp.getBoolean("start_fullscreen", false); }
    public void setStartFullscreen(boolean v) { sp.edit().putBoolean("start_fullscreen", v).apply(); }

    public boolean showGrid() { return sp.getBoolean("show_grid", true); }
    public void setShowGrid(boolean v) { sp.edit().putBoolean("show_grid", v).apply(); }

    public boolean showLatency() { return sp.getBoolean("show_latency", true); }
    public void setShowLatency(boolean v) { sp.edit().putBoolean("show_latency", v).apply(); }

    public boolean localOnly() { return sp.getBoolean("local_only", true); }
    public void setLocalOnly(boolean v) { sp.edit().putBoolean("local_only", v).apply(); }

    public boolean allowIncoming() { return sp.getBoolean("allow_incoming", true); }
    public void setAllowIncoming(boolean v) { sp.edit().putBoolean("allow_incoming", v).apply(); }

    public int clickButtonSize() { return sp.getInt("click_btn_size", 64); }
    public void setClickButtonSize(int dp) { sp.edit().putInt("click_btn_size", Math.max(44, Math.min(96, dp))).apply(); }

    public int discoveryPort() { return sp.getInt("discovery_port", Protocol.UDP_DISCOVERY_PORT); }
    public int pairPort() { return sp.getInt("pair_port", Protocol.TCP_PAIR_PORT); }
    public int inputPort() { return sp.getInt("input_port", Protocol.UDP_INPUT_PORT); }

    public String lastIp() { return sp.getString("last_ip", ""); }
    public void setLastIp(String ip) { sp.edit().putString("last_ip", ip == null ? "" : ip).apply(); }

    public void reset() {
        sp.edit().clear().putString("device_id", deviceId()).apply();
    }
}
