package com.linkctrl.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LinkCtrlService extends Service {
    public interface Listener {
        void onStateChanged();
        void onLog(String msg);
        void onPairRequest(DeviceInfo device, String code);
        void onPairResult(boolean ok, String msg);
        void onConnected(DeviceInfo device);
        void onDisconnected(String reason);
        void onMessage(String from, String text);
        void onFileMeta(String from, String name, long size);
    }

    public class LocalBinder extends Binder { public LinkCtrlService get() { return LinkCtrlService.this; } }
    private final LocalBinder binder = new LocalBinder();

    public static volatile LinkCtrlService instance;
    private final ExecutorService exec = Executors.newCachedThreadPool();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, DeviceInfo> discovered = new LinkedHashMap<>();
    private final List<String> logs = new ArrayList<>();
    private Listener listener;
    private Prefs prefs;

    private volatile boolean running = false;
    private DatagramSocket udpSocket;
    private ServerSocket serverSocket;
    private Socket activeSocket;
    private BufferedWriter activeOut;
    private DeviceInfo connectedDevice;
    private DeviceInfo pendingPairDevice;
    private String pendingPairCode;
    private String deviceId;
    private long sessionStart = 0;

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new Prefs(this);
        deviceId = getSharedPreferences("linkctrl", MODE_PRIVATE).getString("device_id", null);
        if (deviceId == null) {
            deviceId = UUID.randomUUID().toString().substring(0, 8);
            getSharedPreferences("linkctrl", MODE_PRIVATE).edit().putString("device_id", deviceId).apply();
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startCore();
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    public void setListener(Listener l) { this.listener = l; }

    public synchronized void startCore() {
        if (running) return;
        running = true;
        startForegroundCompat("LINKCTRL active", "Local mode ready. Waiting for devices on your network.");
        exec.execute(this::udpListenLoop);
        exec.execute(this::tcpListenLoop);
        exec.execute(this::broadcastLoop);
        log("Service started. Device ID: " + deviceId);
    }

    public void stopCore() {
        running = false;
        try { if (udpSocket != null) udpSocket.close(); } catch (Exception ignored) {}
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        disconnect("Service stopped");
        stopForeground(true);
        stopSelf();
    }

    public List<DeviceInfo> getDiscovered() {
        synchronized (discovered) { return new ArrayList<DeviceInfo>(discovered.values()); }
    }
    public List<String> getLogs() { synchronized (logs) { return new ArrayList<String>(logs); } }
    public DeviceInfo getConnectedDevice() { return connectedDevice; }
    public boolean isConnected() { return connectedDevice != null && activeSocket != null && activeSocket.isConnected(); }
    public long getSessionStart() { return sessionStart; }
    public String getDeviceId() { return deviceId; }
    public String getLocalIp() { return NetUtil.getLocalIp(this); }

    private void broadcastLoop() {
        while (running) {
            try { sendBroadcastHello(); } catch (Exception ignored) {}
            cleanupDiscovered();
            sleep(3000);
        }
    }

    private void sendBroadcastHello() throws Exception {
        DatagramSocket ds = null;
        try {
            ds = new DatagramSocket();
            ds.setBroadcast(true);
            String msg = Protocol.MAGIC + "|" + Protocol.D_HELLO + "|" + Protocol.esc(prefs.deviceName()) + "|" + prefs.port() + "|" + deviceId + "|Android";
            byte[] data = msg.getBytes("UTF-8");
            DatagramPacket p = new DatagramPacket(data, data.length, InetAddress.getByName("255.255.255.255"), Protocol.UDP_PORT);
            ds.send(p);
        } finally {
            if (ds != null) ds.close();
        }
    }

    private void udpListenLoop() {
        try {
            udpSocket = new DatagramSocket(Protocol.UDP_PORT, InetAddress.getByName("0.0.0.0"));
            udpSocket.setBroadcast(true);
            byte[] buf = new byte[2048];
            while (running) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                udpSocket.receive(p);
                String s = new String(p.getData(), 0, p.getLength(), "UTF-8");
                handleUdp(s, p.getAddress().getHostAddress());
            }
        } catch (Exception e) {
            if (running) log("UDP listener stopped: " + e.getMessage());
        }
    }

    private void handleUdp(String msg, String fromIp) {
        try {
            if (msg == null || !msg.startsWith(Protocol.MAGIC + "|")) return;
            String[] parts = msg.split("\\|", -1);
            if (parts.length < 3) return;
            String type = parts[1];
            if (Protocol.D_HELLO.equals(type)) {
                String name = Protocol.unesc(parts.length > 2 ? parts[2] : "Unknown");
                int port = parts.length > 3 ? Integer.parseInt(parts[3]) : Protocol.TCP_PORT_DEFAULT;
                String id = parts.length > 4 ? parts[4] : fromIp;
                String platform = parts.length > 5 ? parts[5] : "Unknown";
                if (id.equals(deviceId)) return; // self
                // Local mode enforcement: only accept LAN/private IPs
                if (prefs.localModeOnly() && !NetUtil.isPrivateLanIp(fromIp)) return;
                if (prefs.localModeOnly() && !NetUtil.isSameLan(NetUtil.getLocalIp(this), fromIp) && !NetUtil.isPrivateLanIp(fromIp)) return;
                DeviceInfo d = new DeviceInfo(id, name, fromIp, port, platform);
                d.lastSeen = System.currentTimeMillis();
                synchronized (discovered) {
                    DeviceInfo old = discovered.get(d.key());
                    if (old != null) { d.trusted = old.trusted; d.connected = old.connected; }
                    discovered.put(d.key(), d);
                }
                notifyState();
            } else if (Protocol.D_BYE.equals(type)) {
                synchronized (discovered) { discovered.remove(fromIp + ":" + prefs.port()); }
                notifyState();
            }
        } catch (Exception ignored) {}
    }

    private void cleanupDiscovered() {
        long now = System.currentTimeMillis();
        synchronized (discovered) {
            List<String> rm = new ArrayList<String>();
            for (Map.Entry<String, DeviceInfo> e : discovered.entrySet()) {
                if (now - e.getValue().lastSeen > 12000) rm.add(e.getKey());
            }
            for (String k : rm) discovered.remove(k);
        }
        notifyState();
    }

    private void tcpListenLoop() {
        try {
            serverSocket = new ServerSocket(prefs.port());
            log("Listening on TCP port " + prefs.port());
            while (running) {
                Socket s = serverSocket.accept();
                String remoteIp = s.getInetAddress() != null ? s.getInetAddress().getHostAddress() : "";
                if (prefs.localModeOnly() && !NetUtil.isPrivateLanIp(remoteIp)) {
                    try { s.close(); } catch (Exception ignored) {}
                    log("Blocked non-local connection from " + remoteIp);
                    continue;
                }
                if (isConnected()) {
                    // Only one active session; reject extras
                    try {
                        BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
                        w.write(Protocol.M_PAIR_REJECT + "|Busy"); w.write("\n"); w.flush();
                        s.close();
                    } catch (Exception ignored) {}
                    continue;
                }
                handleIncomingSocket(s);
            }
        } catch (Exception e) {
            if (running) log("TCP listener stopped: " + e.getMessage());
        }
    }

    private void handleIncomingSocket(Socket s) {
        exec.execute(() -> {
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
                String line = r.readLine();
                if (line == null) { s.close(); return; }
                String[] p = line.split("\\|", -1);
                String type = p[0];
                if (Protocol.M_PAIR_REQUEST.equals(type)) {
                    String remoteId = p.length > 1 ? Protocol.unesc(p[1]) : "unknown";
                    String name = p.length > 2 ? Protocol.unesc(p[2]) : "Unknown Device";
                    String platform = p.length > 3 ? Protocol.unesc(p[3]) : "Unknown";
                    String code = p.length > 4 ? p[4] : "";
                    String ip = s.getInetAddress() != null ? s.getInetAddress().getHostAddress() : "";
                    DeviceInfo dev = new DeviceInfo(remoteId, name, ip, getPortForIp(ip), platform);
                    pendingPairDevice = dev;
                    pendingPairCode = code;
                    // notify UI for approval
                    if (prefs.requireApproval()) {
                        log("Pair request from " + name + " (" + ip + ") code " + code);
                        notifyEvent("Pair request", name + " wants to connect. Code: " + code);
                        final DeviceInfo fd = dev; final String fc = code;
                        main.post(() -> { if (listener != null) listener.onPairRequest(fd, fc); });
                        // wait for approval via accept/reject calls (handled by UI)
                        synchronized (this) {
                            try { this.wait(120000); } catch (InterruptedException ignored) {}
                        }
                        if (pendingPairDevice == null && connectedDevice != null && connectedDevice.deviceId.equals(remoteId)) {
                            // accepted in acceptPendingPair
                            w.write(Protocol.M_PAIR_ACCEPT + "|" + Protocol.esc(deviceId) + "|" + Protocol.esc(prefs.deviceName()) + "\n"); w.flush();
                            attachActiveSocket(s, r, w, dev);
                            return;
                        } else {
                            w.write(Protocol.M_PAIR_REJECT + "|Rejected" + "\n"); w.flush();
                            s.close();
                            pendingPairDevice = null; pendingPairCode = null;
                            return;
                        }
                    } else {
                        // auto accept but still local-mode enforced already
                        w.write(Protocol.M_PAIR_ACCEPT + "|" + Protocol.esc(deviceId) + "|" + Protocol.esc(prefs.deviceName()) + "\n"); w.flush();
                        attachActiveSocket(s, r, w, dev);
                        return;
                    }
                } else {
                    s.close();
                }
            } catch (Exception e) {
                try { s.close(); } catch (Exception ignored) {}
            }
        });
    }

    private int getPortForIp(String ip) {
        synchronized (discovered) {
            for (DeviceInfo d : discovered.values()) if (ip.equals(d.ip)) return d.port;
        }
        return prefs.port();
    }

    public void acceptPendingPair() {
        synchronized (this) {
            if (pendingPairDevice != null) {
                connectedDevice = pendingPairDevice;
                pendingPairDevice = null;
                pendingPairCode = null;
                this.notifyAll();
            }
        }
    }

    public void rejectPendingPair() {
        synchronized (this) {
            pendingPairDevice = null;
            pendingPairCode = null;
            this.notifyAll();
        }
    }

    public void connectTo(DeviceInfo target) {
        exec.execute(() -> {
            try {
                if (prefs.localModeOnly()) {
                    if (!NetUtil.isWifiConnected(this)) {
                        postPairResult(false, "Local mode requires Wi-Fi. Connect both devices to the same network.");
                        return;
                    }
                    String myIp = NetUtil.getLocalIp(this);
                    if (!NetUtil.isSameLan(myIp, target.ip)) {
                        postPairResult(false, "Local mode only: target is not on the same network.");
                        return;
                    }
                }
                Socket s = new Socket(target.ip, target.port);
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
                String code = genCode();
                w.write(Protocol.M_PAIR_REQUEST + "|" + Protocol.esc(deviceId) + "|" + Protocol.esc(prefs.deviceName()) + "|Android|" + code + "\n");
                w.flush();
                log("Pair request sent to " + target.name + " (" + target.ip + ") code " + code);
                String resp = r.readLine();
                if (resp == null) { s.close(); postPairResult(false, "No response from device"); return; }
                String[] p = resp.split("\\|", -1);
                if (Protocol.M_PAIR_ACCEPT.equals(p[0])) {
                    target.deviceId = p.length > 1 ? Protocol.unesc(p[1]) : target.deviceId;
                    target.name = p.length > 2 ? Protocol.unesc(p[2]) : target.name;
                    attachActiveSocket(s, r, w, target);
                    postPairResult(true, "Connected to " + target.name);
                } else {
                    String reason = p.length > 1 ? p[1] : "Rejected";
                    s.close();
                    postPairResult(false, "Pair rejected: " + reason);
                }
            } catch (Exception e) {
                postPairResult(false, "Connect failed: " + e.getMessage());
            }
        });
    }

    private void attachActiveSocket(Socket s, BufferedReader r, BufferedWriter w, DeviceInfo dev) throws Exception {
        activeSocket = s;
        activeOut = w;
        connectedDevice = dev;
        sessionStart = System.currentTimeMillis();
        dev.connected = true;
        log("Connected to " + dev.name + " (" + dev.ip + ")");
        notifyEvent("Device connected", dev.name + " is now connected.");
        updateForeground("Connected to " + dev.name, "Session active. Tap to manage or kick.");
        main.post(() -> { if (listener != null) listener.onConnected(dev); });
        notifyState();
        // read loop
        try {
            // send connect notice (best effort)
            sendRaw(Protocol.M_CONNECT_NOTICE + "|" + Protocol.esc(deviceId) + "|" + Protocol.esc(prefs.deviceName()));
            String line;
            while (running && (line = r.readLine()) != null) {
                handleLine(line);
            }
        } catch (Exception ignored) {
        } finally {
            DeviceInfo was = connectedDevice;
            disconnectInternal("Connection closed");
            if (was != null) {
                main.post(() -> { if (listener != null) listener.onDisconnected("Connection closed"); });
            }
        }
    }

    private void handleLine(String line) {
        if (line == null) return;
        String[] p = line.split("\\|", -1);
        String type = p[0];
        if (Protocol.M_DISCONNECT.equals(type) || Protocol.M_KICK.equals(type)) {
            String reason = p.length > 1 ? Protocol.unesc(p[1]) : "Disconnected";
            log("Remote disconnected: " + reason);
            notifyEvent("Device disconnected", (connectedDevice != null ? connectedDevice.name : "Device") + ": " + reason);
            disconnectInternal(reason);
            main.post(() -> { if (listener != null) listener.onDisconnected(reason); });
        } else if (Protocol.M_PING.equals(type)) {
            sendRaw(Protocol.M_PONG);
        } else if (Protocol.M_CHAT.equals(type)) {
            String text = p.length > 1 ? Protocol.unesc(p[1]) : "";
            final String from = connectedDevice != null ? connectedDevice.name : "Remote";
            final String ftext = text;
            log("Message from " + from + ": " + text);
            notifyEvent("Message from " + from, text);
            main.post(() -> { if (listener != null) listener.onMessage(from, ftext); });
        } else if (Protocol.M_CONNECT_NOTICE.equals(type)) {
            String name = p.length > 2 ? Protocol.unesc(p[2]) : "A device";
            log(name + " confirmed connection");
            notifyEvent("Device connected", name + " connected to this device.");
            notifyState();
        } else if (Protocol.M_FILE_META.equals(type)) {
            final String name = p.length > 1 ? Protocol.unesc(p[1]) : "file";
            long size = 0; try { size = Long.parseLong(p.length > 2 ? p[2] : "0"); } catch (Exception ignored) {}
            final long fsize = size;
            final String from = connectedDevice != null ? connectedDevice.name : "Remote";
            notifyEvent("Incoming file", from + " wants to send " + name);
            main.post(() -> { if (listener != null) listener.onFileMeta(from, name, fsize); });
        } else if (Protocol.M_REMOTE_TEXT.equals(type) || Protocol.M_REMOTE_KEY.equals(type) || Protocol.M_REMOTE_TAP.equals(type)
                || Protocol.M_REMOTE_BACK.equals(type) || Protocol.M_REMOTE_HOME.equals(type)) {
            // For native Android build (no Accessibility/MediaProjection control implemented here),
            // we safely log/display remote-control commands as a demo channel.
            String payload = line.length() > 120 ? line.substring(0, 120) + "..." : line;
            log("Remote command received: " + payload);
            main.post(() -> { if (listener != null) listener.onLog("Remote command: " + payload); });
        }
    }

    public void sendChat(String text) {
        sendRaw(Protocol.M_CHAT + "|" + Protocol.esc(text));
        log("You: " + text);
    }

    public void sendRemoteText(String text) { sendRaw(Protocol.M_REMOTE_TEXT + "|" + Protocol.esc(text)); }
    public void sendRemoteKey(int keyCode) { sendRaw(Protocol.M_REMOTE_KEY + "|" + keyCode); }
    public void sendRemoteTap(float xPct, float yPct) { sendRaw(Protocol.M_REMOTE_TAP + "|" + xPct + "|" + yPct); }
    public void sendRemoteBack() { sendRaw(Protocol.M_REMOTE_BACK); }
    public void sendRemoteHome() { sendRaw(Protocol.M_REMOTE_HOME); }

    public void sendFileMeta(String name, long size) {
        sendRaw(Protocol.M_FILE_META + "|" + Protocol.esc(name) + "|" + size);
    }

    public synchronized void sendRaw(String msg) {
        try {
            if (activeOut != null) {
                activeOut.write(msg);
                activeOut.write("\n");
                activeOut.flush();
            }
        } catch (Exception e) {
            log("Send failed: " + e.getMessage());
        }
    }

    public void kick(String reason) {
        if (!isConnected()) return;
        String r = reason == null ? "Kicked by owner" : reason;
        sendRaw(Protocol.M_KICK + "|" + Protocol.esc(r));
        log("Kicked connected device: " + r);
        notifyEvent("Device kicked", "You kicked " + (connectedDevice != null ? connectedDevice.name : "the device"));
        PhoneScreenServerService.stopControl();
        disconnect(r);
    }

    public void disconnect(String reason) {
        sendRaw(Protocol.M_DISCONNECT + "|" + Protocol.esc(reason == null ? "Disconnected" : reason));
        disconnectInternal(reason);
        notifyState();
    }

    private synchronized void disconnectInternal(String reason) {
        try { if (activeSocket != null) activeSocket.close(); } catch (Exception ignored) {}
        activeSocket = null;
        activeOut = null;
        if (connectedDevice != null) connectedDevice.connected = false;
        connectedDevice = null;
        sessionStart = 0;
        updateForeground("LINKCTRL active", "Local mode ready. No active session.");
    }

    private void postPairResult(boolean ok, String msg) {
        log(msg);
        main.post(() -> { if (listener != null) listener.onPairResult(ok, msg); });
        if (!ok) notifyEvent("Connection failed", msg);
        notifyState();
    }

    private void notifyState() { main.post(() -> { if (listener != null) listener.onStateChanged(); }); }

    private void log(String msg) {
        String line = timeNow() + " " + msg;
        synchronized (logs) {
            logs.add(0, line);
            while (logs.size() > 200) logs.remove(logs.size() - 1);
        }
        main.post(() -> { if (listener != null) listener.onLog(line); });
    }

    private String timeNow() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US);
        return f.format(new java.util.Date());
    }

    private String genCode() {
        int n = 100000 + new Random().nextInt(900000);
        return String.valueOf(n);
    }

    private void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }

    private void notifyEvent(String title, String text) {
        if (prefs != null && !prefs.notifications()) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Intent i = new Intent(this, MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, (int) System.currentTimeMillis(), i,
                    (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0) | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? new Notification.Builder(this, LinkCtrlApp.CH_EVENTS)
                    : new Notification.Builder(this);
            Notification n = b.setContentTitle(title).setContentText(text)
                    .setSmallIcon(android.R.drawable.stat_notify_more)
                    .setContentIntent(pi).setAutoCancel(true).build();
            nm.notify((int) (System.currentTimeMillis() & 0x7fffffff), n);
        } catch (Exception ignored) {}
    }

    private void startForegroundCompat(String title, String text) {
        try {
            Intent i = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 1, i,
                    (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
            Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? new Notification.Builder(this, LinkCtrlApp.CH_SERVICE)
                    : new Notification.Builder(this);
            Notification n = b.setContentTitle(title).setContentText(text)
                    .setSmallIcon(android.R.drawable.stat_notify_sync)
                    .setContentIntent(pi).setOngoing(true).build();
            startForeground(1001, n);
        } catch (Exception ignored) {}
    }

    private void updateForeground(String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Intent i = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 1, i,
                    (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
            Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? new Notification.Builder(this, LinkCtrlApp.CH_SERVICE)
                    : new Notification.Builder(this);
            Notification n = b.setContentTitle(title).setContentText(text)
                    .setSmallIcon(android.R.drawable.stat_notify_sync)
                    .setContentIntent(pi).setOngoing(true).build();
            nm.notify(1001, n);
        } catch (Exception ignored) {}
    }
}
