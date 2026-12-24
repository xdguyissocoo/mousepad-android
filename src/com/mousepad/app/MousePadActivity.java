package com.mousepad.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.mousepad.app.DeviceInfo;

public class MousePadActivity extends Activity implements MousePadService.Listener {
    private MousePadService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private View mousePad;
    private float sensitivity = 1.0f;
    private TextView statusText;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            h.postDelayed(this, 16); // ~60fps for smooth movement
        }
    };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            svc = ((MousePadService.LocalBinder) binder).get();
            svc.setListener(MousePadActivity.this);
            refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name) { svc = null; }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Set up fullscreen, immersive mode
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        // Set content view immediately
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0A0A);
        int p = Ui.dp(this, 16);
        root.setPadding(p, p, p, p);

        // Connection status at top
        LinearLayout statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setBackgroundColor(0xFF141418);
        statusBar.setPadding(p, p, p, p);
        statusText = new TextView(this);
        statusText.setText("Starting service...");
        statusText.setTextColor(Ui.TEXT);
        statusText.setTextSize(14);
        statusBar.addView(statusText);
        root.addView(statusBar);

        // The mouse pad - takes most of the screen
        LinearLayout padContainer = new LinearLayout(this);
        padContainer.setOrientation(LinearLayout.VERTICAL);
        padContainer.setBackgroundColor(0xFF101012);

        TextView padTitle = new TextView(this);
        padTitle.setText("Mouse Pad - Fullscreen Control");
        padTitle.setTextColor(Ui.TEXT);
        padTitle.setTextSize(18);
        padTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        padTitle.setPadding(0, 0, 0, Ui.dp(this, 8));
        padContainer.addView(padTitle);

        mousePad = new View(this);
        LinearLayout.LayoutParams mpParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        );
        mousePad.setLayoutParams(mpParams);
        // Dark background with subtle border
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(0xFF151518);
        gd.setCornerRadius(Ui.dp(this, 0));
        gd.setStroke(Ui.dp(this, 2), 0xFF444444);
        mousePad.setBackground(gd);

        // Touch listener for mouse movement
        mousePad.setOnTouchListener((v, event) -> {
            if (svc == null || !svc.isConnected()) {
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_MOVE || event.getAction() == MotionEvent.ACTION_DOWN) {
                // Get touch position as percentages (0.0 to 1.0)
                float x = event.getX() / Math.max(1, v.getWidth());
                float y = event.getY() / Math.max(1, v.getHeight());

                // Apply sensitivity scaling
                // Sensitivity > 1: larger cursor movement for same touch movement
                // Sensitivity < 1: smaller cursor movement
                float sx = Math.min(1.0f, Math.max(0.0f, x * sensitivity * 2.0f));
                float sy = Math.min(1.0f, Math.max(0.0f, y * sensitivity * 2.0f));

                // Send remote tap to PC
                svc.sendRemoteTap(sx, sy);

                // Update status with current position
                statusText.setText("Position: " + String.format("%.1f%%", sx*100) + ", " + String.format("%.1f%%", sy*100));
            }
            return true;
        });
        padContainer.addView(mousePad);

        // Sensitivity control row
        LinearLayout sensitivityRow = new LinearLayout(this);
        sensitivityRow.setOrientation(LinearLayout.HORIZONTAL);
        sensitivityRow.setPadding(0, Ui.dp(this, 8), 0, 0);
        sensitivityRow.setBackgroundColor(0xFF1C1C22);

        TextView sensitivityLabel = new TextView(this);
        sensitivityLabel.setText("Sensitivity: " + String.format("%.1f", sensitivity) + "x");
        sensitivityLabel.setTextColor(Ui.MUTED);
        sensitivityLabel.setTextSize(12);
        sensitivityLabel.setWidth(0);
        sensitivityLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout sensitivityMinus = new LinearLayout(this);
        sensitivityMinus.setOnClickListener(v -> {
            sensitivity = Math.max(0.1f, sensitivity - 0.1f);
            sensitivityLabel.setText("Sensitivity: " + String.format("%.1f", sensitivity) + "x");
            Toast.makeText(this, "Sensitivity set to " + String.format("%.1f", sensitivity) + "x", Toast.LENGTH_SHORT).show();
        });
        android.graphics.drawable.GradientDrawable minusGd = new android.graphics.drawable.GradientDrawable();
        minusGd.setColor(0xFF2A2A30);
        minusGd.setCornerRadius(Ui.dp(this, 8));
        sensitivityMinus.setBackground(minusGd);
        sensitivityMinus.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        TextView minusText = new TextView(this);
        minusText.setText("-");
        minusText.setTextColor(Ui.TEXT);
        minusText.setTextSize(14);
        sensitivityMinus.addView(minusText);

        LinearLayout sensitivityPlus = new LinearLayout(this);
        sensitivityPlus.setOnClickListener(v -> {
            sensitivity = Math.min(3.0f, sensitivity + 0.1f);
            sensitivityLabel.setText("Sensitivity: " + String.format("%.1f", sensitivity) + "x");
            Toast.makeText(this, "Sensitivity set to " + String.format("%.1f", sensitivity) + "x", Toast.LENGTH_SHORT).show();
        });
        android.graphics.drawable.GradientDrawable plusGd = new android.graphics.drawable.GradientDrawable();
        plusGd.setColor(0xFF2A2A30);
        plusGd.setCornerRadius(Ui.dp(this, 8));
        sensitivityPlus.setBackground(plusGd);
        sensitivityPlus.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        TextView plusText = new TextView(this);
        plusText.setText("+");
        plusText.setTextColor(Ui.TEXT);
        plusText.setTextSize(14);
        sensitivityPlus.addView(plusText);

        sensitivityRow.addView(sensitivityLabel);
        sensitivityRow.addView(sensitivityMinus);
        sensitivityRow.addView(sensitivityPlus);
        padContainer.addView(sensitivityRow);

        root.addView(padContainer);

        setContentView(root);

        // Start linkctrl service
        startService(new Intent(this, MousePadService.class));
        bindService(new Intent(this, MousePadService.class), conn, BIND_AUTO_CREATE);

        h.post(tick);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacks(tick);
        try { if (svc != null) svc.setListener(null); unbindService(conn); } catch (Exception ignored) {}
    }

    private void refresh() {
        runOnUiThread(() -> {
            if (svc != null) {
                boolean connected = svc.isConnected();
                statusText.setText(connected ? "Connected" : "Disconnected - on same Wi-Fi network");
                if (!connected) {
                    Toast.makeText(this, "Not connected. Ensure PC is running MousePad on same network.", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    // Listener callbacks - required by interface
    @Override public void onStateChanged() { runOnUiThread(this::refresh); }
    @Override public void onLog(String msg) { }
    @Override public void onPairRequest(MousePadService.DeviceInfo device, String code) { }
    @Override public void onPairResult(boolean ok, String msg) { runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()); }
    @Override public void onConnected(MousePadService.DeviceInfo device) { runOnUiThread(() -> { refresh(); Toast.makeText(this, "Connected to " + device.name, Toast.LENGTH_LONG).show()); }; }
    @Override public void onDisconnected(String reason) { runOnUiThread(() -> { refresh(); Toast.makeText(this, "Disconnected: " + reason, Toast.LENGTH_LONG).show(); }); }
    @Override public void onMessage(String from, String text) { }
    @Override public void onFileMeta(String from, String name, long size) { }
}