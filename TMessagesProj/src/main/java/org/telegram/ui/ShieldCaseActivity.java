package org.telegram.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileOutputStream;

/** Mechagram Shield: one report with its evidence, decision buttons and history, a native screen. */
public class ShieldCaseActivity extends BaseFragment {

    private final long reportId;
    private JSONObject report;
    private boolean busy;

    private LinearLayout list;
    private ProgressBar progress;
    private EditText noteView;

    public ShieldCaseActivity(long reportId) {
        this.reportId = reportId;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(MechagramShield.caseNo(reportId));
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

        ScrollView scroll = new ScrollView(context);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(24));
        scroll.addView(list);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        progress = new ProgressBar(context);
        root.addView(progress, LayoutHelper.createFrame(36, 36, Gravity.CENTER));

        load();
        return fragmentView;
    }

    private void load() {
        MechagramShield.getJson(currentAccount, "reports/" + reportId, (json, error) -> {
            progress.setVisibility(View.GONE);
            if (error != null) {
                list.removeAllViews();
                TextView tv = MechagramShield.text(list.getContext(), 15, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
                tv.setText(error);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(AndroidUtilities.dp(32), AndroidUtilities.dp(48), AndroidUtilities.dp(32), 0);
                list.addView(tv);
                return;
            }
            report = json;
            build();
        });
    }

    private TextView line(Context context, String text, float size, int colorKey, boolean medium) {
        TextView tv = MechagramShield.text(context, size, Theme.getColor(colorKey), medium);
        tv.setText(text);
        return tv;
    }

    private void build() {
        Context context = list.getContext();
        list.removeAllViews();
        JSONObject r = report;
        String status = r.optString("status");
        boolean open = status.equals("new") || status.equals("in_work");

        // header
        LinearLayout head = MechagramShield.card(context);
        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(line(context, MechagramShield.formatDate(r.optString("created_at")), 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        TextView st = MechagramShield.text(context, 13, MechagramShield.statusColor(status), true);
        st.setText(MechagramShield.statusTitle(status));
        top.addView(st);
        head.addView(top);
        TextView title = line(context, r.optString("category_title"), 20, Theme.key_windowBackgroundWhiteBlackText, true);
        title.setPadding(0, AndroidUtilities.dp(4), 0, 0);
        head.addView(title);
        JSONObject assignee = r.optJSONObject("assignee");
        if (assignee != null) {
            TextView a = line(context, "Ведёт " + assignee.optString("name"), 13, Theme.key_windowBackgroundWhiteGrayText, false);
            a.setPadding(0, AndroidUtilities.dp(4), 0, 0);
            head.addView(a);
        }
        list.addView(head, topCardParams());

        // target
        JSONObject target = r.optJSONObject("target");
        int targetReports = r.optInt("target_reports");
        list.addView(MechagramShield.sectionLabel(context, targetReports > 1 ? "Нарушитель · жалоб на него: " + targetReports : "Нарушитель"));
        list.addView(userCard(context, target, true), MechagramShield.cardParams());

        // what happened
        JSONArray media = r.optJSONArray("media");
        list.addView(MechagramShield.sectionLabel(context, "Что случилось"));
        LinearLayout desc = MechagramShield.card(context);
        TextView d = line(context, r.optString("description"), 15, Theme.key_windowBackgroundWhiteBlackText, false);
        d.setTextIsSelectable(true);
        desc.addView(d);
        if (media != null && media.length() > 0) {
            for (int i = 0; i < media.length(); i++) {
                JSONObject m = media.optJSONObject(i);
                if (m != null) {
                    desc.addView(mediaView(context, m.optLong("id"), m.optString("mime")));
                }
            }
        }
        list.addView(desc, MechagramShield.cardParams());

        // reporter
        list.addView(MechagramShield.sectionLabel(context, "Отправитель"));
        list.addView(userCard(context, r.optJSONObject("reporter"), false), MechagramShield.cardParams());

        // decision
        list.addView(MechagramShield.sectionLabel(context, open ? "Решение" : "Итог"));
        LinearLayout decision = MechagramShield.card(context);
        if (open) {
            noteView = new EditText(context);
            noteView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            noteView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            noteView.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
            noteView.setHint("Комментарий, необязательно");
            noteView.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            noteView.setBackground(null);
            noteView.setPadding(0, 0, 0, AndroidUtilities.dp(4));
            decision.addView(noteView);
            if (status.equals("new")) {
                addAction(decision, "Взять в работу", MechagramShield.BUTTON_PRIMARY, "take");
            } else {
                addAction(decision, "Решено", MechagramShield.BUTTON_PRIMARY, "resolve");
            }
            LinearLayout pair = new LinearLayout(context);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            TextView scam = actionButton(context, "Метка SCAM", MechagramShield.BUTTON_SECONDARY, "scam");
            TextView sessions = actionButton(context, "Сбросить сессии", MechagramShield.BUTTON_SECONDARY, "sessions");
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(44), 1f);
            lp1.rightMargin = AndroidUtilities.dp(4);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(44), 1f);
            lp2.leftMargin = AndroidUtilities.dp(4);
            pair.addView(scam, lp1);
            pair.addView(sessions, lp2);
            decision.addView(pair, MechagramShield.buttonParams());
            if (status.equals("new")) {
                addAction(decision, "Решено", MechagramShield.BUTTON_SECONDARY, "resolve");
            }
            TextView freeze = MechagramShield.button(context, "Снос аккаунта", MechagramShield.BUTTON_DANGER);
            freeze.setOnClickListener(v -> askFreeze());
            decision.addView(freeze, MechagramShield.buttonParams());
            addAction(decision, "Отклонить жалобу", MechagramShield.BUTTON_QUIET, "reject");
        } else {
            String resolution = r.optString("resolution");
            decision.addView(line(context, TextUtils.isEmpty(resolution) || r.isNull("resolution") ? "Без комментария" : resolution, 15, Theme.key_windowBackgroundWhiteBlackText, false));
            JSONObject by = r.optJSONObject("resolved_by");
            TextView meta = line(context, (by != null ? by.optString("name") + " · " : "") + MechagramShield.formatDate(r.optString("resolved_at")), 13, Theme.key_windowBackgroundWhiteGrayText, false);
            meta.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(4));
            decision.addView(meta);
            LinearLayout pair = new LinearLayout(context);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(44), 1f);
            lp1.rightMargin = AndroidUtilities.dp(4);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(44), 1f);
            lp2.leftMargin = AndroidUtilities.dp(4);
            pair.addView(actionButton(context, "Снять SCAM", MechagramShield.BUTTON_SECONDARY, "unscam"), lp1);
            pair.addView(actionButton(context, "Разморозить", MechagramShield.BUTTON_SECONDARY, "unfreeze"), lp2);
            decision.addView(pair, MechagramShield.buttonParams());
        }
        list.addView(decision, MechagramShield.cardParams());

        // history
        JSONArray history = r.optJSONArray("history");
        if (history != null && history.length() > 0) {
            list.addView(MechagramShield.sectionLabel(context, "Протокол"));
            LinearLayout card = MechagramShield.card(context);
            for (int i = 0; i < history.length(); i++) {
                JSONObject h = history.optJSONObject(i);
                if (h == null) {
                    continue;
                }
                JSONObject actor = h.optJSONObject("actor");
                TextView who = line(context, (actor != null ? actor.optString("name") : "") + " " + h.optString("action_title"), 15, Theme.key_windowBackgroundWhiteBlackText, false);
                who.setPadding(0, i == 0 ? 0 : AndroidUtilities.dp(10), 0, 0);
                card.addView(who);
                String details = h.isNull("details") ? "" : h.optString("details");
                card.addView(line(context, MechagramShield.formatDate(h.optString("created_at")) + (TextUtils.isEmpty(details) ? "" : " · " + details), 12, Theme.key_windowBackgroundWhiteGrayText, false));
            }
            list.addView(card, MechagramShield.cardParams());
        }
    }

    private LinearLayout.LayoutParams topCardParams() {
        LinearLayout.LayoutParams lp = MechagramShield.cardParams();
        lp.topMargin = AndroidUtilities.dp(8);
        return lp;
    }

    private LinearLayout userCard(Context context, JSONObject user, boolean showFlags) {
        LinearLayout card = MechagramShield.card(context);
        if (user == null) {
            return card;
        }
        card.addView(line(context, user.optString("name"), 16, Theme.key_windowBackgroundWhiteBlackText, true));
        StringBuilder meta = new StringBuilder();
        if (!TextUtils.isEmpty(user.optString("username"))) {
            meta.append("@").append(user.optString("username")).append(" · ");
        }
        meta.append("ID ").append(user.optLong("id"));
        if (showFlags) {
            if (user.optBoolean("scam")) {
                meta.append(" · SCAM");
            }
            if (user.optBoolean("fake")) {
                meta.append(" · FAKE");
            }
            if (user.optBoolean("deleted")) {
                meta.append(" · удалён");
            }
        }
        TextView m = line(context, meta.toString(), 13, Theme.key_windowBackgroundWhiteGrayText, false);
        m.setPadding(0, AndroidUtilities.dp(2), 0, 0);
        card.addView(m);
        long uid = user.optLong("id");
        card.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(14), Theme.getColor(Theme.key_windowBackgroundWhite), Theme.getColor(Theme.key_listSelector)));
        card.setOnClickListener(v -> openUser(uid, user.optString("username")));
        return card;
    }

    private void openUser(long uid, String username) {
        if (getMessagesController().getUser(uid) != null) {
            presentFragment(ProfileActivity.of(uid));
        } else if (!TextUtils.isEmpty(username)) {
            getMessagesController().openByUserName(username, this, 1);
        } else {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Профиль недоступен").show();
        }
    }

    private View mediaView(Context context, long mediaId, String mime) {
        boolean video = mime.startsWith("video/");
        FrameLayout frame = new FrameLayout(context);
        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setAdjustViewBounds(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(10));
        bg.setColor(Theme.getColor(Theme.key_windowBackgroundGray));
        image.setBackground(bg);
        image.setClipToOutline(true);
        image.setMinimumHeight(AndroidUtilities.dp(video ? 56 : 160));
        frame.addView(image, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView label = line(context, video ? "Видео · нажмите, чтобы открыть" : "Загрузка…", 13, Theme.key_windowBackgroundWhiteGrayText, false);
        frame.addView(label, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = AndroidUtilities.dp(12);
        frame.setLayoutParams(lp);
        if (video) {
            frame.setOnClickListener(v -> openVideo(mediaId, mime, label));
        } else {
            MechagramShield.getBytes(currentAccount, "media/" + mediaId, (data, error) -> {
                if (data == null) {
                    label.setText(error != null ? error : "Не удалось загрузить");
                    return;
                }
                Utilities.globalQueue.postRunnable(() -> {
                    Bitmap bitmap = MechagramShield.decodeBitmap(data, 1600);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (bitmap == null) {
                            label.setText("Не удалось показать");
                            return;
                        }
                        label.setVisibility(View.GONE);
                        image.setImageBitmap(bitmap);
                        image.setMinimumHeight(0);
                        File file = saveToCache(mediaId, mime, data);
                        frame.setOnClickListener(v -> {
                            if (file != null && getParentActivity() != null) {
                                AndroidUtilities.openForView(file, file.getName(), mime, getParentActivity(), null, false);
                            }
                        });
                    });
                });
            });
        }
        return frame;
    }

    private void openVideo(long mediaId, String mime, TextView label) {
        label.setText("Загрузка…");
        MechagramShield.getBytes(currentAccount, "media/" + mediaId, (data, error) -> {
            if (data == null) {
                label.setText(error != null ? error : "Не удалось загрузить");
                return;
            }
            label.setText("Видео · нажмите, чтобы открыть");
            File file = saveToCache(mediaId, mime, data);
            if (file != null && getParentActivity() != null) {
                AndroidUtilities.openForView(file, file.getName(), mime, getParentActivity(), null, false);
            }
        });
    }

    private File saveToCache(long mediaId, String mime, byte[] data) {
        try {
            File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), "shield");
            dir.mkdirs();
            String ext = mime.startsWith("video/") ? ".mp4" : mime.contains("png") ? ".png" : ".jpg";
            File file = new File(dir, "case_media_" + mediaId + ext);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(data);
            }
            return file;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private void addAction(LinearLayout parent, String title, int kind, String action) {
        parent.addView(actionButton(parent.getContext(), title, kind, action), MechagramShield.buttonParams());
    }

    private TextView actionButton(Context context, String title, int kind, String action) {
        TextView b = MechagramShield.button(context, title, kind);
        b.setOnClickListener(v -> confirm(action, 0));
        return b;
    }

    private static String question(String action) {
        switch (action) {
            case "scam":
                return "Выдать метку SCAM этому пользователю?";
            case "sessions":
                return "Сбросить все сессии пользователя? Его выкинет со всех устройств.";
            case "reject":
                return "Отклонить жалобу?";
            case "unscam":
                return "Снять метку SCAM?";
            case "unfreeze":
                return "Разморозить аккаунт?";
            default:
                return null;
        }
    }

    private void confirm(String action, int days) {
        String q = question(action);
        if (q == null || getParentActivity() == null) {
            act(action, days);
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle(MechagramShield.caseNo(reportId));
        b.setMessage(q);
        b.setPositiveButton("Да", (dialog, which) -> act(action, days));
        b.setNegativeButton("Отмена", null);
        showDialog(b.create());
    }

    private void askFreeze() {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle("Снос аккаунта");
        b.setItems(new CharSequence[]{"Заморозить на 1 день", "На 7 дней", "На 30 дней", "Навсегда"}, (dialog, which) -> {
            int[] days = {1, 7, 30, 0};
            act("freeze", days[which]);
        });
        b.setNegativeButton("Отмена", null);
        showDialog(b.create());
    }

    private void act(String action, int days) {
        if (busy) {
            return;
        }
        busy = true;
        JSONObject body = new JSONObject();
        try {
            body.put("action", action);
            body.put("note", noteView != null ? noteView.getText().toString().trim() : "");
            body.put("days", days);
        } catch (Exception ignore) {
        }
        MechagramShield.postJson(currentAccount, "reports/" + reportId + "/action", body, (json, error) -> {
            busy = false;
            if (error != null) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error, error).show();
                return;
            }
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, "Готово").show();
            load();
        });
    }
}
