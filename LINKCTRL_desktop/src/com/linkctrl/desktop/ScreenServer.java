package com.linkctrl.desktop;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

public class ScreenServer {
    private final int port;
    private final String token;
    private HttpServer server;
    private final Robot robot;
    private final Rectangle screenRect;
    private volatile String lastError = "";
    // Ordered input processing: prevents out-of-order mouse move/press/release
    private final java.util.concurrent.ExecutorService eventExec = java.util.concurrent.Executors.newSingleThreadExecutor();

    public ScreenServer(int port, String token) throws Exception {
        this.port = port;
        this.token = token;
        this.robot = new Robot();
        Dimension d = Toolkit.getDefaultToolkit().getScreenSize();
        this.screenRect = new Rectangle(0, 0, d.width, d.height);
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.createContext("/", new RootHandler());
        server.createContext("/shot.jpg", new ShotHandler());
        server.createContext("/event", new EventHandler());
        server.createContext("/info", new InfoHandler());
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(0);
        eventExec.shutdownNow();
    }
    public int getPort() { return port; }
    public String getToken() { return token; }

    private boolean auth(HttpExchange ex) {
        String q = ex.getRequestURI().getRawQuery();
        Map<String,String> p = parseQuery(q);
        String t = p.get("token");
        if (t == null) {
            String auth = ex.getRequestHeaders().getFirst("X-LinkCtrl-Token");
            t = auth;
        }
        return token.equals(t);
    }

    private boolean allowedRemote(HttpExchange ex) {
        try {
            String ip = ex.getRemoteAddress().getAddress().getHostAddress();
            return isPrivateLanIp(ip) || "127.0.0.1".equals(ip) || "::1".equals(ip);
        } catch (Exception e) { return false; }
    }
    private static boolean isPrivateLanIp(String ip) {
        if (ip == null) return false;
        if (ip.startsWith("::ffff:")) ip = ip.substring(7);
        return ip.startsWith("10.") || ip.startsWith("192.168.") || ip.startsWith("172.16.") || ip.startsWith("172.17.") || ip.startsWith("172.18.") || ip.startsWith("172.19.") || ip.startsWith("172.2") || ip.startsWith("172.30.") || ip.startsWith("172.31.") || ip.startsWith("127.");
    }

