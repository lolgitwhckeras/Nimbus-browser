package com.nimbus.browser;

import android.graphics.RectF;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Плавающий плеер: вкладка с видео отделяется от контейнера и превращается
 * в маленький draggable/resizable оверлей. Страница продолжает жить и играть,
 * а пользователь спокойно ходит по другим вкладкам. Из него же можно уйти
 * в системный PiP (MainActivity.onUserLeaveHint).
 */
public class FloatingPlayer {

    public interface Host {
        void reattach(Tab tab, int containerIndex);
        void destroyTab(Tab tab);
    }

    private Activity act;
    private final Host host;
    private final FrameLayout overlay;
    private FrameLayout card;
    private final LinearLayout handle;
    private final View resize;
    private Tab tab;
    private int origIndex = -1;
    private int fgen = 0; // 3.3.0: поколение анимаций окна (end-action не гасит свежий float)
    private int screenW, screenH;
    private float downX, downY;
    private int startL, startT, startW, startH;

    public FloatingPlayer(Activity act, FrameLayout root, Host host) {
        this.act = act;
        this.host = host;
        screenW = act.getResources().getDisplayMetrics().widthPixels;
        screenH = act.getResources().getDisplayMetrics().heightPixels;

        overlay = new FrameLayout(act);
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.setVisibility(View.GONE);

        card = new FrameLayout(act);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000);
        bg.setCornerRadius(Ui.dp(act, 10));
        card.setBackground(bg);
        card.setElevation(Ui.dp(act, 8));

        handle = new LinearLayout(act);
        handle.setOrientation(LinearLayout.HORIZONTAL);
        handle.setGravity(Gravity.CENTER_VERTICAL);
        handle.setBackgroundColor(0xCC14161C);

        ImageView drag = new ImageView(act);
        drag.setImageResource(R.drawable.ic_drag);
        drag.setColorFilter(0xFFAAB2C0);
        drag.setPadding(Ui.dp(act, 6), Ui.dp(act, 6), Ui.dp(act, 6), Ui.dp(act, 6));
        drag.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        drag.setOnTouchListener(dragListener);

        ImageView restore = mini(R.drawable.ic_open);
        restore.setOnClickListener(v -> unfloat());
        ImageView close = mini(R.drawable.ic_close);
        close.setOnClickListener(v -> closeFloat());

        handle.addView(drag);
        handle.addView(restore);
        handle.addView(close);

