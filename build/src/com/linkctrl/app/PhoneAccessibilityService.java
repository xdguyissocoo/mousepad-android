package com.linkctrl.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Path;
import android.os.Build;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

/**
 * Injects touch gestures and system actions from the local LINKCTRL control channel.
 * Must be enabled by the owner in Android Accessibility settings.
 */
public class PhoneAccessibilityService extends AccessibilityService {
    private static volatile PhoneAccessibilityService instance;
    public static PhoneAccessibilityService getInstance() { return instance; }

    public static boolean isEnabled(Context ctx) {
        try {
            String s = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (s == null) return false;
            String flat = new ComponentName(ctx, PhoneAccessibilityService.class).flattenToString();
            for (String part : s.split(":")) {
                if (part.trim().equals(flat) || part.trim().startsWith(flat + "/")) return true;
                if (part.trim().contains("com.linkctrl.app/" + PhoneAccessibilityService.class.getSimpleName())) return true;
            }
            return false;
        } catch (Exception e) { return false; }
    }

    @Override public void onServiceConnected() { instance = this; }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    public boolean tap(float x, float y) {
        if (Build.VERSION.SDK_INT < 24) return false;
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription.StrokeDescription sd = new GestureDescription.StrokeDescription(p, 0, 80);
        GestureDescription gd = new GestureDescription.Builder().addStroke(sd).build();
        return dispatchGesture(gd, null, null);
    }

    public boolean swipe(float x1, float y1, float x2, float y2, long duration) {
        if (Build.VERSION.SDK_INT < 24) return false;
        long d = Math.max(120, Math.min(1400, duration));
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        GestureDescription.StrokeDescription sd = new GestureDescription.StrokeDescription(p, 0, d);
        GestureDescription gd = new GestureDescription.Builder().addStroke(sd).build();
        return dispatchGesture(gd, null, null);
    }

    /**
     * Dispatches a continuous drag whose per-segment timing matches the real
     * elapsed time between PC pointer events. Uses continueStroke so the touch
     * stays down for the entire gesture (needed for scrolling, sliders, dragging).
     */
    public boolean gesturePath(float[] xs, float[] ys, long[] ts) {
        if (Build.VERSION.SDK_INT < 24 || xs == null || ys == null || xs.length < 2)
            return tap(xs != null && xs.length > 0 ? xs[0] : 0f, ys != null && ys.length > 0 ? ys[0] : 0f);

        // Downsample to at most 24 points while preserving start and end
        final int maxPts = 24;
        int n = xs.length;
        if (n > maxPts) {
            float[] nx = new float[maxPts], ny = new float[maxPts];
            long[] nt = (ts != null && ts.length == n) ? new long[maxPts] : null;
            for (int k = 0; k < maxPts; k++) {
                int idx = Math.round(k * (n - 1) / (float) (maxPts - 1));
                nx[k] = xs[idx]; ny[k] = ys[idx];
                if (nt != null) nt[k] = ts[idx];
            }
            xs = nx; ys = ny; ts = nt; n = maxPts;
        }

        boolean timed = ts != null && ts.length == n;
        long rawTotal = timed ? Math.max(1, ts[n - 1] - ts[0]) : (long) (n - 1) * 60L;
        double scale = Math.max(120.0 / rawTotal, Math.min(1.0, 5000.0 / rawTotal));

        GestureDescription.Builder b = new GestureDescription.Builder();
        long cursor = 0;
        for (int i = 1; i < n; i++) {
            long rawDur = timed ? Math.max(1, ts[i] - ts[i - 1]) : 60L;
            long dur = Math.max(16, Math.min(600, (long) Math.round(rawDur * scale)));
            Path seg = new Path();
            seg.moveTo(xs[i - 1], ys[i - 1]);
            seg.lineTo(xs[i], ys[i]);
            b.addStroke(new GestureDescription.StrokeDescription(seg, cursor, dur, i > 1));
            cursor += dur;
            if (cursor >= 5000) break;
        }
        if (cursor < 70) return tap(xs[0], ys[0]);
        return dispatchGesture(b.build(), null, null);
    }

    public boolean key(String key) {
        if (key == null) return false;
        switch (key.toLowerCase()) {
            case "back": return performGlobalAction(GLOBAL_ACTION_BACK);
            case "home": return performGlobalAction(GLOBAL_ACTION_HOME);
            case "recents": case "recent": return performGlobalAction(GLOBAL_ACTION_RECENTS);
            case "notifications": return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
            case "quick_settings": case "settings": return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            case "power": case "lock":
                if (Build.VERSION.SDK_INT >= 28) return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                return false;
            default: return false;
        }
    }

}
