package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.MechagramPlus;
import org.telegram.messenger.MechagramService;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The look of the profile in Mechagram Premium: the frame of the avatar and the colours of the name. */
public class MechagramStyleActivity extends BaseFragment {

    private static final int[][] PRESETS = {
        {0xffff5f6d, 0xffffc371}, {0xfff857a6, 0xffff5858}, {0xffff512f, 0xffdd2476}, {0xfffc466b, 0xff3f5efb},
        {0xffb24592, 0xfff15f79}, {0xff8a2be2, 0xffff6ec7}, {0xff7f00ff, 0xffe100ff}, {0xff654ea3, 0xffeaafc8},
        {0xff4776e6, 0xff8e54e9}, {0xff2193b0, 0xff6dd5ed}, {0xff00c6ff, 0xff0072ff}, {0xff43cea2, 0xff185a9d},
        {0xff11998e, 0xff38ef7d}, {0xffa8e063, 0xff56ab2f}, {0xfff7971e, 0xffffd200}, {0xffd4af37, 0xfffff1a8},
    };

    private MechagramPlus.Look look = new MechagramPlus.Look();
    private MechagramPlus.Look saved = new MechagramPlus.Look();
    private boolean loaded, active, onSale, sending;
    private long expires;
    private int price = 199, stars = 50;
    private String buyLink = "";

    private SimpleTextView nameView;
    private MechagramPlus.FrameView frameView;
    private TextView statusView, buyButton, saveButton, aboutView, tryView;
    private LinearLayout framesRow, colorsBox;
    private final List<View> choices = new ArrayList<>();

    @Override
    public View createView(Context context) {
        MechagramUi.setupActionBar(this, actionBar, "Оформление");
        MechagramPlus.Look current = MechagramPlus.look(getUserConfig().getClientUserId());
        if (current != null) {
            saved = current.copy();
            look = current.copy();
        }

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        LinearLayout list = MechagramUi.column(context, scroll);

        // How it looks.
        LinearLayout top = MechagramUi.card(context, list);
        final TLRPC.User self = getUserConfig().getCurrentUser();
        FrameLayout preview = new FrameLayout(context);
        BackupImageView avatar = avatar(context, self, 92);
        preview.addView(avatar, LayoutHelper.createFrame(92, 92, Gravity.CENTER));
        frameView = new MechagramPlus.FrameView(context, avatar, dp(92));
        preview.addView(frameView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        top.addView(preview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 128));

        nameView = new SimpleTextView(context);
        nameView.setTextSize(20);
        nameView.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
        nameView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        nameView.setGravity(Gravity.CENTER);
        nameView.setText(UserObject.getUserName(self));
        nameView.setDrawablePadding(dp(6));
        nameView.setRightDrawable(new MechagramPlus.BadgeDrawable(dp(21)));
        top.addView(nameView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 28, 0, 4, 0, 0));

        statusView = MechagramUi.text(context, 14, Theme.key_windowBackgroundWhiteGrayText, false);
        statusView.setGravity(Gravity.CENTER);
        statusView.setText("Загрузка…");
        top.addView(statusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
        buyButton = MechagramUi.button(context, "", true);
        buyButton.setVisibility(View.GONE);
        buyButton.setOnClickListener(v -> {
            if (!TextUtils.isEmpty(buyLink)) {
                Browser.openUrl(getParentActivity(), buyLink);
            }
        });
        top.addView(buyButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46, 0, 12, 0, 0));

        LinearLayout framesCard = MechagramUi.card(context, list);
        MechagramUi.header(context, framesCard, "Рамка аватара");
        HorizontalScrollView framesScroll = new HorizontalScrollView(context);
        framesScroll.setHorizontalScrollBarEnabled(false);
        framesRow = new LinearLayout(context);
        framesScroll.addView(framesRow);
        framesCard.addView(framesScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        LinearLayout colorsCard = MechagramUi.card(context, list);
        MechagramUi.header(context, colorsCard, "Цвет имени");
        colorsBox = new LinearLayout(context);
        colorsBox.setOrientation(LinearLayout.VERTICAL);
        colorsCard.addView(colorsBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        tryView = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        tryView.setGravity(Gravity.CENTER);
        tryView.setText("Это примерка. Чтобы украшения увидели все, нужна подписка.");
        list.addView(tryView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 12));
        saveButton = MechagramUi.button(context, "Сохранить", true);
        saveButton.setOnClickListener(v -> save());
        list.addView(saveButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 12));

