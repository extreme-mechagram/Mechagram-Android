package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MechagramBanner;
import org.telegram.messenger.MechagramService;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** The cover of a profile or a channel: choose, move, resize, darken. */
public class MechagramBannerActivity extends BaseFragment {

    private static final int PICK = 7301;
    private static final int SAVED_WIDTH = 1080;
    private static final float MIN_SIZE = 0.4f, MAX_SIZE = 4f, MAX_DIM = 0.8f;

    private final long dialogId;
    private Adjust adjust;
    private LinearLayout controls;
    private TextView emptyView, chooseButton, saveButton, deleteButton;
    private SeekBar sizeBar, dimBar;
    private boolean sending;

    public MechagramBannerActivity(long dialogId) {
        this.dialogId = dialogId;
    }

    @Override
    public View createView(Context context) {
        MechagramUi.setupActionBar(this, actionBar, "Баннер");
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        LinearLayout list = MechagramUi.column(context, scroll);

        adjust = new Adjust(context);
        list.addView(adjust, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        controls = MechagramUi.card(context, list);
        TextView hint = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        hint.setText("Двигайте картинку пальцем, размер меняется двумя пальцами или ползунком.");
        controls.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        sizeBar = slider(context, "Размер");
        dimBar = slider(context, "Затемнение");

        emptyView = MechagramUi.text(context, 14, Theme.key_windowBackgroundWhiteGrayText, false);
        emptyView.setText("Картинка на всю шапку профиля. Видна тем, у кого новая версия приложения.");
        list.addView(emptyView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 14));

        saveButton = MechagramUi.button(context, "Установить", true);
        saveButton.setOnClickListener(v -> save());
        list.addView(saveButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 10));
        chooseButton = MechagramUi.button(context, "Выбрать фото", false);
        chooseButton.setOnClickListener(v -> MechagramUi.pickImage(this, PICK));
        list.addView(chooseButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 10));
        deleteButton = MechagramUi.button(context, "Удалить баннер", false);
        deleteButton.setTextColor(Theme.getColor(Theme.key_text_RedRegular));
        deleteButton.setOnClickListener(v -> send(null));
        list.addView(deleteButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));

        MechagramBanner.Banner banner = MechagramBanner.get(dialogId);
        if (banner != null) {
            adjust.setBitmap(banner.bitmap);
        }
        update();
        return fragmentView;
    }

    private SeekBar slider(Context context, String title) {
        TextView label = MechagramUi.text(context, 14, Theme.key_windowBackgroundWhiteBlackText, false);
        label.setText(title);
        controls.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
        SeekBar bar = new SeekBar(context);
        bar.setMax(1000);
        final int color = Theme.getColor(Theme.key_featuredStickers_addButton);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(color));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                if (seekBar == sizeBar) {
                    adjust.setSize((float) (MIN_SIZE * Math.pow(MAX_SIZE / MIN_SIZE, progress / 1000f)));
                } else {
                    adjust.setDim(progress / 1000f * MAX_DIM);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        controls.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36));
        return bar;
    }

    private void updateSizeBar() {
        sizeBar.setProgress((int) (1000 * Math.log(adjust.size / MIN_SIZE) / Math.log(MAX_SIZE / MIN_SIZE)));
        dimBar.setProgress((int) (1000 * adjust.dim / MAX_DIM));
    }

    private void update() {
        final boolean has = adjust.bitmap != null;
        adjust.setVisibility(has ? View.VISIBLE : View.GONE);
        controls.setVisibility(has ? View.VISIBLE : View.GONE);
        saveButton.setVisibility(has ? View.VISIBLE : View.GONE);
        saveButton.setAlpha(sending ? 0.5f : 1f);
        deleteButton.setVisibility(MechagramBanner.get(dialogId) != null ? View.VISIBLE : View.GONE);
        updateSizeBar();
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != PICK || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        Utilities.globalQueue.postRunnable(() -> {
            final Bitmap bitmap = read(uri);
            AndroidUtilities.runOnUIThread(() -> {
                if (adjust == null) {
                    return;
                }
                if (bitmap == null) {
                    MechagramUi.toast(this, "Не получилось открыть картинку.");
                    return;
                }
                adjust.setBitmap(bitmap);
                update();
            });
        });
    }

    private static Bitmap read(Uri uri) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2560) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            Bitmap bitmap;
            try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(in, null, options);
            }
            if (bitmap == null) {
                return null;
            }
            int degrees = 0;
            try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                final int orientation = new androidx.exifinterface.media.ExifInterface(in).getAttributeInt("Orientation", 1);
                degrees = orientation == 6 ? 90 : orientation == 3 ? 180 : orientation == 8 ? 270 : 0;
            } catch (Exception ignore) {
            }
            if (degrees != 0) {
                Matrix matrix = new Matrix();
                matrix.postRotate(degrees);
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            }
            return bitmap;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private void save() {
        if (sending || adjust.bitmap == null) {
            return;
        }
        final Bitmap result = adjust.result();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        result.compress(Bitmap.CompressFormat.JPEG, 88, out);
        send(out.toByteArray());
    }

    private void send(byte[] picture) {
        if (sending) {
            return;
        }
        sending = true;
        update();
        final String path = (picture == null ? "api/beta/banner/delete" : "api/beta/banner") + (dialogId < 0 ? "?channel=" + (-dialogId) : "");
        MechagramService.signedPost(currentAccount, path, "image/jpeg", picture == null ? new byte[0] : picture, (body, code) -> {
            sending = false;
            if (code == 200) {
                MechagramBanner.store(dialogId, picture);
                finishFragment();
                return;
            }
            MechagramUi.toast(this, MechagramService.message(body, "Нет связи. Попробуйте ещё раз."));
            update();
        });
    }

    private class Adjust extends View {
        private Bitmap bitmap;
        private Bitmap blurred;
        private float size = 1f, dim;
        // The center of the picture, in the widths of the banner.
        private float centerX = 0.5f, centerY = MechagramBanner.ASPECT / 2f;
        private float lastX, lastY;
        private int pointers;
        private final RectF rect = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final ScaleGestureDetector scaleDetector;

        Adjust(Context context) {
            super(context);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
                }
            });
            scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    setSize(size * detector.getScaleFactor());
                    updateSizeBar();
                    return true;
                }
            });
        }

        void setBitmap(Bitmap value) {
            bitmap = value;
            // Fills the room around a picture made smaller than the banner.
            final float aspect = value.getHeight() / (float) value.getWidth();
            blurred = Bitmap.createScaledBitmap(value, 12, Math.max(1, Math.min(48, Math.round(12 * aspect))), true);
            blurred = Bitmap.createScaledBitmap(blurred, blurred.getWidth() * 5, blurred.getHeight() * 5, true);
            size = 1f;
            dim = 0f;
            centerX = 0.5f;
            centerY = MechagramBanner.ASPECT / 2f;
            requestLayout();
            invalidate();
        }

        void setSize(float value) {
            size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, value));
            clampCenter();
            invalidate();
        }

        void setDim(float value) {
            dim = value;
            invalidate();
        }

        private float cover() {
            return Math.max(1f, MechagramBanner.ASPECT * bitmap.getWidth() / bitmap.getHeight());
        }

        private void clampCenter() {
            final float w = cover() * size;
            final float h = w * bitmap.getHeight() / bitmap.getWidth();
            centerX = clamp(centerX, w, 1f);
            centerY = clamp(centerY, h, MechagramBanner.ASPECT);
        }

        /** A picture that covers the banner leaves no empty room. */
        private float clamp(float center, float side, float outer) {
            return side >= outer
                ? Math.max(outer - side / 2f, Math.min(side / 2f, center))
                : Math.max(0f, Math.min(outer, center));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            setMeasuredDimension(width, Math.round(width * MechagramBanner.ASPECT));
        }

        private void paintAll(Canvas canvas, float width) {
            final float height = width * MechagramBanner.ASPECT;
            place(canvas, blurred, cover() * width * 1.02f, width / 2f, height / 2f);
            place(canvas, bitmap, cover() * size * width, centerX * width, centerY * width);
            if (dim > 0) {
                canvas.drawColor(Color.argb((int) (255 * dim), 0, 0, 0));
            }
        }

        private void place(Canvas canvas, Bitmap image, float w, float cx, float cy) {
            final float h = w * bitmap.getHeight() / bitmap.getWidth();
            rect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            canvas.drawBitmap(image, null, rect, paint);
        }

        Bitmap result() {
            Bitmap result = Bitmap.createBitmap(SAVED_WIDTH, Math.round(SAVED_WIDTH * MechagramBanner.ASPECT), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(Color.BLACK);
            paintAll(canvas, SAVED_WIDTH);
            return result;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (bitmap != null) {
                paintAll(canvas, getWidth());
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (bitmap == null) {
                return false;
            }
            getParent().requestDisallowInterceptTouchEvent(true);
            scaleDetector.onTouchEvent(event);
            float x = 0, y = 0;
            for (int i = 0; i < event.getPointerCount(); i++) {
                x += event.getX(i) / event.getPointerCount();
                y += event.getY(i) / event.getPointerCount();
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && pointers == event.getPointerCount()) {
                centerX += (x - lastX) / getWidth();
                centerY += (y - lastY) / getWidth();
                clampCenter();
                invalidate();
            }
            pointers = event.getActionMasked() == MotionEvent.ACTION_POINTER_UP ? 0 : event.getPointerCount();
            lastX = x;
            lastY = y;
            return true;
        }
    }
}
