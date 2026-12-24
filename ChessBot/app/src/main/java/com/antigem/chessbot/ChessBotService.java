package com.antigem.chessbot;

import android.accessibilityservice.GestureDescription;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.PointF;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.widget.Toast;

import com.antigem.chessbot.core.BoardDetector;
import com.antigem.chessbot.core.BoardRect;
import com.antigem.chessbot.core.ChessRules;
import com.antigem.chessbot.core.FenBuilder;
import com.antigem.chessbot.core.MoveInfo;
import com.antigem.chessbot.core.PieceClassifier;
import com.antigem.chessbot.core.PixelImage;
import com.antigem.chessbot.core.StockfishEngine;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.function.Consumer;

/** Foreground service: screen capture, overlays, vision + Stockfish analysis and auto-move. */
public class ChessBotService extends Service {
    public static volatile boolean RUNNING = false;
    public static volatile boolean HAS_PROJECTION = false;
    public static final String ACTION_START = "com.antigem.chessbot.START";
    public static final String ACTION_SHOW_BUBBLE = "com.antigem.chessbot.SHOW_BUBBLE";
    public static final String ACTION_CALIBRATE = "com.antigem.chessbot.CALIBRATE";
    public static final String ACTION_SELECT_BOARD = "com.antigem.chessbot.SELECT_BOARD";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    private static final String CHANNEL_ID = "chess_bot_channel";
    private static final int NOTIF_ID = 1;

    private WindowManager windowManager;
    private MediaProjection mediaProjection;
    private MediaProjection.Callback projectionCallback;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private int screenWidth, screenHeight, screenDensity;

    private FloatingBubble bubble;
    private ResultCard card;
    private ArrowOverlay arrow;
    private BoardSelectOverlay boardSelect;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final PieceClassifier classifier = new PieceClassifier();
    private final StockfishEngine engine = new StockfishEngine();
    private volatile boolean busy = false;
    private boolean awaitingCalibration = false;
    private BoardRect manualRect = null; // user-selected board, used for calibration and stable alignment

