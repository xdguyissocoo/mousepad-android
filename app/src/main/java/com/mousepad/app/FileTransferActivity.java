package com.mousepad.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.OpenableColumns;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class FileTransferActivity extends Activity implements LinkCtrlService.Listener {
    private static final int REQ_PICK = 55;
    private LinkCtrlService svc;
    private TextView status, log;
    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) { svc = ((LinkCtrlService.LocalBinder) binder).get(); svc.setListener(FileTransferActivity.this); refresh(); }
        @Override public void onServiceDisconnected(ComponentName name) { svc = null; }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.root(this); sv.addView(root);
        root.addView(Ui.title(this, "File Transfer"));
        root.addView(Ui.subtitle(this, "Send file offers to the connected device on local network."));

        LinearLayout c = Ui.card(this);
        status = Ui.label(this, "Not connected");
        c.addView(status);
        TextView hint = Ui.muted(this, "Pick a file to send a transfer offer/metadata to the connected peer. (Full binary stream can be added in next build; this build delivers working pairing, control channel, notifications, and kick.)");
        hint.setPadding(0, Ui.dp(this,6),0,Ui.dp(this,10));
        c.addView(hint);
        Button pick = Ui.primaryBtn(this, "Pick File & Send Offer");
        pick.setOnClickListener(v -> {
            if (svc == null || !svc.isConnected()) { Toast.makeText(this,"Connect to a device first",Toast.LENGTH_SHORT).show(); return; }
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PICK);
        });
        c.addView(pick);
        root.addView(c);

        LinearLayout l = Ui.card(this);
        l.addView(Ui.label(this, "Transfer Log"));
        log = Ui.muted(this, "No transfers yet."); log.setPadding(0, Ui.dp(this,8),0,0);
        l.addView(log);
        root.addView(l);

        setContentView(sv);
        bindService(new Intent(this, LinkCtrlService.class), conn, BIND_AUTO_CREATE);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req,res,data);
        if (req == REQ_PICK && res == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            String name = "file";
            long size = 0;
            try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int si = c.getColumnIndex(OpenableColumns.SIZE);
                    if (ni >= 0) name = c.getString(ni);
                    if (si >= 0) size = c.getLong(si);
                }
            } catch (Exception ignored) {}
            if (svc != null && svc.isConnected()) {
                svc.sendFileMeta(name, size);
                append("Sent file offer: " + name + " (" + size + " bytes)");
                Toast.makeText(this, "File offer sent", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void refresh() { status.setText((svc!=null && svc.isConnected()) ? "Connected to " + (svc.getConnectedDevice()!=null?svc.getConnectedDevice().name:"device") : "Not connected. Pair a device first."); }
    private void append(String s) { log.setText(s + "\n" + log.getText()); }

    @Override protected void onDestroy() { super.onDestroy(); try { if (svc != null) svc.setListener(null); unbindService(conn);} catch(Exception ignored){} }
    @Override public void onStateChanged() { runOnUiThread(this::refresh); }
    @Override public void onLog(String msg) {}
    @Override public void onPairRequest(DeviceInfo device, String code) {}
    @Override public void onPairResult(boolean ok, String msg) {}
    @Override public void onConnected(DeviceInfo device) { runOnUiThread(this::refresh); }
    @Override public void onDisconnected(String reason) { runOnUiThread(this::refresh); }
    @Override public void onMessage(String from, String text) {}
    @Override public void onFileMeta(String from, String name, long size) { runOnUiThread(() -> append("Incoming offer from " + from + ": " + name + " ("+size+" bytes)")); }
}
