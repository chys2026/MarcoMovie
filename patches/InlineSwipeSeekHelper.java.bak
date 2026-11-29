package com.pilipala.marcomovie;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Horizontal-swipe fast-forward/rewind overlay plus 15s rewind/forward buttons for the
 * inline (detail-page) mini player.
 *
 * This whole feature lives in its own file so that upstream changes to
 * {@link MobileInlinePlayer} do not churn it. {@code MobileInlinePlayer} keeps only a
 * handful of stable injection points:
 *
 *   - one field:  {@code private final InlineSwipeSeekHelper swipeHelper;}
 *   - two install calls in the constructor: {@code installVideo(...)}/{@code installBottom(...)}
 *   - one sync call in {@code syncPlayPauseVisual}: {@code swipeHelper.sync(prepared, isLive())}
 *   - implementing {@link Host} (a set of one-line accessor methods)
 *
 * If upstream rewrites {@code MobileInlinePlayer}, the only breakage is these few lines,
 * which are trivially re-added (see {@code patches/inline-swipe.patch} for a backup).
 */
final class InlineSwipeSeekHelper implements View.OnTouchListener {

    /** Everything the helper needs to drive the host player. One-line impls on the host. */
    interface Host {
        MainActivity a();

        MoviePlayer player();

        boolean isPrepared();

        boolean isClosed();

        /** True for live streams (seeking is disabled for those). */
        boolean isLive();

        void togglePlayPause();

        SeekBar seekBar();

        void updateInlineTimeLabels(int posMs, int durMs);

        /** Record a completed user seek: update last-known position/duration, clear the seeking flag. */
        void applyUserSeek(int posMs, int durMs);
    }

    /** Sliding one full screen width fast-forwards / rewinds by this many ms. */
    private static final long SWIPE_SPAN_MS = 120_000L;
    /** Fixed step for the rewind / forward buttons. */
    private static final int BUTTON_STEP_MS = 15_000;

    private final Host host;
    private final FrameLayout gestureLayer;
    private final TextView seekHint;
    private final FrameLayout rewindBtn;
    private final FrameLayout forwardBtn;

    // button visibility + drag-to-seek state
    private boolean buttonsShown;
    private float downX;
    private float downY;
    private boolean seeking;
    private long startPos;
    private long dur;
    private long target;

    InlineSwipeSeekHelper(Host host) {
        this.host = host;
        MainActivity a = host.a();

        gestureLayer = new FrameLayout(a);
        gestureLayer.setOnTouchListener(this);

        seekHint = a.text("", 12f, Color.WHITE);
        seekHint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        seekHint.setSingleLine(true);
        seekHint.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        GradientDrawable hintBg = a.bg(0xCC141720, 999);
        hintBg.setStroke(MobileTheme.hairlinePx(a), 0x2EFFFFFF);
        seekHint.setBackground(hintBg);
        seekHint.setVisibility(View.GONE);

        rewindBtn =
                buildIconButton(a, MobileIcons.IC_REWIND_15, 18f, "快退 15 秒", 0x40000000,
                        () -> seekBy(-BUTTON_STEP_MS));
        forwardBtn =
                buildIconButton(a, MobileIcons.IC_FORWARD_15, 18f, "快进 15 秒", 0x40000000,
                        () -> seekBy(BUTTON_STEP_MS));
    }

