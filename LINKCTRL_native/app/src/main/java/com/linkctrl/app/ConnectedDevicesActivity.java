package com.linkctrl.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class ConnectedDevicesActivity extends Activity implements LinkCtrlService.Listener {
    private LinkCtrlService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout activeBox, discoveredBox;
    private final Runnable tick = new Runnable() { @Override public void run() { render(); h.postDelayed(this, 1500); } };
    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) { svc = ((LinkCtrlService.LocalBinder) binder).get(); svc.setListener(ConnectedDevicesActivity.this); render(); }
        @Override public void onServiceDisconnected(ComponentName name) { svc = null; }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this); sv.addView(root);
        root.addView(Ui.title(this, "Connected Devices"));
        root.addView(Ui.subtitle(this, "Manage active session and local-network devices. Kick strangers instantly."));

        LinearLayout a = Ui.card(this);
        a.addView(Ui.label(this, "Active Session"));
        activeBox = new LinearLayout(this); activeBox.setOrientation(LinearLayout.VERTICAL);
        activeBox.setPadding(0, Ui.dp(this,8), 0, 0);
        a.addView(activeBox);
        root.addView(a);

        LinearLayout d = Ui.card(this);
        d.addView(Ui.label(this, "Discovered on Same Network"));
        discoveredBox = new LinearLayout(this); discoveredBox.setOrientation(LinearLayout.VERTICAL);
        discoveredBox.setPadding(0, Ui.dp(this,8), 0, 0);
        d.addView(discoveredBox);
        root.addView(d);

        setContentView(sv);
        bindService(new Intent(this, LinkCtrlService.class), conn, BIND_AUTO_CREATE);
    }

    private void render() {
        if (activeBox == null) return;
        activeBox.removeAllViews();
        discoveredBox.removeAllViews();

        if (svc != null && svc.isConnected()) {
            DeviceInfo dev = svc.getConnectedDevice();
            TextView t = Ui.label(this, dev != null ? dev.name : "Unknown device");
            t.setTextColor(Ui.TEXT);
            TextView s = Ui.muted(this, (dev != null ? dev.platform + " • " + dev.ip : "") + "\nStatus: CONNECTED");
            s.setPadding(0, Ui.dp(this,4), 0, Ui.dp(this,10));
            activeBox.addView(t); activeBox.addView(s);
            Button kick = Ui.dangerBtn(this, "Kick Stranger / Disconnect");
            kick.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Kick Stranger")
                    .setMessage("This will immediately disconnect the remote device.")
                    .setPositiveButton("Kick Now", (dd, w) -> { if (svc!=null) { svc.kick("Kicked by owner"); Toast.makeText(this,"Kicked",Toast.LENGTH_SHORT).show(); render(); }})
                    .setNegativeButton("Cancel", null).show());
            activeBox.addView(kick);
        } else {
            TextView none = Ui.muted(this, "No active session.");
            activeBox.addView(none);
        }

        if (svc != null) {
            for (DeviceInfo d : svc.getDiscovered()) {
                LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(Ui.dp(this,10), Ui.dp(this,10), Ui.dp(this,10), Ui.dp(this,10));
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setColor(Ui.SURFACE2); gd.setCornerRadius(Ui.dp(this,10)); row.setBackground(gd);
                TextView n = Ui.label(this, d.name); n.setTextColor(Ui.TEXT);
                TextView sub = Ui.muted(this, d.platform + " • " + d.ip + ":" + d.port + (d.connected ? " • connected" : " • available"));
                row.addView(n); row.addView(sub);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = Ui.dp(this,8); row.setLayoutParams(lp);
                discoveredBox.addView(row);
            }
            if (svc.getDiscovered().isEmpty()) {
                discoveredBox.addView(Ui.muted(this, "No devices discovered. Make sure both devices are on the same Wi-Fi and LINKCTRL is open."));
            }
        }
    }

    @Override protected void onResume() { super.onResume(); h.post(tick); render(); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
    @Override protected void onDestroy() { super.onDestroy(); try { if (svc != null) svc.setListener(null); unbindService(conn);} catch(Exception ignored){} }

    @Override public void onStateChanged() { runOnUiThread(this::render); }
    @Override public void onLog(String msg) {}
    @Override public void onPairRequest(DeviceInfo device, String code) {}
    @Override public void onPairResult(boolean ok, String msg) { runOnUiThread(() -> Toast.makeText(this,msg,Toast.LENGTH_SHORT).show()); }
    @Override public void onConnected(DeviceInfo device) { runOnUiThread(this::render); }
    @Override public void onDisconnected(String reason) { runOnUiThread(this::render); }
    @Override public void onMessage(String from, String text) {}
    @Override public void onFileMeta(String from, String name, long size) {}
}
