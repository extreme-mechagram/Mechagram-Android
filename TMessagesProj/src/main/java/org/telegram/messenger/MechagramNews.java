package org.telegram.messenger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * The News tab's feeds and the switches of Chat Settings > Mechagram.
 * The Mechagram service gives the list of posts; the posts themselves are loaded from the messenger as usual.
 */
public final class MechagramNews {

    private static final int PAGE = 12;

    // ---------------------------------------------------------------- switches

    private static Boolean newProfile;

    /** The profile as in the iOS app: round buttons, gifts circling around the avatar. */
    public static boolean newProfile() {
        if (newProfile == null) {
            newProfile = MessagesController.getGlobalMainSettings().getBoolean("mechagram_new_profile", false);
        }
        return newProfile;
    }

    public static void setNewProfile(boolean value) {
        newProfile = value;
        MessagesController.getGlobalMainSettings().edit().putBoolean("mechagram_new_profile", value).apply();
    }

    /** Whether News are open to this account at all. */
    public static boolean allowed(int account) {
        return MessagesController.getInstance(account).mechagramNewsAllowed;
    }

    public static boolean switchedOn() {
        return MessagesController.getGlobalMainSettings().getBoolean("mechagram_news", true);
    }

    public static void setSwitchedOn(boolean value) {
        MessagesController.getGlobalMainSettings().edit().putBoolean("mechagram_news", value).apply();
    }

    public static boolean shown(int account) {
        return allowed(account) && switchedOn();
    }

    // ---------------------------------------------------------------- channels

    public interface Answer {
        /** On the UI thread; the error is null if it worked. */
        void run(boolean added, String error);
    }

    /** Asks whether the channel is in the added ones, or changes that. */
    public static void channel(int account, long channelId, Boolean on, Answer answer) {
        JSONObject object = new JSONObject();
        try {
            object.put("channel", channelId);
            if (on != null) {
                object.put("on", on.booleanValue());
            }
        } catch (Exception ignore) {
        }
        MechagramService.signedPost(account, "api/plus/news/channel", "application/json", object.toString().getBytes(), (body, code) -> {
            if (code == 200) {
                answer.run(MechagramService.json(body).optBoolean("added"), null);
            } else {
                answer.run(false, code == 0 ? "Нет связи. Попробуйте ещё раз." : MechagramService.message(body, "Не получилось. Попробуйте ещё раз."));
            }
        });
    }

    /** The post is not offered in "For you" any more. */
    public static void hide(int account, Post post) {
        JSONObject object = new JSONObject();
        try {
            object.put("channel", post.channelId);
            object.put("hide", post.ids.get(0));
        } catch (Exception ignore) {
        }
        MechagramService.signedPost(account, "api/plus/news/channel", "application/json", object.toString().getBytes(), (body, code) -> {
        });
    }

    // ---------------------------------------------------------------- feed

    /** A post: one message or an album. */
    public static class Post {
        public int date;
        public long channelId;
        public final ArrayList<Integer> ids = new ArrayList<>();
        public final ArrayList<MessageObject> messages = new ArrayList<>();
        public boolean added;

        /** The message with the text: an album keeps it in any of its messages. */
        public MessageObject main() {
            for (int i = 0; i < messages.size(); i++) {
                if (!android.text.TextUtils.isEmpty(messages.get(i).messageOwner.message)) {
                    return messages.get(i);
                }
            }
            return messages.get(0);
        }
    }

    public static class Feed {
        public final ArrayList<Post> posts = new ArrayList<>();
        public boolean loading;
        public boolean end;
        public String error;

        private final int account;
        private final boolean forYou;
        private final Runnable changed;
        private final ArrayList<Post> waiting = new ArrayList<>();
        private final HashMap<Long, Long> hashes = new HashMap<>();
        private String before;
        private boolean more;
        // Answers to the requests of an earlier refresh are dropped.
        private int generation;

        public Feed(int account, boolean forYou, Runnable changed) {
            this.account = account;
            this.forYou = forYou;
            this.changed = changed;
        }

        /** Starts from the top; the posts shown now stay until the new ones come. */
        public void refresh() {
            generation++;
            loading = false;
            end = false;
            before = null;
            waiting.clear();
            list(true);
        }

        public void loadMore() {
            if (loading || end || error != null) {
                return;
            }
            if (waiting.isEmpty()) {
                list(posts.isEmpty());
            } else {
                messages(false);
            }
        }

        private void fail(String text) {
            loading = false;
            error = text;
            changed.run();
        }

