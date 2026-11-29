package org.telegram.ui.Wallet;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import org.telegram.messenger.R;

enum WalletCardDesign {
    ORIGINAL(R.string.WalletCardDesignOriginal, "", 0, 0, 0),
    BLACK(R.string.WalletCardDesignBlack, "BLACK", 0xff0c0d10, 0xff323842, 0xfff6cf4b),
    BLUE(R.string.WalletCardDesignBlue, "COBALT", 0xff05256d, 0xff0656cf, 0xff9ddcff),
    RED(R.string.WalletCardDesignRed, "RUBY", 0xff790b24, 0xffd3153b, 0xffffaabf),
    GREEN(R.string.WalletCardDesignGreen, "EMERALD", 0xff044329, 0xff078443, 0xffa0f28e);

    final int title;
    final int dark;
    final int light;
    private final int accent;
    private final String mark;
    private final LinearGradient shader;
    private final Path stripe = new Path();

    WalletCardDesign(int title, String mark, int dark, int light, int accent) {
        this.title = title;
        this.mark = mark;
        this.dark = dark;
        this.light = light;
        this.accent = accent;
        shader = new LinearGradient(0, 205, 336, 0, dark, light, Shader.TileMode.CLAMP);
        stripe.moveTo(205, 0);
        stripe.lineTo(336, 0);
        stripe.lineTo(336, 205);
        stripe.lineTo(265, 205);
        stripe.lineTo(291, 112);
        stripe.close();
    }

    static WalletCardDesign fromPreference(String value) {
        for (WalletCardDesign design : values()) {
            if (design.name().equals(value)) return design;
        }
        return ORIGINAL;
    }

    void draw(Canvas canvas, Paint paint, boolean front) {
        paint.setColor(0xffffffff);
        paint.setShader(shader);
        canvas.drawRect(0, 0, 336, 205, paint);
        paint.setShader(null);
        paint.setColor(0x18ffffff);
        canvas.drawPath(stripe, paint);
        if (front) {
            paint.setColor(accent);
            canvas.drawRoundRect(254, 20, 261, 27, 2, 2, paint);
            paint.setTextSize(11);
            canvas.drawText(mark, 268, 27, paint);
        }
        paint.setAlpha(255);
    }
}
