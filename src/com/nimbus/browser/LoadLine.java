package com.nimbus.browser;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** 3.4.1: тонкая линия загрузки вместо системного прогресс-бара.
 *  Что делает красивым:
 *  - заполнение не «прыгает» кадрами, а догоняет цель с инерцией (spring-фильтр);
 *  - по линии бежит мягкий блик (продолговатый градиент), пока идёт загрузка;
 *  - правый край заполнения скруглён, цвет берётся из палитры (Ui.ACC2);
 *  - аниматор гасится при скрытии и при отсоединении от окна — утечек нет.
 *  setVisible(true/false) вызывает MainActivity в onProgress. */
public class LoadLine extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float target;      // куда должны прийти (0..1)
    private float shown;       // где сейчас линия (с инерцией)
    private float shineX = -1f; // позиция блика, <0 — блик не рисуем
    private ValueAnimator grow; // догоняние target
    private ValueAnimator glide; // бег блика

    public LoadLine(Context c) {
        super(c);
        fill.setColor(Ui.ACC2);
        track.setColor(Ui.mix(Ui.SURF2, Ui.TXT, 0.06f));
        shine.setColor(0x66FFFFFF);
    }

    /** Вызывается из onProgress; p в процентах 0..100. */
    public void setProgress(float p) {
        float t = Math.max(0f, Math.min(1f, p / 100f));
        if (Math.abs(t - target) < 0.001f) return;
        target = t;
        if (grow != null) grow.cancel();
        grow = ValueAnimator.ofFloat(shown, target);
        grow.setDuration(420);
        grow.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        grow.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        grow.start();
    }

    @Override
    public void setVisibility(int v) {
        super.setVisibility(v);
        if (v == VISIBLE) startGlide();
        else stopAll();
    }

    private void startGlide() {
        if (glide != null) return;
        shineX = -0.35f;
        glide = ValueAnimator.ofFloat(-0.35f, 1.35f);
        glide.setDuration(1150);
        glide.setRepeatCount(ValueAnimator.INFINITE);
        glide.setRepeatMode(ValueAnimator.RESTART);
        glide.setInterpolator(new LinearInterpolator());
        glide.addUpdateListener(a -> {
            shineX = (float) a.getAnimatedValue();
            invalidate();
        });
        glide.start();
    }

    private void stopAll() {
        if (grow != null) { grow.cancel(); grow = null; }
        if (glide != null) { glide.cancel(); glide = null; }
        shineX = -1f;
        shown = target;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAll(); // не оставляем аниматоры крутиться после ухода view
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;

        // трек — вся полоса
        canvas.drawRoundRect(0, 0, w, h, r, r, track);

        // заполнение с закруглённым правым краем (при узком fw скругление само сжимается)
        float fw = w * shown;
        if (fw > 0.5f) {
            canvas.drawRoundRect(0, 0, fw, h, r, r, fill);
        }

        // блик: светлое пятно, скользящее по заполненной части
        if (shineX >= 0f) {
            float bw = w * 0.30f;              // длина блика
            float x = shineX * (w + bw) - bw;  // от -bw до w
            float right = Math.min(x + bw, fw);
            if (right > x && fw > 0.5f) {
                shine.setShader(new LinearGradient(x, 0, right, 0,
                        new int[]{0x00FFFFFF, 0x59FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                canvas.save();
                canvas.clipRect(x, 0, right, h);
                canvas.drawRect(x, 0, right, h, shine);
                canvas.restore();
                shine.setShader(null);
            }
        }
    }
}