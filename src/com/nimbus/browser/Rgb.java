package com.nimbus.browser;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * 3.8.5: тема Gamer RGB. Чёрный интерфейс, радуга — только полоска акцента под лентой вкладок.
 * Один общий таймер ~15 к/с; работает только пока экран на переднем плане и тема RGB.
 * Остальные цвета интерфейса не переливаются (это дорого и не нужно).
 */
public final class Rgb {
    private Rgb() {}

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final long FRAME_MS = 66;      // ~15 к/с
    private static float phase = 0f;              // 0..1, положение радуги
    private static boolean running = false;
    private static final List<WeakReference<View>> watchers = new ArrayList<>();

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            if (!running) return;
            phase += 0.012f;
            if (phase >= 1f) phase -= 1f;
            for (int i = watchers.size() - 1; i >= 0; i--) {
                View v = watchers.get(i).get();
                if (v == null) watchers.remove(i);
                else if (v.isShown()) v.invalidate();
            }
            H.postDelayed(this, FRAME_MS);
        }
    };

    /** Подписать вид на перерисовку по тику (слабая ссылка, утечки нет). */
    public static void watch(View v) {
        for (WeakReference<View> r : watchers) if (r.get() == v) return;
        watchers.add(new WeakReference<>(v));
    }

    public static void unwatch(View v) {
        for (int i = watchers.size() - 1; i >= 0; i--) {
            View x = watchers.get(i).get();
            if (x == null || x == v) watchers.remove(i);
        }
    }

    /** Цвет радуги в точке offset (0..1 по спектру). */
    public static int color(float offset) {
        float f = offset - (float) Math.floor(offset);
        return android.graphics.Color.HSVToColor(255, new float[]{f * 360f, 1f, 1f});
    }

    public static int current() { return color(phase); }

    /** Запустить таймер, если выбрана тема RGB. Вызывать из onResume. */
    public static void start() {
        if (!Ui.isRgb() || running) return;
        running = true;
        H.post(TICK);
    }

    /** Остановить таймер. Вызывать из onPause. */
    public static void stop() {
        running = false;
        H.removeCallbacks(TICK);
    }

    static float currentPhase() { return phase; }

    /** Полоска радуги (в теме RGB). Повторяющийся градиент, сдвигается по фазе. */
    public static final class Stripe extends View {
        private final Paint p = new Paint();

        public Stripe(Context c) { super(c); }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            watch(this);
        }

        @Override protected void onDetachedFromWindow() {
            unwatch(this);
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            int[] cols = new int[7];
            for (int i = 0; i < cols.length; i++) cols[i] = color(i / 6f);
            LinearGradient g = new LinearGradient(0, 0, w / 2f, 0, cols, null, Shader.TileMode.REPEAT);
            Matrix m = new Matrix();
            m.setTranslate(-currentPhase() * w / 2f, 0);
            g.setLocalMatrix(m);
            p.setShader(g);
            cv.drawRect(0, 0, w, h, p);
        }
    }
}