    private void send(HttpExchange ex, int code, String ct, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", ct);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Cache-Control", "no-store, no-cache, must-revalidate");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.sendResponseHeaders(code, body.length);
        OutputStream os = ex.getResponseBody();
        os.write(body);
        os.close();
    }
    private void sendText(HttpExchange ex, int code, String text) throws IOException {
        send(ex, code, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    class RootHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            if (!allowedRemote(ex)) { sendText(ex, 403, "Forbidden: local network only"); return; }
            String html = html();
            send(ex, 200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
        }
    }

    class InfoHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            if (!allowedRemote(ex)) { sendText(ex, 403, "Forbidden: local network only"); return; }
            if (!auth(ex)) { sendText(ex, 401, "unauthorized"); return; }
            sendText(ex, 200, "{\"ok\":true,\"w\":"+screenRect.width+",\"h\":"+screenRect.height+"}");
        }
    }

    class ShotHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            if (!allowedRemote(ex)) { sendText(ex, 403, "Forbidden: local network only"); return; }
            if (!auth(ex)) { sendText(ex, 401, "unauthorized"); return; }
            try {
                BufferedImage img = robot.createScreenCapture(screenRect);
                // scale down for phone bandwidth
                int tw = Math.min(1280, img.getWidth());
                int th = (int) ((long) img.getHeight() * tw / img.getWidth());
                BufferedImage scaled = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = scaled.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(img, 0, 0, tw, th, null);
                g.dispose();
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(scaled, "jpg", baos);
                byte[] bytes = baos.toByteArray();
                ex.getResponseHeaders().set("Content-Type", "image/jpeg");
                ex.getResponseHeaders().set("Cache-Control", "no-store");
                ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                ex.sendResponseHeaders(200, bytes.length);
                OutputStream os = ex.getResponseBody();
                os.write(bytes);
                os.close();
            } catch (Throwable t) {
                lastError = t.toString();
                sendText(ex, 500, "capture error: " + t);
            }
        }
    }

    class EventHandler implements HttpHandler {
        public void handle(HttpExchange ex) throws IOException {
            if (!allowedRemote(ex)) { sendText(ex, 403, "Forbidden: local network only"); return; }
            if (!auth(ex)) { sendText(ex, 401, "unauthorized"); return; }
            final Map<String,String> p = parseQuery(readAll(ex.getRequestBody()));
            eventExec.execute(() -> {
                try { dispatch(p); } catch (Throwable ignored) {}
            });
            sendText(ex, 200, "ok");
        }

        private void dispatch(Map<String,String> p) {
                String type = p.get("type");
                if (type == null) type = "";
                switch (type) {
                    case "move": {
                        Point pt = mapPoint(p);
                        robot.mouseMove(pt.x, pt.y);
                        break;
                    }
                    case "down": {
                        Point pt = mapPoint(p);
                        robot.mouseMove(pt.x, pt.y);
                        robot.mousePress(buttonMask(p.get("btn")));
                        break;
                    }
                    case "up": {
                        Point pt = mapPoint(p);
                        robot.mouseMove(pt.x, pt.y);
                        robot.mouseRelease(buttonMask(p.get("btn")));
                        break;
                    }
                    case "click": {
                        Point pt = mapPoint(p);
                        int mask = buttonMask(p.get("btn"));
                        robot.mouseMove(pt.x, pt.y);
                        robot.mousePress(mask); robot.mouseRelease(mask);
                        break;
                    }
                    case "dblclick": {
                        Point pt = mapPoint(p);
                        int mask = buttonMask(p.get("btn"));
                        robot.mouseMove(pt.x, pt.y);
                        for (int i = 0; i < 2; i++) {
                            robot.mousePress(mask);
                            robot.delay(25);
                            robot.mouseRelease(mask);
                            if (i == 0) robot.delay(70);
                        }
                        break;
                    }
                    case "scroll": {
                        int dy = parseInt(p.get("dy"), 0);
                        robot.mouseWheel(dy);
                        break;
                    }
                    case "text": {
                        String text = p.get("text");
                        if (text != null) typeText(text);
                        break;
                    }
                    case "key": {
                        String k = p.get("key");
                        handleKey(k);
                        break;
                    }
                }
        }
    }

    private Point mapPoint(Map<String,String> p) {
        double x = parseDouble(p.get("x"), 0);
        double y = parseDouble(p.get("y"), 0);
        double w = parseDouble(p.get("w"), screenRect.width);
        double h = parseDouble(p.get("h"), screenRect.height);
        int sx = (int) Math.round(x * screenRect.width / Math.max(1.0, w));
        int sy = (int) Math.round(y * screenRect.height / Math.max(1.0, h));
        sx = Math.max(0, Math.min(screenRect.width-1, sx));
        sy = Math.max(0, Math.min(screenRect.height-1, sy));
        return new Point(sx, sy);
    }

    private int buttonMask(String btn) {
        if ("right".equals(btn)) return InputEvent.BUTTON3_DOWN_MASK;
        if ("middle".equals(btn)) return InputEvent.BUTTON2_DOWN_MASK;
        return InputEvent.BUTTON1_DOWN_MASK;
    }

    private void handleKey(String k) {
        if (k == null) return;
        try {
            switch (k) {
                case "Enter": press(java.awt.event.KeyEvent.VK_ENTER); return;
                case "Backspace": press(java.awt.event.KeyEvent.VK_BACK_SPACE); return;
                case "Tab": press(java.awt.event.KeyEvent.VK_TAB); return;
                case "Escape": press(java.awt.event.KeyEvent.VK_ESCAPE); return;
                case "ArrowUp": press(java.awt.event.KeyEvent.VK_UP); return;
                case "ArrowDown": press(java.awt.event.KeyEvent.VK_DOWN); return;
                case "ArrowLeft": press(java.awt.event.KeyEvent.VK_LEFT); return;
                case "ArrowRight": press(java.awt.event.KeyEvent.VK_RIGHT); return;
                case "Home": press(java.awt.event.KeyEvent.VK_HOME); return;
                case "End": press(java.awt.event.KeyEvent.VK_END); return;
                case "Delete": press(java.awt.event.KeyEvent.VK_DELETE); return;
                case "Ctrl+A": combo(java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.VK_A); return;
                case "Ctrl+C": combo(java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.VK_C); return;
                case "Ctrl+V": combo(java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.VK_V); return;
                case "Ctrl+X": combo(java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.VK_X); return;
                case "Ctrl+Z": combo(java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.VK_Z); return;
                case "Alt+Tab": combo(java.awt.event.KeyEvent.VK_ALT, java.awt.event.KeyEvent.VK_TAB); return;
                case "Win": press(java.awt.event.KeyEvent.VK_WINDOWS); return;
            }
            if (k.length() == 1) {
                typeText(k);
            }
        } catch (Exception ignored) {}
    }

    private void press(int key) { robot.keyPress(key); robot.keyRelease(key); }
    private void combo(int mod, int key) { robot.keyPress(mod); robot.keyPress(key); robot.keyRelease(key); robot.keyRelease(mod); }

    private void typeText(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            typeChar(c);
        }
    }

    private void typeChar(char c) {
        try {
            int keyCode = getKeyCode(c);
            if (keyCode == -1) {
                // fallback: clipboard paste for unsupported chars
                pasteChar(c);
                return;
            }
            boolean shift = Character.isUpperCase(c) || isShiftedSymbol(c);
            if (shift) robot.keyPress(java.awt.event.KeyEvent.VK_SHIFT);
            robot.keyPress(keyCode);
            robot.keyRelease(keyCode);
            if (shift) robot.keyRelease(java.awt.event.KeyEvent.VK_SHIFT);
        } catch (Exception e) {
            // ignore
        }
    }

    private void pasteChar(char c) {
        try {
            java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(String.valueOf(c));
            java.awt.datatransfer.Clipboard cb = Toolkit.getDefaultToolkit().getSystemClipboard();
            java.awt.datatransfer.Transferable old = null;
            try { old = cb.getContents(null); } catch (Exception ignored) {}
            cb.setContents(sel, sel);
            combo(java.awt.event.KeyEvent.VK_CONTROL, java.awt.event.KeyEvent.VK_V);
            Thread.sleep(30);
            if (old != null) { try { cb.setContents(old, null); } catch (Exception ignored) {} }
        } catch (Exception ignored) {}
    }

    private int getKeyCode(char c) {
        char u = Character.toUpperCase(c);
        if (u >= 'A' && u <= 'Z') return java.awt.event.KeyEvent.VK_A + (u - 'A');
        if (u >= '0' && u <= '9') return java.awt.event.KeyEvent.VK_0 + (u - '0');
        switch (c) {
            case ' ': return java.awt.event.KeyEvent.VK_SPACE;
            case '.': return java.awt.event.KeyEvent.VK_PERIOD;
            case ',': return java.awt.event.KeyEvent.VK_COMMA;
            case '-': return java.awt.event.KeyEvent.VK_MINUS;
            case '=': return java.awt.event.KeyEvent.VK_EQUALS;
            case ';': return java.awt.event.KeyEvent.VK_SEMICOLON;
            case ':': return java.awt.event.KeyEvent.VK_SEMICOLON;
            case '\'': return java.awt.event.KeyEvent.VK_QUOTE;
            case '/': return java.awt.event.KeyEvent.VK_SLASH;
            case '\\': return java.awt.event.KeyEvent.VK_BACK_SLASH;
            case '[': return java.awt.event.KeyEvent.VK_OPEN_BRACKET;
            case ']': return java.awt.event.KeyEvent.VK_CLOSE_BRACKET;
            case '`': return java.awt.event.KeyEvent.VK_BACK_QUOTE;
            case '\n': return java.awt.event.KeyEvent.VK_ENTER;
            case '\t': return java.awt.event.KeyEvent.VK_TAB;
            case '!': case '@': case '#': case '$': case '%': case '^': case '&': case '*': case '(': case ')':
            case '_': case '+': case '{': case '}': case '|': case '"': case '<': case '>': case '?': case '~':
                return shiftedSymbol(c);
        }
        return -1;
    }

    private static boolean isShiftedSymbol(char c) {
        return "!@#$%^&*()_+{}|\":<>?~".indexOf(c) >= 0;
    }

    private int shiftedSymbol(char c) {
        switch (c) {
            case '!': return java.awt.event.KeyEvent.VK_1;
            case '@': return java.awt.event.KeyEvent.VK_2;
            case '#': return java.awt.event.KeyEvent.VK_3;
            case '$': return java.awt.event.KeyEvent.VK_4;
            case '%': return java.awt.event.KeyEvent.VK_5;
            case '^': return java.awt.event.KeyEvent.VK_6;
            case '&': return java.awt.event.KeyEvent.VK_7;
            case '*': return java.awt.event.KeyEvent.VK_8;
            case '(': return java.awt.event.KeyEvent.VK_9;
            case ')': return java.awt.event.KeyEvent.VK_0;
            case '_': return java.awt.event.KeyEvent.VK_MINUS;
            case '+': return java.awt.event.KeyEvent.VK_EQUALS;
            case '{': return java.awt.event.KeyEvent.VK_OPEN_BRACKET;
            case '}': return java.awt.event.KeyEvent.VK_CLOSE_BRACKET;
            case '|': return java.awt.event.KeyEvent.VK_BACK_SLASH;
            case '"': return java.awt.event.KeyEvent.VK_QUOTE;
            case '<': return java.awt.event.KeyEvent.VK_COMMA;
            case '>': return java.awt.event.KeyEvent.VK_PERIOD;
            case '?': return java.awt.event.KeyEvent.VK_SLASH;
            case '~': return java.awt.event.KeyEvent.VK_BACK_QUOTE;
        }
        return -1;
    }

    private static String readAll(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096]; int n;
        while ((n = is.read(buf)) >= 0) baos.write(buf, 0, n);
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Map<String,String> parseQuery(String q) {
        Map<String,String> m = new HashMap<String,String>();
        if (q == null || q.isEmpty()) return m;
        for (String part : q.split("&")) {
            int i = part.indexOf('=');
            String k = i>=0 ? part.substring(0,i) : part;
            String v = i>=0 ? part.substring(i+1) : "";
            try {
                k = URLDecoder.decode(k, "UTF-8");
                v = URLDecoder.decode(v, "UTF-8");
            } catch (Exception ignored) {}
            m.put(k, v);
        }
        return m;
    }

    private static int parseInt(String s, int def){ try { return Integer.parseInt(s.trim()); } catch(Exception e){ return def; } }
    private static double parseDouble(String s, double def){ try { return Double.parseDouble(s.trim()); } catch(Exception e){ return def; } }

    private String html() {
        return "<!doctype html><html><head><meta charset='utf-8'/>" +
            "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'/>" +
            "<title>LINKCTRL</title>" +
            "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}" +
            "#screen{position:fixed;inset:0;width:100vw;height:100vh;object-fit:contain;background:#000;touch-action:none;display:block;}" +
            "#err{display:none;position:fixed;left:8px;bottom:8px;color:#888;font:12px sans-serif;}" +
            "</style></head><body>" +
            "<img id='screen' src='' alt=''/>" +
            "<div id='err'></div>" +
            "<script>" +
            "let token=''; let timer=null; let busy=false; let chain=Promise.resolve(); let down=false; let twoFinger=false; let lastTouchY=0; let lastSend=0;" +
            "const img=document.getElementById('screen'); const err=document.getElementById('err');" +
            "function getParam(n){try{return new URL(location.href).searchParams.get(n)||'';}catch(e){return ''}}" +
            "token=getParam('token');" +
            "function connect(){ if(!token) return; if(timer) clearInterval(timer); timer=setInterval(loadFrame,150); loadFrame(); }" +
            "function loadFrame(){ if(!token||busy) return; busy=true; const pre=new Image();" +
            " pre.onload=()=>{ img.src=pre.src; busy=false; err.style.display='none'; };" +
            " pre.onerror=()=>{ busy=false; };" +
            " pre.src='/shot.jpg?token='+encodeURIComponent(token)+'&t='+Date.now(); }" +
            "// object-fit:contain letterboxes the image, so map to the real content box, not the viewport" +
            "function contentRect(el){ const r=el.getBoundingClientRect(); const nw=el.naturalWidth||r.width, nh=el.naturalHeight||r.height;" +
            " const s=Math.min(r.width/nw,r.height/nh); const w=nw*s, h=nh*s;" +
            " return {left:r.left+(r.width-w)/2, top:r.top+(r.height-h)/2, w:w, h:h}; }" +
            "function pos(e,el){ const c=contentRect(el); const t=(e.touches&&e.touches[0])?e.touches[0]:(e.changedTouches&&e.changedTouches[0])?e.changedTouches[0]:e;" +
            " return {x:Math.max(0,Math.min(c.w,t.clientX-c.left)), y:Math.max(0,Math.min(c.h,t.clientY-c.top)), w:c.w, h:c.h}; }" +
            "function sendEvent(p){ if(!token) return; p.token=token; const body=new URLSearchParams(p).toString();" +
            " chain=chain.then(()=>fetch('/event?token='+encodeURIComponent(token),{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body})).catch(()=>{}); }" +
            "function btnOf(e){ return e.button===2?'right':e.button===1?'middle':'left'; }" +
            "img.addEventListener('touchstart',(e)=>{ e.preventDefault(); if(e.touches.length>=2){ twoFinger=true; down=false; lastTouchY=(e.touches[0].clientY+e.touches[1].clientY)/2; return; }" +
            " twoFinger=false; down=true; const p=pos(e,img); sendEvent({type:'down',x:p.x,y:p.y,w:p.w,h:p.h,btn:'left'}); },{passive:false});" +
            "img.addEventListener('touchmove',(e)=>{ e.preventDefault(); const now=Date.now();" +
            " if(e.touches.length>=2){ const y=(e.touches[0].clientY+e.touches[1].clientY)/2; const d=lastTouchY-y; lastTouchY=y;" +
            "  if(Math.abs(d)>2&&now-lastSend>40){ lastSend=now; sendEvent({type:'scroll',dy:Math.round(d*1.3)}); } return; }" +
            " if(!down||now-lastSend<35) return; lastSend=now; const p=pos(e,img); sendEvent({type:'move',x:p.x,y:p.y,w:p.w,h:p.h,btn:'left'}); },{passive:false});" +
            "img.addEventListener('touchend',(e)=>{ e.preventDefault(); if(twoFinger){ if(e.touches.length===0) twoFinger=false; return; }" +
            " if(!down) return; down=false; const p=pos(e,img); sendEvent({type:'up',x:p.x,y:p.y,w:p.w,h:p.h,btn:'left'}); },{passive:false});" +
            "img.addEventListener('touchcancel',()=>{ if(down){ down=false; sendEvent({type:'up',x:0,y:0,w:1,h:1,btn:'left'}); } twoFinger=false; },{passive:false});" +
            "img.addEventListener('mousedown',(e)=>{ const p=pos(e,img); sendEvent({type:'down',x:p.x,y:p.y,w:p.w,h:p.h,btn:btnOf(e)}); });" +
            "window.addEventListener('mousemove',(e)=>{ const p=pos(e,img); sendEvent({type:'move',x:p.x,y:p.y,w:p.w,h:p.h,btn:btnOf(e)}); });" +
            "window.addEventListener('mouseup',(e)=>{ const p=pos(e,img); sendEvent({type:'up',x:p.x,y:p.y,w:p.w,h:p.h,btn:btnOf(e)}); });" +
            "img.addEventListener('dblclick',(e)=>{ e.preventDefault(); const p=pos(e,img); sendEvent({type:'dblclick',x:p.x,y:p.y,w:p.w,h:p.h,btn:'left'}); });" +
            "img.addEventListener('wheel',(e)=>{ e.preventDefault(); sendEvent({type:'scroll',dy:-Math.sign(e.deltaY)*3}); },{passive:false});" +
            "img.addEventListener('contextmenu',(e)=>e.preventDefault());" +
            "connect();" +
            "</script></body></html>";
    }
}