        resize = new ImageView(act);
        ((ImageView) resize).setImageResource(R.drawable.ic_resize);
        ((ImageView) resize).setColorFilter(Ui.ACC);
        resize.setPadding(Ui.dp(act, 4), Ui.dp(act, 4), Ui.dp(act, 4), Ui.dp(act, 4));
        resize.setOnTouchListener(resizeListener);

        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private ImageView mini(int res) {
        ImageView t = new ImageView(act);
        t.setImageResource(res);
        t.setColorFilter(Ui.TXT);
        t.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        t.setPadding(Ui.dp(act, 11), Ui.dp(act, 8), Ui.dp(act, 11), Ui.dp(act, 8));
        t.setClickable(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                Ui.dp(act, 44), ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.tapFx(t); // 3.3.0
        return t;
    }

    public void floatTab(Tab t, int containerIndex) {
        if (tab == t) return;
        if (t.web == null) return;   // 3.8: выгруженная вкладка не плавает (до оживления WebView нет)
        if (tab != null) host.reattach(tab, origIndex);
        origIndex = containerIndex;
        tab = t;
        t.floating = true;
        ViewParent p = t.web.getParent();
        if (p != null) ((ViewGroup) p).removeView(t.web);
        card.removeAllViews();
        t.web.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(t.web);
        // вкладка могла быть уже погашена select() до floatTab — принудительно видим
        t.web.setVisibility(View.VISIBLE);

        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 32));
        hlp.gravity = Gravity.TOP;
        card.addView(handle, hlp);

        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                Ui.dp(act, 26), Ui.dp(act, 26));
        rlp.gravity = Gravity.BOTTOM | Gravity.END;
        card.addView(resize, rlp);

        int w = Math.max(Ui.dp(act, 280), (int) (screenW * 0.42f));
        int h = w * 9 / 16;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.START);
        lp.leftMargin = Math.max(0, screenW - w - Ui.dp(act, 16));
        lp.topMargin = Math.max(0, screenH - h - Ui.dp(act, 160));
        card.setLayoutParams(lp);
        overlay.setVisibility(View.VISIBLE);
        // 3.3.0: окно «выпрыгивает» с пружиной из точки тапа
        fgen++;
        card.animate().cancel();
        card.setAlpha(0f);
        card.setScaleX(1f);
        card.setScaleY(1f);
        card.post(() -> liquidCard(true, null));
        // жёсткий кик после репарентинга: микро-ресайз + resize-event + play(),
        // иначе surface видео может остаться чёрным при живом звуке
        card.post(() -> {
            FrameLayout.LayoutParams q = (FrameLayout.LayoutParams) card.getLayoutParams();
            final int w0 = q.width, h0 = q.height;
            q.width = Math.max(1, w0 - 1);
            q.height = Math.max(1, h0 - 1);
            card.setLayoutParams(q);
            card.post(() -> {
                q.width = w0;
                q.height = h0;
                card.setLayoutParams(q);
                t.web.requestLayout();
                t.web.invalidate();
                try {
                    t.web.evaluateJavascript(
                            "try{window.dispatchEvent(new Event('resize'));"
                            + "var vs=document.querySelectorAll('video');"
                            + "for(var i=0;i<vs.length;i++){var v=vs[i];"
                            + "if(!v.paused){v.pause();"
                            + "setTimeout(function(){try{v.play();}catch(e){}},150);break;}}"
                            + "}catch(e){}", null);
                } catch (Exception ignored) {}
            });
        });
    }

    private final View.OnTouchListener dragListener = (v, e) -> {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY();
                startL = lp.leftMargin; startT = lp.topMargin;
                return true;
            case MotionEvent.ACTION_MOVE:
                lp.leftMargin = clamp(startL + (int) (e.getRawX() - downX),
                        -card.getWidth() + Ui.dp(act, 80), screenW - Ui.dp(act, 80));
                lp.topMargin = clamp(startT + (int) (e.getRawY() - downY),
                        0, screenH - Ui.dp(act, 40));
                card.setLayoutParams(lp);
                return true;
            default:
                return true;
        }
    };

    private final View.OnTouchListener resizeListener = (v, e) -> {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY();
                startW = lp.width; startH = lp.height;
                return true;
            case MotionEvent.ACTION_MOVE:
                lp.width = clamp(startW + (int) (e.getRawX() - downX), Ui.dp(act, 180), screenW);
                lp.height = clamp(startH + (int) (e.getRawY() - downY), Ui.dp(act, 120), screenH);
                card.setLayoutParams(lp);
                return true;
            default:
                return true;
        }
    };

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    public void unfloat() {
        if (tab == null) return;
        host.reattach(tab, origIndex);
        tab.floating = false;
        tab = null;
        origIndex = -1;
        // 3.3.0: окно мягко тает; вкладка уже вернулась в контейнер
        final int g = ++fgen;
        liquidCard(false, () -> {
                    if (g != fgen) return; // уже открыли новое плавающее окно — не гасим
                    overlay.setVisibility(View.GONE);
                    card.removeAllViews();
                    card.setAlpha(1f);
                    card.setScaleX(1f);
                    card.setScaleY(1f);
                });
    }

    public void closeFloat() {
        if (tab == null) return;
        Tab t = tab;
        t.floating = false;
        tab = null;
        origIndex = -1;
        // состояние чистим сразу (без утечек), оверлей тает сам
        liquidCard(false, () -> {
                    overlay.setVisibility(View.GONE);
                    card.removeAllViews();
                    card.setAlpha(1f);
                    card.setScaleX(1f);
                    card.setScaleY(1f);
                });
        host.destroyTab(t);
    }

    public boolean isFloating() { return tab != null; }
    public Tab getTab() { return tab; }

    /** Вкладку закрыли из других мест — гасим оверлей, чтобы не осталось зомби-окна. */
    public void onTabDestroyed(Tab t) {
        if (tab != t) return;
        tab = null;
        origIndex = -1;
        overlay.setVisibility(View.GONE);
        card.removeAllViews();
    }

    // ---------- PiP-раскладка: плавающее окно растягивается на весь PiP-виджет ----------

    private boolean pipMode = false;
    private FrameLayout.LayoutParams pipCardLp = null;

    public void enterPipLayout() {
        if (pipMode || !isFloating()) return;
        pipMode = true;
        pipCardLp = new FrameLayout.LayoutParams(
                (FrameLayout.LayoutParams) card.getLayoutParams());
        handle.setVisibility(View.GONE);
        resize.setVisibility(View.GONE);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public void exitPipLayout() {
        if (!pipMode) return;
        pipMode = false;
        handle.setVisibility(View.VISIBLE);
        resize.setVisibility(View.VISIBLE);
        if (pipCardLp != null) card.setLayoutParams(pipCardLp);
    }

    private LiquidMotion.Morph cardMorph;

    /** 3.7.0: окно плеера — жидкая поверхность из угла экрана (открытие и закрытие). */
    private void liquidCard(final boolean open, final Runnable end) {
        card.post(() -> {
            card.setScaleX(1f);
            card.setScaleY(1f);
            int w = card.getWidth(), h = card.getHeight();
            if (w <= 0 || h <= 0 || overlay.getWidth() <= 0) {
                card.setAlpha(open ? 1f : 0f);
                if (end != null) end.run();
                return;
            }
            float cx = overlay.getWidth() - Ui.dp(act, 40), cy = overlay.getHeight() - Ui.dp(act, 60);
            float s = Ui.dp(act, 56);
            RectF corner = new RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
            RectF full = new RectF(card.getLeft(), card.getTop(), card.getLeft() + w, card.getTop() + h);
            RectF from = open ? corner : full, to = open ? full : corner;
            android.graphics.Bitmap bk = null; // 3.7.1: живой фон
            LiquidMotion.Frame fr = p -> card.setAlpha(open ? p : 1f - p);
            if (cardMorph != null && cardMorph.isRunning()) cardMorph.retarget(from, to, open, fr, end);
            else cardMorph = LiquidMotion.run(overlay, from, to, open, bk, (View) overlay.getParent(), overlay, fr, end);
        });
    }
}
