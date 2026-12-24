package com.linkctrl.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local-only HTTP screen control server for this Android phone.
 * PC connects to http://<phone-ip>:17833/?token=<token>
 * Screen capture uses MediaProjection; input injection uses PhoneAccessibilityService.
 */
public class PhoneScreenServerService extends Service {
    public static final int PORT = 17833;
    public static final long TTL_MS = 10 * 60 * 1000L; // 10 minutes max per session
    private static final String CHANNEL = "linkctrl_phone_control";

    public static volatile PhoneScreenServerService instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newCachedThreadPool();
    private final Object pathLock = new Object();
    private final List<Float> dragX = new ArrayList<>();
    private final List<Float> dragY = new ArrayList<>();
    private final List<Long> dragT = new ArrayList<>();
    public interface ChatListener { void onChat(String from, String text); }
    public static volatile ChatListener chatListener;
    private static final class ChatMsg {
        final long seq; final String from; final String text;
        ChatMsg(long seq, String from, String text) { this.seq = seq; this.from = from; this.text = text; }
    }
    private final List<ChatMsg> chatMsgs = new ArrayList<>();
    private long chatSeq = 0;

    private volatile boolean running = false;
    private volatile String token = "";
    private volatile long startedAt = 0;
    private volatile byte[] latestJpeg;
    private volatile String lastError = "";
    private volatile String lastClientIp = "";
    private ServerSocket serverSocket;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private HandlerThread captureThread;
    private volatile int screenW = 720, screenH = 1280;
    private volatile int displayW = 720, displayH = 1280;

    public static boolean isRunning() { return instance != null && instance.running; }
    public static String getToken() { return instance != null ? instance.token : ""; }
    public static String getLink() {
        if (!isRunning()) return "";
        String ip = NetUtil.getLocalIp(instance);
        return "http://" + ip + ":" + PORT + "/?token=" + instance.token;
    }
    public static String getLastError() { return instance != null ? instance.lastError : ""; }
    public static String getLastClientIp() { return instance != null ? instance.lastClientIp : ""; }

    public static boolean addLocalChat(String text) {
        PhoneScreenServerService s = instance;
        if (s == null || !s.running || text == null || text.trim().isEmpty()) return false;
        String t = text.trim();
        s.appendChat("phone", t);
        s.notifyOwner("Chat sent", t.length() > 100 ? t.substring(0, 100) + "..." : t);
        return true;
    }

