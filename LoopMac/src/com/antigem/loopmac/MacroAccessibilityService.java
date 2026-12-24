package com.antigem.loopmac;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Performs taps, gestures and text entry for the loop service. */
public class MacroAccessibilityService extends AccessibilityService {
    static MacroAccessibilityService instance;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    void tap(int x, int y) {
        Path path = new Path();
        path.moveTo(x, y);
        path.lineTo(x + 1, y + 1);
        runGesture(path, 60);
    }

    void swipe(int x1, int y1, int x2, int y2, int durationMs) {
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        runGesture(path, Math.max(30, durationMs));
    }

    void longPress(int x, int y, int durationMs) {
        Path path = new Path();
        path.moveTo(x, y);
        path.lineTo(x + 1, y + 1);
        runGesture(path, Math.max(100, durationMs));
    }

    /** Returns true when the text was set on a focused input field. */
    boolean typeText(String text) {
        AccessibilityNodeInfo node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (node == null && getRootInActiveWindow() != null) {
            node = getRootInActiveWindow().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        }
        if (node == null) return false;
        try {
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        } catch (Exception e) {
            return false;
        } finally {
            node.recycle();
        }
    }

    /** Finds a clickable Send/Submit control by its label or resource id. */
    boolean clickSendButton() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        ArrayList<AccessibilityNodeInfo> queue = new ArrayList<AccessibilityNodeInfo>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo node = queue.remove(0);
            if (node == null) continue;
            CharSequence label = node.getText();
            CharSequence description = node.getContentDescription();
            String id = node.getViewIdResourceName();
            String all = ((label == null ? "" : label.toString()) + " "
                    + (description == null ? "" : description.toString()) + " "
                    + (id == null ? "" : id)).toLowerCase(Locale.US);
            if (node.isClickable() && (all.contains("send") || all.contains("submit"))) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            for (int i = 0; i < node.getChildCount(); i++) queue.add(node.getChild(i));
        }
        return false;
    }

    private void runGesture(Path path, int durationMs) {
        if (instance == null) return;
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, durationMs))
                .build();
        final CountDownLatch done = new CountDownLatch(1);
        GestureResultCallback callback = new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription description) {
                done.countDown();
            }

            @Override
            public void onCancelled(GestureDescription description) {
                done.countDown();
            }
        };
        boolean dispatched = dispatchGesture(gesture, callback, null);
        if (dispatched) {
            try {
                done.await(durationMs + 1000, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
