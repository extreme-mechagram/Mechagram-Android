package org.telegram.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.UUID;

/** Mechagram Shield: the report form, a native screen. */
public class ShieldReportActivity extends BaseFragment {

    private static final int PICK_MEDIA = 4907;
    private static final int MAX_FILES = 6;
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    private final long userId;
    private String category;
    private final ArrayList<Picked> picked = new ArrayList<>();

    private final ArrayList<TextView> categoryRows = new ArrayList<>();
    private EditText descriptionView;
    private LinearLayout mediaRow;
    private TextView addMediaButton;
    private TextView sendButton;
    private boolean sending;

    private static class Picked {
        Uri uri;
        String mime;
        long size;
        Bitmap thumb;
    }

    public ShieldReportActivity(long userId) {
        this.userId = userId;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Жалоба");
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
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(96));
        scroll.addView(list);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // who
        TLRPC.User user = getMessagesController().getUser(userId);
        list.addView(MechagramShield.sectionLabel(context, "На кого"));
        LinearLayout who = MechagramShield.card(context);
        TextView name = MechagramShield.text(context, 16, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), true);
        name.setText(user != null ? UserObject.getUserName(user) : "ID " + userId);
        who.addView(name);
        TextView meta = MechagramShield.text(context, 13, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
        String uname = user != null ? UserObject.getPublicUsername(user) : null;
        meta.setText((TextUtils.isEmpty(uname) ? "" : "@" + uname + " · ") + "ID " + userId);
        meta.setPadding(0, AndroidUtilities.dp(2), 0, 0);
        who.addView(meta);
        list.addView(who, MechagramShield.cardParams());

        // reason
        list.addView(MechagramShield.sectionLabel(context, "Причина"));
        LinearLayout reasons = MechagramShield.card(context);
        reasons.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(4));
        for (String[] c : MechagramShield.CATEGORIES) {
            TextView row = MechagramShield.text(context, 16, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), false);
            row.setText(c[1]);
            row.setTag(c[0]);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
            row.setCompoundDrawablePadding(AndroidUtilities.dp(12));
            row.setBackground(Theme.getSelectorDrawable(false));
            row.setOnClickListener(v -> {
                category = (String) v.getTag();
                updateCategories();
                updateSendButton();
            });
            categoryRows.add(row);
            reasons.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(48)));
        }
        list.addView(reasons, MechagramShield.cardParams());
        updateCategories();

        // description
        list.addView(MechagramShield.sectionLabel(context, "Что случилось"));
        LinearLayout descCard = MechagramShield.card(context);
        descriptionView = new EditText(context);
        descriptionView.setBackground(null);
        descriptionView.setPadding(0, 0, 0, 0);
        descriptionView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        descriptionView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        descriptionView.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        descriptionView.setHint("Опишите, что произошло. Чем подробнее, тем быстрее разберёмся");
        descriptionView.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        descriptionView.setMinLines(4);
        descriptionView.setGravity(Gravity.TOP);
        descriptionView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateSendButton();
            }
        });
        descCard.addView(descriptionView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        list.addView(descCard, MechagramShield.cardParams());

        // evidence
        list.addView(MechagramShield.sectionLabel(context, "Доказательства"));
        LinearLayout mediaCard = MechagramShield.card(context);
        HorizontalScrollView hs = new HorizontalScrollView(context);
        hs.setHorizontalScrollBarEnabled(false);
        mediaRow = new LinearLayout(context);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(mediaRow);
        mediaCard.addView(hs);
        addMediaButton = MechagramShield.button(context, "Добавить фото или видео", MechagramShield.BUTTON_SECONDARY);
        addMediaButton.setOnClickListener(v -> pickMedia());
        mediaCard.addView(addMediaButton, MechagramShield.buttonParams());
        TextView hint = MechagramShield.text(context, 13, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), false);
        hint.setText("Скриншоты переписки помогают модераторам. До 6 файлов, каждый до 10 МБ");
        hint.setPadding(0, AndroidUtilities.dp(10), 0, 0);
        mediaCard.addView(hint);
        list.addView(mediaCard, MechagramShield.cardParams());

        // send
        sendButton = MechagramShield.button(context, "Отправить жалобу", MechagramShield.BUTTON_PRIMARY);
        sendButton.setOnClickListener(v -> send());
        FrameLayout bottom = new FrameLayout(context);
        bottom.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        bottom.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        bottom.addView(sendButton, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48));
        root.addView(bottom, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        updateMedia();
        updateSendButton();
        return fragmentView;
    }

    private void updateCategories() {
        for (TextView row : categoryRows) {
            boolean on = row.getTag().equals(category);
            if (on) {
                android.graphics.drawable.Drawable check = getContext().getResources().getDrawable(R.drawable.checkbig).mutate();
                check.setColorFilter(new android.graphics.PorterDuffColorFilter(Theme.getColor(Theme.key_featuredStickers_addButton), android.graphics.PorterDuff.Mode.SRC_IN));
                row.setCompoundDrawablesWithIntrinsicBounds(null, null, check, null);
            } else {
                row.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null);
            }
        }
    }

    private int descriptionLength() {
        return descriptionView == null ? 0 : descriptionView.getText().toString().trim().length();
    }

    private void updateSendButton() {
        if (sendButton == null) {
            return;
        }
        boolean ready = category != null && descriptionLength() >= 10 && !sending;
        sendButton.setAlpha(ready ? 1f : 0.5f);
        sendButton.setText(sending ? "Отправляем…" : "Отправить жалобу");
    }

    private void pickMedia() {
        if (picked.size() >= MAX_FILES || getParentActivity() == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, PICK_MEDIA);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != PICK_MEDIA || resultCode != Activity.RESULT_OK || data == null) {
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                uris.add(clip.getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        boolean tooBig = false;
        for (Uri uri : uris) {
            if (picked.size() >= MAX_FILES) {
                break;
            }
            Picked p = new Picked();
            p.uri = uri;
            p.mime = ApplicationLoader.applicationContext.getContentResolver().getType(uri);
            if (p.mime == null || !(p.mime.startsWith("image/") || p.mime.startsWith("video/"))) {
                continue;
            }
            p.size = sizeOf(uri);
            if (p.size > MAX_FILE_BYTES) {
                tooBig = true;
                continue;
            }
            p.thumb = thumbnail(uri, p.mime);
            picked.add(p);
        }
        updateMedia();
        if (tooBig) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Файлы больше 10 МБ не добавлены").show();
        }
    }

    private long sizeOf(Uri uri) {
        try (Cursor c = ApplicationLoader.applicationContext.getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                return c.getLong(0);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return 0;
    }

    private Bitmap thumbnail(Uri uri, String mime) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                return ApplicationLoader.applicationContext.getContentResolver().loadThumbnail(uri, new Size(AndroidUtilities.dp(160), AndroidUtilities.dp(160)), null);
            }
            if (mime.startsWith("image/")) {
                try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                    android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                    o.inSampleSize = 8;
                    return android.graphics.BitmapFactory.decodeStream(in, null, o);
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return null;
    }

    private void updateMedia() {
        if (mediaRow == null) {
            return;
        }
        Context context = mediaRow.getContext();
        mediaRow.removeAllViews();
        int side = AndroidUtilities.dp(72);
        for (Picked p : picked) {
            FrameLayout cell = new FrameLayout(context);
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(AndroidUtilities.dp(10));
            bg.setColor(Theme.getColor(Theme.key_windowBackgroundGray));
            image.setBackground(bg);
            image.setClipToOutline(true);
            if (p.thumb != null) {
                image.setImageBitmap(p.thumb);
            }
            cell.addView(image, LayoutHelper.createFrame(72, 72));
            if (p.mime.startsWith("video/")) {
                TextView label = MechagramShield.text(context, 11, 0xffffffff, true);
                label.setText("Видео");
                label.setShadowLayer(AndroidUtilities.dp(2), 0, 0, 0x99000000);
                cell.addView(label, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.BOTTOM, 6, 0, 0, 4));
            }
            ImageView remove = new ImageView(context);
            remove.setImageResource(R.drawable.ic_close_white);
            remove.setScaleType(ImageView.ScaleType.CENTER);
            android.graphics.drawable.GradientDrawable rbg = new android.graphics.drawable.GradientDrawable();
            rbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            rbg.setColor(0x99000000);
            remove.setBackground(rbg);
            remove.setOnClickListener(v -> {
                picked.remove(p);
                updateMedia();
            });
            cell.addView(remove, LayoutHelper.createFrame(22, 22, Gravity.RIGHT | Gravity.TOP, 0, 4, 4, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
            lp.rightMargin = AndroidUtilities.dp(8);
            mediaRow.addView(cell, lp);
        }
        mediaRow.setVisibility(picked.isEmpty() ? View.GONE : View.VISIBLE);
        if (addMediaButton != null) {
            addMediaButton.setVisibility(picked.size() >= MAX_FILES ? View.GONE : View.VISIBLE);
            addMediaButton.setText(picked.isEmpty() ? "Добавить фото или видео" : "Добавить ещё");
        }
    }

    private void send() {
        if (sending) {
            return;
        }
        if (category == null) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Выберите причину жалобы").show();
            return;
        }
        if (descriptionLength() < 10) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Опишите жалобу подробнее, хотя бы 10 символов").show();
            return;
        }
        sending = true;
        updateSendButton();
        AndroidUtilities.hideKeyboard(descriptionView);
        String boundary = "----mechagram" + UUID.randomUUID().toString().replace("-", "");
        String description = descriptionView.getText().toString().trim();
        ArrayList<Picked> files = new ArrayList<>(picked);
        MechagramShield.request(currentAccount, "report", new MechagramShield.Body() {
            @Override
            public String contentType() {
                return "multipart/form-data; boundary=" + boundary;
            }

            @Override
            public void write(OutputStream out) throws Exception {
                field(out, boundary, "target_id", String.valueOf(userId));
                field(out, boundary, "category", category);
                field(out, boundary, "description", description);
                for (int i = 0; i < files.size(); i++) {
                    Picked p = files.get(i);
                    out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"file" + i + "\"\r\nContent-Type: " + p.mime + "\r\n\r\n").getBytes("UTF-8"));
                    try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(p.uri)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while (in != null && (n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                    }
                    out.write("\r\n".getBytes());
                }
                out.write(("--" + boundary + "--\r\n").getBytes());
            }
        }, (json, error) -> {
            sending = false;
            updateSendButton();
            if (error != null) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error, error).show();
                return;
            }
            BaseFragment previous = getParentLayout() != null && getParentLayout().getFragmentStack().size() >= 2
                    ? getParentLayout().getFragmentStack().get(getParentLayout().getFragmentStack().size() - 2) : null;
            finishFragment();
            if (previous != null) {
                BulletinFactory.of(previous).createSimpleBulletin(R.raw.contact_check, "Жалоба отправлена", "Модераторы рассмотрят её в ближайшее время").show();
            }
        });
    }

    private static void field(OutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes("UTF-8"));
    }
}
