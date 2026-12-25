package org.telegram.messenger;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Mechagram Premium: running colors of the name, the animated avatar frame and
 * the mark near the name. Everything here is for the UI thread.
 */
public final class MechagramPlus {

    public static class Frame {
        public String id;
        public String title;
        String src;
        String small;
        int cols;
        int rows;
        int count;
        float fps;
    }

    public static class Look {
        public String frameId = "";
        public boolean colored;
        public int first;
        public int second;

        public Look copy() {
            Look result = new Look();
            result.frameId = frameId;
            result.colored = colored;
            result.first = first;
            result.second = second;
            return result;
        }

        public boolean same(Look other) {
            return frameId.equals(other.frameId)
                && colored == other.colored
                && (!colored || first == other.first && second == other.second);
        }
    }

    public static final float FRAME_SCALE = 1.3f;
    private static final int MIN_AVATAR_DP = 30;
    private static final long REFRESH_PERIOD = 60 * 1000L;
    private static final long NAME_PERIOD = 3000;
    private static final long GLINT_PERIOD = 4000;
    private static final float GLINT_PART = 0.35f;
    private static final int STEP_MS = 50;
    private static final int STOPS = 25;

    private static boolean started;
    private static long requested;
    private static boolean requesting;
    private static String content = "";
    private static List<Frame> frames = new ArrayList<>();
    private static HashMap<Long, Look> looks = new HashMap<>();

    private static class Sheet {
        Bitmap bitmap;
        boolean loading;
        long failed;
        long used;
    }

    private static final HashMap<String, Sheet> sheets = new HashMap<>();

    private static final Set<View> animated = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean stepScheduled;

    private MechagramPlus() {
    }

    // ---------------------------------------------------------------- data

    /** Null for everyone without the subscription. */
    @Nullable
    public static Look look(long userId) {
        if (userId <= 0) {
            return null;
        }
        refreshIfNeeded();
        return looks.get(userId);
    }

    public static boolean has(TLRPC.User user) {
        return user != null && look(user.id) != null;
    }

    public static List<Frame> frames() {
        refreshIfNeeded();
        return frames;
    }

    private static void refreshIfNeeded() {
        if (!started) {
            started = true;
            byte[] cached = MechagramService.readFile(MechagramService.cacheFile("plus.json"));
            if (cached != null) {
                apply(new String(cached));
            }
        }
        if (requested == 0 || SystemClock.elapsedRealtime() - requested >= REFRESH_PERIOD) {
            refresh();
        }
    }

    public static void refresh() {
        requested = SystemClock.elapsedRealtime();
        if (requesting) {
            return;
        }
        requesting = true;
        MechagramService.get("api/plus/public", (body, code) -> {
            requesting = false;
            String text = new String(body);
            if (code != 200 || text.equals(content) || !apply(text)) {
                return;
            }
            Utilities.globalQueue.postRunnable(() -> MechagramService.writeFile(MechagramService.cacheFile("plus.json"), body));
            notifyChanged();
        });
    }

