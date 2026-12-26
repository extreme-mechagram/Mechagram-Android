package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.telegram.messenger.MechagramNews;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.LayoutHelper;

/** Settings > Mechagram look: the switches of what Mechagram adds to the app. */
public class MechagramSettingsActivity extends BaseFragment {

    private LinearLayout card;

    @Override
    public View createView(Context context) {
        MechagramUi.setupActionBar(this, actionBar, "Оформление Mechagram");
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        LinearLayout list = MechagramUi.column(context, scroll);
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(16));
        background.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        card.setBackground(background);
        card.setClipToOutline(true);
        list.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        add("Новый профиль", "Круглые кнопки, подарки кружат вокруг аватарки", MechagramNews.newProfile(), MechagramNews::setNewProfile, true);
        if (MechagramNews.allowed(currentAccount)) {
            add("Новости", "Вкладка с постами каналов внизу экрана", MechagramNews.switchedOn(), MechagramNews::setSwitchedOn, true);
        }
        add("Зимние иконки", "Снежные шапки на иконках настроек", Theme.isMechagramWinterIconsEnabled(), Theme::setMechagramWinterIconsEnabled, true);
        add("Снег", "Идёт поверх всего приложения и не мешает нажатиям", Theme.isMechagramSnowEnabled(), Theme::setMechagramSnowEnabled, false);
        return fragmentView;
    }

    private void add(String title, String text, boolean checked, Utilities.Callback<Boolean> set, boolean divider) {
        TextCheckCell cell = new TextCheckCell(card.getContext());
        cell.setTextAndValueAndCheck(title, text, checked, true, divider);
        cell.setBackground(Theme.getSelectorDrawable(false));
        cell.setOnClickListener(v -> {
            final boolean value = !cell.isChecked();
            cell.setChecked(value);
            set.run(value);
        });
        card.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }
}
