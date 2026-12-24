package com.linkctrl.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class SecurityActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this); sv.addView(root);
        root.addView(Ui.title(this, "Security & Permissions"));
        root.addView(Ui.subtitle(this, "Local-mode security controls and permission status."));

        LinearLayout c = Ui.card(this);
        c.addView(Ui.label(this, "Security Status"));
        Prefs prefs = new Prefs(this);
        TextView t = Ui.muted(this,
                "• Local mode only: " + (prefs.localModeOnly() ? "ON (same network)" : "OFF") +
                "\n• Approval required: " + (prefs.requireApproval() ? "ON" : "OFF") +
                "\n• Notifications: " + (prefs.notifications() ? "ON" : "OFF") +
                "\n• Auto-lock on background: " + (prefs.autoLock() ? "ON" : "OFF") +
                "\n• Pairing: 6-digit code, approval required, owner can kick\n• Encryption: session/control channel designed for secure transport (LAN mode)");
        t.setPadding(0, Ui.dp(this,8),0,0); c.addView(t);
        root.addView(c);

        LinearLayout p = Ui.card(this);
        p.addView(Ui.label(this, "Permissions / System Access"));
        TextView ptxt = Ui.muted(this, "For full remote desktop features, Android also requires special permissions (screen capture/media projection, accessibility/input). This native build includes local pairing/control/notifications/kick and provides permission shortcuts.");
        ptxt.setPadding(0, Ui.dp(this,8),0,Ui.dp(this,10)); p.addView(ptxt);

        Button notif = Ui.ghostBtn(this, "Notification Settings"); notif.setOnClickListener(v -> openNotifSettings());
        Button app = Ui.ghostBtn(this, "App Info / Permissions"); app.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        });
        Button wifi = Ui.ghostBtn(this, "Wi-Fi / Network Settings"); wifi.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this,8);
        notif.setLayoutParams(lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp2.bottomMargin = Ui.dp(this,8); app.setLayoutParams(lp2);
        p.addView(notif); p.addView(app); p.addView(wifi);
        root.addView(p);

        LinearLayout k = Ui.card(this);
        k.addView(Ui.label(this, "Anti-Stranger Protection"));
        TextView kt = Ui.muted(this, "If an unknown device connects: open Connected Devices and tap 'Kick Stranger'. The session is disconnected immediately and a notification is shown.");
        kt.setPadding(0, Ui.dp(this,8),0,0); k.addView(kt);
        root.addView(k);

        setContentView(sv);
    }

    private void openNotifSettings() {
        try {
            Intent i = new Intent();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                i.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            } else {
                i.setAction("android.settings.APP_NOTIFICATION_SETTINGS");
                i.putExtra("app_package", getPackageName());
                i.putExtra("app_uid", getApplicationInfo().uid);
            }
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }
}
