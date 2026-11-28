package org.telegram.ui.Components;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.ui.ActionBar.Theme;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * Mechagram: snowfall over the whole app, like the iOS client. It sits on top
 * of the activity content, draws nothing when Chat Settings > Snow is off and
 * never takes touches, so everything underneath stays tappable.
 */
public class SnowOverlayView extends View {

    private static final ArrayList<WeakReference<SnowOverlayView>> instances = new ArrayList<>();

    private SnowflakesEffect effect;
    private boolean dark;

    public SnowOverlayView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        instances.add(new WeakReference<>(this));
    }

    /** Called when the Snow switch changes, so the overlay starts or stops at once. */
    public static void refreshAll() {
        for (int i = instances.size() - 1; i >= 0; i--) {
            SnowOverlayView view = instances.get(i).get();
            if (view == null) {
                instances.remove(i);
            } else {
                view.invalidate();
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!Theme.isMechagramSnowEnabled()) {
            effect = null;
            return;
        }
        boolean isDark = Theme.isCurrentThemeDark();
        if (effect == null || isDark != dark) {
            effect = new SnowflakesEffect(1);
            effect.setIgnoreLiteMode(true);
            dark = isDark;
            // White flakes are invisible on light themes; use a soft blue-grey there.
            effect.setForcedColor(isDark ? 0xFFFFFFFF : 0xFF9FB4CA);
        }
        effect.onDraw(this, canvas); // keeps invalidating itself while it snows
    }
}
