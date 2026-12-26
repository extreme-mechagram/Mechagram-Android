package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.ui.Stars.StarsController.findAttribute;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MechagramNews;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.ButtonBounce;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.ProfileActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public class ProfileGiftsView extends View implements NotificationCenter.NotificationCenterDelegate {

    private final int currentAccount;
    private final long dialogId;
    private final View avatarContainer;
    private final ProfileActivity.AvatarImageView avatarImage;
    private final Theme.ResourcesProvider resourcesProvider;

    private boolean active = true;
    public void setActive(boolean f) {
        this.active = f;
    }

    public ProfileGiftsView(Context context, int currentAccount, long dialogId, @NonNull View avatarContainer, ProfileActivity.AvatarImageView avatarImage, Theme.ResourcesProvider resourcesProvider) {
        super(context);

        this.currentAccount = currentAccount;
        this.dialogId = dialogId;

        this.avatarContainer = avatarContainer;
        this.avatarImage = avatarImage;

        this.resourcesProvider = resourcesProvider;
    }

    public float expandProgress, collapseProgress;
    public boolean isOpening;

    public void setExpandProgress(float progress) {
        if (this.expandProgress != progress) {
            this.expandProgress = progress;
            invalidate();
        }
    }

    public void setCollapseProgress(float progress, boolean isOpening) {
        this.isOpening = isOpening;
        float newProgress = Utilities.clamp01((progress - 0.3f) / 0.7f);
        if (this.collapseProgress != newProgress) {
            this.collapseProgress = newProgress;
            invalidate();
        }
    }

    private float actionBarProgress;

    public void setActionBarActionMode(float progress) {
//        if (Theme.isCurrentThemeDark()) {
//            return;
//        }
        actionBarProgress = progress;
        invalidate();
    }


    private float left, right, cy;
    private float expandY, maxExpandY;
    private final AnimatedFloat rightAnimated = new AnimatedFloat(this, 0, 350, CubicBezierInterpolator.EASE_OUT_QUINT);

    public void setBounds(float left, float right, float cy, boolean animated, int maxExpandY) {
        boolean changed = Math.abs(left - this.left) > 0.1f || Math.abs(right - this.right) > 0.1f || Math.abs(cy - this.cy) > 0.1f;
        this.left = left;
        this.right = right;
        if (!animated) {
            this.rightAnimated.set(this.right, true);
        }
        this.cy = cy;
        this.maxExpandY = maxExpandY + cy;
        if (changed) {
            invalidate();
        }
    }

    public void setExpandCoords(float y) {
        this.expandY = y;
        invalidate();
    }

    private float progressToInsets = 1f;

    public void setProgressToStoriesInsets(float progressToInsets) {
        if (this.progressToInsets == progressToInsets) {
            return;
        }
        this.progressToInsets = progressToInsets;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        NotificationCenter.getInstance(currentAccount).addWeakObserver(this, NotificationCenter.starUserGiftsLoaded);

        for (Gift gift : gifts) {
            gift.emojiDrawable.addView(this);
        }

        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starUserGiftsLoaded);
        if (dragGift != null) {
            endDrag();
        }

        for (Gift gift : gifts) {
            gift.emojiDrawable.removeView(this);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starUserGiftsLoaded) {
            if ((long) args[0] == dialogId) {
                update();
            }
        }
    }

    public final class Gift {

        public final long id;
        public final TLRPC.Document document;
        public final long documentId;
        public final int color;
        public final String slug;
        private StarsReactionsSheet.Particles particles;

        public int position = -1;

        public Gift(TL_stars.TL_starGiftUnique gift) {
            id = gift.id;
            document = gift.getDocument();
            documentId = document == null ? 0 : document.id;
            final TL_stars.starGiftAttributeBackdrop backdrop = findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
            color = backdrop.center_color | 0xFF000000;
            slug = gift.slug;
            initParticles();
        }

        public Gift(TLRPC.TL_emojiStatusCollectible status) {
            id = status.collectible_id;
            document = null;
            documentId = status.document_id;
            color = status.center_color | 0xFF000000;
            slug = status.slug;
            initParticles();
        }

        private void initParticles() {
            particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 6);
            final float gsz = dp(36);
            particles.bounds.set(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f);
        }

        public boolean equals(Gift b) {
            return b != null && b.id == id;
        }

        public RadialGradient gradient;
        public final Matrix gradientMatrix = new Matrix();
        public Paint gradientPaint;
        public AnimatedEmojiDrawable emojiDrawable;
        public AnimatedFloat animatedFloat;

        public final RectF bounds = new RectF();
        public final ButtonBounce bounce = new ButtonBounce(ProfileGiftsView.this);
        // Where the bubble rests in the header (view coordinates, last frame),
        // and its scale there; a dragged bubble springs back to it.
        float homeX, homeY, homeScale = 1f, homeAlpha = 1f;
        final float bobPhase = (float) (Math.random() * Math.PI * 2);

        public void copy(Gift b) {
            gradient = b.gradient;
            emojiDrawable = b.emojiDrawable;
            gradientPaint = b.gradientPaint;
            animatedFloat = b.animatedFloat;
            particles = b.particles;
            position = b.position;
        }

        public void draw(
                Canvas canvas,
                float cx, float cy,
                float ascale, float rotate,
                float alpha,
                float gradientAlpha
        ) {
            if (alpha <= 0.0f) return;
            final float gsz = dp(45);
            bounds.set(cx - gsz / 2, cy - gsz / 2, cx + gsz / 2, cy + gsz / 2);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(rotate);
            final float scale = ascale * bounce.getScale(0.1f);
            canvas.scale(scale, scale);
            particles.process();
            if (bubbles) {
                // Soap bubble: the gift's colour glow is replaced by the milky bubble.
                drawBubble(canvas, alpha, bobPhase);
                particles.draw(canvas, 0xFFFFFFFF, alpha * 0.8f);
            } else {
                particles.draw(canvas, color, alpha);
                if (gradientPaint != null) {
                    gradientPaint.setAlpha((int) (0xFF * alpha * gradientAlpha));
                    canvas.drawRect(-gsz / 2.0f, -gsz / 2.0f, gsz / 2.0f, gsz / 2.0f, gradientPaint);
                }
            }
            if (emojiDrawable != null) {
                final int sz = dp(bubbles ? 26 : 24);
                emojiDrawable.setBounds(-sz / 2, -sz / 2, sz / 2, sz / 2);
                emojiDrawable.setAlpha((int) (0xFF * alpha));
                emojiDrawable.draw(canvas);
            }
            canvas.restore();
        }
    }

    // The new profile (Chat Settings > New profile): the pinned gifts circle around the avatar.
    private final boolean bubbles = MechagramNews.newProfile();
    private static final float ORBIT_SPEED = 0.35f; // radians a second

    // Mechagram: each pinned gift floats in a glass bubble, and the avatar gets
    // a soft light rim, like the profile header of the current Telegram apps.
    private static final float BUBBLE_RADIUS = 22.5f;
    private final Paint bubbleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleShinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avatarRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avatarGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shineRect = new RectF();
    private boolean bubblePaintsReady;

    private void ensureBubblePaints() {
        if (bubblePaintsReady) return;
        bubblePaintsReady = true;
        final float r = dp(BUBBLE_RADIUS);
        // Milky soap bubble: almost clear in the middle, glowing white towards the
        // edge, with a soft halo outside — no hard rim, no dark shadow.
        bubbleFillPaint.setShader(new RadialGradient(0, 0, r,
                new int[]{0x14FFFFFF, 0x1FFFFFFF, 0x52FFFFFF, 0xB8FFFFFF, 0x80FFFFFF},
                new float[]{0f, 0.5f, 0.78f, 0.95f, 1f}, Shader.TileMode.CLAMP));
        bubbleShadowPaint.setShader(new RadialGradient(0, 0, r * 1.22f,
                new int[]{0x00FFFFFF, 0x33FFFFFF, 0x00FFFFFF},
                new float[]{0.74f, 0.83f, 1f}, Shader.TileMode.CLAMP));
        bubbleRimPaint.setShader(new RadialGradient(r * 0.15f, r * 0.35f, r * 0.9f,
                new int[]{0x24000000, 0x00000000}, null, Shader.TileMode.CLAMP));
        bubbleShinePaint.setShader(new RadialGradient(0, 0, dp(9),
                new int[]{0x99FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        avatarRimPaint.setStyle(Paint.Style.STROKE);
        avatarRimPaint.setStrokeWidth(dpf2(2.4f));
        avatarGlowPaint.setStyle(Paint.Style.STROKE);
    }

    private void drawBubble(Canvas canvas, float alpha, float phase) {
        ensureBubblePaints();
        final float r = dp(BUBBLE_RADIUS);
        final int a = (int) (0xFF * alpha);
        // The bubble's skin wobbles slowly, like a real soap bubble.
        final double t = android.os.SystemClock.uptimeMillis() / 1000.0;
        final float wobbleX = 1f + 0.045f * (float) Math.sin(t * 2.3 + phase);
        final float wobbleY = 1f + 0.045f * (float) Math.cos(t * 1.9 + phase * 1.3);
        canvas.save();
        canvas.rotate((float) Math.toDegrees(phase));
        canvas.scale(wobbleX, wobbleY);
        canvas.rotate(-(float) Math.toDegrees(phase));
        bubbleShadowPaint.setAlpha(a);
        canvas.drawCircle(0, 0, r * 1.22f, bubbleShadowPaint);
        bubbleFillPaint.setAlpha(a);
        canvas.drawCircle(0, 0, r, bubbleFillPaint);
        // A faint shade at the lower side gives the bubble volume.
        bubbleRimPaint.setAlpha(a);
        canvas.drawCircle(0, 0, r * 0.92f, bubbleRimPaint);
        // Soft highlight, upper left.
        canvas.save();
        canvas.translate(-r * 0.4f, -r * 0.45f);
        canvas.rotate(-35);
        canvas.scale(1f, 0.55f);
        bubbleShinePaint.setAlpha(a);
        canvas.drawCircle(0, 0, dp(8), bubbleShinePaint);
        canvas.restore();
        canvas.restore();
    }

    private void drawAvatarRim(Canvas canvas, float cx, float cy, float radius, float alpha) {
        if (alpha <= 0f || radius <= 0f) return;
        ensureBubblePaints();
        avatarRimPaint.setShader(new android.graphics.LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius,
                new int[]{0xFFFFFFFF, 0x59FFFFFF, 0xE6FFFFFF}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        avatarRimPaint.setAlpha((int) (0xFF * alpha));
        canvas.drawCircle(cx, cy, radius - dpf2(1.2f), avatarRimPaint);
        avatarGlowPaint.setStrokeWidth(dp(6));
        avatarGlowPaint.setShader(new RadialGradient(cx, cy, radius + dp(6),
                new int[]{0x00FFFFFF, 0x40FFFFFF, 0x00FFFFFF}, new float[]{0.86f, 0.93f, 1f}, Shader.TileMode.CLAMP));
        avatarGlowPaint.setAlpha((int) (0xFF * alpha));
        canvas.drawCircle(cx, cy, radius + dp(2), avatarGlowPaint);
    }

    private StarsController.GiftsList list;

    public final ArrayList<Gift> oldGifts = new ArrayList<>();
    public final ArrayList<Gift> gifts = new ArrayList<>();
    public final HashSet<Long> giftIds = new HashSet<>();
    public int maxCount;

    public void update() {
        if (!MessagesController.getInstance(currentAccount).enableGiftsInProfile) {
            return;
        }

        maxCount = MessagesController.getInstance(currentAccount).stargiftsPinnedToTopLimit;
        oldGifts.clear();
        oldGifts.addAll(gifts);
        gifts.clear();
        giftIds.clear();

        final TLRPC.EmojiStatus emojiStatus;
        if (dialogId >= 0) {
            final TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
            emojiStatus = user == null ? null : user.emoji_status;
        } else {
            final TLRPC.User chat = MessagesController.getInstance(currentAccount).getUser(-dialogId);
            emojiStatus = chat == null ? null : chat.emoji_status;
        }
        if (emojiStatus instanceof TLRPC.TL_emojiStatusCollectible) {
            giftIds.add(((TLRPC.TL_emojiStatusCollectible) emojiStatus).collectible_id);
        }
        list = StarsController.getInstance(currentAccount).getProfileGiftsList(dialogId);
        if (list != null) {
            for (int i = 0; i < list.gifts.size(); i++) {
                final TL_stars.SavedStarGift savedGift = list.gifts.get(i);
                if (!savedGift.unsaved && savedGift.pinned_to_top && savedGift.gift instanceof TL_stars.TL_starGiftUnique) {
                    final Gift gift = new Gift((TL_stars.TL_starGiftUnique) savedGift.gift);
                    if (!giftIds.contains(gift.id)) {
                        gifts.add(gift);
                        giftIds.add(gift.id);
                    }
                }
            }
        }

        boolean changed = false;
        if (gifts.size() != oldGifts.size()) {
            changed = true;
        } else for (int i = 0; i < gifts.size(); i++) {
            if (!gifts.get(i).equals(oldGifts.get(i))) {
                changed = true;
                break;
            }
        }

        for (int i = 0; i < gifts.size(); i++) {
            final Gift g = gifts.get(i);
            Gift oldGift = null;
            for (int j = 0; j < oldGifts.size(); ++j) {
                if (oldGifts.get(j).id == g.id) {
                    oldGift = oldGifts.get(j);
                    break;
                }
            }

            if (oldGift != null) {
                g.copy(oldGift);
            } else {
                g.gradient = new RadialGradient(0, 0, dp(22.5f), new int[]{g.color, Theme.multAlpha(g.color, 0.0f)}, new float[]{0, 1}, Shader.TileMode.CLAMP);
                g.gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.gradientPaint.setShader(g.gradient);
                if (g.document != null) {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.document);
                } else {
                    g.emojiDrawable = AnimatedEmojiDrawable.make(currentAccount, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, g.documentId);
                }
                g.animatedFloat = new AnimatedFloat(this, 0, 320, null);
                g.animatedFloat.force(0.0f);
                if (isAttachedToWindow()) {
                    g.emojiDrawable.addView(this);
                }
            }
        }

        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < maxCount; i++) {
            positions.add(i);
        }

        for (int i = 0; i < oldGifts.size(); i++) {
            final Gift g = oldGifts.get(i);
            Gift newGift = null;
            for (int j = 0; j < gifts.size(); ++j) {
                if (gifts.get(j).id == g.id) {
                    newGift = gifts.get(j);
                    break;
                }
            }
            if (newGift == null) {
                g.emojiDrawable.removeView(this);
                g.emojiDrawable = null;
                g.gradient = null;
            } else {
                positions.remove((Object) g.position);
            }
        }

        if (!positions.isEmpty()) {
            BagRandomizer<Integer> bagRandomizer = new BagRandomizer<>(positions);
            for (int i = 0; i < gifts.size(); ++i) {
                final Gift g = gifts.get(i);
                if (g.position == -1) {
                    g.position = bagRandomizer.next();
                }
            }
        }

        if (changed)
            invalidate();
    }

    private final TimeInterpolator giftCollapseXInterpolator = new DecelerateInterpolator();
    private final TimeInterpolator giftCollapseYInterpolator = new LinearInterpolator();

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (gifts.isEmpty() || expandProgress >= 1.0f || collapseProgress <= 0f) return;

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = (avatarContainer.getWidth()) * avatarContainer.getScaleX();
        final float realH = (avatarContainer.getHeight()) * avatarContainer.getScaleY();

        final float sz = dpf2(96);
        final float ax = Math.min(realX, (getWidth() - sz) / 2f);
        final float ay = Math.max(realY, (maxExpandY - sz) / 2f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);


        canvas.save();
        canvas.clipRect(0, 0, getWidth(), expandY);

        final float acx = ax + aw / 2.0f;
        final float acy = ay + ah / 2.0f;

        final float realCX = realX + realW / 2.0f;
        final float realCY = realY + realH / 2.0f;

        float expandScale = expandY / maxExpandY;
        float closedAlpha = Utilities.clamp01((expandY - (AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight())) / dp(50));

        if (bubbles && dialogId >= 0) {
            drawAvatarRim(canvas, realCX, realCY, Math.min(realW, realH) / 2f,
                    collapseProgress * (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha);
        }

        for (int i = 0; i < gifts.size(); ++i) {
            final Gift gift = gifts.get(i);
            final float enter = gift.animatedFloat.set(1.0f);
            float scale = lerp(0.5f, 1.0f, enter);
            final float alpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * (closedAlpha);

            float gx, gy;
            float delayValue;

            switch (gift.position) {
                case 0: // left
                    gx = acx / 2f - (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 1: // top left
                    gx = acx * 2f / 3f - (dp(6) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0;
                    break;
                case 2: // bottom left
                    gx = acx * 2f / 3f - (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0.9f;
                    break;
                case 3: // right
                    gx = acx * 1.5f + (dp(20) * expandScale);
                    gy = acy - dp(13);
                    delayValue = 1.6f;
                    break;
                case 4: // top right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay - dp(4);
                    delayValue = 0.9f;
                    break;
                default: // bottom right
                    gx = acx * 4f / 3f + (dp(12) * expandScale);
                    gy = ay + ah - dp(16);
                    delayValue = 0;
                    break;
            }

            if (bubbles) {
                final double angle = -Math.PI / 6 + orbit + Math.PI * 2 * i / gifts.size();
                gx = acx + (float) Math.cos(angle) * Math.min(aw / 2f + dp(58), acx - dp(28));
                gy = acy - dp(9) + (float) Math.sin(angle) * (ah / 2f - dp(4)) * Math.min(1f, expandScale);
                // Nearer below the avatar, farther above it.
                scale *= 0.9f + 0.1f * (float) Math.sin(angle);
                delayValue = 0.8f;
            }

            final float collapseProgressWithEnter;
            if (isOpening || enter >= 1f) {
                collapseProgressWithEnter = collapseProgress;
            } else {
                collapseProgressWithEnter = Math.min(enter, collapseProgress);
            }

            final float delayFraction = 0.2f;
            final float maxDelayFraction = 1.6f * delayFraction;
            final float intervalFraction = 1f - maxDelayFraction;

            float delay = delayValue * delayFraction;
            float collapse = collapseProgressWithEnter >= 1f - delay ? 1f
                    : Utilities.clamp01((collapseProgressWithEnter - maxDelayFraction + delay) / intervalFraction);
            if (collapse < 1f) {
                gx = AndroidUtilities.lerp(realCX, gx, giftCollapseXInterpolator.getInterpolation(collapse));
                gy = AndroidUtilities.lerp(realCY, gy, giftCollapseYInterpolator.getInterpolation(collapse));
                scale = AndroidUtilities.lerp(scale / 2f, scale, collapse);
            }
            // Bubbles float gently up and down.
            if (bubbles) {
                gy += (float) Math.sin(bobTime / 1000.0 * 1.6 + gift.bobPhase) * dp(2.5f) * collapse;
            }

            gift.homeX = gx;
            gift.homeY = gy;
            gift.homeScale = scale;
            gift.homeAlpha = alpha;
            if (gift == dragGift) {
                continue; // drawn above everything by the drag overlay
            }
            gift.draw(canvas, gx, gy, scale, 0, alpha, 1f);
        }

        canvas.restore();
        if (bubbles) {
            final long now = android.os.SystemClock.uptimeMillis();
            if (SharedConfig.animationsEnabled()) {
                orbit = (orbit + Math.min(50, now - bobTime) / 1000.0 * ORBIT_SPEED) % (Math.PI * 2);
            }
            bobTime = now;
            invalidate();
        }
    }

    public Gift getGiftUnder(float x, float y) {
        for (int i = 0; i < gifts.size(); ++i) {
            if (gifts.get(i).bounds.contains(x, y))
                return gifts.get(i);
        }
        return null;
    }

    private Gift pressedGift;
    private double orbit;
    private long bobTime = android.os.SystemClock.uptimeMillis();

    // ---- Mechagram: drag a gift bubble anywhere on the screen ----
    // A pressed bubble can be pulled out of the header: it grows, stretches
    // along the movement like jelly and follows the finger over the whole
    // window (drawn in the root view's overlay); released, it springs home.
    private Gift dragGift;
    private boolean dragging, returning;
    private float downX, downY;
    private float dragX, dragY;          // bubble centre, root-view coordinates
    private float velX, velY;            // px per second
    private float dragGrow;              // 0 at rest .. 1 fully grown
    private long lastMoveTime, lastFrameTime;
    private View overlayHost;
    private final int[] tmpLoc = new int[2];
    private final int[] tmpLoc2 = new int[2];
    private static final float DRAG_GROW_SCALE = 2.3f;

    private final android.graphics.drawable.Drawable dragDrawable = new android.graphics.drawable.Drawable() {
        @Override
        public void draw(@NonNull Canvas canvas) {
            drawDraggedGift(canvas);
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    };

    private void viewOffsetInHost(float[] out) {
        getLocationInWindow(tmpLoc);
        overlayHost.getLocationInWindow(tmpLoc2);
        out[0] = tmpLoc[0] - tmpLoc2[0];
        out[1] = tmpLoc[1] - tmpLoc2[1];
    }

    private final float[] offset = new float[2];

    private void startDrag(Gift gift) {
        overlayHost = getRootView();
        if (overlayHost == null) return;
        dragGift = gift;
        dragging = true;
        returning = false;
        viewOffsetInHost(offset);
        dragX = gift.homeX + offset[0];
        dragY = gift.homeY + offset[1];
        velX = velY = 0;
        lastFrameTime = android.os.SystemClock.uptimeMillis();
        dragDrawable.setBounds(0, 0, overlayHost.getWidth(), overlayHost.getHeight());
        overlayHost.getOverlay().add(dragDrawable);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        try {
            performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        } catch (Exception ignore) {}
        overlayHost.postInvalidateOnAnimation();
    }

    private void endDrag() {
        if (overlayHost != null) {
            overlayHost.getOverlay().remove(dragDrawable);
            overlayHost.postInvalidateOnAnimation();
        }
        dragGift = null;
        dragging = false;
        returning = false;
        dragGrow = 0;
        invalidate();
    }

    private void drawDraggedGift(Canvas canvas) {
        final Gift gift = dragGift;
        if (gift == null || overlayHost == null) return;
        final long now = android.os.SystemClock.uptimeMillis();
        final float dt = Math.min(0.032f, Math.max(0.001f, (now - lastFrameTime) / 1000f));
        lastFrameTime = now;

        // Grow while held, shrink back while returning.
        dragGrow += ((returning ? 0f : 1f) - dragGrow) * Math.min(1f, dt * 12f);

        if (returning) {
            viewOffsetInHost(offset);
            final float tx = gift.homeX + offset[0], ty = gift.homeY + offset[1];
            // Damped spring towards home.
            final float k = 180f, c = 18f;
            velX += (-(dragX - tx) * k - velX * c) * dt;
            velY += (-(dragY - ty) * k - velY * c) * dt;
            dragX += velX * dt;
            dragY += velY * dt;
            if (Math.abs(dragX - tx) < 0.5f && Math.abs(dragY - ty) < 0.5f
                    && Math.abs(velX) < 20 && Math.abs(velY) < 20 && dragGrow < 0.02f) {
                endDrag();
                return;
            }
        } else {
            // Velocity fades when the finger rests, so the jelly settles.
            final float fade = (float) Math.exp(-dt * 8f);
            velX *= fade;
            velY *= fade;
        }

        final float speed = (float) Math.hypot(velX, velY);
        final float stretch = Math.min(0.38f, speed / 4500f);
        final float angle = (float) Math.toDegrees(Math.atan2(velY, velX));
        final float scale = gift.homeScale * (1f + (DRAG_GROW_SCALE - 1f) * dragGrow);

        canvas.save();
        canvas.translate(dragX, dragY);
        canvas.rotate(angle);
        canvas.scale(1f + stretch, 1f - stretch * 0.55f);
        canvas.rotate(-angle);
        gift.draw(canvas, 0, 0, scale, 0, Math.max(gift.homeAlpha, 0.95f), 1f);
        canvas.restore();
        overlayHost.postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!active) return false;
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (dragGift != null) return false; // previous bubble still returning
            pressedGift = getGiftUnder(event.getX(), event.getY());
            if (pressedGift != null) {
                pressedGift.bounce.setPressed(true);
                downX = event.getX();
                downY = event.getY();
                lastMoveTime = event.getEventTime();
                if (bubbles && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (pressedGift != null && !dragging) {
                final float slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) {
                    pressedGift.bounce.setPressed(false);
                    if (!bubbles) {
                        pressedGift = null;
                        return false;
                    }
                    startDrag(pressedGift);
                }
            }
            if (dragging && overlayHost != null) {
                viewOffsetInHost(offset);
                final float nx = event.getX() + offset[0], ny = event.getY() + offset[1];
                final float dt = Math.max(0.008f, (event.getEventTime() - lastMoveTime) / 1000f);
                lastMoveTime = event.getEventTime();
                // Smoothed velocity drives the stretch.
                velX = velX * 0.6f + (nx - dragX) / dt * 0.4f;
                velY = velY * 0.6f + (ny - dragY) / dt * 0.4f;
                dragX = nx;
                dragY = ny;
                overlayHost.postInvalidateOnAnimation();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (dragging) {
                returning = true;
                if (overlayHost != null) overlayHost.postInvalidateOnAnimation();
            } else if (pressedGift != null) {
                if (action == MotionEvent.ACTION_UP) {
                    onGiftClick(pressedGift);
                }
                pressedGift.bounce.setPressed(false);
            }
            pressedGift = null;
            return true;
        }
        return pressedGift != null || dragging;
    }

    public void onGiftClick(Gift gift) {
        Browser.openUrl(getContext(), "https://t.me/nft/" + gift.slug);
    }
}
