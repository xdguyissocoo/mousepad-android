package com.antigem.chessbot;

import android.app.Application;

public class ChessBotApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        CrashLogger.install(this);
    }
}
