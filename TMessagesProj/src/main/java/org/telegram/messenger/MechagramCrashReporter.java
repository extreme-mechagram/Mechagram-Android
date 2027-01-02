package org.telegram.messenger;

import android.content.Context;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Mechagram: when the app crashes, the stack trace, app version and device
 * model are saved and sent to the server on the next launch, so a crash on a
 * user's phone can be found and fixed. No chats, contacts or account data are
 * included. Native (C++) crashes are not covered.
 */
public final class MechagramCrashReporter {

    private static final String FILE_NAME = "mechagram_last_crash.txt";
    private static final String ENDPOINT = "https://mechagram.dev/crash-report";
    private static final int MAX_REPORT = 60_000;
    private static final long MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000;

    private MechagramCrashReporter() {
    }

    public static void install(Context context) {
        if (context == null) {
            return;
        }
        final Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                save(app, thread, error);
            } catch (Throwable ignore) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            } else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
        Thread sender = new Thread(() -> {
            sendPending(app);
            deleteOldLogs(app);
        }, "mechagram-crash-report");
        sender.setDaemon(true);
        sender.start();
    }

    /** Earlier builds wrote two log files on every launch and never deleted them: free that space. */
    private static void deleteOldLogs(Context app) {
        try {
            if (BuildVars.LOGS_ENABLED) {
                return;
            }
            File external = app.getExternalFilesDir(null);
            File[] dirs = {external != null ? new File(external, "logs") : null, new File(app.getCacheDir(), "logs")};
            for (File dir : dirs) {
                File[] files = dir != null ? dir.listFiles() : null;
                if (files == null) {
                    continue;
                }
                for (File file : files) {
                    if (file.isFile() && (file.getName().endsWith(".txt") || file.getName().endsWith(".hprof"))) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                    }
                }
            }
        } catch (Throwable ignore) {
        }
    }

    private static void save(Context app, Thread thread, Throwable error) throws Exception {
        StringWriter trace = new StringWriter();
        error.printStackTrace(new PrintWriter(trace));
        String report = "app=" + BuildVars.BUILD_VERSION_STRING
                + "\npackage=" + app.getPackageName()
                + "\ndevice=" + Build.MANUFACTURER + " " + Build.MODEL
                + "\nandroid=" + Build.VERSION.RELEASE + " (sdk " + Build.VERSION.SDK_INT + ")"
                + "\nthread=" + (thread != null ? thread.getName() : "?")
                + "\ntime=" + System.currentTimeMillis()
                + "\n\n" + trace;
        if (report.length() > MAX_REPORT) {
            report = report.substring(0, MAX_REPORT);
        }
        try (FileOutputStream out = new FileOutputStream(new File(app.getFilesDir(), FILE_NAME))) {
            out.write(report.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void sendPending(Context app) {
        File file = new File(app.getFilesDir(), FILE_NAME);
        if (!file.exists()) {
            return;
        }
        HttpURLConnection connection = null;
        try {
            byte[] body;
            try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0 && buffer.size() < MAX_REPORT) {
                    buffer.write(chunk, 0, n);
                }
                body = buffer.toByteArray();
            }
            connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setDoOutput(true);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            int code = connection.getResponseCode();
            if ((code >= 200 && code < 300) || System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (Throwable ignore) {
            // Try again on the next launch.
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
