package com.strada.game;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Persists the last uncaught exception to a plain-text file so crashes can be
 * diagnosed without shell logcat access (app-private logcat is restricted on
 * modern Android). The previous default handler still runs afterwards, so the
 * process still terminates normally for a fatal error.
 *
 * <p>Files written: {@code files/strada-crash.log} and, when external app
 * storage is available, {@code Android/data/com.strada.game/files/strada-crash.log}.
 */
public final class CrashLogger implements Thread.UncaughtExceptionHandler {
    private static final String TAG = "StradaCrash";
    public static final String FILE_NAME = "strada-crash.log";

    private final Context context;
    private final Thread.UncaughtExceptionHandler previous;

    private CrashLogger(Context context, Thread.UncaughtExceptionHandler previous) {
        this.context = context.getApplicationContext();
        this.previous = previous;
    }

    public static void install(Context context) {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof CrashLogger) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashLogger(context, previous));
    }

    @Override
    public void uncaughtException(Thread thread, Throwable error) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        StringBuilder text = new StringBuilder();
        text.append("=== Strada crash ")
                .append(stamp)
                .append(" thread=")
                .append(thread.getName())
                .append(" ===\n");
        error.printStackTrace(new PrintWriter(new StringBuilderWriter(text)));
        text.append('\n');

        Log.e(TAG, "Uncaught exception on thread " + thread.getName(), error);
        writeTo(context.getFilesDir(), text.toString());
        File external = context.getExternalFilesDir(null);
        if (external != null) writeTo(external, text.toString());

        if (previous != null) {
            previous.uncaughtException(thread, error);
        } else {
            // No previous handler: terminate explicitly.
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(10);
        }
    }

    private static void writeTo(File dir, String text) {
        if (dir == null) return;
        try {
            if (!dir.exists() && !dir.mkdirs()) return;
            try (FileWriter out = new FileWriter(new File(dir, FILE_NAME), true)) {
                out.write(text);
            }
        } catch (IOException | RuntimeException ignored) {
            // Best effort only; never mask the original crash.
        }
    }

    /** Minimal Writer over a StringBuilder for printStackTrace. */
    private static final class StringBuilderWriter extends java.io.Writer {
        private final StringBuilder target;

        StringBuilderWriter(StringBuilder target) { this.target = target; }

        @Override public void write(char[] cbuf, int off, int len) {
            target.append(cbuf, off, len);
        }

        @Override public void flush() { }

        @Override public void close() { }
    }
}
