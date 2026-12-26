package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MechagramNews;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.URLSpanReplacement;
import org.telegram.ui.Components.URLSpanUserMention;

import java.util.ArrayList;

/** The News tab: posts of public channels ("For you") and of the channels the user added. */
public class MechagramNewsActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate {

    private static final int HEADER = 104;

    private final MechagramNews.Feed[] feeds = new MechagramNews.Feed[2];
    private final TextView[] tabs = new TextView[2];
    private final int[] positions = new int[2], offsets = new int[2];
    private int selected;

    private RecyclerListView listView;
    private LinearLayoutManager layoutManager;
    private Adapter adapter;

    @Override
    public ActionBar createActionBar(Context context) {
        return null;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        return true;
    }

    @Override
    public boolean isLightStatusBar() {
        return androidx.core.graphics.ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundGray)) > 0.7f;
    }

    private MechagramNews.Feed feed() {
        return feeds[selected];
    }

    @Override
    public View createView(Context context) {
        for (int i = 0; i < 2; i++) {
            if (feeds[i] == null) {
                final int index = i;
                feeds[i] = new MechagramNews.Feed(currentAccount, i == 0, () -> {
                    if (index == selected && adapter != null) {
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        }
        final int page = Theme.getColor(Theme.key_windowBackgroundGray);
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(page);
        fragmentView = root;

        listView = new RecyclerListView(context);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context));
        listView.setAdapter(adapter = new Adapter());
        listView.setItemAnimator(null);
        listView.setClipToPadding(false);
        listView.setVerticalScrollBarEnabled(false);
        listView.setPadding(0, AndroidUtilities.statusBarHeight + dp(HEADER), 0, AndroidUtilities.navigationBarHeight + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS + 8));
        listView.setSelectorDrawableColor(0);
        listView.setOnItemClickListener((view, position) -> {
            if (view instanceof PostView) {
                open(((PostView) view).post);
            } else if (feed().error != null) {
                feed().refresh();
            }
        });
        listView.setOnItemLongClickListener((view, position) -> {
            if (view instanceof PostView) {
                showMenu((PostView) view);
                return true;
            }
            return false;
        });
        listView.setOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0 && layoutManager.findLastVisibleItemPosition() >= feed().posts.size() - 4) {
                    AndroidUtilities.runOnUIThread(() -> feed().loadMore());
                }
            }
        });
        root.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        FrameLayout header = new FrameLayout(context);
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{page, page, Theme.multAlpha(page, 0.94f), Theme.multAlpha(page, 0f)}));
        header.setPadding(0, AndroidUtilities.statusBarHeight, 0, 0);
        TextView title = MechagramUi.text(context, 20, Theme.key_windowBackgroundWhiteBlackText, true);
        title.setText("Новости");
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 50, Gravity.LEFT | Gravity.TOP, 20, 0, 0, 0));
        ImageView refresh = new ImageView(context);
        refresh.setImageResource(R.drawable.msg_retry);
        refresh.setScaleType(ImageView.ScaleType.CENTER);
        refresh.setContentDescription("Обновить");
        refresh.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), PorterDuff.Mode.SRC_IN));
        refresh.setBackground(Theme.createSelectorDrawable(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), 0.1f), 1));
        refresh.setOnClickListener(v -> {
            listView.scrollToPosition(0);
            feed().refresh();
        });
        header.addView(refresh, LayoutHelper.createFrame(48, 48, Gravity.RIGHT | Gravity.TOP, 0, 1, 8, 0));

        LinearLayout pills = new LinearLayout(context);
        for (int i = 0; i < 2; i++) {
            final int index = i;
            tabs[i] = MechagramUi.text(context, 14, Theme.key_windowBackgroundWhiteBlackText, true);
            tabs[i].setText(i == 0 ? "Для вас" : "Мои каналы");
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setPadding(dp(16), 0, dp(16), 0);
            tabs[i].setOnClickListener(v -> select(index));
            pills.addView(tabs[i], LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 34, 0, 0, 8, 0));
        }
        header.addView(pills, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 34, Gravity.LEFT | Gravity.TOP, 16, 52, 0, 0));
        root.addView(header, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.statusBarHeight + dp(HEADER)));
        updateTabs();
        if (feed().posts.isEmpty() && !feed().loading) {
            feed().refresh();
        }
        return fragmentView;
    }

    private void updateTabs() {
        for (int i = 0; i < 2; i++) {
            final boolean on = i == selected;
            tabs[i].setTextColor(Theme.getColor(on ? Theme.key_featuredStickers_buttonText : Theme.key_windowBackgroundWhiteBlackText));
            tabs[i].setBackground(Theme.createRoundRectDrawable(dp(17), Theme.getColor(on ? Theme.key_featuredStickers_addButton : Theme.key_windowBackgroundWhite)));
        }
    }

    private void select(int index) {
        if (index == selected) {
            onParentScrollToTop();
            return;
        }
        positions[selected] = Math.max(0, layoutManager.findFirstVisibleItemPosition());
        final View first = layoutManager.findViewByPosition(positions[selected]);
        offsets[selected] = first == null ? 0 : first.getTop() - listView.getPaddingTop();
        selected = index;
        updateTabs();
        adapter.notifyDataSetChanged();
        layoutManager.scrollToPositionWithOffset(positions[index], offsets[index]);
        // The channels may have changed since.
        if (!feed().loading && (feed().posts.isEmpty() || index == 1 && positions[index] == 0)) {
            feed().refresh();
        }
    }

    @Override
    public void onParentScrollToTop() {
        if (listView == null) {
            return;
        }
        if (!listView.canScrollVertically(-1)) {
            feed().refresh();
        } else if (layoutManager.findFirstVisibleItemPosition() > 8) {
            listView.scrollToPosition(0);
        } else {
            listView.smoothScrollToPosition(0);
        }
    }

    private void open(MechagramNews.Post post) {
        if (getMessagesController().getChat(post.channelId) == null) {
            return;
        }
        Bundle args = new Bundle();
        args.putLong("chat_id", post.channelId);
        args.putInt("message_id", post.messages.get(0).getId());
        presentFragment(new ChatActivity(args));
    }

    private void showMenu(PostView view) {
        final MechagramNews.Post post = view.post;
        ItemOptions options = ItemOptions.makeOptions(this, view);
        options.add(R.drawable.msg_openprofile, "Открыть в канале", () -> open(post));
        final TLRPC.Chat chat = getMessagesController().getChat(post.channelId);
        if (chat != null && !chat.noforwards && !post.main().messageOwner.noforwards) {
            options.add(R.drawable.msg_share, "Переслать", () -> {
                if (getParentActivity() != null) {
                    showDialog(new ShareAlert(getParentActivity(), new ArrayList<>(post.messages), null, false, null, false));
                }
            });
        }
        options.add(post.added ? R.drawable.msg_remove : R.drawable.msg_add, post.added ? "Убрать канал из новостей" : "Добавить канал в новости",
            () -> changeChannel(this, post.channelId, !post.added, added -> {
                for (MechagramNews.Feed feed : feeds) {
                    for (MechagramNews.Post other : feed.posts) {
                        if (other.channelId == post.channelId) {
                            other.added = added;
                        }
                    }
                }
                if (selected == 1) {
                    feed().refresh();
                }
            }));
        if (selected == 0) {
            options.add(R.drawable.msg_cancel, "Не интересно", true, () -> {
                MechagramNews.hide(currentAccount, post);
                feed().posts.remove(post);
                adapter.notifyDataSetChanged();
            });
        }
        options.show();
    }

    private static void changeChannel(BaseFragment fragment, long channelId, boolean on, Utilities.Callback<Boolean> done) {
        MechagramNews.channel(fragment.getCurrentAccount(), channelId, on, (added, error) -> {
            MechagramUi.toast(fragment, error != null ? error : added ? "Канал добавлен в новости." : "Канал убран из новостей.");
            if (error == null && done != null) {
                done.run(added);
            }
        });
    }

    /** The item of a channel's menu: asks what the channel is now, then offers to change it. */
    public static void showChannel(BaseFragment fragment, long channelId) {
        MechagramNews.channel(fragment.getCurrentAccount(), channelId, null, (added, error) -> {
            if (fragment.getParentActivity() == null) {
                return;
            }
            if (error != null) {
                MechagramUi.toast(fragment, error);
                return;
            }
            AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
            builder.setTitle("Новости");
            builder.setMessage(added ? "Убрать этот канал из вкладки «Новости»?" : "Показывать посты этого канала во вкладке «Новости»?");
            builder.setPositiveButton(added ? "Убрать" : "Добавить", (d, w) -> changeChannel(fragment, channelId, !added, null));
            builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
            fragment.showDialog(builder.create());
        });
    }

    private void openLink(ClickableSpan span) {
        if (span instanceof URLSpanUserMention) {
            final Long id = Utilities.parseLong(((URLSpanUserMention) span).getURL());
            if (id != 0 && getMessagesController().getUser(id) != null) {
                presentFragment(ProfileActivity.of(id));
            }
        } else if (span instanceof URLSpan) {
            final String url = ((URLSpan) span).getURL();
            if (TextUtils.isEmpty(url) || url.startsWith("#") || url.startsWith("$") || url.startsWith("/")) {
                return;
            }
            if (url.startsWith("@")) {
                getMessagesController().openByUserName(url.substring(1), this, 1);
            } else if (span instanceof URLSpanReplacement) {
                AlertsCreator.showOpenUrlAlert(this, url, true, true);
            } else {
                Browser.openUrl(getParentActivity(), url);
            }
        }
    }

    // ---------------------------------------------------------------- list

    private class Adapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemCount() {
            return feed().posts.size() + 1;
        }

        @Override
        public int getItemViewType(int position) {
            return position < feed().posts.size() ? 0 : 1;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view;
            if (viewType == 0) {
                view = new PostView(parent.getContext());
            } else {
                TextView text = MechagramUi.text(parent.getContext(), 15, Theme.key_windowBackgroundWhiteGrayText, false);
                text.setGravity(Gravity.CENTER);
                text.setPadding(dp(40), dp(24), dp(40), dp(24));
                view = text;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            final MechagramNews.Feed feed = feed();
            if (holder.getItemViewType() == 0) {
                ((PostView) holder.itemView).setPost(feed.posts.get(position));
                return;
            }
            final TextView text = (TextView) holder.itemView;
            final boolean empty = feed.posts.isEmpty();
            text.setText(feed.error != null ? feed.error + " Нажмите, чтобы повторить."
                : !feed.end ? "Загрузка…"
                : !empty ? "Это все новости."
                : selected == 0 ? "Пока ничего нового."
                : "Здесь будут посты каналов, которые вы добавите.\n\nОткройте профиль канала, нажмите на три точки и выберите «В новости».");
            text.setMinHeight(empty ? dp(260) : 0);
        }
    }

    /** A post as a card: the channel, the pictures, the text, reactions and views. */
    private class PostView extends FrameLayout {
        private MechagramNews.Post post;
        private final BackupImageView avatar;
        private final AvatarDrawable avatarDrawable = new AvatarDrawable();
        private final TextView name, time, reactions, views;
        private final LinkSpanDrawable.LinksTextView text;
        private final MediaView media;

        PostView(Context context) {
            super(context);
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Theme.createRoundRectDrawable(dp(22), Theme.getColor(Theme.key_windowBackgroundWhite)));
            card.setClipToOutline(true);
            addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 12, 10));

            LinearLayout top = new LinearLayout(context);
            top.setGravity(Gravity.CENTER_VERTICAL);
            avatar = new BackupImageView(context);
            avatar.setRoundRadius(dp(19));
            top.addView(avatar, LayoutHelper.createLinear(38, 38, 0, 0, 11, 0));
            LinearLayout names = new LinearLayout(context);
            names.setOrientation(LinearLayout.VERTICAL);
            name = MechagramUi.text(context, 15, Theme.key_windowBackgroundWhiteBlackText, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(name);
            time = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
            names.addView(time);
            top.addView(names, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            card.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 12, 14, 10));

            media = new MediaView(context);
            card.addView(media, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

            text = new LinkSpanDrawable.LinksTextView(context);
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            text.setLinkTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteLinkText));
            text.setLineSpacing(dp(2), 1f);
            text.setMaxLines(14);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setOnLinkPressListener(MechagramNewsActivity.this::openLink);
            card.addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 10));

            LinearLayout bottom = new LinearLayout(context);
            bottom.setGravity(Gravity.CENTER_VERTICAL);
            reactions = MechagramUi.text(context, 14, Theme.key_windowBackgroundWhiteGrayText, false);
            reactions.setSingleLine(true);
            bottom.addView(reactions, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            views = MechagramUi.text(context, 13, Theme.key_windowBackgroundWhiteGrayText, false);
            bottom.addView(views);
            card.addView(bottom, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 12));
        }

        void setPost(MechagramNews.Post post) {
            this.post = post;
            final MessageObject main = post.main();
            final TLRPC.Message message = main.messageOwner;
            final TLRPC.Chat chat = getMessagesController().getChat(post.channelId);
            avatarDrawable.setInfo(currentAccount, chat);
            avatar.setForUserOrChat(chat, avatarDrawable);
            name.setText(chat == null ? "Канал" : Emoji.replaceEmoji(chat.title, name.getPaint().getFontMetricsInt(), false));
            time.setText(LocaleController.formatDateTime(message.date, true));

            media.set(post.messages);
            final CharSequence body = body(main);
            text.setText(body);
            text.setVisibility(TextUtils.isEmpty(body) ? View.GONE : View.VISIBLE);

            SpannableStringBuilder counts = new SpannableStringBuilder();
            TLRPC.TL_messageReactions all = null;
            for (int i = 0; i < post.messages.size() && all == null; i++) {
                all = post.messages.get(i).messageOwner.reactions;
            }
            if (all != null) {
                int shown = 0;
                for (int i = 0; i < all.results.size() && shown < 4; i++) {
                    final TLRPC.ReactionCount count = all.results.get(i);
                    if (count.reaction instanceof TLRPC.TL_reactionEmoji) {
                        counts.append(((TLRPC.TL_reactionEmoji) count.reaction).emoticon).append(" ").append(LocaleController.formatShortNumber(count.count, null)).append("   ");
                        shown++;
                    }
                }
            }
            reactions.setText(Emoji.replaceEmoji(counts, reactions.getPaint().getFontMetricsInt(), false));
            int seen = 0;
            for (int i = 0; i < post.messages.size(); i++) {
                seen = Math.max(seen, post.messages.get(i).messageOwner.views);
            }
            views.setText(seen > 0 ? "Просмотры: " + LocaleController.formatShortNumber(seen, null) : "");
        }

        private CharSequence body(MessageObject object) {
            final TLRPC.Message message = object.messageOwner;
            SpannableStringBuilder result = new SpannableStringBuilder();
            if (!TextUtils.isEmpty(message.message)) {
                SpannableStringBuilder source = new SpannableStringBuilder(message.message);
                MessageObject.addEntitiesToText(source, message.entities, false, true, false, false);
                CharSequence line = Emoji.replaceEmoji(source, text.getPaint().getFontMetricsInt(), false);
                line = MessageObject.replaceAnimatedEmoji(line, message.entities, text.getPaint().getFontMetricsInt());
                result.append(line);
            }
            String extra = null;
            if (message.media instanceof TLRPC.TL_messageMediaPoll) {
                extra = "Опрос: " + ((TLRPC.TL_messageMediaPoll) message.media).poll.question.text;
            } else if (object.isMusic()) {
                extra = "Музыка: " + object.getMusicTitle();
            } else if (object.isVoice()) {
                extra = "Голосовое сообщение";
            } else if (object.getDocument() != null && !object.isVideo() && !object.isGif() && !object.isRoundVideo() && !object.isAnyKindOfSticker()) {
                extra = "Файл: " + object.getDocumentName();
            } else if (result.length() == 0 && !media.hasContent()) {
                extra = object.messageText == null ? "" : object.messageText.toString();
            }
            if (!TextUtils.isEmpty(extra)) {
                if (result.length() > 0) {
                    result.append("\n\n");
                }
                result.append(extra);
            }
            return result;
        }
    }

    /** The pictures of a post: one in its own proportions, an album as a grid. */
    private static class MediaView extends ViewGroup {
        private final BackupImageView[] images = new BackupImageView[4];
        private final ArrayList<MessageObject> objects = new ArrayList<>();
        private int total;
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path play = new android.graphics.Path();

        MediaView(Context context) {
            super(context);
            for (int i = 0; i < images.length; i++) {
                images[i] = new BackupImageView(context);
                addView(images[i]);
            }
            shade.setColor(0x73000000);
            white.setColor(0xFFFFFFFF);
            white.setTypeface(AndroidUtilities.bold());
            white.setTextAlign(Paint.Align.CENTER);
        }

        boolean hasContent() {
            return !objects.isEmpty();
        }

        void set(ArrayList<MessageObject> messages) {
            objects.clear();
            total = 0;
            for (int i = 0; i < messages.size(); i++) {
                final MessageObject object = messages.get(i);
                final boolean picture = object.isAnyKindOfSticker() || object.photoThumbs != null && !object.photoThumbs.isEmpty() && !object.isMusic();
                if (picture) {
                    total++;
                    if (objects.size() < images.length) {
                        objects.add(object);
                    }
                }
            }
            // Three pictures would leave a hole in the grid.
            if (objects.size() == 3) {
                objects.remove(2);
            }
            for (int i = 0; i < images.length; i++) {
                final BackupImageView image = images[i];
                if (i >= objects.size()) {
                    image.setImageDrawable(null);
                    image.setVisibility(View.GONE);
                    continue;
                }
                final MessageObject object = objects.get(i);
                image.setVisibility(View.VISIBLE);
                if (object.isAnyKindOfSticker()) {
                    image.getImageReceiver().setAspectFit(true);
                    image.setImage(ImageLocation.getForDocument(object.getDocument()), "180_180", (android.graphics.drawable.Drawable) null, object);
                    continue;
                }
                image.getImageReceiver().setAspectFit(false);
                final TLRPC.PhotoSize small = FileLoader.getClosestPhotoSizeWithSize(object.photoThumbs, 40);
                TLRPC.PhotoSize big = FileLoader.getClosestPhotoSizeWithSize(object.photoThumbs, AndroidUtilities.getPhotoSize());
                if (big == small || object.hasMediaSpoilers()) {
                    big = null;
                }
                final ImageLocation blurred = ImageLocation.getForObject(small, object.photoThumbsObject);
                if (big == null) {
                    image.setImage(blurred, object.hasMediaSpoilers() ? "40_40_b" : null, (android.graphics.drawable.Drawable) null, object);
                } else {
                    image.setImage(null, null, ImageLocation.getForObject(big, object.photoThumbsObject), objects.size() == 1 ? null : "400_400", blurred, "40_40_b", null, object);
                }
            }
            setVisibility(objects.isEmpty() ? View.GONE : View.VISIBLE);
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            final int count = objects.size();
            int height = 0;
            if (count == 1) {
                if (objects.get(0).isAnyKindOfSticker()) {
                    height = dp(180);
                } else {
                    final TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(objects.get(0).photoThumbs, AndroidUtilities.getPhotoSize());
                    final float ratio = size == null || size.w <= 0 || size.h <= 0 ? 0.75f : size.h / (float) size.w;
                    height = (int) (width * Math.max(0.4f, Math.min(1.25f, ratio)));
                }
                images[0].measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            } else if (count > 1) {
                final int cell = (width - dp(2)) / 2;
                for (int i = 0; i < count; i++) {
                    images[i].measure(MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY));
                }
                height = count > 2 ? cell * 2 + dp(2) : cell;
            }
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i = 0; i < objects.size(); i++) {
                final int w = images[i].getMeasuredWidth(), h = images[i].getMeasuredHeight();
                final int x = i % 2 * (w + dp(2)), y = i / 2 * (h + dp(2));
                images[i].layout(x, y, x + w, y + h);
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            for (int i = 0; i < objects.size(); i++) {
                final float x = (images[i].getLeft() + images[i].getRight()) / 2f, y = (images[i].getTop() + images[i].getBottom()) / 2f;
                if (i == objects.size() - 1 && total > objects.size()) {
                    canvas.drawRect(images[i].getLeft(), images[i].getTop(), images[i].getRight(), images[i].getBottom(), shade);
                    white.setTextSize(dp(24));
                    canvas.drawText("+" + (total - objects.size()), x, y + dp(8), white);
                } else if (objects.get(i).isVideo() || objects.get(i).isRoundVideo() || objects.get(i).isGif()) {
                    canvas.drawCircle(x, y, dp(26), shade);
                    play.rewind();
                    play.moveTo(x - dp(7), y - dp(11));
                    play.lineTo(x - dp(7), y + dp(11));
                    play.lineTo(x + dp(12), y);
                    play.close();
                    canvas.drawPath(play, white);
                }
            }
        }
    }
}