    @Override
    public void onCreate() {
        super.onCreate();
        RUNNING = true;
        try {
            windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            DisplayMetrics m = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(m);
            screenWidth = m.widthPixels;
            screenHeight = m.heightPixels;
            screenDensity = m.densityDpi;
            createChannel();
            Prefs.loadCalibration(this, classifier);
            manualRect = Prefs.savedBoard(this);
            awaitingCalibration = !classifier.isCalibrated() || manualRect == null;
            arrow = new ArrowOverlay(this, windowManager);
            card = new ResultCard(this, windowManager, new ResultCard.ActionListener() {
                @Override
                public void onAction(String action) {
                    handleCardAction(action);
                }
                @Override
                public void onDismiss() {
                    if (arrow != null) arrow.hide();
                    if (bubble != null) bubble.show();
                }
            });
        } catch (Throwable t) {
            CrashLogger.log(this, "onCreate", t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        try {
            if (ACTION_START.equals(action)) {
                try {
                    startForegroundCompat(buildNotification("Chess AI is ready — tap ♞ on your turn"));
                } catch (Throwable t) {
                    CrashLogger.log(this, "startForeground", t);
                    toast("Could not start screen service: " + shortMsg(t), true);
                    stopSelf();
                    return START_NOT_STICKY;
                }
                if (intent.hasExtra(EXTRA_RESULT_DATA)) {
                    if (mediaProjection != null) teardownProjection();
                    setupProjection(intent);
                }
                showBubble();
            } else if (ACTION_SHOW_BUBBLE.equals(action)) {
                showBubble();
            } else if (ACTION_CALIBRATE.equals(action)) {
                startCalibration();
            } else if (ACTION_SELECT_BOARD.equals(action)) {
                openBoardSelector();
            }
        } catch (Throwable t) {
            CrashLogger.log(this, "onStartCommand", t);
            toast("Chess AI error: " + shortMsg(t), true);
        }
        return START_STICKY;
    }

    private void showBubble() {
        try {
            if (bubble == null) {
                bubble = new FloatingBubble(this, windowManager, new FloatingBubble.Listener() {
                    @Override public void onActivate() { onBubbleTap(); }
                    @Override public void onClose() { stopSelf(); }
                });
                bubble.restorePosition();
            }
            bubble.show();
            if (awaitingCalibration) {
                card.show("Learn this board",
                        "Open a chess app showing the standard starting position, then tap ♞. "
                        + "Chess AI will learn the pieces and board edges for this theme.",
                        false, "Select board manually", ACTION_SELECT_BOARD);
            }
        } catch (Throwable t) {
            CrashLogger.log(this, "showBubble", t);
            toast("Bubble error: " + shortMsg(t), true);
        }
    }

    private void hideOverlays() {
        if (bubble != null) bubble.hide();
        if (card != null) card.hide();
        if (arrow != null) arrow.hide();
    }

    private void showOverlays() {
        if (bubble != null) bubble.show();
    }

    private void handleCardAction(String action) {
        if (ACTION_SELECT_BOARD.equals(action)) {
            openBoardSelector();
        } else if (ACTION_CALIBRATE.equals(action)) {
            startCalibration();
        } else if ("accessibility".equals(action)) {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                toast("Enable Chess AI; for sideloaded apps first allow \"Allow restricted settings\"", true);
            } catch (Throwable t) {
                toast("Open Settings → Accessibility → Chess AI", true);
            }
        }
    }

    private void startCalibration() {
        hideOverlays();
        awaitingCalibration = true;
        mainHandler.postDelayed(() -> runAnalysis(true), 220);
    }

    private void openBoardSelector() {
        hideOverlays();
        if (boardSelect != null) boardSelect.remove();
        boardSelect = new BoardSelectOverlay(this, windowManager, new BoardSelectOverlay.Listener() {
            @Override
            public void onRegion(RectF region) {
                boardSelect = null;
                float side = Math.min(region.width(), region.height());
                manualRect = new BoardRect(region.left, region.top, side, 0);
                awaitingCalibration = true;
                mainHandler.postDelayed(() -> runAnalysis(true), 220);
            }
            @Override
            public void onCancel() {
                boardSelect = null;
                showOverlays();
            }
        });
        boardSelect.show();
    }

    /** One tap of the bubble: capture (with overlays hidden), calibrate or analyse. */
    private void onBubbleTap() {
        if (busy) return;
        busy = true;
        hideOverlays();
        mainHandler.postDelayed(() -> {
            try {
                if (awaitingCalibration || !classifier.isCalibrated()) {
                    runAnalysis(true);
                } else {
                    runAnalysis(false);
                }
            } catch (Throwable t) {
                CrashLogger.log(this, "onBubbleTap", t);
                showOverlays();
                card.show("Error", shortMsg(t), false, "Select board", ACTION_SELECT_BOARD);
                busy = false;
            }
        }, 220);
    }

    private void runAnalysis(boolean calibrationMode) {
        try {
            Bitmap bmp = captureBitmap();
            if (bmp == null) {
                showOverlays();
                card.show("Capture unavailable", "Open Chess AI and tap Start to grant screen capture.", false, null, null);
                busy = false;
                return;
            }
            PixelImage img = toPixelImage(bmp);
            bmp.recycle();
            BoardRect rect = findBoard(img);
            if (rect == null) {
                showOverlays();
                card.show("Board not found",
                        "Could not detect the chess board. Tap 'Select board' and draw a box around it.",
                        false, "Select board", ACTION_SELECT_BOARD);
                busy = false;
                return;
            }

            if (calibrationMode) {
                PieceClassifier.BootstrapResult br = classifier.bootstrap(img, rect);
                if (!br.ok) {
                    showOverlays();
                    card.show("Calibration failed", br.reason
                                    + "\n\nSet up the standard starting position (all 32 pieces visible, no pop-ups), then tap ♞ again.",
                            false, "Select board", ACTION_SELECT_BOARD);
                    busy = false;
                    return;
                }
                manualRect = rect;
                Prefs.saveCalibration(this, classifier, rect);
                awaitingCalibration = false;
                showOverlays();
                card.show("Board learned", "Tap ♞ whenever it is your turn to get the best move.", false, null, null);
                busy = false;
                return;
            }

            // Normal analysis
            PieceClassifier.Classification cls = classifier.classify(img, rect);
            if (cls == null) {
                awaitingCalibration = true;
                showOverlays();
                card.show("Not calibrated", "Tap 'Select board' to calibrate this board theme.", false,
                        "Select board", ACTION_SELECT_BOARD);
                busy = false;
                return;
            }
            boolean userWhite = Prefs.userIsWhite(this);
            ChessRules.RepairResult rep = ChessRules.repairScreenGrid(cls.grid, cls.costs,
                    classifier.isBottomWhite(), userWhite);
            if (!rep.status.valid) {
                showOverlays();
                String msg = rep.status.error == null ? "Illegal position" : rep.status.error;
                msg += "\n\nDetected " + rep.fen.split(" ")[0];
                card.show("Couldn't read the board", msg, false, "Recalibrate", ACTION_CALIBRATE);
                busy = false;
                return;
            }
            if (rep.status.gameOverText != null) {
                showOverlays();
                card.show("Game over", rep.status.gameOverText, false, null, null);
                busy = false;
                return;
            }
            card.show("Thinking…", "Stockfish is analysing " + (userWhite ? "White" : "Black") + " (" + Prefs.thinkMs(this) + " ms)",
                    true, null, null);

            // Run Stockfish off the main thread so the UI stays responsive.
            final String fen = rep.fen;
            final boolean stmWhite = userWhite;
            final BoardRect boardRect = rect;
            final char[][] beforeGrid = rep.grid;
            final String repairs = rep.repairs;
            final int think = Prefs.thinkMs(this);
            final File sf = new File(getApplicationInfo().nativeLibraryDir, "libstockfish.so");
            new Thread(() -> {
                try {
                    if (!engine.isReady()) engine.start(sf, getCacheDir());
                    StockfishEngine.RawResult raw = engine.analyze(fen, think);
                    MoveInfo move = ChessRules.decodeBestMove(fen, stmWhite, raw.bestMove,
                            raw.mate, raw.mateIn, raw.cp, raw.depth, raw.pvUci, raw.thinkMs);
                    if (move == null) {
                        mainHandler.post(() -> {
                            showOverlays();
                            card.show("Engine error", "Stockfish returned an illegal move (" + raw.bestMove + ").",
                                    false, "Recalibrate", ACTION_CALIBRATE);
                            busy = false;
                        });
                        return;
                    }
                    move.bottomIsWhite = classifier.isBottomWhite();
                    mainHandler.post(() -> presentMove(boardRect, beforeGrid, move, repairs));
                } catch (Throwable e) {
                    CrashLogger.log(ChessBotService.this, "engine", e);
                    mainHandler.post(() -> {
                        showOverlays();
                        card.show("Engine error", shortMsg(e), false, "Select board", ACTION_SELECT_BOARD);
                        busy = false;
                    });
                }
            }, "chess-ai-engine").start();
        } catch (Throwable t) {
            CrashLogger.log(this, "runAnalysis", t);
            showOverlays();
            card.show("Error", shortMsg(t), false, "Select board", ACTION_SELECT_BOARD);
            busy = false;
        }
    }

    private void presentMove(BoardRect rect, char[][] beforeGrid, MoveInfo move, String repairs) {
        PointF from = squareCenter(rect, move.from, move.bottomIsWhite);
        PointF to = squareCenter(rect, move.to, move.bottomIsWhite);
        float cell = (float) (rect.side / 8.0);
        arrow.show(from, to, cell, 15000);

        StringBuilder body = new StringBuilder();
        body.append("Best move: ").append(move.san).append("  (").append(move.scoreText).append(")\n");
        if (move.pvSan != null && !move.pvSan.isEmpty()) {
            body.append("Line: ").append(move.pvSan).append('\n');
        }
        body.append("Depth ").append(move.depth).append(" · ").append(move.thinkMs).append(" ms");
        if (repairs != null) body.append("\nAdjusted: ").append(repairs);

        boolean auto = Prefs.autoMove(this);
        boolean acc = ChessAccessibilityService.isConnected();
        if (auto && acc) {
            card.show(move.san, body + "\nMoving piece…", true, null, null);
            performAutoMove(rect, beforeGrid, move, status -> showMoveResult(move, body.toString(), status));
        } else {
            String suffix = auto
                    ? "\n\nAuto-move needs Accessibility permission: Chess AI → Enable auto-move."
                    : "\n\nAuto-move is off (arrow shown only).";
            card.show(move.san, body + suffix, false,
                    auto ? "Open Accessibility settings" : null,
                    auto ? "accessibility" : null);
            showOverlays();
            busy = false;
        }
    }

    private void showMoveResult(MoveInfo move, String body, String status) {
        busy = false;
        showOverlays();
        card.show(move.san, body + "\n" + status, false, null, null);
        if (!status.startsWith("✓")) {
            arrow.show(squareCenter(lastRect, move.from, move.bottomIsWhite),
                    squareCenter(lastRect, move.to, move.bottomIsWhite), (float) (lastRect.side / 8.0), 10000);
        }
    }

    private BoardRect lastRect;

    private void performAutoMove(final BoardRect rect, final char[][] beforeGrid,
                                 final MoveInfo move, final Consumer<String> done) {
        lastRect = rect;
        hideOverlays();
        final PointF from = squareCenter(rect, move.from, move.bottomIsWhite);
        final PointF to = squareCenter(rect, move.to, move.bottomIsWhite);
        final ChessAccessibilityService acc = ChessAccessibilityService.INSTANCE;
        mainHandler.postDelayed(() -> {
            if (acc == null) { done.accept("Accessibility unavailable — arrow shown."); return; }
            boolean ok = acc.drag(from.x, from.y, to.x, to.y, 320,
                    new ChessAccessibilityService.GestureCb() {
                        @Override public void finished(boolean gestureSuccess) {
                            mainHandler.postDelayed(() -> checkAndFallback(rect, beforeGrid, move, acc, from, to, done), 420);
                        }
                        
                    });
            if (!ok) {
                mainHandler.postDelayed(() -> done.accept("Gesture blocked by the chess app — arrow shown."), 200);
            }
        }, 220);
    }

    private void checkAndFallback(final BoardRect rect, final char[][] beforeGrid,
                                  final MoveInfo move, final ChessAccessibilityService acc,
                                  final PointF from, final PointF to, final Consumer<String> done) {
        if (verifyMove(beforeGrid, move)) {
            done.accept("✓ Piece moved automatically.");
            return;
        }
        // Fallback: tap source then tap target.
        boolean started = acc.tapTap(from.x, from.y, to.x, to.y, new ChessAccessibilityService.GestureCb() {
            @Override public void finished(boolean gestureSuccess) {
                mainHandler.postDelayed(() -> {
                    if (verifyMove(beforeGrid, move)) {
                        done.accept("✓ Piece moved (tap-to-move).");
                    } else {
                        done.accept("Could not confirm the move — arrow shown. Try drag-to-move in your chess app.");
                    }
                }, 380);
            }
        });
        if (!started) done.accept("Gesture dispatch unavailable — arrow shown.");
    }

    /**
     * Takes a fresh screenshot after the gesture and checks that the moving piece
     * left its origin square and arrived on the destination square.
     */
    private boolean verifyMove(char[][] beforeGrid, MoveInfo move) {
        try {
            Bitmap bmp = captureBitmap();
            if (bmp == null) return false;
            PixelImage img = toPixelImage(bmp);
            bmp.recycle();
            BoardRect rect = findBoard(img);
            if (rect == null) return false;
            PieceClassifier.Classification cls = classifier.classify(img, rect);
            if (cls == null) return false;
            int[] f = FenBuilder.screenSquare(move.from, move.bottomIsWhite);
            int[] t = FenBuilder.screenSquare(move.to, move.bottomIsWhite);
            char piece = beforeGrid[f[0]][f[1]];
            char afterDest = cls.grid[t[0]][t[1]];
            char afterFrom = cls.grid[f[0]][f[1]];
            boolean destOk = afterDest == piece
                    || (move.promotion != null && !move.promotion.isEmpty()
                        && Character.toUpperCase(afterDest) == Character.toUpperCase(piece));
            return destOk && afterFrom == '.';
        } catch (Throwable t) {
            CrashLogger.log(this, "verifyMove", t);
            return false;
        }
    }

    /** Uses the calibrated board position when the board size still matches, else auto-detects. */
    private BoardRect findBoard(PixelImage img) {
        if (manualRect != null) {
            BoardRect snapped = BoardDetector.snapToBoard(img, manualRect);
            if (snapped != null && Math.abs(snapped.side - manualRect.side) < manualRect.side * 0.12f) {
                return snapped;
            }
        }
        BoardRect detected = BoardDetector.locate(img);
        return detected != null ? detected : (manualRect != null
                ? BoardDetector.snapToBoard(img, manualRect) : null);
    }

    private static PointF squareCenter(BoardRect rect, String square, boolean bottomIsWhite) {
        int[] s = FenBuilder.screenSquare(square, bottomIsWhite);
        double cell = rect.side / 8.0;
        return new PointF((float) (rect.left + (s[1] + 0.5) * cell),
                (float) (rect.top + (s[0] + 0.5) * cell));
    }

    private static PixelImage toPixelImage(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        return new PixelImage(w, h, px);
    }

    private Bitmap captureBitmap() {
        Image image = null;
        try {
            if (imageReader == null) return null;
            for (int i = 0; i < 6; i++) {
                image = imageReader.acquireLatestImage();
                if (image != null) break;
                try { Thread.sleep(70); } catch (InterruptedException ignored) {}
            }
            if (image == null) return null;
            Image.Plane[] planes = image.getPlanes();
            ByteBuffer buffer = planes[0].getBuffer();
            int pixelStride = planes[0].getPixelStride();
            int rowStride = planes[0].getRowStride();
            int rowPadding = Math.max(0, rowStride - pixelStride * screenWidth);
            Bitmap bmp = Bitmap.createBitmap(screenWidth + rowPadding / pixelStride, screenHeight, Bitmap.Config.ARGB_8888);
            bmp.copyPixelsFromBuffer(buffer);
            if (bmp.getWidth() == screenWidth && bmp.getHeight() == screenHeight) return bmp;
            Bitmap cropped = Bitmap.createBitmap(bmp, 0, 0, screenWidth, screenHeight);
            bmp.recycle();
            return cropped;
        } catch (Throwable t) {
            CrashLogger.log(this, "captureBitmap", t);
            return null;
        } finally {
            if (image != null) {
                try { image.close(); } catch (Throwable ignored) {}
            }
        }
    }

    // ------------------------------------------------------------ MediaProjection plumbing

    private void setupProjection(Intent intent) {
        if (mediaProjection != null) { HAS_PROJECTION = true; return; }
        try {
            int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
            Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            if (data == null) { toast("Missing capture permission data. Tap Start again.", true); return; }
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            mediaProjection = mpm.getMediaProjection(resultCode, data);
            if (mediaProjection == null) { toast("Could not start screen capture.", true); return; }
            projectionCallback = new MediaProjection.Callback() {
                @Override public void onStop() { HAS_PROJECTION = false; }
            };
            try { mediaProjection.registerCallback(projectionCallback, mainHandler); } catch (Throwable ignored) {}
            imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 3);
            virtualDisplay = mediaProjection.createVirtualDisplay("chess-ai-capture",
                    screenWidth, screenHeight, screenDensity,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(), null, mainHandler);
            HAS_PROJECTION = (virtualDisplay != null);
            if (!HAS_PROJECTION) toast("Screen capture could not start.", true);
        } catch (Throwable t) {
            CrashLogger.log(this, "setupProjection", t);
            toast("Capture error: " + shortMsg(t), true);
            teardownProjection();
        }
    }

