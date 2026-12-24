package com.mousepad.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Random;

public class PairActivity extends Activity implements LinkCtrlService.Listener {
    private LinkCtrlService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView codeText, localInfo, scanStatus;
    private LinearLayout devicesList;
    private EditText ipInput, portInput;
    private final Runnable tick = new Runnable() { @Override public void run() { renderDevices(); h.postDelayed(this, 2000); } };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            svc = ((LinkCtrlService.LocalBinder) binder).get();
            svc.setListener(PairActivity.this);
            refresh();
        }
        @Override public void onServiceDisconnected(ComponentName name) { svc = null; }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this); sv.addView(root);

        root.addView(Ui.title(this, "Pair Device"));
        root.addView(Ui.subtitle(this, "Local-mode pairing on the same network (Wi-Fi/LAN)."));

        // My code
        LinearLayout codeCard = Ui.card(this);
        codeCard.addView(Ui.label(this, "Your Pairing Code"));
        codeText = new TextView(this);
        codeText.setTextColor(Ui.BLUE); codeText.setTextSize(36);
        codeText.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        codeText.setPadding(0, Ui.dp(this,8), 0, Ui.dp(this,4));
        codeCard.addView(codeText);
        TextView hint = Ui.muted(this, "Share this code with the person on the same network. Codes expire after use and require approval.");
        codeCard.addView(hint);
        Button regen = Ui.ghostBtn(this, "Generate New Code"); regen.setOnClickListener(v -> genCode());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this,10); regen.setLayoutParams(blp);
        codeCard.addView(regen);
        root.addView(codeCard);

        // Local info
        LinearLayout info = Ui.card(this);
        info.addView(Ui.label(this, "This Device (Local Mode)"));
        localInfo = Ui.muted(this, ""); localInfo.setPadding(0, Ui.dp(this,6),0,0);
        info.addView(localInfo);
        root.addView(info);

        // Discovered devices
        LinearLayout disc = Ui.card(this);
        disc.addView(Ui.label(this, "Devices on Same Network"));
        scanStatus = Ui.muted(this, "Scanning local network...");
        scanStatus.setPadding(0, Ui.dp(this,6), 0, Ui.dp(this,8));
        disc.addView(scanStatus);
        devicesList = new LinearLayout(this); devicesList.setOrientation(LinearLayout.VERTICAL);
        disc.addView(devicesList);
        root.addView(disc);

        // Manual connect
        LinearLayout manual = Ui.card(this);
        manual.addView(Ui.label(this, "Manual Connect (same network)"));
        TextView m = Ui.muted(this, "Enter the other device's local IP and port.");
        m.setPadding(0, Ui.dp(this,6),0,Ui.dp(this,8)); manual.addView(m);
        ipInput = new EditText(this); ipInput.setHint("IP address (e.g. 192.168.1.23)");
        ipInput.setTextColor(Ui.TEXT); ipInput.setHintTextColor(Ui.MUTED); ipInput.setInputType(InputType.TYPE_CLASS_TEXT);
        portInput = new EditText(this); portInput.setHint("Port (default 17831)");
        portInput.setTextColor(Ui.TEXT); portInput.setHintTextColor(Ui.MUTED); portInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        manual.addView(ipInput); manual.addView(portInput);
        Button connect = Ui.primaryBtn(this, "Connect by IP");
        connect.setOnClickListener(v -> manualConnect());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this,8); connect.setLayoutParams(clp);
        manual.addView(connect);
        root.addView(manual);

        setContentView(sv);
        genCode();
        bindService(new Intent(this, LinkCtrlService.class), conn, BIND_AUTO_CREATE);
    }

    private void genCode() {
        int n = 100000 + new Random().nextInt(900000);
        codeText.setText(String.valueOf(n));
    }

    private void refresh() {
        Prefs prefs = new Prefs(this);
        String ip = NetUtil.getLocalIp(this);
        localInfo.setText("Name: " + prefs.deviceName() + "\nIP: " + ip + "\nPort: " + prefs.port() + "\nLocal-only mode: " + (prefs.localModeOnly() ? "ON" : "OFF"));
        renderDevices();
    }

    private void renderDevices() {
        if (devicesList == null) return;
        devicesList.removeAllViews();
        Prefs prefs = new Prefs(this);
        if (!NetUtil.isWifiConnected(this) && prefs.localModeOnly()) {
            scanStatus.setText("Wi-Fi not connected. Local mode needs same Wi-Fi/LAN.");
            return;
        }
        List<DeviceInfo> list = svc != null ? svc.getDiscovered() : java.util.Collections.<DeviceInfo>emptyList();
        scanStatus.setText(list.isEmpty() ? "Scanning... no other LINKCTRL devices found yet." : "Found " + list.size() + " device(s) on local network:");
        for (DeviceInfo d : list) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(Ui.dp(this,10), Ui.dp(this,10), Ui.dp(this,10), Ui.dp(this,10));
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setColor(Ui.SURFACE2); gd.setCornerRadius(Ui.dp(this,10));
            row.setBackground(gd);
            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.label(this, d.name); name.setTextColor(Ui.TEXT);
            TextView sub = Ui.muted(this, d.platform + " • " + d.ip + ":" + d.port);
            col.addView(name); col.addView(sub);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            col.setLayoutParams(cLp);
            Button b = Ui.blueBtn(this, "Connect");
            b.setOnClickListener(v -> {
                if (svc == null) return;
                Toast.makeText(this, "Connecting to " + d.name + "...", Toast.LENGTH_SHORT).show();
                svc.connectTo(d);
            });
            row.addView(col); row.addView(b);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this,8); row.setLayoutParams(lp);
            devicesList.addView(row);
        }
    }

    private void manualConnect() {
        if (svc == null) return;
        String ip = ipInput.getText().toString().trim();
        String ps = portInput.getText().toString().trim();
        if (ip.isEmpty()) { Toast.makeText(this, "Enter IP address", Toast.LENGTH_SHORT).show(); return; }
        int port = 17831;
        try { if (!ps.isEmpty()) port = Integer.parseInt(ps); } catch (Exception ignored) {}
        DeviceInfo d = new DeviceInfo("manual-" + ip, "Manual Device", ip, port, "Unknown");
        Toast.makeText(this, "Connecting to " + ip + "...", Toast.LENGTH_SHORT).show();
        svc.connectTo(d);
    }

    @Override protected void onResume() { super.onResume(); h.post(tick); refresh(); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
    @Override protected void onDestroy() { super.onDestroy(); try { if (svc != null) svc.setListener(null); unbindService(conn);} catch(Exception ignored){} }

    @Override public void onStateChanged() { runOnUiThread(this::renderDevices); }
    @Override public void onLog(String msg) {}
    @Override public void onPairRequest(DeviceInfo device, String code) {
        runOnUiThread(() -> new android.app.AlertDialog.Builder(this)
                .setTitle("Incoming Pair Request")
                .setMessage(device.name + " (" + device.ip + ")\nCode: " + code + "\n\nAllow?")
                .setPositiveButton("Allow", (d,w) -> { if (svc!=null) svc.acceptPendingPair(); })
                .setNegativeButton("Reject", (d,w) -> { if (svc!=null) svc.rejectPendingPair(); })
                .setCancelable(false).show());
    }
    @Override public void onPairResult(boolean ok, String msg) { runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show()); }
    @Override public void onConnected(DeviceInfo device) { runOnUiThread(() -> { Toast.makeText(this, "Connected to " + device.name, Toast.LENGTH_LONG).show(); finish(); }); }
    @Override public void onDisconnected(String reason) { runOnUiThread(() -> Toast.makeText(this, "Disconnected: " + reason, Toast.LENGTH_LONG).show()); }
    @Override public void onMessage(String from, String text) { runOnUiThread(() -> Toast.makeText(this, from + ": " + text, Toast.LENGTH_SHORT).show()); }
    @Override public void onFileMeta(String from, String name, long size) {}
}
