package com.mousepad.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Prefs prefs = new Prefs(this);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this); sv.addView(root);
        root.addView(Ui.title(this, "Settings"));
        root.addView(Ui.subtitle(this, "Configure local-mode behavior and safety."));

        LinearLayout c = Ui.card(this);
        c.addView(Ui.label(this, "Device Name"));
        EditText name = new EditText(this); name.setText(prefs.deviceName()); name.setTextColor(Ui.TEXT); name.setHintTextColor(Ui.MUTED);
        c.addView(name);

        Switch local = new Switch(this); local.setText("Local mode only (same network)"); local.setChecked(prefs.localModeOnly()); local.setTextColor(Ui.TEXT);
        Switch approval = new Switch(this); approval.setText("Require approval for incoming connections"); approval.setChecked(prefs.requireApproval()); approval.setTextColor(Ui.TEXT);
        Switch notif = new Switch(this); notif.setText("Connection notifications"); notif.setChecked(prefs.notifications()); notif.setTextColor(Ui.TEXT);
        Switch lock = new Switch(this); lock.setText("Auto-lock session on background (safety)"); lock.setChecked(prefs.autoLock()); lock.setTextColor(Ui.TEXT);

        c.addView(local); c.addView(approval); c.addView(notif); c.addView(lock);

        TextView portLabel = Ui.muted(this, "TCP port (same network). Default 17831");
        portLabel.setPadding(0, Ui.dp(this,8),0,0); c.addView(portLabel);
        EditText port = new EditText(this); port.setText(String.valueOf(prefs.port())); port.setTextColor(Ui.TEXT); port.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        c.addView(port);

        Button save = Ui.primaryBtn(this, "Save Settings");
        save.setOnClickListener(v -> {
            prefs.setDeviceName(name.getText().toString().trim().isEmpty() ? android.os.Build.MODEL : name.getText().toString().trim());
            prefs.setLocalModeOnly(local.isChecked());
            prefs.setRequireApproval(approval.isChecked());
            prefs.setNotifications(notif.isChecked());
            prefs.setAutoLock(lock.isChecked());
            try { prefs.setPort(Integer.parseInt(port.getText().toString().trim())); } catch (Exception ignored) {}
            Toast.makeText(this, "Saved. Restart app/service for port changes.", Toast.LENGTH_LONG).show();
            finish();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this,12); save.setLayoutParams(lp);
        c.addView(save);
        root.addView(c);

        LinearLayout info = Ui.card(this);
        info.addView(Ui.label(this, "Local Mode Notes"));
        TextView t = Ui.muted(this, "• Local mode limits discovery/connections to devices on the same LAN/Wi-Fi.\n• Both devices must open LINKCTRL.\n• Owner can kick/disconnect any session instantly.\n• Notifications alert when a device connects or is kicked.");
        t.setPadding(0, Ui.dp(this,8),0,0); info.addView(t);
        root.addView(info);

        setContentView(sv);
    }
}
