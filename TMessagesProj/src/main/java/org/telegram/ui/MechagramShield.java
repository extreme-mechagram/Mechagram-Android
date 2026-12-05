package org.telegram.ui;

import android.net.Uri;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.BaseFragment;

/**
 * Mechagram Shield: user reports and the moderators' panel. Both live in the
 * Mini App of @MechaShield_bot; the client only opens it with a start param.
 */
public final class MechagramShield {

    public static final String BOT_USERNAME = "MechaShield_bot";

    private MechagramShield() {
    }

    /** Opens the report form for the given user. */
    public static void openReport(BaseFragment fragment, long userId) {
        open(fragment, "r" + userId);
    }

    /** Opens the moderation panel (reports queue, actions, logs). */
    public static void openPanel(BaseFragment fragment) {
        open(fragment, "mod");
    }

    private static void open(BaseFragment fragment, String startParam) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        String prefix = MessagesController.getInstance(fragment.getCurrentAccount()).linkPrefix;
        if (prefix == null || prefix.isEmpty()) {
            prefix = "t.me";
        }
        Uri uri = Uri.parse("https://" + prefix + "/" + BOT_USERNAME + "/app?startapp=" + startParam);
        Browser.openUrl(fragment.getParentActivity(), uri, true, false);
    }
}
