package com.linkctrl.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity implements LinkCtrlService.Listener {
    private LinkCtrlService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView statusDot, statusText, deviceText, modeText, ipText, sessionText;
    private LinearLayout connectedCard;
    private Button disconnectBtn;
    private final Runnable tick = new Runnable() { @Override public void run() { refresh(); h.postDelayed(this, 1000); } };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            svc = ((LinkCtrlService.LocalBinder) binder).get();
            svc.setListener(MainActivity.this);
            svc.startCore();
            refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name) { svc = null; }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this);
        sv.addView(root);

        root.addView(Ui.title(this, "LINKCTRL"));
        root.addView(Ui.subtitle(this, "Secure remote control • local network mode"));

        // Status card
        LinearLayout statusCard = Ui.card(this);
        LinearLayout top = Ui.row(this);
        statusDot = new TextView(this); statusDot.setText("●"); statusDot.setTextSize(16); statusDot.setTextColor(Ui.MUTED);
        statusText = Ui.label(this, "Offline"); statusText.setPadding(Ui.dp(this,8),0,0,0);
        top.addView(statusDot); top.addView(statusText);
        statusCard.addView(top);
        deviceText = Ui.muted(this, "No device connected");
        deviceText.setPadding(0, Ui.dp(this,6), 0, 0);
        statusCard.addView(deviceText);
        sessionText = Ui.muted(this, "");
        statusCard.addView(sessionText);
        modeText = Ui.muted(this, "");
        modeText.setPadding(0, Ui.dp(this,6), 0, 0);
        ipText = Ui.muted(this, "");
        statusCard.addView(modeText);
        statusCard.addView(ipText);
        root.addView(statusCard);

        // Connected actions
        connectedCard = Ui.card(this);
        connectedCard.addView(Ui.label(this, "Active Session"));
        TextView warn = Ui.muted(this, "If a stranger connected, kick them immediately.");
        warn.setPadding(0, Ui.dp(this,6),0,Ui.dp(this,10));
        connectedCard.addView(warn);
        LinearLayout row = Ui.row(this);
        Button openSession = Ui.blueBtn(this, "Open Session");
        openSession.setOnClickListener(v -> startActivity(new Intent(this, RemoteSessionActivity.class)));
        disconnectBtn = Ui.dangerBtn(this, "Kick / Disconnect");
        disconnectBtn.setOnClickListener(v -> confirmKick());
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp2.leftMargin = Ui.dp(this, 8);
        openSession.setLayoutParams(lp1); disconnectBtn.setLayoutParams(lp2);
        row.addView(openSession); row.addView(disconnectBtn);
        connectedCard.addView(row);
        connectedCard.setVisibility(View.GONE);
        root.addView(connectedCard);

        // Quick actions
        LinearLayout actions = Ui.card(this);
        actions.addView(Ui.label(this, "Quick Actions"));
        actions.addView(Ui.space(this, 10));
        actions.addView(actionButton("Pair Device", "Generate code / connect on same network", () -> startActivity(new Intent(this, PairActivity.class))));
        actions.addView(actionButton("Connected Devices", "See devices and disconnect strangers", () -> startActivity(new Intent(this, ConnectedDevicesActivity.class))));
        actions.addView(actionButton("File Transfer", "Send a file to connected device", () -> startActivity(new Intent(this, FileTransferActivity.class))));
        actions.addView(actionButton("Security & Permissions", "Review permissions and safety controls", () -> startActivity(new Intent(this, SecurityActivity.class))));
        actions.addView(actionButton("Settings", "Local mode, notifications, device name", () -> startActivity(new Intent(this, SettingsActivity.class))));
        root.addView(actions);

        // Local mode note
        LinearLayout note = Ui.card(this);
        note.addView(Ui.label(this, "Local Mode (Same Network)"));
        TextView n = Ui.muted(this, "When Local Mode is ON, LINKCTRL only discovers/connects to devices on the same Wi-Fi/LAN. Use this for Android↔Android or Android↔PC on one network.");
        n.setPadding(0, Ui.dp(this,6),0,0);
        note.addView(n);
        root.addView(note);

        setContentView(sv);

        requestNotifPermissionIfNeeded();
        startService(new Intent(this, LinkCtrlService.class));
        bindService(new Intent(this, LinkCtrlService.class), conn, BIND_AUTO_CREATE);
    }

    private View actionButton(String title, String sub, Runnable onClick) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(Ui.dp(this,12), Ui.dp(this,12), Ui.dp(this,12), Ui.dp(this,12));
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(Ui.SURFACE2); gd.setCornerRadius(Ui.dp(this, 12)); gd.setStroke(Ui.dp(this,1), 0xFF2E2E38);
        b.setBackground(gd);
        TextView t = Ui.label(this, title); t.setTextColor(Ui.BLUE);
        TextView s = Ui.muted(this, sub); s.setPadding(0, Ui.dp(this,4),0,0);
        b.addView(t); b.addView(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private void confirmKick() {
        if (svc == null || !svc.isConnected()) return;
        new AlertDialog.Builder(this)
                .setTitle("Kick / Disconnect")
                .setMessage("Disconnect the connected device now? Use this if a stranger got in.")
                .setPositiveButton("Kick Stranger", (d, w) -> { if (svc != null) { svc.kick("Kicked by owner"); Toast.makeText(this, "Device kicked", Toast.LENGTH_SHORT).show(); refresh(); } })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    private void refresh() {
        Prefs prefs = new Prefs(this);
        modeText.setText("Mode: " + (prefs.localModeOnly() ? "LOCAL ONLY (same network)" : "Network mode") + "   •   Port: " + prefs.port());
        String ip = NetUtil.getLocalIp(this);
        ipText.setText("This device: " + prefs.deviceName() + "   •   IP: " + ip + (NetUtil.isWifiConnected(this) ? " (Wi-Fi)" : " (not Wi-Fi)"));
        boolean connected = svc != null && svc.isConnected();
        statusDot.setTextColor(connected ? Ui.GREEN : Ui.MUTED);
        statusText.setText(connected ? "Connected" : "Ready (not connected)");
        if (connected) {
            DeviceInfo d = svc.getConnectedDevice();
            deviceText.setText("Connected to: " + (d != null ? d.name + " (" + d.ip + ")" : "Unknown"));
            long secs = (System.currentTimeMillis() - svc.getSessionStart()) / 1000;
            sessionText.setText("Session: " + (secs/60) + ":" + String.format("%02d", secs%60) + "   •   Tap Kick if this is not you");
            connectedCard.setVisibility(View.VISIBLE);
        } else {
            deviceText.setText("No device connected. Pair a device on the same network.");
            sessionText.setText("");
            connectedCard.setVisibility(View.GONE);
        }
    }

    @Override protected void onResume() { super.onResume(); h.post(tick); refresh(); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
    @Override protected void onDestroy() { super.onDestroy(); try { if (svc != null) svc.setListener(null); unbindService(conn);} catch(Exception ignored){} }

    // Listener callbacks
    @Override public void onStateChanged() { runOnUiThread(this::refresh); }
    @Override public void onLog(String msg) { }
    @Override public void onPairRequest(DeviceInfo device, String code) {
        runOnUiThread(() -> {
            if (isFinishing()) return;
            new AlertDialog.Builder(this)
                    .setTitle("Incoming Pair Request")
                    .setMessage(device.name + " (" + device.ip + ")\nCode: " + code + "\n\nAllow this device to connect?")
                    .setPositiveButton("Allow", (d, w) -> { if (svc != null) svc.acceptPendingPair(); Toast.makeText(this, "Device accepted", Toast.LENGTH_SHORT).show(); })
                    .setNegativeButton("Reject / Kick", (d, w) -> { if (svc != null) svc.rejectPendingPair(); Toast.makeText(this, "Request rejected", Toast.LENGTH_SHORT).show(); })
                    .setCancelable(false)
                    .show();
        });
    }
    @Override public void onPairResult(boolean ok, String msg) { runOnUiThread(() -> { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); refresh(); }); }
    @Override public void onConnected(DeviceInfo device) { runOnUiThread(() -> { Toast.makeText(this, "Connected: " + device.name, Toast.LENGTH_LONG).show(); refresh(); }); }
    @Override public void onDisconnected(String reason) { runOnUiThread(() -> { Toast.makeText(this, "Disconnected: " + reason, Toast.LENGTH_LONG).show(); refresh(); }); }
    @Override public void onMessage(String from, String text) { runOnUiThread(() -> Toast.makeText(this, from + ": " + text, Toast.LENGTH_SHORT).show()); }
    @Override public void onFileMeta(String from, String name, long size) { runOnUiThread(() -> Toast.makeText(this, "File offer from " + from + ": " + name, Toast.LENGTH_LONG).show()); }
}
