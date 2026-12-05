package org.telegram.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** Mechagram Shield: the moderators' panel (reports by status, logs for the owner), a native screen. */
public class ShieldPanelActivity extends BaseFragment {

    private static final String[][] TABS = {{"new", "Новые"}, {"work", "В работе"}, {"closed", "Закрытые"}, {"logs", "Логи"}};

    private String tab = "new";
    private String role = "user";
    private JSONObject counts = new JSONObject();
    private int loadToken;

    private LinearLayout tabsRow;
    private LinearLayout list;
    private ScrollView scroll;
    private ProgressBar progress;
    private TextView emptyView;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Модерация");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        fragmentView = root;

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        tabsRow = new LinearLayout(context);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable tabsBg = new GradientDrawable();
        tabsBg.setCornerRadius(AndroidUtilities.dp(10));
        tabsBg.setColor(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), 0.12f));
        tabsRow.setBackground(tabsBg);
        tabsRow.setPadding(AndroidUtilities.dp(2), AndroidUtilities.dp(2), AndroidUtilities.dp(2), AndroidUtilities.dp(2));
        column.addView(tabsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 12, 10, 12, 6));

        FrameLayout body = new FrameLayout(context);
        column.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        scroll = new ScrollView(context);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(24));
        scroll.addView(list);
        body.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        progress = new ProgressBar(context);
        body.addView(progress, LayoutHelper.createFrame(36, 36, Gravity.CENTER));

        emptyView = MechagramShield.text(context, 15, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setVisibility(View.GONE);
        body.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 32, 0, 32, 0));

        updateTabs();
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    private void updateTabs() {
        if (tabsRow == null) {
            return;
        }
        Context context = tabsRow.getContext();
        tabsRow.removeAllViews();
        for (String[] t : TABS) {
            if (t[0].equals("logs") && !"owner".equals(role)) {
                continue;
            }
            boolean on = t[0].equals(tab);
            TextView tv = MechagramShield.text(context, 13, Theme.getColor(on ? Theme.key_windowBackgroundWhiteBlackText : Theme.key_windowBackgroundWhiteGrayText), on);
            int n = count(t[0]);
            tv.setText(n > 0 ? t[1] + " " + n : t[1]);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            if (on) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(AndroidUtilities.dp(8));
                bg.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                tv.setBackground(bg);
            }
            tv.setOnClickListener(v -> {
                if (!tab.equals(t[0])) {
                    tab = t[0];
                    updateTabs();
                    reload();
                }
            });
            tabsRow.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
        }
    }

    private int count(String tabKey) {
        switch (tabKey) {
            case "new":
                return counts.optInt("new");
            case "work":
                return counts.optInt("in_work");
            default:
                return 0;
        }
    }

    private void reload() {
        if (list == null) {
            return;
        }
        int token = ++loadToken;
        if (list.getChildCount() == 0) {
            progress.setVisibility(View.VISIBLE);
        }
        MechagramShield.getJson(currentAccount, "me", (me, error) -> {
            if (token != loadToken) {
                return;
            }
            if (me != null) {
                role = me.optString("role", "user");
                JSONObject c = me.optJSONObject("counts");
                counts = c != null ? c : new JSONObject();
                updateTabs();
            }
            if (error != null) {
                showError(error);
                return;
            }
            if ("user".equals(role)) {
                showError("Панель доступна только модераторам");
                return;
            }
            if (tab.equals("logs")) {
                MechagramShield.getJson(currentAccount, "logs", (json, e) -> {
                    if (token == loadToken) {
                        if (e != null) {
                            showError(e);
                        } else {
                            showLogs(json);
                        }
                    }
                });
            } else {
                MechagramShield.getJson(currentAccount, "reports?status=" + tab, (json, e) -> {
                    if (token == loadToken) {
                        if (e != null) {
                            showError(e);
                        } else {
                            showReports(json.optJSONArray("reports"));
                        }
                    }
                });
            }
        });
    }

    private void showError(String error) {
        progress.setVisibility(View.GONE);
        list.removeAllViews();
        emptyView.setText(error);
        emptyView.setVisibility(View.VISIBLE);
    }

    private void showReports(JSONArray reports) {
        progress.setVisibility(View.GONE);
        list.removeAllViews();
        Context context = list.getContext();
        int n = reports == null ? 0 : reports.length();
        emptyView.setText(tab.equals("new") ? "Новых жалоб нет" : tab.equals("work") ? "В работе ничего нет" : "Закрытых жалоб пока нет");
        emptyView.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < n; i++) {
            JSONObject r = reports.optJSONObject(i);
            if (r == null) {
                continue;
            }
            LinearLayout card = MechagramShield.card(context);
            card.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(14), Theme.getColor(Theme.key_windowBackgroundWhite), Theme.getColor(Theme.key_listSelector)));

            LinearLayout top = new LinearLayout(context);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView no = MechagramShield.text(context, 13, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
            no.setText(MechagramShield.caseNo(r.optLong("id")) + " · " + MechagramShield.formatDate(r.optString("created_at")));
            top.addView(no, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            TextView st = MechagramShield.text(context, 13, MechagramShield.statusColor(r.optString("status")), true);
            st.setText(MechagramShield.statusTitle(r.optString("status")));
            top.addView(st);
            card.addView(top);

            TextView title = MechagramShield.text(context, 16, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), true);
            title.setText(r.optString("category_title"));
            title.setPadding(0, AndroidUtilities.dp(4), 0, 0);
            card.addView(title);

            TextView target = MechagramShield.text(context, 14, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), false);
            target.setText("На: " + MechagramShield.userName(r.optJSONObject("target")));
            target.setSingleLine(true);
            target.setEllipsize(TextUtils.TruncateAt.END);
            target.setPadding(0, AndroidUtilities.dp(2), 0, 0);
            card.addView(target);

            TextView desc = MechagramShield.text(context, 14, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
            desc.setText(r.optString("description"));
            desc.setMaxLines(2);
            desc.setEllipsize(TextUtils.TruncateAt.END);
            desc.setPadding(0, AndroidUtilities.dp(4), 0, 0);
            card.addView(desc);

            int media = r.optInt("media_count");
            JSONObject assignee = r.optJSONObject("assignee");
            StringBuilder meta = new StringBuilder("от ").append(r.optJSONObject("reporter") != null ? r.optJSONObject("reporter").optString("name") : "");
            if (media > 0) {
                meta.append(" · ").append(media).append(media == 1 ? " файл" : media < 5 ? " файла" : " файлов");
            }
            if (assignee != null) {
                meta.append(" · ведёт ").append(assignee.optString("name"));
            }
            TextView metaView = MechagramShield.text(context, 12, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
            metaView.setText(meta);
            metaView.setSingleLine(true);
            metaView.setEllipsize(TextUtils.TruncateAt.END);
            metaView.setPadding(0, AndroidUtilities.dp(6), 0, 0);
            card.addView(metaView);

            long id = r.optLong("id");
            card.setOnClickListener(v -> presentFragment(new ShieldCaseActivity(id)));
            list.addView(card, MechagramShield.cardParams());
        }
    }

    private void showLogs(JSONObject json) {
        progress.setVisibility(View.GONE);
        list.removeAllViews();
        Context context = list.getContext();
        JSONArray mods = json.optJSONArray("mods");
        if (mods != null && mods.length() > 0) {
            list.addView(MechagramShield.sectionLabel(context, "Модераторы"));
            LinearLayout card = MechagramShield.card(context);
            for (int i = 0; i < mods.length(); i++) {
                JSONObject m = mods.optJSONObject(i);
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(4));
                TextView name = MechagramShield.text(context, 15, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), false);
                name.setText(MechagramShield.userName(m.optJSONObject("user")));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(name, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
                TextView n = MechagramShield.text(context, 15, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
                n.setText(String.valueOf(m.optInt("count")));
                row.addView(n);
                card.addView(row);
            }
            list.addView(card, MechagramShield.cardParams());
        }
        JSONArray logs = json.optJSONArray("logs");
        int n = logs == null ? 0 : logs.length();
        emptyView.setText("Действий пока не было");
        emptyView.setVisibility(n == 0 && (mods == null || mods.length() == 0) ? View.VISIBLE : View.GONE);
        if (n == 0) {
            return;
        }
        list.addView(MechagramShield.sectionLabel(context, "Действия"));
        LinearLayout card = MechagramShield.card(context);
        for (int i = 0; i < n; i++) {
            JSONObject l = logs.optJSONObject(i);
            if (l == null) {
                continue;
            }
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));
            JSONObject actor = l.optJSONObject("actor");
            JSONObject target = l.optJSONObject("target");
            TextView line = MechagramShield.text(context, 15, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), false);
            line.setText((actor != null ? actor.optString("name") : "") + " " + l.optString("action_title") + (target != null ? " · " + target.optString("name") : ""));
            row.addView(line);
            StringBuilder meta = new StringBuilder(MechagramShield.formatDate(l.optString("created_at")));
            if (!l.isNull("report_id")) {
                meta.append(" · ").append(MechagramShield.caseNo(l.optLong("report_id")));
            }
            if (!TextUtils.isEmpty(l.optString("details")) && !l.isNull("details")) {
                meta.append(" · ").append(l.optString("details"));
            }
            TextView metaView = MechagramShield.text(context, 12, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
            metaView.setText(meta);
            row.addView(metaView);
            if (!l.isNull("report_id")) {
                long rid = l.optLong("report_id");
                row.setOnClickListener(v -> presentFragment(new ShieldCaseActivity(rid)));
            }
            card.addView(row);
        }
        list.addView(card, MechagramShield.cardParams());
    }
}
