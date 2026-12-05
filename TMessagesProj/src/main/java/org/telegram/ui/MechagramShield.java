package org.telegram.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Mechagram Shield: user reports and the moderators' panel, as native screens.
 * The hidden bot @MechaShield_bot only signs the requests: the client asks the
 * server for the bot app's signed launch data (messages.requestAppWebView,
 * nothing is shown) and sends it to the Shield API as X-Init-Data.
 */
public final class MechagramShield {

    public static final String BOT_USERNAME = "MechaShield_bot";
    private static final String API = "https://mechagram.dev/shield-PNgSAyAUNaQA1v/api/";
    private static final long INIT_DATA_TTL = 60 * 60 * 1000L;

    public static final String[][] CATEGORIES = {
            {"scam", "Мошенничество / скам"},
            {"spam", "Спам / реклама"},
            {"abuse", "Оскорбления / угрозы"},
            {"fake", "Выдаёт себя за другого"},
            {"adult", "18+ / шок-контент"},
            {"other", "Другое"},
    };

    private static String initData;
    private static int initDataAccount = -1;
    private static long initDataTime;
    private static final ArrayList<Utilities.Callback2<String, String>> waiting = new ArrayList<>();
    private static boolean loading;

    private MechagramShield() {
    }

    /** Opens the report form for the given user. */
    public static void openReport(BaseFragment fragment, long userId) {
        if (fragment != null) {
            fragment.presentFragment(new ShieldReportActivity(userId));
        }
    }

    /** Opens the moderation panel (reports queue, actions, logs). */
    public static void openPanel(BaseFragment fragment) {
        if (fragment != null) {
            fragment.presentFragment(new ShieldPanelActivity());
        }
    }

    // ------------------------------------------------------------------ auth

