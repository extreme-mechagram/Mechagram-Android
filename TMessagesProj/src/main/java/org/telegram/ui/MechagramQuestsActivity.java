package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableStringBuilder;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.MechagramService;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarsController;

/** Daily and weekly quests with rewards in stars. */
public class MechagramQuestsActivity extends BaseFragment {

    private LinearLayout list;
    private boolean claiming;

    @Override
    public View createView(Context context) {
        MechagramUi.setupActionBar(this, actionBar, "Задания");
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        list = MechagramUi.column(context, scroll);
        note("Загрузка…");
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void note(String text) {
        TextView view = MechagramUi.text(list.getContext(), 14, Theme.key_windowBackgroundWhiteGrayText, false);
        view.setText(text);
        view.setGravity(Gravity.CENTER);
        list.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 16));
    }

    private void load() {
        MechagramService.signedGet(currentAccount, "api/beta/quests", (body, code) -> {
            if (getParentActivity() == null || list == null) {
                return;
            }
            if (code != 200) {
                list.removeAllViews();
                note(code == 0 ? "Нет связи. Откройте экран ещё раз." : MechagramService.message(body, "Не удалось войти. Откройте экран ещё раз."));
                return;
            }
            JSONObject object = MechagramService.json(body);
            JSONArray items = object.optJSONArray("items");
            list.removeAllViews();
            if (object.optBoolean("young")) {
                note("Награды открываются через 7 дней после регистрации.");
            }
            addSection(items, true, "Ежедневные");
            addSection(items, false, "Недельные");
        });
    }

    private void addSection(JSONArray items, boolean daily, String title) {
        boolean first = true;
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject quest = items.optJSONObject(i);
            if (quest == null || "day".equals(quest.optString("period")) != daily) {
                continue;
            }
            if (first) {
                first = false;
                MechagramUi.header(list.getContext(), list, title);
            }
            addQuest(quest);
        }
    }

    private void addQuest(JSONObject quest) {
        final Context context = list.getContext();
        final int goal = Math.max(quest.optInt("goal"), 1);
        final int have = quest.optInt("have");
        final int reward = quest.optInt("reward");
        final String state = quest.optString("state");

        LinearLayout card = MechagramUi.card(context, list);
        LinearLayout top = new LinearLayout(context);
        TextView title = MechagramUi.text(context, 16, Theme.key_windowBackgroundWhiteBlackText, true);
        title.setText(quest.optString("title"));
        top.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        TextView stars = MechagramUi.text(context, 15, Theme.key_windowBackgroundWhiteBlackText, true);
        stars.setText(MechagramUi.stars(reward));
        top.addView(stars, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 12, 0, 0, 0));
        card.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView hint = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
        hint.setText(quest.optString("hint"));
        card.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

        if ("ready".equals(state)) {
            TextView button = MechagramUi.button(context, "", true);
            button.setText(new SpannableStringBuilder("Забрать ").append(MechagramUi.stars(reward)));
            button.setOnClickListener(v -> claim(quest.optString("id"), reward));
            card.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 0, 12, 0, 0));
        } else if ("claimed".equals(state)) {
            TextView done = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGreenText, true);
            done.setText("Награда получена");
            card.addView(done, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        } else {
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(new Bar(context, have / (float) goal), LayoutHelper.createLinear(0, 6, 1f));
            TextView count = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
            count.setText(have + " из " + goal);
            row.addView(count, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 12, 0, 0, 0));
            card.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        }
    }

    private void claim(String id, int reward) {
        if (claiming) {
            return;
        }
        claiming = true;
        JSONObject object = new JSONObject();
        try {
            object.put("id", id);
        } catch (Exception ignore) {
        }
        MechagramService.signedPost(currentAccount, "api/beta/quests/claim", "application/json", object.toString().getBytes(), (body, code) -> {
            claiming = false;
            if (code == 200) {
                StarsController.getInstance(currentAccount).invalidateBalance();
                MechagramUi.toast(this, "Награда получена: +" + reward + " звёзд.");
            } else {
                MechagramUi.toast(this, MechagramService.message(body, "Не получилось. Попробуйте ещё раз."));
            }
            load();
        });
    }

    private static class Bar extends View {
        private final float progress;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bar(Context context, float progress) {
            super(context);
            this.progress = Math.min(progress, 1f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float r = getHeight() / 2f;
            final int color = Theme.getColor(Theme.key_featuredStickers_addButton);
            paint.setColor(Theme.multAlpha(color, 0.18f));
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), r, r, paint);
            if (progress > 0) {
                paint.setColor(color);
                canvas.drawRoundRect(0, 0, Math.max(getWidth() * progress, dp(6)), getHeight(), r, r, paint);
            }
        }
    }
}
