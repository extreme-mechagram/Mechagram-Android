package org.telegram.messenger;

import org.json.JSONObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Requests to the Mechagram service (Mechagram Premium, banners, quests).
 * Those that need to know who asks are signed with the data a bot web app gets.
 */
public final class MechagramService {

    public interface Done {
        /** On the UI thread. The code is zero if there was no answer at all. */
        void run(byte[] body, int code);
    }

    private static final String PATH = "musordrop-preview-wYpp6_w2z87hOPBuHjZ73DzniFBb222J/";
    private static final String BOT = "musordrop_bot";
    // The relay first: some providers stall pictures from the server itself.
    private static final String[] HOSTS = {"https://89-208-210-127.sslip.io/", "https://mechagram.dev/"};
    private static final long SIGNED_TTL = 30 * 60 * 1000L;

    private static class Signed {
        String data;
        long time;
        final ArrayList<Utilities.Callback<String>> waiting = new ArrayList<>();
    }

    private static final HashMap<Long, Signed> signed = new HashMap<>();
    private static final Executor queue = Executors.newFixedThreadPool(3);

    private MechagramService() {
    }

    public static void get(String path, Done done) {
        send(path, null, null, null, done);
    }

    public static void signedGet(int account, String path, Done done) {
        signedSend(account, path, null, null, done);
    }

    public static void signedPost(int account, String path, String contentType, byte[] body, Done done) {
        signedSend(account, path, contentType, body, done);
    }

    public static String message(byte[] body, String fallback) {
        try {
            String text = new JSONObject(new String(body, "UTF-8")).optString("message");
            return text.isEmpty() ? fallback : text;
        } catch (Exception e) {
            return fallback;
        }
    }

    public static JSONObject json(byte[] body) {
        try {
            return new JSONObject(new String(body, "UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    // ---------------------------------------------------------------- files

    public static File cacheFile(String name) {
        File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), "mechagram");
        dir.mkdirs();
        return new File(dir, name);
    }

    public static byte[] readFile(File file) {
        try (InputStream in = new FileInputStream(file)) {
            return readAll(in);
        } catch (Exception e) {
            return null;
        }
    }

    public static void writeFile(File file, byte[] bytes) {
        File temp = new File(file.getPath() + ".tmp" + Utilities.random.nextInt());
        try (OutputStream out = new FileOutputStream(temp)) {
            out.write(bytes);
        } catch (Exception e) {
            FileLog.e(e);
            temp.delete();
            return;
        }
        if (!temp.renameTo(file)) {
            temp.delete();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        if (in == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- http

    private static void send(String path, String data, String contentType, byte[] body, Done done) {
        queue.execute(() -> {
            int code = 0;
            byte[] result = new byte[0];
            for (String host : HOSTS) {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(host + PATH + path).openConnection();
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(20000);
                    if (data != null) {
                        conn.setRequestProperty("X-Telegram-Init-Data", data);
                    }
                    if (contentType != null) {
                        conn.setRequestMethod("POST");
                        conn.setDoOutput(true);
                        conn.setFixedLengthStreamingMode(body.length);
                        conn.setRequestProperty("Content-Type", contentType);
                        try (OutputStream out = conn.getOutputStream()) {
                            out.write(body);
                        }
                    }
                    code = conn.getResponseCode();
                    result = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
                } catch (Exception e) {
                    FileLog.e(e);
                    code = 0;
                    result = new byte[0];
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
                if (code != 0 && code < 500) {
                    break;
                }
            }
            final int finalCode = code;
            final byte[] finalResult = result;
            AndroidUtilities.runOnUIThread(() -> done.run(finalResult, finalCode));
        });
    }

    // ---------------------------------------------------------------- signing

    private static void signedSend(int account, String path, String contentType, byte[] body, Done done) {
        final long selfId = UserConfig.getInstance(account).getClientUserId();
        withSigned(account, selfId, data -> {
            if (data == null) {
                done.run(new byte[0], 0);
                return;
            }
            send(path, data, contentType, body, (result, code) -> {
                if (code == 401 || code == 403) {
                    // Ask for a new signature next time.
                    Signed entry = signed.get(selfId);
                    if (entry != null) {
                        entry.data = null;
                    }
                }
                done.run(result, code);
            });
        });
    }

    private static void withSigned(int account, long selfId, Utilities.Callback<String> done) {
        Signed entry = signed.get(selfId);
        if (entry == null) {
            signed.put(selfId, entry = new Signed());
        }
        if (entry.data != null && System.currentTimeMillis() - entry.time < SIGNED_TTL) {
            done.run(entry.data);
            return;
        }
        entry.waiting.add(done);
        if (entry.waiting.size() > 1) {
            return;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        controller.getUserNameResolver().resolve(BOT, botId -> {
            TLRPC.User bot = botId == null ? null : controller.getUser(botId);
            if (bot == null) {
                finishSigned(selfId, null);
                return;
            }
            TLRPC.TL_messages_requestWebView req = new TLRPC.TL_messages_requestWebView();
            req.from_bot_menu = true;
            req.peer = MessagesController.getInputPeer(bot);
            req.bot = controller.getInputUser(bot);
            req.url = HOSTS[HOSTS.length - 1] + PATH;
            req.flags |= 2;
            req.platform = "android";
            ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() ->
                finishSigned(selfId, res instanceof TLRPC.TL_webViewResultUrl ? extract(((TLRPC.TL_webViewResultUrl) res).url) : null)
            ));
        });
    }

    private static void finishSigned(long selfId, String data) {
        Signed entry = signed.get(selfId);
        if (entry == null) {
            return;
        }
        entry.data = data;
        entry.time = System.currentTimeMillis();
        ArrayList<Utilities.Callback<String>> list = new ArrayList<>(entry.waiting);
        entry.waiting.clear();
        for (Utilities.Callback<String> callback : list) {
            callback.run(data);
        }
    }

    private static String extract(String url) {
        final String prefix = "tgWebAppData=";
        int from = url == null ? -1 : url.indexOf(prefix);
        if (from < 0) {
            return null;
        }
        from += prefix.length();
        int till = from;
        while (till < url.length() && url.charAt(till) != '&' && url.charAt(till) != '#') {
            till++;
        }
        try {
            return URLDecoder.decode(url.substring(from, till), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }
}
