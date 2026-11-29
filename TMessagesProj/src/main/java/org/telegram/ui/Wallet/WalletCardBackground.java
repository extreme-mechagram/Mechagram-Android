package org.telegram.ui.Wallet;

import android.graphics.Bitmap;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_wallet;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.PhotoAlbumPickerActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;

/**
 * Mechagram: the owner's own photo or GIF as the GRAM card background.
 *
 * The picture is uploaded as a document (messages.uploadMedia to Saved
 * Messages' peer, nothing is sent) and set with wallet.setCardStickers as the
 * background "mechagram-bg:&lt;document id&gt;", keeping the stickers already on the
 * card. The server returns it as the card's bg_nft_item (a synthetic gift whose
 * model document is the picture), so every viewer of the profile gets it.
 */
public final class WalletCardBackground {

    public static final String PREFIX = "mechagram-bg:";
    private static final long MAX_GIF_BYTES = 8L * 1024 * 1024;
    private static final int MAX_SIDE = 1280;

    private WalletCardBackground() {}

    /** The custom picture of a card, or null when it has none. */
    public static TLRPC.Document documentOf(TL_wallet.card card) {
        if (card == null || card.bg_nft_item == null || card.bg_nft_item.gift == null) return null;
        if (card.bg_nft_item.address == null || !card.bg_nft_item.address.startsWith(PREFIX)) return null;
        return card.bg_nft_item.gift.getDocument();
    }

    public static void pick(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        PhotoAlbumPickerActivity picker = new PhotoAlbumPickerActivity(PhotoAlbumPickerActivity.SELECT_TYPE_QR, true, false, null);
        picker.setMaxSelectedPhotos(1, false);
        picker.setAllowSearchImages(false);
        picker.setDelegate(new PhotoAlbumPickerActivity.PhotoAlbumPickerActivityDelegate() {
            @Override
            public void didSelectPhotos(ArrayList<SendMessagesHelper.SendingMediaInfo> photos, boolean notify, int scheduleDate) {
                if (photos == null || photos.isEmpty()) return;
                SendMessagesHelper.SendingMediaInfo info = photos.get(0);
                String path = info.path;
                if (TextUtils.isEmpty(path) && info.searchImage != null) path = info.searchImage.imagePath;
                if (TextUtils.isEmpty(path)) return;
                apply(fragment.getCurrentAccount(), path);
            }

            @Override
            public void startPhotoSelectActivity() {
            }
        });
        fragment.presentFragment(picker);
    }

    private static void apply(int account, String sourcePath) {
        BulletinFactory.global().createSimpleBulletin(R.raw.contact_check,
                LocaleController.getString(R.string.MechagramCardBgUploading)).show();
        Utilities.globalQueue.postRunnable(() -> {
            final boolean gif = sourcePath.toLowerCase().endsWith(".gif");
            String path = null;
            String mime;
            try {
                if (gif) {
                    File f = new File(sourcePath);
                    if (f.length() <= 0 || f.length() > MAX_GIF_BYTES) {
                        AndroidUtilities.runOnUIThread(() -> fail(LocaleController.getString(R.string.MechagramCardBgTooBig)));
                        return;
                    }
                    path = sourcePath;
                    mime = "image/gif";
                } else {
                    Bitmap bitmap = ImageLoader.loadBitmap(sourcePath, null, MAX_SIDE, MAX_SIDE, true);
                    if (bitmap == null) {
                        AndroidUtilities.runOnUIThread(() -> fail(null));
                        return;
                    }
                    File out = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE),
                            "wallet_card_bg_" + System.currentTimeMillis() + ".jpg");
                    try (FileOutputStream stream = new FileOutputStream(out)) {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream);
                    }
                    bitmap.recycle();
                    path = out.getAbsolutePath();
                    mime = "image/jpeg";
                }
            } catch (Throwable e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> fail(null));
                return;
            }
            final String uploadPath = path, mimeType = mime;
            AndroidUtilities.runOnUIThread(() -> FileLoader.getInstance(account).uploadFile(uploadPath,
                    inputFile -> AndroidUtilities.runOnUIThread(() -> uploaded(account, inputFile, mimeType, gif))));
        });
    }

    private static void uploaded(int account, TLRPC.InputFile file, String mime, boolean gif) {
        if (file == null) {
            fail(null);
            return;
        }
        TLRPC.TL_inputMediaUploadedDocument media = new TLRPC.TL_inputMediaUploadedDocument();
        media.file = file;
        media.mime_type = mime;
        media.force_file = true;
        TLRPC.TL_documentAttributeFilename name = new TLRPC.TL_documentAttributeFilename();
        name.file_name = gif ? "card.gif" : "card.jpg";
        media.attributes.add(name);
        if (gif) {
            media.attributes.add(new TLRPC.TL_documentAttributeAnimated());
        }
        TLRPC.TL_messages_uploadMedia req = new TLRPC.TL_messages_uploadMedia();
        req.peer = new TLRPC.TL_inputPeerSelf();
        req.media = media;
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.TL_messageMediaDocument) || ((TLRPC.TL_messageMediaDocument) response).document == null) {
                fail(error != null ? error.text : null);
                return;
            }
            setBackground(account, ((TLRPC.TL_messageMediaDocument) response).document.id);
        }));
    }

    private static void setBackground(int account, long documentId) {
        final long selfId = UserConfig.getInstance(account).getClientUserId();
        final TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(selfId);
        TL_wallet.setCardStickers req = new TL_wallet.setCardStickers();
        // Keep the stickers already on the card where they are.
        if (full != null && full.wallet_card != null && full.wallet_card.stickers != null) {
            for (TL_wallet.cardSticker cs : full.wallet_card.stickers) {
                if (cs == null || cs.nft == null || cs.coordinates == null || cs.nft.address == null) continue;
                TL_wallet.inputWalletCardSticker input = new TL_wallet.inputWalletCardSticker();
                input.nft_address = cs.nft.address;
                input.coordinates = cs.coordinates;
                req.stickers.add(input);
            }
        }
        req.bg_nft_address = PREFIX + documentId;
        ConnectionsManager.getInstance(account).sendRequestTyped(req, AndroidUtilities::runOnUIThread, (card, error) -> {
            if (card == null) {
                fail(error != null ? error.text : null);
                return;
            }
            TLRPC.UserFull userFull = MessagesController.getInstance(account).getUserFull(selfId);
            if (userFull != null) {
                userFull.wallet_card = card;
                MessagesStorage.getInstance(account).updateUserInfo(userFull, false);
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.userInfoDidLoad, selfId, userFull);
            }
            BulletinFactory.global().createSimpleBulletin(R.raw.contact_check,
                    LocaleController.getString(R.string.MechagramCardBgDone)).show();
        });
    }

    private static void fail(String reason) {
        String text = LocaleController.getString(R.string.MechagramCardBgFailed);
        if (!TextUtils.isEmpty(reason)) text += "\n" + reason;
        BulletinFactory.global().createErrorBulletin(text).show();
    }
}