    /**
     * Attach the drag-to-seek layer + hint into the video area. Call right after the host adds its
     * video surface, so the layer sits above the picture but below the control bars/scrims.
     */
    void installVideo(FrameLayout videoArea) {
        videoArea.addView(gestureLayer, 1, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        videoArea.addView(seekHint, 2, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }

    /**
     * Attach the rewind / forward buttons into the bottom bar, just after the play/pause button.
     * Call right after the host adds its play/pause button.
     */
    void installBottom(LinearLayout bottomBar) {
        rewindBtn.setVisibility(View.GONE);
        forwardBtn.setVisibility(View.GONE);
        MainActivity a = host.a();
        bottomBar.addView(rewindBtn, 1, new LinearLayout.LayoutParams(a.dp(30), a.dp(30)));
        bottomBar.addView(forwardBtn, 2, new LinearLayout.LayoutParams(a.dp(30), a.dp(30)));
    }

    /** Call after prepared / live-state changes to show or hide the seek buttons. */
    void sync(boolean prepared, boolean live) {
        setButtonsVisible(prepared && !live);
    }

    // ------------------------------------------------------------------ internals

    private void setButtonsVisible(boolean show) {
        if (buttonsShown == show
                && rewindBtn.getVisibility() == (show ? View.VISIBLE : View.GONE)) {
            return;
        }
        buttonsShown = show;
        int vis = show ? View.VISIBLE : View.GONE;
        rewindBtn.setVisibility(vis);
        forwardBtn.setVisibility(vis);
    }

    /** Fixed-step seek used by the rewind / forward buttons. */
    private void seekBy(int deltaMs) {
        if (host.isClosed() || host.player() == null || !host.isPrepared()) return;
        MoviePlayer player = host.player();
        int dur = Math.max(1, player.getDuration());
        int cur = player.getCurrentPosition();
        int next = Math.max(0, Math.min(dur, cur + deltaMs));
        player.seekTo(next);
        host.applyUserSeek(next, dur);
        SeekBar bar = host.seekBar();
        if (bar != null) {
            bar.setMax(dur);
            bar.setProgress(next);
        }
        host.updateInlineTimeLabels(next, dur);
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                seeking = false;
                target = startPos;
                disallowAncestorIntercept(v, true);
                MoviePlayer player = host.player();
                if (player != null && host.isPrepared()) {
                    startPos = player.getCurrentPosition();
                    dur = player.getDuration();
                    target = startPos;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!seeking
                        && dur > 0
                        && !host.isLive()
                        && Math.abs(dx) > host.a().dp(8)
                        && Math.abs(dx) > Math.abs(dy)) {
                    seeking = true;
                }
                if (seeking && dur > 0) {
                    int width = Math.max(1, v.getWidth());
                    target =
                            clamp(
                                    startPos + (long) (dx / (float) width * SWIPE_SPAN_MS),
                                    0L,
                                    dur);
                    SeekBar bar = host.seekBar();
                    if (bar != null) {
                        bar.setProgress((int) target);
                    }
                    host.updateInlineTimeLabels((int) target, (int) dur);
                    seekHint.setText(
                            (dx >= 0 ? "快进 " : "快退 ")
                                    + PlaybackController.formatTime((int) target)
                                    + " · 松手跳转");
                    seekHint.setVisibility(View.VISIBLE);
                }
                return true;
            case MotionEvent.ACTION_UP:
                disallowAncestorIntercept(v, false);
                if (seeking) {
                    if (host.player() != null && host.isPrepared()) {
                        host.player().seekTo((int) target);
                        host.applyUserSeek((int) target, (int) dur);
                    }
                } else {
                    host.togglePlayPause();
                }
                seekHint.setVisibility(View.GONE);
                seeking = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                disallowAncestorIntercept(v, false);
                seekHint.setVisibility(View.GONE);
                seeking = false;
                return true;
            default:
                return true;
        }
    }

    /**
     * Propagate {@code requestDisallowInterceptTouchEvent} up the whole ancestor chain so the detail
     * scroll container cannot steal the horizontal swipe. Note the chain is {@code ViewGroup}s, not
     * plain {@code View}s.
     */
    private static void disallowAncestorIntercept(View v, boolean disallow) {
        if (v.getParent() == null) return;
        ViewParent p = v.getParent();
        while (p != null && p instanceof ViewGroup) {
            ((ViewGroup) p).requestDisallowInterceptTouchEvent(disallow);
            p = p.getParent();
        }
    }

    private static long clamp(long value, long min, long max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    private static FrameLayout buildIconButton(
            MainActivity activity,
            int icon,
            float sizeDp,
            String desc,
            int circleBg,
            Runnable onClick) {
        FrameLayout btn = new FrameLayout(activity);
        btn.setContentDescription(desc);
        if (circleBg != 0) {
            btn.setBackground(activity.bg(circleBg, 999));
        }
        MobileIcons.IconView iv = MobileIcons.create(activity, icon, sizeDp, Color.WHITE);
        iv.setStrokeWidthUnits(2.0f);
        int px = activity.dp(sizeDp);
        btn.addView(iv, new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        MobileMotion.bindPress(btn, 0.92f);
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }
}
