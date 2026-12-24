package com.antigem.loopmac;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/** Runs the step sequence in the background and hosts the floating control. */
public class MacroService extends Service {
    static final String ACTION_START = "com.antigem.loopmac.START";
    static final String ACTION_STOP = "com.antigem.loopmac.STOP";
    static final String ACTION_SHOW_OVERLAY = "com.antigem.loopmac.SHOW";
    static final String ACTION_HIDE_OVERLAY = "com.antigem.loopmac.HIDE";
    static final String PROGRESS = "com.antigem.loopmac.PROGRESS";

    private static final int NOTIFICATION_ID = 42;
    private static final String CHANNEL_ID = "loopmac";
    private static final float[] SPEEDS = {0.5f, 1f, 2f, 4f};

    private static volatile boolean running = false;
    private static volatile boolean paused = false;

    private HandlerThread worker;
    private Handler handler;
    private boolean announcedStop = false;

    private CameraManager cameraManager;
    private String torchId;
    private WindowManager windowManager;
    private View overlay;
    private WindowManager.LayoutParams overlayParams;

    private int jitter = 0;
    private float speedMult = 1f;
    private int totalSteps = 0;
    private int stepsDone = 0;
    private long runStart = 0;

    static boolean isActive() {
        return running;
    }

    static boolean isPaused() {
        return paused;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        startForeground(NOTIFICATION_ID, notification("Ready"));
        if (Store.getBool(this, "floating", true)) showOverlay();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null || intent.getAction() == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopLoop("Stopped.");
        } else if (ACTION_SHOW_OVERLAY.equals(action)) {
            showOverlay();
        } else if (ACTION_HIDE_OVERLAY.equals(action)) {
            hideOverlay();
        } else if (ACTION_START.equals(action)) {
            if (running) {
                paused = false;
                broadcast("Already running - resumed.");
            } else {
                startLoop();
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (!announcedStop) broadcast("Stopped.");
        broadcastProgress(0, 0, 0, 0, -1, true);
        running = false;
        paused = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (worker != null) worker.quit();
        setTorch(false);
        hideOverlay();
        stopForeground(true);
        super.onDestroy();
    }

    private void startLoop() {
        running = true;
        paused = false;
        announcedStop = false;
        jitter = Math.max(0, Store.getInt(this, "jitter", 0));
        int speedIndex = Store.getInt(this, "speed", 1);
        if (speedIndex < 0 || speedIndex >= SPEEDS.length) speedIndex = 1;
        speedMult = SPEEDS[speedIndex];
        stepsDone = 0;
        runStart = System.currentTimeMillis();

        worker = new HandlerThread("loopmac-worker");
        worker.start();
        handler = new Handler(worker.getLooper());
        handler.post(new Runnable() {
            @Override
            public void run() {
                runLoop();
            }
        });
        if (Store.getBool(this, "floating", true)) showOverlay();
        broadcast("Loop started.");
    }

    private void runLoop() {
        final ArrayList<Step> steps = Store.loadSteps(this);
        final int repeats = Store.getInt(this, "loops", 0);
        final int between = Math.max(0, Store.getInt(this, "delay", 500));
        totalSteps = steps.size();
        int iteration = 0;
        try {
            while (running) {
                iteration++;
                broadcast("Round " + iteration + (repeats > 0 ? " / " + repeats : ""));
                broadcastProgress(iteration, 0, repeats, totalSteps,
                        estimateEta(iteration, 0, repeats), false);
                for (int i = 0; i < steps.size() && running; i++) {
                    while (paused && running) sleep(150);
                    if (!running) break;
                    doStep(steps.get(i));
                    stepsDone++;
                    timedSleep(between);
                    broadcastProgress(iteration, i + 1, repeats, totalSteps,
                            estimateEta(iteration, i + 1, repeats), false);
                }
                if (repeats > 0 && iteration >= repeats) break;
            }
        } finally {
            if (running) {
                broadcast("Finished after " + iteration + " round(s).");
                announcedStop = true;
                stopSelf();
            }
        }
    }

    private long estimateEta(int round, int doneInRound, int repeats) {
        if (repeats <= 0 || stepsDone <= 0) return -1;
        long elapsed = System.currentTimeMillis() - runStart;
        long avg = Math.max(1, (long) (elapsed / (double) stepsDone));
        long remaining = (long) (repeats - round) * totalSteps + (totalSteps - doneInRound);
        return Math.max(0, avg * remaining);
    }

    private void timedSleep(long baseMs) {
        long delta = jitter > 0 ? (long) (Math.random() * 2 * jitter) - jitter : 0;
        sleep(Math.max(0, Math.round((baseMs + delta) / speedMult)));
    }

    private int timedDuration(int baseMs) {
        return Math.max(20, Math.round(baseMs / speedMult));
    }

    private void doStep(Step step) {
        MacroAccessibilityService svc = MacroAccessibilityService.instance;
        switch (step.type) {
            case Step.TAP:
                if (svc == null) {
                    broadcast("Accessibility service is off - tap skipped.");
                } else {
                    svc.tap(step.x, step.y);
                    broadcast("Tap " + step.x + "," + step.y);
                }
                break;
            case Step.SWIPE:
                if (svc == null) {
                    broadcast("Accessibility service is off - swipe skipped.");
                } else {
                    svc.swipe(step.x, step.y, step.x2, step.y2, timedDuration(step.durationMs));
                    broadcast("Swipe " + step.x + "," + step.y + " → " + step.x2 + "," + step.y2);
                }
                break;
            case Step.LONG_PRESS:
                if (svc == null) {
                    broadcast("Accessibility service is off - long press skipped.");
                } else {
                    svc.longPress(step.x, step.y, timedDuration(step.durationMs));
                    broadcast("Long press " + step.x + "," + step.y);
                }
                break;
            case Step.TEXT:
                if (svc == null) {
                    broadcast("Accessibility service is off - text skipped.");
                } else if (svc.typeText(step.text)) {
                    broadcast("Typed text");
                } else {
                    broadcast("No focused text field for typing.");
                }
                break;
            case Step.MESSAGE:
                if (svc == null) {
                    broadcast("Accessibility service is off - message burst skipped.");
                } else {
                    sendMessages(step);
                }
                break;
            case Step.FLASH:
                if (step.flashMode == Step.FLASH_OFF) {
                    setTorch(false);
                    broadcast("Flashlight off");
                } else {
                    setTorch(true);
                    broadcast("Flashlight on");
                    if (step.flashMode == Step.FLASH_BLINK) {
                        timedSleep(step.flashMs);
                        setTorch(false);
                    }
                }
                break;
            case Step.OPEN: {
                Intent launch = getPackageManager().getLaunchIntentForPackage(step.pkg);
                if (launch == null) {
                    broadcast("Cannot open " + step.pkg);
                } else {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                    broadcast("Opened " + (step.name.isEmpty() ? step.pkg : step.name));
                }
                break;
            }
            case Step.WAIT:
            default:
                timedSleep(step.waitMs);
                broadcast("Waited " + step.waitMs + " ms");
                break;
        }
    }

    private void sendMessages(Step step) {
        MacroAccessibilityService svc = MacroAccessibilityService.instance;
        if (svc == null) return;
        int count = Math.max(1, Math.min(50, step.msgCount));
        int sent = 0;
        for (int i = 0; i < count && running; i++) {
            while (paused && running) sleep(150);
            if (!running) break;
            if (!svc.typeText(step.text)) {
                broadcast("No focused text field - message burst stopped.");
                break;
            }
            boolean clicked = svc.clickSendButton();
            if (!clicked && step.useSendPoint) {
                svc.tap(step.sendX, step.sendY);
                clicked = true;
            }
            if (!clicked) {
                broadcast("Send button not found - set a send point for this step.");
                break;
            }
            sent++;
            timedSleep(Math.max(20, step.msgDelayMs));
        }
        broadcast("Message burst: " + sent + " sent.");
    }

    private void setTorch(boolean on) {
        if (cameraManager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (on) broadcast("Camera permission missing - flashlight skipped.");
            return;
        }
        try {
            if (torchId == null) {
                for (String id : cameraManager.getCameraIdList()) {
                    Boolean flash = cameraManager.getCameraCharacteristics(id)
                            .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (Boolean.TRUE.equals(flash)) {
                        torchId = id;
                        break;
                    }
                }
            }
            if (torchId != null) cameraManager.setTorchMode(torchId, on);
            else if (on) broadcast("No flashlight found on this device.");
        } catch (Exception e) {
            if (on) broadcast("Flashlight error: " + e.getMessage());
        }
    }

    private void stopLoop(String message) {
        broadcast(message);
        announcedStop = true;
        stopSelf();
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void broadcast(String text) {
        Intent intent = new Intent(MainActivity.STATUS);
        intent.setPackage(getPackageName());
        intent.putExtra("text", text);
        sendBroadcast(intent);
    }

    private void broadcastProgress(int round, int step, int repeats, int stepCount,
                                   long etaMs, boolean reset) {
        Intent intent = new Intent(PROGRESS);
        intent.setPackage(getPackageName());
        intent.putExtra("reset", reset);
        intent.putExtra("round", round);
        intent.putExtra("repeats", repeats);
        intent.putExtra("step", step);
        intent.putExtra("stepCount", stepCount);
        intent.putExtra("etaMs", etaMs);
        intent.putExtra("paused", paused);
        sendBroadcast(intent);
    }

    private Notification notification(String text) {
        Intent stopIntent = new Intent(this, StopReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent stopPending = PendingIntent.getBroadcast(this, 1, stopIntent, flags);
        PendingIntent openPending = PendingIntent.getActivity(this, 2,
                new Intent(this, MainActivity.class), flags);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "LoopMac",
                    NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("LoopMac")
                .setContentText(text)
                .setContentIntent(openPending)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_delete, "Stop", stopPending);
        return builder.build();
    }

    private void showOverlay() {
        if (overlay != null || Build.VERSION.SDK_INT < 23 || !Settings.canDrawOverlays(this)) return;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(8);
        box.setPadding(pad, dp(4), pad, dp(4));
        GradientDrawable shell = new GradientDrawable();
        shell.setColor(0xED1F2937);
        shell.setCornerRadius(dp(28));
        shell.setStroke(1, 0x33FFFFFF);
        box.setBackground(shell);
        box.setElevation(dp(4));

        TextView handle = new TextView(this);
        handle.setText("⠿");
        handle.setTextSize(16);
        handle.setTextColor(0x99FFFFFF);
        handle.setPadding(dp(2), 0, dp(6), 0);
        box.addView(handle);

        Button play = control("▶", new View.OnClickListener() {
            public void onClick(View v) {
                paused = false;
                Toast.makeText(MacroService.this, "Resumed", Toast.LENGTH_SHORT).show();
            }
        });
        Button pause = control("❚❚", new View.OnClickListener() {
            public void onClick(View v) {
                paused = true;
                Toast.makeText(MacroService.this, "Paused", Toast.LENGTH_SHORT).show();
            }
        });
        Button stop = control("■", new View.OnClickListener() {
            public void onClick(View v) {
                stopLoop("Stopped from floating control.");
            }
        });
        box.addView(play);
        box.addView(pause);
        box.addView(stop);

        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        overlayParams.gravity = Gravity.TOP | Gravity.START;
        overlayParams.x = 24;
        overlayParams.y = 160;

        box.setOnTouchListener(new View.OnTouchListener() {
            int startX;
            int startY;
            float touchX;
            float touchY;

            public boolean onTouch(View v, MotionEvent event) {
                if (v != box) return false;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startX = overlayParams.x;
                    startY = overlayParams.y;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    overlayParams.x = startX + Math.round(event.getRawX() - touchX);
                    overlayParams.y = startY + Math.round(event.getRawY() - touchY);
                    try {
                        windowManager.updateViewLayout(box, overlayParams);
                    } catch (Exception ignored) {
                    }
                    return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(box, overlayParams);
            overlay = box;
        } catch (Exception e) {
            overlay = null;
            broadcast("Overlay failed: " + e.getMessage());
        }
    }

    private void hideOverlay() {
        if (overlay != null && windowManager != null) {
            try {
                windowManager.removeView(overlay);
            } catch (Exception ignored) {
            }
            overlay = null;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Button control(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setMinimumWidth(dp(48));
        b.setPadding(dp(2), dp(2), dp(2), dp(2));
        b.setOnClickListener(listener);
        return b;
    }
}
