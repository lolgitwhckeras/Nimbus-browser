package com.nimbus.browser;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 3.5.0 пасхалка: «хлопушка» — конфетти из двух нижних углов и из центра.
 *  Физика аналитическая (x = x0 + vx·t, y = y0 + vy·t + g·t²/2), поэтому кадры
 *  не «плывут» и не зависит от частоты обновления экрана. View не кликабельна —
 *  тапы проходят насквозь; после проигрывания снимает себя сама. */
public class ConfettiView extends View {

    private static final float DUR = 2.6f;      // секунды жизни салюта
    private static final float GRAV = 1700f;    // px/s²

    private static final int[] COLORS = {
            0xFFFA3E1E, 0xFFFFC24A, 0xFF22C55E, 0xFF38BDF8,
            0xFFA78BFA, 0xFFF472B6, 0xFFFFFFFF, 0xFFFB923C
    };

    /** Бросить конфетти поверх контента активити. */
    public static void burst(Activity a) {
        ViewGroup root = (ViewGroup) a.findViewById(android.R.id.content);
        if (root == null) return;
        ConfettiView cv = new ConfettiView(a);
        root.addView(cv);
        cv.start();
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<float[]> ps = new ArrayList<>(); // x0,y0,vx,vy,rot,vrot,size,shape,аргб
    private final Random rnd = new Random();
    private ValueAnimator anim;
    private boolean spawned;

    public ConfettiView(Context c) {
        super(c);
        setClickable(false);
        setFocusable(false);
    }

    private void start() {
        post(() -> {
            if (!spawned) { spawned = true; spawn(); }
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration((long) (DUR * 1000));
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                t = (float) a.getAnimatedValue() * DUR;
                invalidate();
            });
            // салют отыграл — снимаем себя (у ValueAnimator нет withEndAction,
            // это метод ViewPropertyAnimator; берём слушатель окончания)
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) { finish(); }
            });
            anim.start();
        });
    }

    private float t;

    private void spawn() {
        float w = getWidth() > 0 ? getWidth() : 1080f;
        float h = getHeight() > 0 ? getHeight() : 1920f;
        cannon(w * 0.06f, h * 0.98f, 1, w, h);   // левый угол
        cannon(w * 0.94f, h * 0.98f, -1, w, h);  // правый угол
        radial(w * 0.5f, h * 0.42f, w, h);       // центр
    }

    /** Пушка: сторона dir (+1 вправо, -1 влево). */
    private void cannon(float x, float y, int dir, float w, float h) {
        for (int i = 0; i < 55; i++) {
            float vx = dir * (250 + rnd.nextInt(700));
            float vy = -(650 + rnd.nextInt(800)) * (h / 1920f + 0.5f);
            add(x, y, vx, vy, w, h);
        }
    }

    /** Взрыв из точки во все стороны. */
    private void radial(float x, float y, float w, float h) {
        for (int i = 0; i < 45; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float sp = 250 + rnd.nextInt(700);
            add(x, y, (float) (Math.cos(a) * sp), (float) (Math.sin(a) * sp) - 200, w, h);
        }
    }

    private void add(float x, float y, float vx, float vy, float w, float h) {
        float[] q = new float[9];
        q[0] = x; q[1] = y; q[2] = vx; q[3] = vy;
        q[4] = rnd.nextFloat() * 360f;                 // начальный поворот
        q[5] = (rnd.nextFloat() - 0.5f) * 720f;        // скорость поворота
        q[6] = 7 + rnd.nextInt(11);                    // размер 7..17 px
        q[7] = rnd.nextFloat() < 0.6f ? 0f : 1f;       // 0 — прямоугольник, 1 — круг
        q[8] = COLORS[rnd.nextInt(COLORS.length)];
        ps.add(q);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (float[] q : ps) {
            float tt = t;
            float x = q[0] + q[2] * tt;
            float y = q[1] + q[3] * tt + 0.5f * GRAV * tt * tt;
            if (x < -40 || x > getWidth() + 40 || y > getHeight() + 40) continue;
            int alpha = tt < 1.9f ? 255 : Math.max(0, (int) (255 * (1 - (tt - 1.9f) / 0.7f)));
            p.setColor(((int) q[8] & 0x00FFFFFF) | (alpha << 24));
            float s = q[6];
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(q[4] + q[5] * tt);
            if (q[7] < 0.5f) canvas.drawRect(-s / 2, -s / 4, s / 2, s / 4, p);
            else canvas.drawCircle(0, 0, s / 2.4f, p);
            canvas.restore();
        }
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) { anim.cancel(); anim = null; }
        super.onDetachedFromWindow();
    }

    /** Снять себя после проигрыша (вызывается из end-действия). */
    private void finish() {
        if (getParent() instanceof ViewGroup)
            ((ViewGroup) getParent()).removeView(this);
    }
}