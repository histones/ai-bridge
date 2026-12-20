package com.stenos_ai_bridge.local;

import com.stenos_ai_bridge.BridgeConfig;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

public class LocalModels {
    private static final ReentrantLock LOCK = new ReentrantLock();

    private static SmolChat loaded;
    private static volatile String loadedName;
    private static int loadedThreads;
    private static volatile long lastUsed;
    private static volatile boolean busy;

    public static String ask(String folder, int threads, List<SmolChat.Turn> hist, String prompt, AtomicBoolean cancel) throws IOException {
        if (cancel != null&&cancel.get()) {return "";}

        LOCK.lock();
        try {
            if (loaded == null||!folder.equals(loadedName)||loadedThreads != threads) {
                drop();
                if (cancel != null&&cancel.get()) {return "";}
                loaded = SmolChat.loadBundled(folder, threads);
                loadedName = folder;
                loadedThreads = threads;
            }

            busy = true;
            lastUsed = System.currentTimeMillis();
            try {
                return loaded.reply(hist, prompt, loaded.defaultMaxTokens(), cancel);
            } finally {
                busy = false;
                lastUsed = System.currentTimeMillis();
            }
        } finally {
            LOCK.unlock();
        }
    }

    public static void checkIdleUnload() {
        if (loadedName == null||busy) {return;}
        int mins = BridgeConfig.get().localIdleUnloadMinutes;
        if (mins <= 0||System.currentTimeMillis() - lastUsed < mins * 60_000L) {return;}

        // tryLock so client tick never freezes while generating
        if (LOCK.tryLock()) {
            try {
                if (!busy&&loaded != null&&System.currentTimeMillis() - lastUsed >= mins * 60_000L) {drop();}
            } finally {
                LOCK.unlock();
            }
        }
    }

    public static void unload() {
        if (busy) {return;}
        if (LOCK.tryLock()) {
            try {
                if (!busy) {drop();}
            } finally {
                LOCK.unlock();
            }
        }
    }

    public static boolean isLoaded() {return loadedName != null;}
    public static String loadedModelName() {return loadedName;}

    public static boolean isHeapTightForQwen() {
        long mb = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
        return mb > 0&&mb < 2600;
    }

    private static void drop() {
        if (loaded != null) {
            loaded.close();
            loaded = null;
            loadedName = null;
        }
    }
}