        TextView banner = MechagramUi.button(context, "Баннер в шапке профиля", false);
        banner.setOnClickListener(v -> presentFragment(new MechagramBannerActivity(getUserConfig().getClientUserId())));
        list.addView(banner, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 12));

        aboutView = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        list.addView(aboutView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 0));

        fillFrames(context, self);
        fillColors(context);
        update();
        load();
        return fragmentView;
    }

    private BackupImageView avatar(Context context, TLRPC.User user, int size) {
        BackupImageView view = new BackupImageView(context);
        view.setRoundRadius(dp(size / 2f));
        AvatarDrawable drawable = new AvatarDrawable();
        drawable.setInfo(currentAccount, user);
        view.setForUserOrChat(user, drawable);
        return view;
    }

    private void fillFrames(Context context, TLRPC.User self) {
        framesRow.removeAllViews();
        addFrame(context, self, "", "Без рамки");
        for (MechagramPlus.Frame frame : MechagramPlus.frames()) {
            addFrame(context, self, frame.id, frame.title);
        }
    }

    private void addFrame(Context context, TLRPC.User self, String id, String title) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        FrameLayout box = new FrameLayout(context);
        BackupImageView avatar = avatar(context, self, 56);
        box.addView(avatar, LayoutHelper.createFrame(56, 56, Gravity.CENTER));
        MechagramPlus.FrameView frame = new MechagramPlus.FrameView(context, avatar, dp(56));
        frame.setPreviewFrame(id);
        box.addView(frame, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        cell.addView(box, LayoutHelper.createLinear(84, 82));
        TextView label = MechagramUi.text(context, 12, Theme.key_windowBackgroundWhiteGrayText, false);
        label.setText(title);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(label, LayoutHelper.createLinear(84, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));
        cell.setTag("f:" + id);
        cell.setContentDescription(title);
        cell.setOnClickListener(v -> {
            look.frameId = id;
            update();
        });
        choices.add(cell);
        framesRow.addView(cell, LayoutHelper.createLinear(88, LayoutHelper.WRAP_CONTENT, 0, 0, 4, 0));
    }

    private void fillColors(Context context) {
        colorsBox.removeAllViews();
        LinearLayout row = null;
        for (int i = -1; i <= PRESETS.length; i++) {
            if ((i + 1) % 6 == 0) {
                row = new LinearLayout(context);
                colorsBox.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }
            final int index = i;
            FrameLayout cell = new FrameLayout(context);
            View circle = new ColorCircle(context, index);
            cell.addView(circle, LayoutHelper.createFrame(44, 44, Gravity.CENTER));
            cell.setOnClickListener(v -> chooseColor(index));
            cell.setTag("c:" + index);
            choices.add(circle);
            row.addView(cell, LayoutHelper.createLinear(0, 52, 1f));
        }
    }

    private int colorIndex() {
        if (!look.colored) {
            return -1;
        }
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i][0] == look.first && PRESETS[i][1] == look.second) {
                return i;
            }
        }
        return PRESETS.length;
    }

    private void chooseColor(int index) {
        if (index < 0) {
            look.colored = false;
        } else if (index < PRESETS.length) {
            look.colored = true;
            look.first = PRESETS[index][0];
            look.second = PRESETS[index][1];
        } else {
            MechagramUi.pickColor(this, "Первый цвет", look.colored ? look.first : 0xff8a2be2, first ->
                org.telegram.messenger.AndroidUtilities.runOnUIThread(() ->
                    MechagramUi.pickColor(this, "Второй цвет", look.colored ? look.second : 0xffff6ec7, second -> {
                        look.colored = true;
                        look.first = first | 0xFF000000;
                        look.second = second | 0xFF000000;
                        update();
                    }), 250));
            return;
        }
        update();
    }

    private class ColorCircle extends View {
        private final int index;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        ColorCircle(Context context, int index) {
            super(context);
            this.index = index;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(dp(11));
            text.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
            setContentDescription(index < 0 ? "Без цвета" : index < PRESETS.length ? "Цвет " + (index + 1) : "Свои цвета");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float c = getWidth() / 2f;
            final boolean selected = colorIndex() == index;
            final boolean own = index == PRESETS.length;
            int first = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), 0.2f);
            int second = first;
            if (index >= 0 && !own) {
                first = PRESETS[index][0];
                second = PRESETS[index][1];
            } else if (own && selected) {
                first = look.first;
                second = look.second;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, getWidth(), getHeight(), first, second, Shader.TileMode.CLAMP));
            canvas.drawCircle(c, c, dp(17), paint);
            paint.setShader(null);
            if (index < 0 || own) {
                text.setColor(own && selected ? 0xffffffff : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                canvas.drawText(index < 0 ? "Нет" : "Свой", c, c + dp(4), text);
            }
            if (selected) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
                canvas.drawCircle(c, c, dp(20.5f), paint);
            }
        }
    }

    private void update() {
        if (nameView == null) {
            return;
        }
        frameView.setPreviewFrame(look.frameId);
        nameView.setPlusLook(look.copy());
        for (View view : choices) {
            Object tag = view.getTag();
            if (tag instanceof String && ((String) tag).startsWith("f:")) {
                final boolean selected = tag.equals("f:" + look.frameId);
                final Drawable background = selected
                    ? Theme.createRoundRectDrawable(dp(12), Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton), 0.14f))
                    : null;
                view.setBackground(background);
            }
            view.invalidate();
        }
        final boolean changed = !look.same(saved);
        tryView.setVisibility(loaded && !active ? View.VISIBLE : View.GONE);
        saveButton.setVisibility(active ? View.VISIBLE : View.GONE);
        saveButton.setAlpha(changed && !sending ? 1f : 0.5f);
        if (loaded) {
            if (active) {
                statusView.setText("Подписка действует до " + new SimpleDateFormat("d MMMM yyyy", new Locale("ru")).format(new Date(expires * 1000)));
                buyButton.setText("Продлить на 30 дней за " + price + " ₽");
            } else {
                statusView.setText(onSale
                    ? "Выделите свой профиль и получайте звёзды каждый день."
                    : "Украшения уже можно примерить. Подписка скоро появится в продаже.");
                buyButton.setText("Подключить за " + price + " ₽ в месяц");
            }
            buyButton.setVisibility(onSale && !TextUtils.isEmpty(buyLink) ? View.VISIBLE : View.GONE);
        }
        aboutView.setText("В подписке: рамка и цвет имени, которые видят все, значок рядом с именем, обычный Premium и " + stars + " звёзд каждый день.");
    }

    private void load() {
        MechagramService.signedGet(currentAccount, "api/plus/me", (body, code) -> {
            if (code != 200) {
                statusView.setText(code == 0
                    ? "Нет связи. Откройте экран ещё раз."
                    : MechagramService.message(body, "Не удалось войти. Откройте экран ещё раз."));
                return;
            }
            JSONObject object = MechagramService.json(body);
            final boolean untouched = look.same(saved);
            saved = MechagramPlus.parseLook(object.optString("frame"), object.optJSONArray("colors"));
            if (untouched) {
                look = saved.copy();
            }
            active = object.optBoolean("active");
            expires = object.optLong("expires");
            price = object.optInt("price", 199);
            stars = object.optInt("stars", 50);
            onSale = object.optBoolean("on_sale");
            buyLink = object.optString("buy");
            loaded = true;
            if (framesRow.getChildCount() <= 1 && getParentActivity() != null) {
                fillFrames(getParentActivity(), getUserConfig().getCurrentUser());
            }
            update();
        });
    }

    private static String hex(int color) {
        return String.format(Locale.US, "#%06x", color & 0xFFFFFF);
    }

    private void save() {
        if (!loaded || sending || look.same(saved)) {
            return;
        }
        final MechagramPlus.Look now = look.copy();
        JSONObject object = new JSONObject();
        try {
            JSONArray colors = new JSONArray();
            if (now.colored) {
                colors.put(hex(now.first));
                colors.put(hex(now.second));
            }
            object.put("frame", now.frameId);
            object.put("colors", colors);
        } catch (Exception ignore) {
        }
        sending = true;
        update();
        MechagramService.signedPost(currentAccount, "api/plus/set", "application/json", object.toString().getBytes(), (body, code) -> {
            sending = false;
            if (code == 200) {
                saved = now;
                MechagramPlus.refresh();
                MechagramUi.toast(this, "Сохранено.");
            } else {
                MechagramUi.toast(this, MechagramService.message(body, "Нет связи. Попробуйте ещё раз."));
            }
            update();
        });
    }
}