        private void list(boolean clear) {
            final int current = generation;
            loading = true;
            error = null;
            changed.run();
            String path = "api/plus/news?kind=" + (forYou ? "foryou" : "added") + (before != null ? "&before=" + before : "");
            MechagramService.signedGet(account, path, (body, code) -> {
                if (current != generation) {
                    return;
                }
                if (code != 200) {
                    fail(code == 0 ? "Нет связи." : MechagramService.message(body, "Не удалось загрузить новости."));
                    return;
                }
                JSONObject object = MechagramService.json(body);
                JSONArray items = object.optJSONArray("posts");
                JSONObject channels = object.optJSONObject("channels");
                more = object.optBoolean("more");
                for (int i = 0; items != null && i < items.length(); i++) {
                    JSONArray item = items.optJSONArray(i);
                    JSONArray ids = item == null ? null : item.optJSONArray(2);
                    if (ids == null || ids.length() == 0) {
                        continue;
                    }
                    Post post = new Post();
                    post.date = item.optInt(0);
                    post.channelId = item.optLong(1);
                    int smallest = Integer.MAX_VALUE;
                    for (int j = 0; j < ids.length(); j++) {
                        post.ids.add(ids.optInt(j));
                        smallest = Math.min(smallest, ids.optInt(j));
                    }
                    JSONObject channel = channels == null ? null : channels.optJSONObject(String.valueOf(post.channelId));
                    if (channel != null) {
                        post.added = channel.optBoolean("added");
                        hashes.put(post.channelId, Utilities.parseLong(channel.optString("hash")));
                    }
                    // The next page starts below the whole album.
                    before = post.date + "," + post.channelId + "," + smallest;
                    waiting.add(post);
                }
                messages(clear);
            });
        }

        private void messages(boolean clear) {
            final int current = generation;
            final ArrayList<Post> page = new ArrayList<>();
            final HashMap<Long, ArrayList<Integer>> byChannel = new HashMap<>();
            while (!waiting.isEmpty() && page.size() < PAGE) {
                Post post = waiting.remove(0);
                page.add(post);
                ArrayList<Integer> ids = byChannel.get(post.channelId);
                if (ids == null) {
                    byChannel.put(post.channelId, ids = new ArrayList<>());
                }
                ids.addAll(post.ids);
            }
            if (page.isEmpty()) {
                finish(page, clear);
                return;
            }
            loading = true;
            error = null;
            changed.run();
            final MessagesController controller = MessagesController.getInstance(account);
            final int[] left = {byChannel.size()};
            final int[] failed = {0};
            final HashMap<Long, HashMap<Integer, MessageObject>> found = new HashMap<>();
            for (Long channelId : byChannel.keySet()) {
                TLRPC.TL_channels_getMessages req = new TLRPC.TL_channels_getMessages();
                final Long hash = hashes.get(channelId);
                if (hash != null && hash != 0) {
                    TLRPC.TL_inputChannel input = new TLRPC.TL_inputChannel();
                    input.channel_id = channelId;
                    input.access_hash = hash;
                    req.channel = input;
                } else {
                    req.channel = controller.getInputChannel(channelId);
                }
                req.id = byChannel.get(channelId);
                ConnectionsManager.getInstance(account).sendRequest(req, (response, err) -> AndroidUtilities.runOnUIThread(() -> {
                    if (current != generation) {
                        return;
                    }
                    if (response instanceof TLRPC.messages_Messages) {
                        final TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
                        controller.putUsers(res.users, false);
                        controller.putChats(res.chats, false);
                        final HashMap<Integer, MessageObject> objects = new HashMap<>();
                        for (int i = 0; i < res.messages.size(); i++) {
                            TLRPC.Message message = res.messages.get(i);
                            if (message instanceof TLRPC.TL_message) {
                                objects.put(message.id, new MessageObject(account, message, false, true));
                            }
                        }
                        found.put(channelId, objects);
                    } else {
                        failed[0]++;
                    }
                    if (--left[0] > 0) {
                        return;
                    }
                    if (failed[0] == byChannel.size()) {
                        waiting.addAll(0, page);
                        fail("Не удалось загрузить новости.");
                        return;
                    }
                    final ArrayList<Post> ready = new ArrayList<>();
                    for (int i = 0; i < page.size(); i++) {
                        final Post post = page.get(i);
                        final HashMap<Integer, MessageObject> objects = found.get(post.channelId);
                        for (int j = 0; objects != null && j < post.ids.size(); j++) {
                            final MessageObject object = objects.get(post.ids.get(j));
                            if (object != null) {
                                post.messages.add(object);
                            }
                        }
                        if (!post.messages.isEmpty()) {
                            ready.add(post);
                        }
                    }
                    finish(ready, clear);
                }));
            }
        }

        private void finish(ArrayList<Post> ready, boolean clear) {
            if (clear) {
                posts.clear();
            }
            posts.addAll(ready);
            loading = false;
            end = waiting.isEmpty() && !more;
            changed.run();
            if (ready.isEmpty() && !end) {
                loadMore();
            }
        }
    }

    private MechagramNews() {
    }
}
