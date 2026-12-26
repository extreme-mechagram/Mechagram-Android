package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MechagramPlus;
import org.telegram.messenger.MechagramService;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.StarParticlesView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Mechagram Premium, laid out as Telegram Premium's screen: the logo among stars, the plan, the perks and the button. */
public class MechagramPlusActivity extends BaseFragment {

    private boolean loaded, active, onSale;
    private long expires;
    private int price = 199, stars = 50;
    private String buyLink = "";

    private TextView statusView, planTitle, planText, planPrice, starsTitle;
    private GradientButton button;
    private View barBackground;
    private int titleBottom;

    @Override
    public ActionBar createActionBar(Context context) {
        ActionBar bar = super.createActionBar(context);
        bar.setBackgroundColor(0);
        bar.setCastShadows(false);
        bar.setAddToContainer(false);
        return bar;
    }

    @Override
    public View createView(Context context) {
        MechagramUi.setupActionBar(this, actionBar, "Mechagram Premium");
        final int page = Theme.getColor(Theme.key_windowBackgroundGray);
        final int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        actionBar.setItemsColor(text, false);
        actionBar.setItemsBackgroundColor(Theme.multAlpha(text, 0.1f), false);
        actionBar.setTitleColor(text);
        actionBar.getTitleTextView().setAlpha(0f);

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(page);
        fragmentView = root;

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        LinearLayout list = MechagramUi.column(context, scroll);
        list.setPadding(0, AndroidUtilities.statusBarHeight, 0, dp(98) + AndroidUtilities.navigationBarHeight);

        // The logo among stars.
        FrameLayout header = new FrameLayout(context);
        StarParticlesView particles = new StarParticlesView(context, SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW ? 40 : 110);
        particles.setClipWithGradient();
        particles.drawable.colorKey = Theme.key_premiumGradient2;
        particles.drawable.init();
        header.addView(particles, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        header.addView(new LogoView(context), LayoutHelper.createFrame(132, 132, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 34, 0, 0));
        list.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 178));

