package com.antigem.chessbot;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Stores the last error/uncaught exception so it can be inspected in the app. */
public final class CrashLogger {
    private static final String FILE_NAME = "last_crash.txt";
    private static volatile boolean installed = false;

    private CrashLogger() {}

    public static void install(Context context) {
        if (installed) return;
        installed = true;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
                writeText(app, "Crash at " + stamp + " on thread " + (thread != null ? thread.getName() : "?") + "\n" + stackTrace(error));
            } catch (Throwable ignored) {}
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    public static void log(Context context, String tag, Throwable error) {
        try {
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            writeText(context.getApplicationContext(), "Error [" + tag + "] at " + stamp + "\n" + stackTrace(error));
        } catch (Throwable ignored) {}
    }

    public static String read(Context context) {
        try {
            File f = new File(context.getFilesDir(), FILE_NAME);
            if (!f.exists()) return "";
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return bos.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    public static void clear(Context context) {
        try {
            File f = new File(context.getFilesDir(), FILE_NAME);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {}
    }

    private static void writeText(Context context, String text) throws Exception {
        File f = new File(context.getFilesDir(), FILE_NAME);
        OutputStream out = new FileOutputStream(f, false);
        out.write(text.getBytes("UTF-8"));
        out.close();
    }

    private static String stackTrace(Throwable error) {
        if (error == null) return "(no stack trace)";
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        error.printStackTrace(pw);
        pw.flush();
        return sw.toString();
    }
}