    private void appendChat(String from, String text) {
        if (text == null || text.isEmpty()) return;
        ChatMsg m = new ChatMsg(++chatSeq, from, text);
        synchronized (chatMsgs) {
            chatMsgs.add(m);
            while (chatMsgs.size() > 60) chatMsgs.remove(0);
        }
    }
    public static long getRemainingMs() {
        if (!isRunning()) return 0;
        return Math.max(0, (instance.startedAt + TTL_MS) - System.currentTimeMillis());
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) {
            stopControl();
            return START_NOT_STICKY;
        }
        if (instance != null && instance.running) return START_STICKY;
        int resultCode = intent != null ? intent.getIntExtra("resultCode", 0) : 0;
        Intent data = intent != null ? (Intent) intent.getParcelableExtra("data") : null;
        if (resultCode == 0 || data == null) {
            notifyOwner("Phone control not started", "Screen capture permission was not granted.");
            stopSelf();
            return START_NOT_STICKY;
        }
        instance = this;
        token = UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.US);
        startedAt = System.currentTimeMillis();
        running = true;
        lastError = "";
        makeChannel();
        startForeground(8801, buildNotification());
        try {
            startCapture(resultCode, data);
            serverSocket = new ServerSocket(PORT, 10, InetAddress.getByName("0.0.0.0"));
            exec.execute(this::acceptLoop);
            main.postDelayed(this::expiryCheck, 15000);
            notifyOwner("Phone control active", "PC can view/control this phone on the same Wi-Fi. Link: " + getLink());
        } catch (Throwable t) {
            lastError = String.valueOf(t.getMessage());
            notifyOwner("Phone control failed", "Could not start local server: " + t.getMessage());
            stopControl();
        }
        return START_STICKY;
    }

    public static void stopControl() {
        PhoneScreenServerService s = instance;
        if (s == null) return;
        s.running = false;
        try { s.stopForeground(true); } catch (Exception ignored) {}
        try { s.stopSelf(); } catch (Exception ignored) {}
    }

    private void expiryCheck() {
        if (!running) return;
        if (System.currentTimeMillis() - startedAt >= TTL_MS) {
            notifyOwner("Phone control stopped", "Session time limit reached (10 min). Tap Start to create a new token.");
            stopControl();
            return;
        }
        main.postDelayed(this::expiryCheck, 15000);
    }

    private void makeChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "LINKCTRL Phone Control", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, RemoteSessionActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent stop = new Intent(this, PhoneScreenServerService.class);
        stop.setAction("stop");
        PendingIntent sp = PendingIntent.getService(this, 3, stop, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, CHANNEL);
        else b = new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("LINKCTRL: Phone control active")
                .setContentText("Token " + token + " • same Wi-Fi only")
                .setContentIntent(pi)
                .addAction(R.drawable.ic_launcher, "Stop now", sp)
                .setOngoing(true);
        return b.build();
    }

    private void notifyOwner(String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            makeChannel();
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, CHANNEL);
            else b = new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true);
            nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
        } catch (Exception ignored) {}
    }

    private void startCapture(int resultCode, Intent data) throws Exception {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        android.view.WindowManager wm = (android.view.WindowManager) getSystemService(Context.WINDOW_SERVICE);
        int realW = 0, realH = 0;
        if (wm != null && Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect bounds = wm.getCurrentWindowMetrics().getBounds();
            realW = bounds.width();
            realH = bounds.height();
        } else if (wm != null) {
            DisplayMetrics real = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(real);
            realW = real.widthPixels;
            realH = real.heightPixels;
        }
        // Accessibility gestures use full display pixels, not the downscaled virtual display
        displayW = Math.max(1, realW > 0 ? realW : dm.widthPixels);
        displayH = Math.max(1, realH > 0 ? realH : dm.heightPixels);
        int srcW = displayW, srcH = displayH;
        screenW = Math.min(srcW, 720);
        screenH = Math.max(1, (int) ((long) srcH * screenW / srcW));

        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        projection = mpm.getMediaProjection(resultCode, data);
        if (projection == null) throw new IllegalStateException("MediaProjection unavailable");
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {
                lastError = "Screen capture permission revoked";
                stopControl();
            }
        }, main);

        captureThread = new HandlerThread("lc-capture");
        captureThread.start();
        imageReader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2);
        imageReader.setOnImageAvailableListener(reader -> {
            Image img = null;
            try {
                img = reader.acquireLatestImage();
                if (img == null) return;
                Image.Plane[] planes = img.getPlanes();
                if (planes == null || planes.length == 0) return;
                ByteBuffer buf = planes[0].getBuffer();
                int stride = planes[0].getRowStride();
                int pixelStride = planes[0].getPixelStride();
                int pad = Math.max(0, stride - pixelStride * screenW);
                int allocW = screenW + (pixelStride > 0 ? pad / pixelStride : 0);
                Bitmap bmp = Bitmap.createBitmap(Math.max(1, allocW), screenH, Bitmap.Config.ARGB_8888);
                bmp.copyPixelsFromBuffer(buf);
                if (bmp.getWidth() != screenW || bmp.getHeight() != screenH)
                    bmp = Bitmap.createBitmap(bmp, 0, 0, Math.min(screenW, bmp.getWidth()), Math.min(screenH, bmp.getHeight()));
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG, 68, baos);
                latestJpeg = baos.toByteArray();
                try { bmp.recycle(); } catch (Exception ignored) {}
            } catch (Throwable ignored) {
            } finally {
                if (img != null) { try { img.close(); } catch (Exception ignored) {} }
            }
        }, new Handler(captureThread.getLooper()));

        virtualDisplay = projection.createVirtualDisplay("LINKCTRL-Phone", screenW, screenH, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader.getSurface(), null, null);
        if (virtualDisplay == null) throw new IllegalStateException("VirtualDisplay unavailable");
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                String ip = s.getInetAddress() != null ? s.getInetAddress().getHostAddress() : "";
                if (!isPrivateLanIp(ip)) {
                    logEvent("Blocked non-LAN client: " + ip);
                    s.close();
                    continue;
                }
                if (!isAllowedClient(ip)) {
                    logEvent("Blocked unpaired client: " + ip);
                    s.close();
                    continue;
                }
                exec.execute(() -> handle(s, ip));
            } catch (Exception e) {
                if (running) lastError = String.valueOf(e.getMessage());
            }
        }
    }

    private boolean isAllowedClient(String ip) {
        try {
            if (LinkCtrlService.instance != null) {
                DeviceInfo d = LinkCtrlService.instance.getConnectedDevice();
                if (d != null && d.ip != null && !d.ip.isEmpty()) return d.ip.equals(ip);
            }
        } catch (Exception ignored) {}
        return true; // token is required when no active paired session exists
    }

    private static boolean isPrivateLanIp(String ip) {
        if (ip == null) return false;
        if (ip.startsWith("::ffff:")) ip = ip.substring(7);
        return ip.startsWith("10.") || ip.startsWith("192.168.")
                || ip.startsWith("172.16.") || ip.startsWith("172.17.") || ip.startsWith("172.18.")
                || ip.startsWith("172.19.") || ip.startsWith("172.2") || ip.startsWith("172.30.")
                || ip.startsWith("172.31.") || ip.startsWith("127.");
    }

    private void handle(Socket s, String ip) {
        try {
            s.setSoTimeout(6000);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            String line = readLine(in);
            if (line == null || line.isEmpty()) { s.close(); return; }
            String[] req = line.split(" ");
            String method = req.length > 0 ? req[0] : "GET";
            String target = req.length > 1 ? req[1] : "/";
            int len = 0;
            String hdr;
            while ((hdr = readLine(in)) != null && !hdr.isEmpty()) {
                if (hdr.toLowerCase(Locale.US).startsWith("content-length:")) {
                    try { len = Integer.parseInt(hdr.substring(15).trim()); } catch (Exception ignored) {}
                }
            }
            byte[] body = len > 0 && len < 65536 ? readExact(in, len) : new byte[0];
            String bodyStr = new String(body, StandardCharsets.UTF_8);

            int qi = target.indexOf('?');
            String path = qi >= 0 ? target.substring(0, qi) : target;
            Map<String, String> q = parse(target.contains("?") ? target.substring(qi + 1) : "");
            Map<String, String> p = new HashMap<>(q);
            if ("POST".equalsIgnoreCase(method)) p.putAll(parse(bodyStr));

            if (!isPrivateLanIp(ip)) { respond(out, 403, "text/plain", "Local network only"); return; }
            if (!isAllowedClient(ip)) { respond(out, 403, "text/plain", "Paired device only"); return; }
            if (!"/".equals(path) && !"/index.html".equals(path) && !token.equals(p.get("token"))) {
                respond(out, 401, "text/plain", "unauthorized"); return;
            }

            lastClientIp = ip;
            switch (path) {
                case "/":
                    respond(out, 200, "text/html; charset=utf-8", html());
                    break;
                case "/info":
                    respond(out, 200, "application/json; charset=utf-8",
                            ("{\"ok\":true,\"w\":" + displayW + ",\"h\":" + displayH
                                    + ",\"captureW\":" + screenW + ",\"captureH\":" + screenH
                                    + ",\"capture\":" + (latestJpeg != null)
                                    + ",\"accessibility\":" + PhoneAccessibilityService.isEnabled(this)
                                    + ",\"keyboard\":" + (LcKeyboardService.getInstance() != null)
                                    + ",\"remainingMs\":" + getRemainingMs() + "}").getBytes(StandardCharsets.UTF_8));
                    break;
                case "/shot.jpg":
                    byte[] jpg = latestJpeg;
                    if (jpg == null) { respond(out, 503, "text/plain", "Waiting for screen capture"); }
                    else respond(out, 200, "image/jpeg", jpg);
                    break;
                case "/event":
                    dispatchEvent(p);
                    respond(out, 200, "text/plain", "ok");
                    break;
                case "/chat":
                    if ("POST".equalsIgnoreCase(method)) {
                        String ct = p.get("text");
                        if (ct != null && !ct.trim().isEmpty()) {
                            appendChat("pc", ct.trim());
                            notifyOwner("Chat from PC", ct.trim().length() > 100 ? ct.trim().substring(0, 100) + "..." : ct.trim());
                        }
                        respond(out, 200, "text/plain", "ok");
                    } else {
                        long after = 0;
                        try { after = Long.parseLong(p.get("after")); } catch (Exception ignored) {}
                        StringBuilder sb = new StringBuilder();
                        long last = after;
                        synchronized (chatMsgs) {
                            last = chatSeq;
                            for (ChatMsg m : chatMsgs) {
                                if (m.seq <= after) continue;
                                String encoded;
                                try { encoded = java.net.URLEncoder.encode(m.text, "UTF-8"); }
                                catch (Exception ignored) { encoded = m.text; }
                                sb.append(m.seq).append('\t').append(m.from).append('\t').append(encoded).append('\n');
                            }
                        }
                        respond(out, 200, "text/plain; charset=utf-8", (sb.toString() + "LAST\t" + last + "\n").getBytes(StandardCharsets.UTF_8));
                    }
                default:
                    respond(out, 404, "text/plain", "not found");
            }
        } catch (Exception ignored) {
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private volatile float pointerX = 0.5f, pointerY = 0.5f;
    private volatile long lastKeyboardNotice = 0;

    private void dispatchEvent(Map<String, String> p) {
        PhoneAccessibilityService ax = PhoneAccessibilityService.getInstance();
        String type = p.get("type");
        if (type == null) return;

        // Normalized cursor tracking (no injection on hover)
        float[] pt = point(p);
        if (pt != null) {
            pointerX = pt[0] / Math.max(1f, displayW);
            pointerY = pt[1] / Math.max(1f, displayH);
        }

        switch (type) {
            case "hover": {
                // pointer position updated above; no touch injection
                break;
            }
            case "chat": {
                String ct = p.get("text");
                if (ct != null && !ct.trim().isEmpty()) {
                    appendChat("pc", ct.trim());
                    notifyOwner("Chat from PC", ct.trim().length() > 100 ? ct.trim().substring(0, 100) + "..." : ct.trim());
                }
                break;
            }
            case "text": {
                LcKeyboardService ime = LcKeyboardService.getInstance();
                if (ime != null && ime.commit(p.get("text"))) break;
                if (System.currentTimeMillis() - lastKeyboardNotice > 20000) {
                    lastKeyboardNotice = System.currentTimeMillis();
                    lastError = "Enable LINKCTRL Keyboard in Android Settings to type from PC";
                    notifyOwner("Keyboard not active", "Select 'LINKCTRL Keyboard' in Android Settings → System → Keyboard to type from your PC.");
                }
                break;
            }
            case "keycode": {
                LcKeyboardService ime = LcKeyboardService.getInstance();
                int code;
                try { code = Integer.parseInt(p.get("code")); } catch (Exception e) { code = -1; }
                if (code > 0 && ime != null && ime.sendKey(code)) break;
                if (ax != null && code == 67) ax.key("back");
                break;
            }
            case "dbltap": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                float[] t = pt != null ? pt : new float[]{pointerX * displayW, pointerY * displayH};
                final float tx = t[0], ty = t[1];
                ax.tap(tx, ty);
                main.postDelayed(() -> { PhoneAccessibilityService a = PhoneAccessibilityService.getInstance(); if (a != null) a.tap(tx, ty); }, 110);
                break;
            }
            case "scroll": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                float dy = flt(p.get("dy"), 0.22f);
                float y2 = Math.max(0.04f, Math.min(0.96f, pointerY + dy));
                ax.swipe(pointerX * displayW, pointerY * displayH, pointerX * displayW, y2 * displayH, 220);
                break;
            }
            case "tap": case "click": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                float[] t = pt != null ? pt : new float[]{pointerX * displayW, pointerY * displayH};
                ax.tap(t[0], t[1]);
                break;
            }
            case "key": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                ax.key(p.get("key"));
                break;
            }
            case "swipe": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                float x1 = flt(p.get("x1"), pointerX), y1 = flt(p.get("y1"), pointerY);
                float x2 = flt(p.get("x2"), pointerX), y2 = flt(p.get("y2"), pointerY);
                ax.swipe(x1 * displayW, y1 * displayH, x2 * displayW, y2 * displayH, (long) flt(p.get("duration"), 300));
                break;
            }
            case "down": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                float[] t = pt != null ? pt : new float[]{pointerX * displayW, pointerY * displayH};
                synchronized (pathLock) {
                    dragX.clear(); dragY.clear(); dragT.clear();
                    dragX.add(t[0]); dragY.add(t[1]); dragT.add(eventTime(p));
                }
                break;
            }
            case "move": {
                if (ax == null) break;
                float[] t = pt != null ? pt : new float[]{pointerX * displayW, pointerY * displayH};
                synchronized (pathLock) {
                    if (!dragX.isEmpty() && dragX.size() < 240) {
                        dragX.add(t[0]); dragY.add(t[1]); dragT.add(eventTime(p));
                    }
                }
                break;
            }
            case "up": {
                if (ax == null) { lastError = "Accessibility service not enabled"; break; }
                float[] t = pt != null ? pt : new float[]{pointerX * displayW, pointerY * displayH};
                synchronized (pathLock) {
                    if (!dragX.isEmpty()) { dragX.add(t[0]); dragY.add(t[1]); dragT.add(eventTime(p)); }
                    if (dragX.size() >= 2) {
                        float[] xs = new float[dragX.size()], ys = new float[dragY.size()];
                        long[] ts = new long[dragT.size()];
                        for (int i = 0; i < xs.length; i++) { xs[i] = dragX.get(i); ys[i] = dragY.get(i); }
                        for (int i = 0; i < ts.length; i++) ts[i] = dragT.get(i);
                        ax.gesturePath(xs, ys, ts);
                    } else if (dragX.size() == 1) {
                        ax.tap(dragX.get(0), dragY.get(0));
                    }
                    dragX.clear(); dragY.clear(); dragT.clear();
                }
                break;
            }
        }
    }

    private float[] point(Map<String, String> p) {
        try {
            float x = flt(p.get("x"), -1), y = flt(p.get("y"), -1);
            if (x < 0 || y < 0) return null;
            if (x > 1.01f || y > 1.01f) {
                float w = flt(p.get("w"), displayW), h = flt(p.get("h"), displayH);
                x = x / Math.max(1f, w); y = y / Math.max(1f, h);
            }
            return new float[]{Math.max(0, Math.min(1, x)) * displayW, Math.max(0, Math.min(1, y)) * displayH};
        } catch (Exception e) { return null; }
    }

    private static long eventTime(Map<String, String> p) {
        try {
            String t = p.get("t");
            if (t != null && !t.isEmpty()) return Long.parseLong(t);
        } catch (Exception ignored) {}
        return System.currentTimeMillis();
    }

    private static float flt(String s, float d) {
        if (s == null || s.isEmpty()) return d;
        try { return Float.parseFloat(s); } catch (Exception e) { return d; }
    }

    private void logEvent(String msg) {
        lastError = msg;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                makeChannel();
                Notification.Builder b = Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
                b.setSmallIcon(R.drawable.ic_launcher).setContentTitle("LINKCTRL Security").setContentText(msg).setAutoCancel(true);
                nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
            }
        } catch (Exception ignored) {}
    }

    private static Map<String, String> parse(String query) {
        Map<String, String> out = new HashMap<>();
        if (query == null || query.isEmpty()) return out;
        for (String part : query.split("&")) {
            int i = part.indexOf('=');
            try {
                if (i >= 0) out.put(URLDecoder.decode(part.substring(0, i), "UTF-8"), URLDecoder.decode(part.substring(i + 1), "UTF-8"));
                else out.put(URLDecoder.decode(part, "UTF-8"), "");
            } catch (Exception ignored) {}
        }
        return out;
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) break;
        }
        return b.size() == 0 ? "" : new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] readExact(InputStream in, int len) throws IOException {
        byte[] b = new byte[len];
        int off = 0;
        while (off < len) {
            int r = in.read(b, off, len - off);
            if (r < 0) break;
            off += r;
        }
        return off == len ? b : java.util.Arrays.copyOf(b, off);
    }

    private static void respond(OutputStream out, int code, String ct, String body) throws IOException {
        respond(out, code, ct, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void respond(OutputStream out, int code, String ct, byte[] body) throws IOException {
        String status = code == 200 ? "OK" : code == 401 ? "Unauthorized" : code == 403 ? "Forbidden" : "Error";
        String head = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + ct + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store, no-cache, must-revalidate\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private String html() {
        return "<!doctype html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'>"
                + "<title>LINKCTRL Phone</title><style>"
                + "html,body{margin:0;height:100%;background:#000;color:#f0f0f5;font-family:system-ui,sans-serif;overflow:hidden}"
                + "#screen{position:fixed;inset:0;width:100%;height:100%;object-fit:contain;touch-action:none}"
                + "#bar{position:fixed;left:8px;top:8px;z-index:5;background:rgba(20,20,24,.75);border:1px solid #3a3a44;border-radius:10px;padding:6px;display:none}"
                + "button{background:#6A0DAD;color:#fff;border:0;border-radius:8px;padding:8px 10px;font-size:12px}"
                + "</style></head><body>"
                + "<img id='screen' alt=''/><div id='bar'>"
                + "<button onclick=\"key('back')\">Back</button> <button onclick=\"key('home')\">Home</button> "
                + "<button onclick=\"key('recents')\">Recents</button> <button onclick=\"toggle()\">Hide</button>"
                + "</div><script>"
                + "const token=new URL(location.href).searchParams.get('token')||'';const img=document.getElementById('screen');"
                + "let last=0;function frame(){img.src='/shot.jpg?token='+encodeURIComponent(token)+'&t='+Date.now();setTimeout(frame,400)}frame();"
                + "async function ev(p){p.token=token;try{await fetch('/event?token='+encodeURIComponent(token),{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams(p)})}catch(e){}}"
                + "function key(k){ev({type:'key',key:k})}"
                + "function pt(e){const r=img.getBoundingClientRect();const t=(e.touches&&e.touches[0])||(e.changedTouches&&e.changedTouches[0])||e;return {x:(t.clientX-r.left)/r.width,y:(t.clientY-r.top)/r.height,w:1,h:1}}"
                + "let down=false,sx=0,sy=0;img.addEventListener('touchstart',e=>{down=true;const p=pt(e);sx=p.x;sy=p.y;ev(Object.assign({type:'down'},p));e.preventDefault()},{passive:false});"
                + "img.addEventListener('touchmove',e=>{if(!down)return;const p=pt(e);const n=Date.now();if(n-last>50){last=n;ev(Object.assign({type:'move'},p))}e.preventDefault()},{passive:false});"
                + "img.addEventListener('touchend',e=>{if(!down)return;down=false;const p=pt(e);ev(Object.assign({type:'up'},p));e.preventDefault()},{passive:false});"
                + "img.addEventListener('mousedown',e=>{down=true;const p=pt(e);sx=p.x;sy=p.y;ev(Object.assign({type:'down'},p))});"
                + "img.addEventListener('mousemove',e=>{if(!down)return;const p=pt(e);const n=Date.now();if(n-last>50){last=n;ev(Object.assign({type:'move'},p))}});"
                + "img.addEventListener('mouseup',e=>{if(!down)return;down=false;const p=pt(e);ev(Object.assign({type:'up'},p))});"
                + "document.addEventListener('keydown',e=>{if(e.key==='Backspace'||e.key==='Escape')key('back');});"
                + "function toggle(){const b=document.getElementById('bar');b.style.display=b.style.display==='block'?'none':'block'}"
                + "setTimeout(()=>{document.getElementById('bar').style.display='block'},200);"
                + "</script></body></html>";
    }

    @Override public void onDestroy() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Exception ignored) {}
        try { if (imageReader != null) imageReader.close(); } catch (Exception ignored) {}
        try { if (projection != null) projection.stop(); } catch (Exception ignored) {}
        try { if (captureThread != null) captureThread.quit(); } catch (Exception ignored) {}
        exec.shutdownNow();
        if (instance == this) instance = null;
        super.onDestroy();
    }
}
