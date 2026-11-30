package org.telegram.ui.TON;

import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.GramAmount;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/** Uses the existing native bot confirmation flow; never debits on a UI click. */
public final class GramTransferDialog {
    private GramTransferDialog() {}
    public static void show(BaseFragment parent) {
        if (parent.getParentActivity() == null) return;
        LinearLayout form = new LinearLayout(parent.getParentActivity());
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(24); form.setPadding(pad, 0, pad, 0);
        EditTextBoldCursor recipient = field(parent, "@username или ID", InputType.TYPE_CLASS_TEXT);
        EditTextBoldCursor amount = field(parent, "Сумма GRAM", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(recipient, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));
        form.addView(amount, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));
        TextView note = new TextView(parent.getParentActivity());
        note.setText("Проверьте получателя и сумму. Окончательное подтверждение перевода появится в криптоботе Xsenogram.");
        note.setTextSize(14); note.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
        form.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 8));
        AlertDialog dialog = new AlertDialog.Builder(parent.getParentActivity())
            .setTitle("Перевод GRAM").setView(form)
            .setPositiveButton("Проверить перевод", (d, which) -> {})
            .setNegativeButton("Отмена", null).create();
        parent.showDialog(dialog);
        final boolean[] submitted = {false};
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String to, value;
            try { to = GramAmount.recipient(recipient.getText().toString()); }
            catch (IllegalArgumentException e) { recipient.setError(e.getMessage()); return; }
            try { value = GramAmount.canonical(amount.getText().toString()); }
            catch (IllegalArgumentException e) { amount.setError(e.getMessage()); return; }
            if (submitted[0]) return;
            v.setEnabled(false);
            final String command = "/gram " + to + " " + value;
            parent.getMessagesController().getUserNameResolver().resolve("crypto_bot", id -> {
                if (!dialog.isShowing() || submitted[0] || parent.getParentActivity() == null) return;
                v.setEnabled(true);
                TLRPC.User bot = id != null && id > 0 ? parent.getMessagesController().getUser(id) : null;
                if (bot == null || !bot.bot) { recipient.setError("Криптобот недоступен. Попробуйте позже."); return; }
                submitted[0] = true;
                SendMessagesHelper.getInstance(parent.getCurrentAccount()).sendMessage(SendMessagesHelper.SendMessageParams.of(command, id));
                dialog.dismiss();
                Bundle args = new Bundle(); args.putLong("user_id", id);
                parent.presentFragment(new ChatActivity(args));
            });
        });
    }
    private static EditTextBoldCursor field(BaseFragment parent, String hint, int type) {
        EditTextBoldCursor input = new EditTextBoldCursor(parent.getParentActivity());
        input.setTextSize(16); input.setSingleLine(true); input.setHint(hint); input.setInputType(type);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        return input;
    }
}