    /** Signed launch data of the bot app, from cache or from the server; callback on the UI thread (data, error). */
    private static void getInitData(int account, boolean force, Utilities.Callback2<String, String> done) {
        if (!force && initData != null && initDataAccount == account && System.currentTimeMillis() - initDataTime < INIT_DATA_TTL) {
            done.run(initData, null);
            return;
        }
        waiting.add(done);
        if (loading) {
            return;
        }
        loading = true;
        MessagesController.getInstance(account).getUserNameResolver().resolve(BOT_USERNAME, botId -> {
            TLRPC.User bot = botId == null ? null : MessagesController.getInstance(account).getUser(botId);
            if (bot == null) {
                finishInitData(account, null, "Сервис модерации недоступен");
                return;
            }
            TLRPC.TL_messages_requestAppWebView req = new TLRPC.TL_messages_requestAppWebView();
            TLRPC.TL_inputBotAppShortName app = new TLRPC.TL_inputBotAppShortName();
            app.bot_id = MessagesController.getInstance(account).getInputUser(bot);
            app.short_name = "app";
            req.app = app;
            req.peer = MessagesController.getInputPeer(bot);
            req.platform = "android";
            ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                String data = res instanceof TLRPC.TL_webViewResultUrl ? extractInitData(((TLRPC.TL_webViewResultUrl) res).url) : null;
                finishInitData(account, data, data == null ? "Сервис модерации недоступен" : null);
            }));
        });
    }

    private static void finishInitData(int account, String data, String error) {
        loading = false;
        if (data != null) {
            initData = data;
            initDataAccount = account;
            initDataTime = System.currentTimeMillis();
        }
        ArrayList<Utilities.Callback2<String, String>> list = new ArrayList<>(waiting);
        waiting.clear();
        for (Utilities.Callback2<String, String> cb : list) {
            cb.run(data, error);
        }
    }

    private static String extractInitData(String url) {
        if (url == null) {
            return null;
        }
        int i = url.indexOf("tgWebAppData=");
        if (i < 0) {
            return null;
        }
        i += "tgWebAppData=".length();
        int end = i;
        while (end < url.length() && url.charAt(end) != '&' && url.charAt(end) != '#') {
            end++;
        }
        try {
            return URLDecoder.decode(url.substring(i, end), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ http

    public interface Body {
        String contentType();

        void write(OutputStream out) throws Exception;
    }

    public interface JsonResult {
        void done(JSONObject json, String error);
    }

    public interface BytesResult {
        void done(byte[] data, String error);
    }

    public static void getJson(int account, String path, JsonResult done) {
        request(account, path, null, done);
    }

    public static void postJson(int account, String path, JSONObject json, JsonResult done) {
        byte[] bytes = json.toString().getBytes();
        request(account, path, new Body() {
            @Override
            public String contentType() {
                return "application/json";
            }

            @Override
            public void write(OutputStream out) throws Exception {
                out.write(bytes);
            }
        }, done);
    }

    public static void request(int account, String path, Body body, JsonResult done) {
        raw(account, path, body, false, (bytes, error) -> {
            if (error != null) {
                done.done(null, error);
                return;
            }
            try {
                done.done(new JSONObject(new String(bytes, "UTF-8")), null);
            } catch (Exception e) {
                done.done(null, "Не удалось прочитать ответ");
            }
        });
    }

    public static void getBytes(int account, String path, BytesResult done) {
        raw(account, path, null, false, done);
    }

    private static void raw(int account, String path, Body body, boolean retried, BytesResult done) {
        getInitData(account, retried, (data, authError) -> {
            if (data == null) {
                done.done(null, authError);
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                int code = 0;
                byte[] bytes = null;
                String error = null;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(API + path).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(body != null ? 120000 : 30000);
                    conn.setRequestProperty("X-Init-Data", data);
                    if (body != null) {
                        conn.setRequestMethod("POST");
                        conn.setDoOutput(true);
                        conn.setChunkedStreamingMode(64 * 1024);
                        conn.setRequestProperty("Content-Type", body.contentType());
                        try (OutputStream out = conn.getOutputStream()) {
                            body.write(out);
                        }
                    }
                    code = conn.getResponseCode();
                    InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                    bytes = readAll(in);
                    if (code >= 400) {
                        error = "Ошибка " + code;
                        try {
                            String msg = new JSONObject(new String(bytes, "UTF-8")).optString("error");
                            if (!TextUtils.isEmpty(msg)) {
                                error = msg;
                            }
                        } catch (Exception ignore) {
                        }
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                    error = "Нет соединения с сервером";
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
                final int fcode = code;
                final byte[] fbytes = bytes;
                final String ferror = error;
                AndroidUtilities.runOnUIThread(() -> {
                    if (fcode == 401 && !retried) {
                        raw(account, path, body, true, done);
                    } else {
                        done.done(ferror == null ? fbytes : null, ferror);
                    }
                });
            });
        });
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

    public static Bitmap decodeBitmap(byte[] data, int maxSide) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > maxSide) {
                sample *= 2;
            }
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ formatting and views

    public static String caseNo(long id) {
        return String.format(Locale.US, "Дело %04d", id);
    }

    public static String statusTitle(String status) {
        switch (status == null ? "" : status) {
            case "new":
                return "Новая";
            case "in_work":
                return "В работе";
            case "resolved":
                return "Решено";
            case "rejected":
                return "Отклонена";
            default:
                return status;
        }
    }

    public static int statusColor(String status) {
        switch (status == null ? "" : status) {
            case "new":
                return Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4);
            case "in_work":
                return 0xffe0a23a;
            case "resolved":
                return Theme.getColor(Theme.key_windowBackgroundWhiteGreenText);
            default:
                return Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        }
    }

    public static String formatDate(String iso) {
        if (TextUtils.isEmpty(iso)) {
            return "";
        }
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = in.parse(iso.length() > 19 ? iso.substring(0, 19) : iso);
            if (d == null) {
                return "";
            }
            long ago = System.currentTimeMillis() - d.getTime();
            if (ago < 60_000) {
                return "только что";
            }
            if (ago < 3600_000) {
                return (ago / 60_000) + " мин назад";
            }
            SimpleDateFormat out = new SimpleDateFormat(ago < 86400_000 ? "HH:mm" : "d MMM, HH:mm", new Locale("ru"));
            return out.format(d);
        } catch (Exception e) {
            return "";
        }
    }

    public static String userName(JSONObject user) {
        if (user == null) {
            return "";
        }
        String name = user.optString("name");
        String uname = user.optString("username");
        return TextUtils.isEmpty(uname) ? name : name + " · @" + uname;
    }

    public static TextView text(Context context, float sizeDp, int color, boolean medium) {
        TextView tv = new TextView(context);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
        tv.setTextColor(color);
        if (medium) {
            tv.setTypeface(AndroidUtilities.bold());
        } else {
            tv.setTypeface(Typeface.DEFAULT);
        }
        return tv;
    }

    public static TextView sectionLabel(Context context, String title) {
        TextView tv = text(context, 14, Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader), true);
        tv.setText(title);
        tv.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(16), AndroidUtilities.dp(20), AndroidUtilities.dp(8));
        return tv;
    }

    /** A rounded card on the screen's gray background. */
    public static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(14));
        bg.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        card.setBackground(bg);
        card.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(14), AndroidUtilities.dp(16), AndroidUtilities.dp(14));
        return card;
    }

    public static LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12), AndroidUtilities.dp(10));
        return lp;
    }

    public static final int BUTTON_PRIMARY = 0, BUTTON_SECONDARY = 1, BUTTON_DANGER = 2, BUTTON_QUIET = 3;

    public static TextView button(Context context, String title, int kind) {
        TextView b = text(context, 15, 0, true);
        b.setText(title);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12), 0);
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        int red = Theme.getColor(Theme.key_text_RedBold);
        int fill, textColor;
        switch (kind) {
            case BUTTON_PRIMARY:
                fill = accent;
                textColor = Theme.getColor(Theme.key_featuredStickers_buttonText);
                break;
            case BUTTON_DANGER:
                fill = Theme.multAlpha(red, 0.12f);
                textColor = red;
                break;
            case BUTTON_QUIET:
                fill = 0;
                textColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
                break;
            default:
                fill = Theme.multAlpha(accent, 0.12f);
                textColor = accent;
                break;
        }
        b.setTextColor(textColor);
        b.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(10), fill, Theme.multAlpha(textColor, 0.15f)));
        return b;
    }

    /** Number of new reports for a moderator; callback on the UI thread, -1 on error. */
    public static void loadNewCount(int account, Utilities.Callback<Integer> done) {
        getJson(account, "me", (json, error) -> {
            if (json == null || "user".equals(json.optString("role", "user"))) {
                done.run(-1);
                return;
            }
            JSONObject counts = json.optJSONObject("counts");
            done.run(counts != null ? counts.optInt("new") : 0);
        });
    }

    /** The shield icon with a red counter of new reports in its corner. */
    public static class BadgeDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.drawable.Drawable icon;
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.text.TextPaint textPaint = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private int count;

        public BadgeDrawable(android.graphics.drawable.Drawable icon) {
            this.icon = icon;
            textPaint.setTextSize(AndroidUtilities.dp(10));
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setColor(0xffffffff);
            textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
        }

        public void setCount(int count) {
            if (this.count != count) {
                this.count = count;
                invalidateSelf();
            }
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            icon.setBounds(b);
            icon.draw(canvas);
            if (count <= 0) {
                return;
            }
            String s = count > 99 ? "99+" : String.valueOf(count);
            float h = AndroidUtilities.dp(15);
            float w = Math.max(h, textPaint.measureText(s) + AndroidUtilities.dp(8));
            float right = b.right + AndroidUtilities.dp(4);
            float top = b.top - AndroidUtilities.dp(4);
            fill.setColor(Theme.getColor(Theme.key_text_RedBold));
            canvas.drawRoundRect(right - w, top, right, top + h, h / 2, h / 2, fill);
            canvas.drawText(s, right - w / 2, top + h / 2 - (textPaint.descent() + textPaint.ascent()) / 2, textPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            icon.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            icon.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return icon.getIntrinsicWidth();
        }

        @Override
        public int getIntrinsicHeight() {
            return icon.getIntrinsicHeight();
        }
    }

    public static LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(44));
        lp.topMargin = AndroidUtilities.dp(8);
        return lp;
    }
}