        TextView title = MechagramUi.text(context, 26, Theme.key_windowBackgroundWhiteBlackText, true);
        title.setText("Mechagram Premium");
        title.setGravity(Gravity.CENTER);
        list.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 4, 24, 0));
        statusView = MechagramUi.text(context, 16, Theme.key_windowBackgroundWhiteBlackText, false);
        statusView.setGravity(Gravity.CENTER);
        statusView.setLineSpacing(dp(2), 1f);
        list.addView(statusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 28, 10, 28, 22));

        // The plan.
        LinearLayout plan = section(context, list);
        plan.setOrientation(LinearLayout.HORIZONTAL);
        plan.setGravity(Gravity.CENTER_VERTICAL);
        plan.setPadding(dp(18), dp(14), dp(18), dp(14));
        plan.addView(new CheckView(context), LayoutHelper.createLinear(24, 24, 0, 0, 20, 0));
        LinearLayout planTexts = new LinearLayout(context);
        planTexts.setOrientation(LinearLayout.VERTICAL);
        planTitle = MechagramUi.text(context, 16, Theme.key_windowBackgroundWhiteBlackText, false);
        planTexts.addView(planTitle);
        planText = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        planTexts.addView(planText, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        plan.addView(planTexts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        planPrice = MechagramUi.text(context, 16, Theme.key_windowBackgroundWhiteGrayText, false);
        plan.addView(planPrice, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 10, 0, 0, 0));

        TextView perksHeader = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        perksHeader.setText("ПРЕИМУЩЕСТВА ПОДПИСКИ");
        list.addView(perksHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 32, 12, 32, 8));

        LinearLayout perks = section(context, list);
        final Runnable style = () -> presentFragment(new MechagramStyleActivity());
        final long self = getUserConfig().getClientUserId();
        perk(perks, R.drawable.msg_premium_avatar, 0xFFFF9A3D, 0xFFEF6922, "Рамка аватарки", "Живые рамки вокруг фото: их видно в чатах и в профиле.", style);
        perk(perks, R.drawable.premium_colors, 0xFFFF7A5C, 0xFFE54937, "Цвет ника", "Переливающийся ник: готовые цвета или свои.", style);
        perk(perks, R.drawable.premium_wallpaper, 0xFFF0628F, 0xFFDB374B, "Баннер профиля", "Своя картинка в шапке профиля.", () -> presentFragment(new MechagramBannerActivity(self)));
        perk(perks, R.drawable.msg_premium_badge, 0xFFE070C8, 0xFFBC4395, "Значок у ника", "Логотип Mechagram рядом с именем.", null);
        starsTitle = perk(perks, R.drawable.menu_feature_paid, 0xFFBB7BFF, 0xFF9B4FED, "50 звёзд каждый день", "Приходят на баланс сами, пока действует подписка.", null);
        perk(perks, R.drawable.msg_premium_limits, 0xFF8F93FF, 0xFF676BFF, "Обычный Premium", "Все возможности Premium уже входят в подписку.", () -> presentFragment(new PremiumPreviewFragment("settings")));
        perks.getChildAt(perks.getChildCount() - 1).setWillNotDraw(true);

        TextView footer = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        footer.setText("Украшения видны тем, у кого новая версия приложения.");
        footer.setGravity(Gravity.CENTER);
        list.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 32, 6, 32, 0));

        // The button over the list, which fades under it.
        FrameLayout bottom = new FrameLayout(context);
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Theme.multAlpha(page, 0f), Theme.multAlpha(page, 0.9f), page}));
        bottom.setPadding(dp(28), dp(26), dp(28), dp(16) + AndroidUtilities.navigationBarHeight);
        button = new GradientButton(context);
        button.setOnClickListener(v -> {
            if (onSale && !TextUtils.isEmpty(buyLink)) {
                Browser.openUrl(getParentActivity(), buyLink);
            } else {
                style.run();
            }
        });
        bottom.addView(button, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 54));
        root.addView(bottom, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        // The title comes into the bar once the big one has scrolled away.
        barBackground = new View(context);
        barBackground.setBackgroundColor(page);
        barBackground.setAlpha(0f);
        root.addView(barBackground, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight()));
        root.addView(actionBar);
        title.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> titleBottom = b);
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            final float hidden = titleBottom - AndroidUtilities.statusBarHeight - ActionBar.getCurrentActionBarHeight();
            final float progress = titleBottom == 0 ? 0f : Math.max(0f, Math.min(1f, (scroll.getScrollY() - hidden) / dp(24) + 1f));
            barBackground.setAlpha(progress * 0.96f);
            actionBar.getTitleTextView().setAlpha(progress);
        });
        update();
        return fragmentView;
    }

    @Override
    public boolean isLightStatusBar() {
        return androidx.core.graphics.ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundGray)) > 0.7f;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        // Also after paying in the bot.
        load();
    }

    private LinearLayout section(Context context, LinearLayout list) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(24));
        background.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        box.setBackground(background);
        box.setClipToOutline(true);
        list.addView(box, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 14));
        return box;
    }

    /** A line of the list; without an action it has no arrow. */
    private TextView perk(LinearLayout box, int icon, int top, int bottom, String title, String text, Runnable action) {
        final Context context = box.getContext();
        LinearLayout row = new LinearLayout(context) {
            private final Paint line = new Paint();

            @Override
            protected void onDraw(Canvas canvas) {
                line.setColor(Theme.getColor(Theme.key_divider));
                canvas.drawRect(dp(68), getHeight() - 1, getWidth() - dp(18), getHeight(), line);
            }
        };
        row.setWillNotDraw(false);
        row.setPadding(dp(18), dp(13), dp(12), dp(13));
        ImageView image = new ImageView(context);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        background.setCornerRadius(dp(9));
        image.setBackground(background);
        image.setImageResource(icon);
        image.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setPadding(dp(5), dp(5), dp(5), dp(5));
        row.addView(image, LayoutHelper.createLinear(34, 34, 0, 2, 16, 0));
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = MechagramUi.text(context, 16, Theme.key_windowBackgroundWhiteBlackText, false);
        titleView.setText(title);
        texts.addView(titleView);
        TextView textView = MechagramUi.text(context, 14, Theme.key_windowBackgroundWhiteGrayText, false);
        textView.setText(text);
        textView.setLineSpacing(dp(1), 1f);
        texts.addView(textView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        ImageView arrow = new ImageView(context);
        arrow.setImageResource(R.drawable.msg_arrowright);
        arrow.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN));
        arrow.setVisibility(action == null ? View.INVISIBLE : View.VISIBLE);
        row.addView(arrow, LayoutHelper.createLinear(24, 24, 0f, Gravity.CENTER_VERTICAL, 4, 0, 0, 0));
        if (action != null) {
            row.setBackground(Theme.getSelectorDrawable(false));
            row.setOnClickListener(v -> action.run());
        }
        box.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return titleView;
    }

    private void load() {
        MechagramService.signedGet(currentAccount, "api/plus/me", (body, code) -> {
            if (statusView == null) {
                return;
            }
            if (code != 200) {
                if (!loaded) {
                    statusView.setText(code == 0
                        ? "Нет связи. Откройте экран ещё раз."
                        : MechagramService.message(body, "Не удалось войти. Откройте экран ещё раз."));
                }
                return;
            }
            JSONObject object = MechagramService.json(body);
            active = object.optBoolean("active");
            expires = object.optLong("expires");
            price = object.optInt("price", 199);
            stars = object.optInt("stars", 50);
            onSale = object.optBoolean("on_sale");
            buyLink = object.optString("buy");
            loaded = true;
            MechagramPlus.refresh();
            update();
        });
    }

    private void update() {
        final boolean buys = onSale && !TextUtils.isEmpty(buyLink);
        if (active) {
            statusView.setText(AndroidUtilities.replaceTags("Подписка действует до **" + new SimpleDateFormat("d MMMM yyyy", new Locale("ru")).format(new Date(expires * 1000)) + "**."));
        } else if (loaded && !buys) {
            statusView.setText(AndroidUtilities.replaceTags("**Подписка скоро появится в продаже.** Украшения уже можно примерить."));
        } else {
            statusView.setText(AndroidUtilities.replaceTags("**Выделите свой профиль** и получайте **звёзды каждый день** с подпиской **Mechagram Premium**."));
        }
        planTitle.setText("На месяц");
        planText.setText("30 дней • " + price + " ₽");
        planPrice.setText(price + " ₽/месяц");
        starsTitle.setText(stars + " звёзд каждый день");
        button.setText(!buys ? (active ? "Настроить оформление" : "Примерить украшения")
            : active ? "Продлить за " + price + " ₽" : "Подключить за " + price + " ₽ в месяц");
    }

    /** The logo, swaying a little as if it were solid. */
    private static class LogoView extends ImageView {
        LogoView(Context context) {
            super(context);
            setImageResource(R.drawable.mechagram_plus_badge);
            setScaleType(ScaleType.FIT_CENTER);
            setCameraDistance(dp(1200));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (SharedConfig.animationsEnabled()) {
                final double time = (android.os.SystemClock.uptimeMillis() % 3600000L) / 1000.0;
                setRotationY((float) Math.sin(time * 1.1) * 22f);
                setRotationX((float) Math.sin(time * 0.8) * 7f);
                setTranslationY((float) Math.sin(time * 1.6) * dp(3));
                postInvalidateOnAnimation();
            }
        }
    }

    private static class CheckView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        CheckView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float c = getWidth() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF3E8BFF);
            canvas.drawCircle(c, c, c, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFFFFFFF);
            canvas.drawLine(c - dp(4.5f), c + dp(0.5f), c - dp(1.5f), c + dp(3.5f), paint);
            canvas.drawLine(c - dp(1.5f), c + dp(3.5f), c + dp(4.5f), c - dp(3.5f), paint);
        }
    }

    /** Running blue, violet and pink with a light passing over them now and then. */
    private static class GradientButton extends TextView {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private LinearGradient colors, shine;

        GradientButton(Context context) {
            super(context);
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 17);
            setTypeface(AndroidUtilities.bold());
            setTextColor(0xFFFFFFFF);
            setGravity(Gravity.CENTER);
            org.telegram.ui.Components.ScaleStateListAnimator.apply(this, 0.03f, 1.2f);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0) {
                return;
            }
            colors = new LinearGradient(0, 0, w * 2f, 0, new int[]{0xFF4F8BFF, 0xFF8878FF, 0xFFD96BD0, 0xFF8878FF, 0xFF4F8BFF}, null, Shader.TileMode.REPEAT);
            paint.setShader(colors);
            shine = new LinearGradient(0, 0, w * 0.35f, 0, new int[]{0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
            light.setShader(shine);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final int w = getWidth(), h = getHeight();
            if (colors != null) {
                final boolean moves = SharedConfig.animationsEnabled();
                final float time = moves ? (android.os.SystemClock.uptimeMillis() % 3600000L) / 1000f : 0f;
                matrix.setTranslate(-(time / 8f % 1f) * w * 2f, 0);
                colors.setLocalMatrix(matrix);
                canvas.drawRoundRect(0, 0, w, h, h / 2f, h / 2f, paint);
                if (moves) {
                    matrix.setTranslate((time / 3.5f % 1f) * w * 2.4f - w * 0.5f, 0);
                    shine.setLocalMatrix(matrix);
                    canvas.drawRoundRect(0, 0, w, h, h / 2f, h / 2f, light);
                    postInvalidateOnAnimation();
                }
            }
            super.onDraw(canvas);
        }
    }
}