    private void teardownProjection() {
        HAS_PROJECTION = false;
        try { if (projectionCallback != null && mediaProjection != null) mediaProjection.unregisterCallback(projectionCallback); } catch (Throwable ignored) {}
        projectionCallback = null;
        if (virtualDisplay != null) { try { virtualDisplay.release(); } catch (Throwable ignored) {} virtualDisplay = null; }
        if (imageReader != null) { try { imageReader.close(); } catch (Throwable ignored) {} imageReader = null; }
        if (mediaProjection != null) { try { mediaProjection.stop(); } catch (Throwable ignored) {} mediaProjection = null; }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Chess AI", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Keeps the floating chess bot running");
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        return b.setContentTitle("Chess AI")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void toast(String message, boolean longDuration) {
        try { Toast.makeText(this, message, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
    }

    private static String shortMsg(Throwable t) {
        String m = t == null ? "" : t.getMessage();
        if (m == null || m.isEmpty()) return t == null ? "Unknown error" : t.getClass().getSimpleName();
        int nl = m.indexOf('\n');
        return nl > 0 ? m.substring(0, nl) : m;
    }

    @Override
    public void onDestroy() {
        RUNNING = false;
        HAS_PROJECTION = false;
        super.onDestroy();
        try { engine.stop(); } catch (Throwable ignored) {}
        try { if (bubble != null) bubble.remove(); } catch (Throwable ignored) {}
        try { if (card != null) card.hide(); } catch (Throwable ignored) {}
        try { if (arrow != null) arrow.hide(); } catch (Throwable ignored) {}
        try { if (boardSelect != null) boardSelect.remove(); } catch (Throwable ignored) {}
        teardownProjection();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
