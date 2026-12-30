package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Gifts.ResaleGiftsFragment;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;

/** Pieces shared by the screens of Mechagram Premium, quests and banners, and the transfer of stars. */
public final class MechagramUi {

    private MechagramUi() {
    }

    public static BaseFragment market(BaseFragment fragment) {
        // A zero gift id lists everything on sale.
        return new ResaleGiftsFragment(fragment.getUserConfig().getClientUserId(), "Mechagram Market", 0, fragment.getResourceProvider());
    }

    public static void showPlusInfo(BaseFragment fragment, TLRPC.User user) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle("Mechagram Premium");
        builder.setMessage(UserObject.getUserName(user) + " — подписчик Mechagram Premium.");
        builder.setPositiveButton("Подробнее", (d, w) -> fragment.presentFragment(PremiumPreviewFragment.mechagram()));
        builder.setNegativeButton(LocaleController.getString(R.string.Close), null);
        fragment.showDialog(builder.create());
    }

    public static void toast(BaseFragment fragment, String text) {
        if (fragment != null && fragment.getParentActivity() != null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, text).show();
        }
    }

    // ---------------------------------------------------------------- views

    public static void setupActionBar(BaseFragment fragment, ActionBar actionBar, String title) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(title);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    fragment.finishFragment();
                }
            }
        });
    }

    public static LinearLayout column(Context context, ScrollView scroll) {
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipToPadding(false);
        list.setPadding(dp(12), dp(12), dp(12), dp(24) + AndroidUtilities.navigationBarHeight);
        scroll.setClipToPadding(false);
        scroll.addView(list, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return list;
    }

    public static LinearLayout card(Context context, LinearLayout list) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(16));
        background.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        card.setBackground(background);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        list.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
        return card;
    }

    public static TextView text(Context context, float size, int colorKey, boolean bold) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(Theme.getColor(colorKey));
        if (bold) {
            view.setTypeface(AndroidUtilities.bold());
        }
        return view;
    }

    public static TextView header(Context context, LinearLayout list, String title) {
        TextView view = text(context, 14, Theme.key_windowBackgroundWhiteBlueHeader, true);
        view.setText(title);
        list.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 4, 2, 4, 8));
        return view;
    }

    public static TextView button(Context context, String title, boolean filled) {
        TextView view = text(context, 15, filled ? Theme.key_featuredStickers_buttonText : Theme.key_featuredStickers_addButton, true);
        view.setText(title);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(16), 0, dp(16), 0);
        final int color = Theme.getColor(Theme.key_featuredStickers_addButton);
        view.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(12),
            filled ? color : Theme.multAlpha(color, 0.1f),
            filled ? Theme.getColor(Theme.key_featuredStickers_addButtonPressed) : Theme.multAlpha(color, 0.2f)));
        return view;
    }

    /** Telegram's own star before the number. */
    public static CharSequence stars(long count) {
        return StarsIntroActivity.replaceStarsWithPlain("⭐️ " + LocaleController.formatNumber(count, ' '), 0.7f);
    }

    public static void pickImage(BaseFragment fragment, int requestCode) {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            fragment.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            toast(fragment, "Не нашлось приложения с фотографиями.");
        }
    }

    // ---------------------------------------------------------------- color

    /** A field of saturation and brightness over a bar of hues. */
    private static class ColorField extends View {
        private final float[] hsv = new float[3];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF field = new RectF();
        private final RectF bar = new RectF();
        private boolean onBar;

        ColorField(Context context, int color) {
            super(context);
            Color.colorToHSV(color, hsv);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(3));
            ring.setColor(Color.WHITE);
            ring.setShadowLayer(dp(2), 0, 0, 0x66000000);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        int color() {
            return Color.HSVToColor(hsv);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            final float pad = dp(10);
            bar.set(pad, h - pad - dp(26), w - pad, h - pad);
            field.set(pad, pad, w - pad, bar.top - dp(16));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final int hue = Color.HSVToColor(new float[]{hsv[0], 1f, 1f});
            paint.setShader(new LinearGradient(field.left, 0, field.right, 0, Color.WHITE, hue, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(field, dp(12), dp(12), paint);
            paint.setShader(new LinearGradient(0, field.top, 0, field.bottom, 0, Color.BLACK, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(field, dp(12), dp(12), paint);
            final int[] hues = new int[7];
            for (int i = 0; i < 7; i++) {
                hues[i] = Color.HSVToColor(new float[]{i * 60f % 360f, 1f, 1f});
            }
            paint.setShader(new LinearGradient(bar.left, 0, bar.right, 0, hues, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(bar, dp(13), dp(13), paint);
            paint.setShader(null);
            knob(canvas, field.left + field.width() * hsv[1], field.top + field.height() * (1f - hsv[2]), color());
            knob(canvas, bar.left + bar.width() * hsv[0] / 360f, bar.centerY(), hue);
        }

        private void knob(Canvas canvas, float x, float y, int color) {
            paint.setColor(color);
            canvas.drawCircle(x, y, dp(11), paint);
            canvas.drawCircle(x, y, dp(11), ring);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                onBar = event.getY() > field.bottom + dp(4);
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (onBar) {
                hsv[0] = Math.min(359.9f, 360f * Utilities.clamp((event.getX() - bar.left) / bar.width(), 1f, 0f));
            } else {
                hsv[1] = Utilities.clamp((event.getX() - field.left) / field.width(), 1f, 0f);
                hsv[2] = 1f - Utilities.clamp((event.getY() - field.top) / field.height(), 1f, 0f);
            }
            invalidate();
            return true;
        }
    }

    public static void pickColor(BaseFragment fragment, String title, int color, Utilities.Callback<Integer> done) {
        Context context = fragment.getParentActivity();
        if (context == null) {
            return;
        }
        ColorField field = new ColorField(context, color);
        LinearLayout layout = new LinearLayout(context);
        layout.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 260, 12, 0, 12, 0));
        AlertDialog.Builder builder = new AlertDialog.Builder(context, fragment.getResourceProvider());
        builder.setTitle(title);
        builder.setView(layout);
        builder.setPositiveButton("Готово", (d, w) -> done.run(field.color()));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        fragment.showDialog(builder.create());
    }

    // ---------------------------------------------------------------- transfer

    public static boolean canTransferStars(int account, TLRPC.User user) {
        return user != null && !user.self && !user.bot && !user.deleted
            && !MessagesController.isSupportUser(user) && !UserObject.isService(user.id)
            && MessagesController.getInstance(account).mechagramStarsTransfer;
    }

    public static void showTransfer(BaseFragment fragment, TLRPC.User user) {
        final Context context = fragment.getParentActivity();
        if (context == null || user == null) {
            return;
        }
        final int account = fragment.getCurrentAccount();
        final MessagesController controller = MessagesController.getInstance(account);
        final StarsController starsController = StarsController.getInstance(account);
        final long minimum = Math.max(controller.mechagramStarsTransferMin, 1);
        final int percent = controller.mechagramStarsTransferFee;

        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(20), dp(20), dp(16));

        TextView title = text(context, 20, Theme.key_dialogTextBlack, true);
        title.setText("Перевести звёзды");
        layout.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView to = text(context, 15, Theme.key_dialogTextGray3, false);
        to.setText("Получатель: " + UserObject.getUserName(user));
        layout.addView(to, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        EditTextBoldCursor field = new EditTextBoldCursor(context);
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        field.setHint("Сколько звёзд");
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        field.setCursorColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        field.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable fieldBackground = new GradientDrawable();
        fieldBackground.setCornerRadius(dp(12));
        fieldBackground.setColor(Theme.multAlpha(Theme.getColor(Theme.key_dialogTextBlack), 0.06f));
        field.setBackground(fieldBackground);
        layout.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 54, 0, 16, 0, 0));

        LinearLayout chips = new LinearLayout(context);
        for (int value : new int[]{50, 100, 500, 1000}) {
            TextView chip = button(context, "", false);
            chip.setText(stars(value));
            chip.setPadding(dp(4), 0, dp(4), 0);
            chip.setOnClickListener(v -> {
                field.setText(String.valueOf(value));
                field.setSelection(field.length());
            });
            chips.addView(chip, LayoutHelper.createLinear(0, 36, 1f, 0, 0, value == 1000 ? 0 : 8, 0));
        }
        layout.addView(chips, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));

        TextView hint = text(context, 14, Theme.key_dialogTextBlack, false);
        layout.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 0));
        TextView note = text(context, 13, Theme.key_dialogTextGray3, false);
        note.setText("Стартовые звёзды переводить нельзя. Перевод доступен через 3 дня после регистрации.");
        layout.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        TextView send = button(context, "Перевести", true);
        layout.addView(send, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 16, 0, 0));

        final long[] amount = new long[1];
        final boolean[] allowed = new boolean[1];
        final Runnable update = () -> {
            amount[0] = Utilities.parseLong(field.getText().toString());
            final long balance = starsController.getBalance().amount;
            final long fee = (amount[0] * percent + 99) / 100;
            allowed[0] = false;
            SpannableStringBuilder text = new SpannableStringBuilder();
            if (starsController.balanceAvailable() && amount[0] > balance) {
                text.append("Не хватает ").append(stars(amount[0] - balance));
            } else if (amount[0] >= minimum) {
                text.append("Получит ").append(stars(amount[0] - fee)).append(" · комиссия ").append(stars(fee));
                allowed[0] = true;
            } else {
                text.append("Минимум ").append(stars(minimum)).append(" · комиссия " + percent + "%");
            }
            hint.setText(text);
            send.setAlpha(allowed[0] ? 1f : 0.5f);
        };
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                update.run();
            }
        });
        starsController.getBalance(true, update, true);
        update.run();

        BottomSheet.Builder builder = new BottomSheet.Builder(context, true, fragment.getResourceProvider());
        builder.setCustomView(layout);
        final BottomSheet sheet = builder.create();
        final boolean[] sending = new boolean[1];
        send.setOnClickListener(v -> {
            if (!allowed[0] || sending[0]) {
                return;
            }
            final long value = amount[0];
            AlertDialog.Builder confirm = new AlertDialog.Builder(context, fragment.getResourceProvider());
            confirm.setTitle("Перевод");
            confirm.setMessage("Перевести " + LocaleController.formatNumber(value, ' ') + " звёзд? Получатель: "
                + UserObject.getUserName(user) + ". Отменить перевод будет нельзя.");
            confirm.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
            confirm.setPositiveButton("Перевести", (d, w) -> {
                if (sending[0]) {
                    return;
                }
                sending[0] = true;
                send.setAlpha(0.5f);
                sendTransfer(account, user, value, ok -> {
                    sending[0] = false;
                    send.setAlpha(1f);
                    if (ok) {
                        sheet.dismiss();
                        toast(fragment, "Переведено звёзд: " + LocaleController.formatNumber(value, ' ') + ".");
                    } else {
                        new AlertDialog.Builder(context, fragment.getResourceProvider())
                            .setTitle("Не получилось")
                            .setMessage("Проверьте баланс. Стартовые звёзды переводить нельзя, а аккаунт должен быть старше 3 дней.")
                            .setPositiveButton(LocaleController.getString(R.string.OK), null)
                            .show();
                    }
                });
            });
            confirm.show();
        });
        fragment.showDialog(sheet);
    }

    private static void sendTransfer(int account, TLRPC.User user, long amount, Utilities.Callback<Boolean> done) {
        TLRPC.TL_inputStorePaymentStarsGift purpose = new TLRPC.TL_inputStorePaymentStarsGift();
        purpose.user_id = MessagesController.getInstance(account).getInputUser(user);
        purpose.stars = amount;
        purpose.currency = "XTR";
        purpose.amount = amount;
        TLRPC.TL_inputInvoiceStars invoice = new TLRPC.TL_inputInvoiceStars();
        invoice.purpose = purpose;
        TLRPC.TL_payments_getPaymentForm form = new TLRPC.TL_payments_getPaymentForm();
        form.invoice = invoice;
        ConnectionsManager.getInstance(account).sendRequest(form, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(res instanceof TLRPC.PaymentForm)) {
                done.run(false);
                return;
            }
            TL_stars.TL_payments_sendStarsForm send = new TL_stars.TL_payments_sendStarsForm();
            send.form_id = ((TLRPC.PaymentForm) res).form_id;
            send.invoice = invoice;
            ConnectionsManager.getInstance(account).sendRequest(send, (res2, err2) -> AndroidUtilities.runOnUIThread(() -> {
                final boolean ok = res2 instanceof TLRPC.TL_payments_paymentResult;
                if (ok) {
                    final TLRPC.Updates updates = ((TLRPC.TL_payments_paymentResult) res2).updates;
                    Utilities.stageQueue.postRunnable(() -> MessagesController.getInstance(account).processUpdates(updates, false));
                }
                StarsController.getInstance(account).invalidateBalance();
                done.run(ok);
            }));
        }));
    }
}
