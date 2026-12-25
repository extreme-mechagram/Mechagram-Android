package org.telegram.messenger;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;

/** The cover picture behind the whole header of a profile. */
public final class MechagramBanner {

    /** The height of a prepared banner for a width of one; a header shows its upper part. */
    public static final float ASPECT = 1.15f;
    private static final long ASK_PERIOD = 60 * 1000L;

    public static class Banner {
        public Bitmap bitmap;
        /** The colors of the header around it, dark enough for white text. */
        public MessagesController.PeerColor peerColor;
        float scrim;
        private LinearGradient gradient;
        private float gradientHeight;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint scrimPaint = new Paint();
        private final RectF rect = new RectF();

        /** Fills the area from the top; "height" may shrink while the picture stays in its place. */
        public void draw(Canvas canvas, float width, float height, float fullHeight, float alpha) {
            if (width <= 0 || height <= 0 || alpha <= 0) {
                return;
            }
            fullHeight = Math.max(fullHeight, height);
            final float scale = Math.max(width / bitmap.getWidth(), fullHeight / bitmap.getHeight());
            final float w = bitmap.getWidth() * scale;
            final float h = bitmap.getHeight() * scale;
            final float aspect = bitmap.getHeight() / (float) bitmap.getWidth();
            // A prepared picture keeps its top, an old one is centered.
            final float top = Math.abs(aspect - ASPECT) < 0.02f ? 0 : (fullHeight - h) / 2f;
            canvas.save();
            canvas.clipRect(0, 0, width, height);
            rect.set((width - w) / 2f, top, (width + w) / 2f, top + h);
            paint.setAlpha((int) (255 * alpha));
            canvas.drawBitmap(bitmap, null, rect, paint);
            if (gradient == null || gradientHeight != fullHeight) {
                gradientHeight = fullHeight;
                gradient = new LinearGradient(0, fullHeight * 0.3f, 0, fullHeight * 0.75f, 0, ColorUtils.setAlphaComponent(Color.BLACK, (int) (255 * scrim)), Shader.TileMode.CLAMP);
                scrimPaint.setShader(gradient);
            }
            scrimPaint.setAlpha((int) (255 * alpha));
            canvas.drawRect(0, 0, width, height, scrimPaint);
            // A folded header has the name over the light part.
            final float folded = 1f - height / fullHeight;
            if (folded > 0) {
                canvas.drawColor(ColorUtils.setAlphaComponent(Color.BLACK, (int) (255 * 0.4f * folded * alpha)));
            }
            canvas.restore();
        }
    }

    private static class Entry {
        Banner banner;
        byte[] bytes;
        boolean cacheRead;
        boolean asking;
        long asked;
    }

    private static final HashMap<String, Entry> entries = new HashMap<>();

    private MechagramBanner() {
    }

    private static String key(long dialogId) {
        return dialogId > 0 ? "u" + dialogId : "c" + (-dialogId);
    }

    /** The picture known now or null; asks the server for a newer one, profiles update when it comes. */
    @Nullable
    public static Banner get(long dialogId) {
        if (dialogId == 0) {
            return null;
        }
        final String key = key(dialogId);
        Entry entry = entries.get(key);
        if (entry == null) {
            entries.put(key, entry = new Entry());
        }
        if (!entry.cacheRead) {
            entry.cacheRead = true;
            File file = file(key);
            if (file.exists()) {
                entry.bytes = MechagramService.readFile(file);
                entry.banner = prepare(entry.bytes);
            }
        }
        final long now = SystemClock.elapsedRealtime();
        if (!entry.asking && (entry.asked == 0 || now - entry.asked >= ASK_PERIOD)) {
            entry.asking = true;
            entry.asked = now;
            final Entry asked = entry;
            MechagramService.get("api/banner/" + key + ".jpg", (body, code) -> {
                asked.asking = false;
                if (code == 200) {
                    store(dialogId, body);
                } else if (code == 404) {
                    store(dialogId, null);
                }
            });
        }
        return entry.banner;
    }

    private static File file(String key) {
        return MechagramService.cacheFile("banner_" + key + ".jpg");
    }

    /** Null removes the banner. */
    public static void store(long dialogId, byte[] bytes) {
        final String key = key(dialogId);
        Entry found = entries.get(key);
        if (found == null) {
            entries.put(key, found = new Entry());
            found.cacheRead = true;
        }
        final Entry entry = found;
        if (bytes == null ? entry.banner == null : entry.banner != null && Arrays.equals(entry.bytes, bytes)) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            final Banner banner = bytes == null ? null : prepare(bytes);
            if (banner == null) {
                file(key).delete();
            } else {
                MechagramService.writeFile(file(key), bytes);
            }
            AndroidUtilities.runOnUIThread(() -> {
                entry.banner = banner;
                entry.bytes = banner == null ? null : bytes;
                MechagramPlus.notifyChanged();
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (dialogId < 0 && UserConfig.getInstance(a).isClientActivated()) {
                        NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_CHAT);
                    }
                }
            });
        });
    }

    private static Banner prepare(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap == null) {
                return null;
            }
            Banner banner = new Banner();
            banner.bitmap = bitmap;
            Bitmap tiny = Bitmap.createScaledBitmap(bitmap, 16, 16, true);
            final int top = average(tiny, 0, 8);
            final int bottom = average(tiny, 8, 16);
            banner.scrim = 0.1f + 0.4f * luminance(bottom);
            banner.peerColor = MessagesController.PeerColor.forBanner(darken(top), darken(bottom));
            return banner;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static int average(Bitmap bitmap, int from, int till) {
        int r = 0, g = 0, b = 0, count = 0;
        for (int y = from; y < till; y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                final int color = bitmap.getPixel(x, y);
                r += Color.red(color);
                g += Color.green(color);
                b += Color.blue(color);
                count++;
            }
        }
        return Color.rgb(r / count, g / count, b / count);
    }

    private static float luminance(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
    }

    private static int darken(int color) {
        final float k = Math.min(1f, 0.45f / Math.max(luminance(color), 0.01f));
        return Color.rgb((int) (Color.red(color) * k), (int) (Color.green(color) * k), (int) (Color.blue(color) * k));
    }
}
