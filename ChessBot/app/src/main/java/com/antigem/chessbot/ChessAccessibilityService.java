package com.antigem.chessbot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;

/**
 * Performs the actual piece move inside whichever chess app is on screen.
 * No screen content is read via accessibility — only gestures are dispatched.
 */
public class ChessAccessibilityService extends AccessibilityService {
    public static volatile ChessAccessibilityService INSTANCE = null;

    public static boolean isConnected() {
        return INSTANCE != null;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        INSTANCE = this;
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_VIEW_CLICKED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.notificationTimeout = 100;
        info.flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        setServiceInfo(info);
    }

    @Override
    public void onDestroy() {
        INSTANCE = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Gestures only; nothing to process here.
    }

    @Override
    public void onInterrupt() {}

    /**
     * Callback compatible with both real Android (onCompleted(boolean)) and
     * the trimmed compile-time stub (onCompleted(GestureDescription)).
     */
    public static abstract class GestureCb extends AccessibilityService.GestureResultCallback {
        public abstract void finished(boolean success);
        public void onCompleted(boolean success) { finished(success); }
        public void onCompleted(GestureDescription d) { finished(true); }
        public void onCancelled() { finished(false); }
        public void onCancelled(GestureDescription d) { finished(false); }
    }

    /** Drag one piece from (x1,y1) to (x2,y2). */
    public boolean drag(float x1, float y1, float x2, float y2, long durationMs,
                        GestureCb callback) {
        if (Build.VERSION.SDK_INT < 24) return false;
        Path path = new Path();
        path.moveTo(x1, y1);
        // A slight intermediate point makes the gesture reliable in most chess apps.
        path.lineTo((x1 + x2) * 0.5f, (y1 + y2) * 0.5f);
        path.lineTo(x2, y2);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, durationMs);
        GestureDescription.Builder builder = new GestureDescription.Builder().addStroke(stroke);
        return dispatchGesture(builder.build(), callback, new Handler(Looper.getMainLooper()));
    }

    /** Tap source, then tap destination (fallback for apps that support click-to-move). */
    public boolean tapTap(float x1, float y1, float x2, float y2,
                          GestureCb callback) {
        if (Build.VERSION.SDK_INT < 24) return false;
        Path a = new Path();
        a.moveTo(x1, y1);
        Path b = new Path();
        b.moveTo(x2, y2);
        GestureDescription.Builder builder = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(a, 0, 90))
                .addStroke(new GestureDescription.StrokeDescription(b, 220, 90));
        return dispatchGesture(builder.build(), callback, new Handler(Looper.getMainLooper()));
    }
}
