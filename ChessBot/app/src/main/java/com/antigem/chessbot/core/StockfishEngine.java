package com.antigem.chessbot.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Small UCI bridge to the bundled Stockfish binary. The binary is shipped as
 * lib/arm64-v8a/libstockfish.so so Android extracts it into nativeLibraryDir,
 * where executing it is allowed.
 */
public final class StockfishEngine {
    public static final class RawResult {
        public String bestMove;
        public String pvUci = "";
        public int depth;
        public boolean mate;
        public int mateIn;
        public int cp;
        public long thinkMs;
    }

    private Process process;
    private BufferedWriter in;
    private LinkedBlockingQueue<String> lines;
    private Thread reader;
    private volatile boolean ready = false;

    public synchronized boolean isReady() { return ready; }

    public synchronized void start(File binary, File workDir) throws Exception {
        stop();
        if (binary == null || !binary.exists()) {
            throw new IllegalStateException("Stockfish engine file is missing (" + binary + "). This build supports 64-bit ARM phones.");
        }
        ProcessBuilder pb = new ProcessBuilder(binary.getAbsolutePath());
        pb.redirectErrorStream(true);
        if (workDir != null && workDir.exists()) pb.directory(workDir);
        process = pb.start();
        in = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), "UTF-8"));
        lines = new LinkedBlockingQueue<>();
        final BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
        reader = new Thread(() -> {
            try {
                String line;
                while ((line = out.readLine()) != null) lines.offer(line);
            } catch (Throwable ignored) {
            } finally {
                lines.offer("__EOF__");
            }
        }, "stockfish-reader");
        reader.setDaemon(true);
        reader.start();

        send("uci");
        waitFor("uciok", 8000);
        send("setoption name Threads value 2");
        send("setoption name Hash value 32");
        send("setoption name MultiPV value 1");
        send("setoption name Move Overhead value 30");
        send("setoption name Skill Level value 20");
        send("setoption name Ponder value false");
        send("isready");
        waitFor("readyok", 8000);
        ready = true;
    }

    /** Asks Stockfish for its single best move. Call from a worker thread. */
    public synchronized RawResult analyze(String fen, int movetimeMs) throws Exception {
        if (!ready || process == null) throw new IllegalStateException("Engine is not running");
        drain();
        send("ucinewgame");
        send("isready");
        waitFor("readyok", 5000);
        send("position fen " + fen);
        send("go movetime " + movetimeMs);

        RawResult result = new RawResult();
        long t0 = System.currentTimeMillis();
        long deadline = t0 + movetimeMs + 12000;
        String bestMove = null;
        String currentPv = "";
        boolean currentMate = false;
        int currentMateIn = 0;
        int currentCp = 0;
        int currentDepth = 0;

        while (true) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) throw new IllegalStateException("Engine timed out");
            String line = lines.poll(remaining, TimeUnit.MILLISECONDS);
            if (line == null) throw new IllegalStateException("Engine timed out");
            if ("__EOF__".equals(line)) throw new IllegalStateException("Engine stopped unexpectedly");
            if (line.startsWith("info ") && line.contains(" pv ")) {
                String[] tok = line.split("\\s+");
                int dep = 0, cp = 0, mateVal = 0;
                boolean mateFlag = false;
                String pv = null;
                for (int i = 1; i < tok.length; i++) {
                    String t = tok[i];
                    if ("depth".equals(t) && i + 1 < tok.length) {
                        dep = parseInt(tok[++i], 0);
                    } else if ("score".equals(t) && i + 2 < tok.length) {
                        String kind = tok[++i];
                        String val = tok[++i];
                        if ("cp".equals(kind)) {
                            cp = parseInt(val, 0);
                            mateFlag = false;
                        } else if ("mate".equals(kind)) {
                            mateVal = parseInt(val, 0);
                            mateFlag = true;
                        }
                    } else if ("pv".equals(t)) {
                        StringBuilder sb = new StringBuilder();
                        for (int k = i + 1; k < tok.length; k++) {
                            if (tok[k].equals("bmc")) break;
                            if (sb.length() > 0) sb.append(' ');
                            sb.append(tok[k]);
                        }
                        pv = sb.toString();
                        break;
                    } else if ("lowerbound".equals(t) || "upperbound".equals(t)) {
                        // Still keep the PV; a later exact line will overwrite it.
                    }
                }
                if (pv != null && !pv.isEmpty()) {
                    currentPv = pv;
                    currentDepth = dep;
                    currentMate = mateFlag;
                    currentMateIn = mateVal;
                    currentCp = cp;
                }
            } else if (line.startsWith("bestmove")) {
                String[] tok = line.split("\\s+");
                if (tok.length > 1) bestMove = tok[1];
                break;
            }
        }
        result.bestMove = bestMove;
        result.pvUci = currentPv;
        result.depth = currentDepth;
        result.mate = currentMate;
        result.mateIn = currentMateIn;
        result.cp = currentCp;
        result.thinkMs = System.currentTimeMillis() - t0;
        return result;
    }

    private void drain() {
        while (lines.poll() != null) { /* discard stale output */ }
    }

    private void send(String cmd) throws Exception {
        in.write(cmd);
        in.write('\n');
        in.flush();
    }

    private void waitFor(String token, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) throw new IllegalStateException("Engine did not answer (" + token + ")");
            String line = lines.poll(remaining, TimeUnit.MILLISECONDS);
            if (line == null) throw new IllegalStateException("Engine did not answer (" + token + ")");
            if ("__EOF__".equals(line)) throw new IllegalStateException("Engine exited during startup");
            if (line.contains(token)) return;
        }
    }

    private static int parseInt(String s, int dflt) {
        try { return Integer.parseInt(s); } catch (Exception e) { return dflt; }
    }

    public synchronized void stop() {
        ready = false;
        try { if (in != null) { try { send("quit"); } catch (Throwable ignored) {} in.close(); } } catch (Throwable ignored) {}
        if (process != null) {
            try { process.destroy(); } catch (Throwable ignored) {}
        }
        process = null;
        in = null;
        lines = null;
    }
}
