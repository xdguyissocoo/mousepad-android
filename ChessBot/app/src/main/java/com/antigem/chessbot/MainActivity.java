package com.antigem.chessbot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQ_CAPTURE = 1001;
    private static final int REQ_OVERLAY = 1002;
    private static final int REQ_NOTIF = 1003;
    private static final int[] THINK_TIMES = {500, 800, 1200, 1800, 2500};

    private TextView statusText;
    private View statusDot;
    private TextView permOverlay, permCapture, permAccessibility, calStatus;
    private Button btnWhite, btnBlack, btnStart;
    private Spinner thinkSpinner;
    private Switch autoSwitch;
    private LinearLayout crashCard;
    private TextView crashText;
    private boolean askedNotif = false;
    private boolean pendingStart = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            buildUi();
            loadPrefs();
            refreshStatus();
        } catch (Throwable t) {
            CrashLogger.log(this, "MainActivity.onCreate", t);
            Toast.makeText(this, "UI error: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return tv;
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(0xFFFFFFFF);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF3F6FB);
        root.setPadding(dp(18), dp(28), dp(18), dp(32));

        root.addView(label("♞  Chess AI", 26, 0xFF1B2C8C, true));
        root.addView(label("Offline Stockfish 16 · reads the visible board and moves your piece automatically.", 13, 0xFF5A6577, false));
        setMargins((View) root.getChildAt(1), 0, 6, 0, 14);

        // Status
        LinearLayout statusCard = card();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        statusDot.setBackgroundResource(R.drawable.dot_gray);
        row.addView(statusDot, new LinearLayout.LayoutParams(dp(12), dp(12)));
        statusText = label("Not running", 15, 0xFF444444, true);
        statusText.setPadding(dp(10), 0, 0, 0);
        row.addView(statusText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(row);
        root.addView(statusCard);

        // Controls
        LinearLayout ctrl = card();
        ctrl.addView(label("Play as", 14, 0xFF1B2C8C, true));
        LinearLayout sideRow = new LinearLayout(this);
        sideRow.setOrientation(LinearLayout.HORIZONTAL);
        btnWhite = button("White");
        btnBlack = button("Black");
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        blp.rightMargin = dp(8);
        btnWhite.setLayoutParams(blp);
        btnBlack.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sideRow.addView(btnWhite);
        sideRow.addView(btnBlack);
        ctrl.addView(sideRow);
        setMargins(sideRow, 0, 8, 0, 12);

        ctrl.addView(label("Engine thinking time", 14, 0xFF1B2C8C, true));
        String[] times = {"0.5 s (fast)", "0.8 s", "1.2 s (recommended)", "1.8 s", "2.5 s (strongest)"};
        thinkSpinner = new Spinner(this);
        thinkSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, times));
        ctrl.addView(thinkSpinner);

        autoSwitch = new Switch(this);
        autoSwitch.setText("Auto-move the piece via Accessibility");
        autoSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        autoSwitch.setTextColor(0xFF202124);
        setMargins(autoSwitch, 0, 12, 0, 0);
        ctrl.addView(autoSwitch);
        root.addView(ctrl);

        // Start / stop
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        btnStart = button("Start Chess AI");
        btnStart.setBackgroundColor(0xFF1B2C8C);
        btnStart.setTextColor(Color.WHITE);
        Button stopBtn = button("Stop");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        slp.rightMargin = dp(8);
        btnStart.setLayoutParams(slp);
        stopBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(85), LinearLayout.LayoutParams.WRAP_CONTENT));
        actions.addView(btnStart);
        actions.addView(stopBtn);
        root.addView(actions);

        // Permissions + calibration
        LinearLayout info = card();
        info.addView(label("Setup status", 15, 0xFF1B2C8C, true));
        permOverlay = label("", 13, 0xFF444444, false);
        permCapture = label("", 13, 0xFF444444, false);
        permAccessibility = label("", 13, 0xFF444444, false);
        calStatus = label("", 13, 0xFF444444, false);
        info.addView(permOverlay);
        info.addView(permCapture);
        info.addView(permAccessibility);
        info.addView(calStatus);

        Button accBtn = button("Enable Accessibility for auto-move");
        accBtn.setOnClickListener(v -> showAccessibilityGuide());
        info.addView(accBtn);

        Button recalBtn = button("Reset learned board / Calibrate again");
        recalBtn.setOnClickListener(v -> {
            Prefs.clearCalibration(this);
            calStatus.setText("Board learning: not calibrated");
            Toast.makeText(this, "Board learning reset. Show the starting position and tap ♞.", Toast.LENGTH_LONG).show();
            if (ChessBotService.RUNNING) {
                Intent svc = new Intent(this, ChessBotService.class);
                svc.setAction(ChessBotService.ACTION_CALIBRATE);
                startService(svc);
            }
        });
        info.addView(recalBtn);
        root.addView(info);

        // How to use
        LinearLayout how = card();
        how.addView(label("How to use", 15, 0xFF1B2C8C, true));
        how.addView(label(
                "1. Grant Display over other apps, Screen capture and Accessibility.\n"
                + "2. Open your chess app and show the standard starting position.\n"
                + "3. Tap Start here, then tap the floating ♞ button once to learn the board theme.\n"
                + "4. Play your opponent's move, then tap ♞ on your turn: Stockfish shows the best move and moves the piece.\n"
                + "5. If a board is not detected, use \"Select board manually\".",
                13, 0xFF3C4658, false));
        root.addView(how);

        // Crash card
        crashCard = card();
        crashCard.setVisibility(View.GONE);
        crashCard.addView(label("Last error", 14, 0xFFB3261E, true));
        crashText = label("", 11, 0xFF444444, false);
        crashCard.addView(crashText);
        LinearLayout crow = new LinearLayout(this);
        Button copy = button("Copy error");
        Button clear = button("Clear");
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("chessbot-error", crashText.getText()));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        });
        clear.setOnClickListener(v -> {
            CrashLogger.clear(this);
            crashCard.setVisibility(View.GONE);
        });
        crow.addView(copy);
        crow.addView(clear);
        crashCard.addView(crow);
        root.addView(crashCard);

        scroll.addView(root);
        setContentView(scroll);

        btnStart.setOnClickListener(v -> startFlow());
        stopBtn.setOnClickListener(v -> {
            stopService(new Intent(this, ChessBotService.class));
            refreshStatus();
            Toast.makeText(this, "Chess AI stopped", Toast.LENGTH_SHORT).show();
        });
        btnWhite.setOnClickListener(v -> {
            Prefs.setUserWhite(this, true);
            updateSideButtons();
        });
        btnBlack.setOnClickListener(v -> {
            Prefs.setUserWhite(this, false);
            updateSideButtons();
        });
        autoSwitch.setOnCheckedChangeListener((v, checked) -> Prefs.setAutoMove(this, checked));
        thinkSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int pos, long id) {
                Prefs.setThinkMs(MainActivity.this, THINK_TIMES[pos]);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
    }

    private void setMargins(View v, int l, int t, int r, int b) {
        if (v.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(l, t, r, b);
        }
    }

    private void loadPrefs() {
        btnWhite.setSelected(Prefs.userIsWhite(this));
        updateSideButtons();
        autoSwitch.setChecked(Prefs.autoMove(this));
        int ms = Prefs.thinkMs(this);
        for (int i = 0; i < THINK_TIMES.length; i++) {
            if (THINK_TIMES[i] == ms) { thinkSpinner.setSelection(i); break; }
        }
        String log = CrashLogger.read(this);
        if (log != null && !log.trim().isEmpty()) {
            crashText.setText(log.trim());
            crashCard.setVisibility(View.VISIBLE);
        }
    }

    private void updateSideButtons() {
        boolean white = Prefs.userIsWhite(this);
        btnWhite.setBackgroundColor(white ? 0xFF1B2C8C : 0xFFE3E8F2);
        btnWhite.setTextColor(white ? Color.WHITE : 0xFF555555);
        btnBlack.setBackgroundColor(white ? 0xFFE3E8F2 : 0xFF1B2C8C);
        btnBlack.setTextColor(white ? 0xFF555555 : Color.WHITE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        if (statusText == null) return;
        if (ChessBotService.RUNNING) {
            statusText.setText(ChessBotService.HAS_PROJECTION
                    ? "Running — tap ♞ on your turn"
                    : "Running — tap Start to grant screen capture");
            statusText.setTextColor(0xFF1B7A36);
            statusDot.setBackgroundResource(R.drawable.dot_green);
        } else {
            statusText.setText("Not running");
            statusText.setTextColor(0xFF777777);
            statusDot.setBackgroundResource(R.drawable.dot_gray);
        }
        SharedPreferences sp = getSharedPreferences(Prefs.NAME, MODE_PRIVATE);
        boolean overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        boolean captured = ChessBotService.HAS_PROJECTION;
        boolean acc = ChessAccessibilityService.isConnected();
        boolean calibrated = sp.getString(Prefs.KEY_CALIBRATION, "").length() > 10;
        permOverlay.setText((overlay ? "✓ " : "○ ") + "Display over other apps"
                + (overlay ? "" : " (required for the floating button)"));
        permCapture.setText((captured ? "✓ " : "○ ") + "Screen capture"
                + (captured ? "" : " (granted when you tap Start)"));
        permAccessibility.setText((acc ? "✓ " : "○ ") + "Accessibility for auto-move"
                + (acc ? "" : " (optional — arrow still shown without it)"));
        calStatus.setText((calibrated ? "✓ " : "○ ") + "Board theme calibration"
                + (calibrated ? "" : " (tap ♞ on the starting position to learn)"));
    }

    private void showAccessibilityGuide() {
        new AlertDialog.Builder(this)
                .setTitle("Enable auto-move")
                .setMessage("1. Open Settings → Accessibility → Installed apps → Chess AI.\n"
                        + "2. On Android 13+, sideloaded apps hide the toggle. Tap \"Allow restricted settings\" on the app's details page first, then go back.\n"
                        + "3. Turn on \"Chess AI\" and allow it to perform gestures.\n\n"
                        + "Accessibility is used only to drag your piece in the chess app — never to read messages or other screen content.")
                .setPositiveButton("Open Accessibility settings", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Throwable t) {
                        Toast.makeText(this, "Open Settings → Accessibility manually", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void startFlow() {
        try {
            if (!askedNotif && Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                askedNotif = true;
                pendingStart = true;
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                return;
            }
            continueStart();
        } catch (Throwable t) {
            CrashLogger.log(this, "startFlow", t);
            Toast.makeText(this, "Could not start: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void continueStart() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow \"Display over other apps\" for Chess AI", Toast.LENGTH_LONG).show();
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())), REQ_OVERLAY);
            } catch (Throwable t) {
                Toast.makeText(this, "Settings → Apps → Chess AI → Display over other apps", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (ChessBotService.RUNNING && ChessBotService.HAS_PROJECTION) {
            Intent svc = new Intent(this, ChessBotService.class);
            svc.setAction(ChessBotService.ACTION_SHOW_BUBBLE);
            startService(svc);
            refreshStatus();
            Toast.makeText(this, "Chess AI already running — bubble shown", Toast.LENGTH_SHORT).show();
            new Handler(Looper.getMainLooper()).postDelayed(() -> moveTaskToBack(true), 700);
            return;
        }
        if (ChessBotService.RUNNING) stopService(new Intent(this, ChessBotService.class));
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            Toast.makeText(this, "Screen capture unavailable on this device", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
        } catch (Throwable t) {
            CrashLogger.log(this, "requestCapture", t);
            Toast.makeText(this, "Could not request capture: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQ_NOTIF && pendingStart) {
            pendingStart = false;
            continueStart();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        try {
            if (requestCode == REQ_OVERLAY) {
                if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) continueStart();
                else Toast.makeText(this, "Overlay permission is needed for the floating button", Toast.LENGTH_LONG).show();
                return;
            }
            if (requestCode == REQ_CAPTURE) {
                if (resultCode == RESULT_OK && data != null) {
                    Intent svc = new Intent(this, ChessBotService.class);
                    svc.setAction(ChessBotService.ACTION_START);
                    svc.putExtra(ChessBotService.EXTRA_RESULT_CODE, resultCode);
                    svc.putExtra(ChessBotService.EXTRA_RESULT_DATA, data);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
                    else startService(svc);
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        refreshStatus();
                        Toast.makeText(this, "Chess AI running. Show the starting position and tap ♞ to learn the board.", Toast.LENGTH_LONG).show();
                        moveTaskToBack(true);
                    }, 1000);
                } else {
                    Toast.makeText(this, "Screen capture permission denied", Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Throwable t) {
            CrashLogger.log(this, "onActivityResult", t);
            Toast.makeText(this, "Error: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