    /** Chats, lists and profiles take the new look with their names. */
    public static void notifyChanged() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces,
                    MessagesController.UPDATE_MASK_NAME | MessagesController.UPDATE_MASK_AVATAR | MessagesController.UPDATE_MASK_EMOJI_STATUS);
            }
        }
    }

    private static boolean safeName(String name) {
        return name.matches("[A-Za-z0-9_\\-][A-Za-z0-9_\\-.]*");
    }

    private static boolean apply(String text) {
        try {
            JSONObject object = new JSONObject(text);
            List<Frame> newFrames = new ArrayList<>();
            JSONArray list = object.optJSONArray("frames");
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject entry = list.getJSONObject(i);
                Frame frame = new Frame();
                frame.id = entry.optString("id");
                frame.title = entry.optString("title");
                frame.src = entry.optString("src");
                frame.small = entry.optString("small");
                frame.cols = entry.optInt("cols");
                frame.rows = entry.optInt("rows");
                frame.count = entry.optInt("count");
                frame.fps = (float) entry.optDouble("fps", 16);
                if (!frame.id.isEmpty() && safeName(frame.src) && safeName(frame.small)
                    && frame.cols > 0 && frame.rows > 0 && frame.count > 0 && frame.count <= frame.cols * frame.rows) {
                    newFrames.add(frame);
                }
            }
            HashMap<Long, Look> newLooks = new HashMap<>();
            JSONObject users = object.optJSONObject("users");
            if (users != null) {
                for (Iterator<String> it = users.keys(); it.hasNext(); ) {
                    String key = it.next();
                    JSONObject entry = users.getJSONObject(key);
                    newLooks.put(Long.parseLong(key), parseLook(entry.optString("f"), entry.optJSONArray("c")));
                }
            }
            content = text;
            frames = newFrames;
            looks = newLooks;
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public static Look parseLook(String frameId, JSONArray colors) {
        Look look = new Look();
        look.frameId = frameId == null || "null".equals(frameId) ? "" : frameId;
        if (colors != null && colors.length() == 2) {
            try {
                look.first = Color.parseColor(colors.optString(0));
                look.second = Color.parseColor(colors.optString(1));
                look.colored = true;
            } catch (Exception ignore) {
            }
        }
        return look;
    }

    // ---------------------------------------------------------------- animation

    private static boolean animations() {
        return LiteMode.isEnabled(LiteMode.FLAG_ANIMATED_EMOJI_CHAT);
    }

    private static final Runnable stepRunnable = () -> {
        stepScheduled = false;
        List<View> list = new ArrayList<>(animated);
        animated.clear();
        for (View view : list) {
            if (view != null && view.isAttachedToWindow()) {
                view.invalidate();
            }
        }
    };

    private static void requestStep(View view) {
        if (view == null) {
            return;
        }
        animated.add(view);
        if (!stepScheduled) {
            stepScheduled = true;
            AndroidUtilities.runOnUIThread(stepRunnable, STEP_MS);
        }
    }

    // ---------------------------------------------------------------- name

    /** Text drawn with this paint gets the running colors until endName. */
    public static boolean beginName(Paint paint, long userId, float left, float width, View view) {
        Look look = look(userId);
        return look != null && beginName(paint, look, left, width, view);
    }

    public static boolean beginName(Paint paint, Look look, float left, float width, View view) {
        if (look == null || !look.colored || width <= 0) {
            return false;
        }
        final boolean run = animations();
        final long now = run ? SystemClock.elapsedRealtime() : 0;
        final float shift = (now % NAME_PERIOD) / (float) NAME_PERIOD;
        final float glint = (now % GLINT_PERIOD) / (float) GLINT_PERIOD;
        final float half = Math.max(AndroidUtilities.dp(20) / width, 0.04f);
        final float light = run && glint < GLINT_PART ? -half + (1f + 2 * half) * (glint / GLINT_PART) : -10f;
        final int[] colors = new int[STOPS];
        for (int i = 0; i < STOPS; i++) {
            final float x = i / (float) (STOPS - 1);
            // One turn of first, second, first takes the width of the name.
            float turn = x - shift;
            turn -= (float) Math.floor(turn);
            final float mix = turn < 0.5f ? turn * 2f : 2f - turn * 2f;
            final int color = ColorUtils.blendARGB(look.first, look.second, mix);
            final float white = Math.max(0f, 1f - Math.abs(x - light) / half) * 0.75f;
            colors[i] = ColorUtils.blendARGB(color, Color.WHITE, white) | 0xFF000000;
        }
        paint.setShader(new LinearGradient(left, 0, left + width, 0, colors, null, Shader.TileMode.CLAMP));
        if (run) {
            requestStep(view);
        }
        return true;
    }

    public static void endName(Paint paint) {
        paint.setShader(null);
    }

    // ---------------------------------------------------------------- frame

    private static final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Rect frameSrc = new Rect();
    private static final RectF frameDst = new RectF();

    public static void drawFrame(Canvas canvas, long userId, float centerX, float centerY, float avatarSize, float alpha, View view) {
        Look look = look(userId);
        if (look != null) {
            drawFrame(canvas, look.frameId, centerX, centerY, avatarSize, alpha, view);
        }
    }

    public static void drawFrame(Canvas canvas, String frameId, float centerX, float centerY, float avatarSize, float alpha, View view) {
        if (frameId == null || frameId.isEmpty() || alpha <= 0 || avatarSize < AndroidUtilities.dp(MIN_AVATAR_DP)) {
            return;
        }
        Frame frame = null;
        for (Frame entry : frames()) {
            if (entry.id.equals(frameId)) {
                frame = entry;
                break;
            }
        }
        if (frame == null) {
            return;
        }
        final float side = avatarSize * FRAME_SCALE;
        final boolean large = side > 220 && SharedConfig.getDevicePerformanceClass() != SharedConfig.PERFORMANCE_CLASS_LOW;
        final Bitmap bitmap = sheet(large ? frame.src : frame.small);
        if (bitmap == null) {
            // It is drawn when the picture comes.
            requestStep(view);
            return;
        }
        final boolean run = animations() && frame.count > 1 && frame.fps > 0;
        final int index = run ? (int) ((long) (SystemClock.elapsedRealtime() * frame.fps / 1000.0) % frame.count) : 0;
        final int w = bitmap.getWidth() / frame.cols;
        final int h = bitmap.getHeight() / frame.rows;
        final int x = (index % frame.cols) * w;
        final int y = (index / frame.cols) * h;
        frameSrc.set(x, y, x + w, y + h);
        frameDst.set(centerX - side / 2f, centerY - side / 2f, centerX + side / 2f, centerY + side / 2f);
        framePaint.setAlpha((int) (255 * Math.min(alpha, 1f)));
        canvas.drawBitmap(bitmap, frameSrc, frameDst, framePaint);
        if (run) {
            requestStep(view);
        }
    }

    private static Bitmap sheet(String name) {
        Sheet sheet = sheets.get(name);
        if (sheet == null) {
            sheets.put(name, sheet = new Sheet());
        }
        final long now = SystemClock.elapsedRealtime();
        sheet.used = now;
        if (sheet.bitmap == null && !sheet.loading && (sheet.failed == 0 || now - sheet.failed > REFRESH_PERIOD)) {
            sheet.loading = true;
            final File file = MechagramService.cacheFile(name);
            Utilities.globalQueue.postRunnable(() -> {
                final Bitmap cached = file.exists() ? decode(MechagramService.readFile(file)) : null;
                AndroidUtilities.runOnUIThread(() -> {
                    if (cached != null) {
                        loaded(name, cached);
                        return;
                    }
                    MechagramService.get("api/plus/frames/" + name, (body, code) -> {
                        if (code != 200) {
                            loaded(name, null);
                            return;
                        }
                        Utilities.globalQueue.postRunnable(() -> {
                            final Bitmap bitmap = decode(body);
                            if (bitmap != null) {
                                MechagramService.writeFile(file, body);
                            }
                            AndroidUtilities.runOnUIThread(() -> loaded(name, bitmap));
                        });
                    });
                });
            });
        }
        return sheet.bitmap;
    }

    private static Bitmap decode(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static void loaded(String name, Bitmap bitmap) {
        Sheet sheet = sheets.get(name);
        if (sheet == null) {
            return;
        }
        sheet.loading = false;
        sheet.bitmap = bitmap;
        sheet.failed = bitmap == null ? SystemClock.elapsedRealtime() : 0;
        final long limit = Math.min(Runtime.getRuntime().maxMemory() / 6, 64L * 1024 * 1024);
        while (true) {
            long total = 0;
            Sheet oldest = null;
            for (Sheet entry : sheets.values()) {
                if (entry.bitmap != null) {
                    total += entry.bitmap.getByteCount();
                    // Those on the screen stay, or they would be loaded again at once.
                    if (entry != sheet && SystemClock.elapsedRealtime() - entry.used > 5000 && (oldest == null || entry.used < oldest.used)) {
                        oldest = entry;
                    }
                }
            }
            if (total <= limit || oldest == null) {
                break;
            }
            // Not recycled: it may still be in the display list of a view.
            oldest.bitmap = null;
        }
    }

    // ---------------------------------------------------------------- mark

    private static Bitmap badgeBitmap;

    private static Bitmap badgeBitmap() {
        if (badgeBitmap == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            badgeBitmap = BitmapFactory.decodeResource(ApplicationLoader.applicationContext.getResources(), R.drawable.mechagram_plus_badge, options);
        }
        return badgeBitmap;
    }

    /** Keeps its own colors in every theme. */
    public static class BadgeDrawable extends Drawable {
        private final int size;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();

        public BadgeDrawable(int sizePx) {
            size = sizePx;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect bounds = getBounds();
            final float side = Math.min(size, Math.min(bounds.width(), bounds.height()));
            rect.set(bounds.exactCenterX() - side / 2f, bounds.exactCenterY() - side / 2f, bounds.exactCenterX() + side / 2f, bounds.exactCenterY() + side / 2f);
            canvas.drawBitmap(badgeBitmap(), null, rect, paint);
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static class BadgeSpan extends ReplacementSpan {
        private final Paint own = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
            return Math.round(paint.getTextSize() * 1.3f);
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
            final float side = paint.getTextSize() * 1.05f;
            final Paint.FontMetrics fm = paint.getFontMetrics();
            final float cy = y + (fm.ascent + fm.descent) / 2f;
            final float left = x + paint.getTextSize() * 0.25f;
            rect.set(left, cy - side / 2f, left + side, cy + side / 2f);
            own.setAlpha(paint.getAlpha());
            canvas.drawBitmap(badgeBitmap(), null, rect, own);
        }
    }

    /** The mark takes the place of the Premium star, but an emoji status leaves none for it. */
    public static boolean needsBadgeInName(TLRPC.User user) {
        return has(user) && DialogObject.getEmojiStatusDocumentId(user.emoji_status) != 0;
    }

    public static int badgeInNameWidth(Paint paint) {
        return Math.round(paint.getTextSize() * 1.3f);
    }

    public static CharSequence withBadge(CharSequence name) {
        SpannableStringBuilder result = new SpannableStringBuilder(name == null ? "" : name);
        result.append("\u2060");
        result.setSpan(new BadgeSpan(), result.length() - 1, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    // ---------------------------------------------------------------- views

    /** Lies over the avatar of a screen and draws the frame around it, following its place and size. */
    public static class FrameView extends View {
        private final View target;
        private final float baseSize;
        private long userId;
        private String frameId;
        private boolean preview;
        private final RectF rect = new RectF();

        public FrameView(Context context, View target, float baseSizePx) {
            super(context);
            this.target = target;
            this.baseSize = baseSizePx;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setClickable(false);
        }

        public void setUserId(long userId) {
            this.userId = userId;
            invalidate();
        }

        private final RectF drawnRect = new RectF();
        private float drawnAlpha;
        private final android.view.ViewTreeObserver.OnPreDrawListener follow = () -> {
            if (preview ? frameId != null && !frameId.isEmpty() : look(this.userId()) != null) {
                final float alpha = readTarget();
                if (alpha != drawnAlpha || !rect.equals(drawnRect)) {
                    invalidate();
                }
            }
            return true;
        };

        private long userId() {
            return userId;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnPreDrawListener(follow);
        }

        @Override
        protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnPreDrawListener(follow);
            super.onDetachedFromWindow();
        }

        /** Shows a frame that is only being tried on. */
        public void setPreviewFrame(String frameId) {
            this.preview = true;
            this.frameId = frameId;
            invalidate();
        }

        private float readTarget() {
            rect.set(0, 0, target.getWidth(), target.getHeight());
            float alpha = 1f;
            View view = target;
            while (view != null && view != getParent()) {
                if (view.getVisibility() != VISIBLE) {
                    return 0f;
                }
                alpha *= view.getAlpha();
                view.getMatrix().mapRect(rect);
                rect.offset(view.getLeft(), view.getTop());
                ViewParent parent = view.getParent();
                view = parent instanceof View ? (View) parent : null;
                if (view != null && view != getParent()) {
                    rect.offset(-view.getScrollX(), -view.getScrollY());
                }
            }
            return view == null ? 0f : alpha;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            Look look = preview ? null : look(userId);
            String id = preview ? frameId : look == null ? "" : look.frameId;
            if (id == null || id.isEmpty()) {
                return;
            }
            float alpha = readTarget();
            drawnAlpha = alpha;
            drawnRect.set(rect);
            // The avatar opens to the full width without the frame.
            float grown = Math.max(rect.width(), rect.height()) / baseSize;
            alpha *= Math.max(0f, Math.min(1f, (1.35f - grown) / 0.25f));
            canvas.translate(-getX(), -getY());
            drawFrame(canvas, id, rect.centerX(), rect.centerY(), rect.width(), alpha, this);
        }
    }
}
