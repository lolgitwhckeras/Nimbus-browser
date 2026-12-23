package com.nimbus.browser;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * Liquid Glass для панелей (3.8.1 — 3.8.5).
 * Фон под панелью снимается один раз при открытии (до показа панели). По краям фон
 * преломляется шейдером из LiquidMotion.Gpu (API 33+), поверх — тонировка и контур.
 * Без снимка (translucent) панель просто полупрозрачная с контуром — для строк над страницей.
 * Кадровых снимков нет. Контур всегда белый и полупрозрачный.
 */
public final class Glass {
    private Glass() {}

    public static boolean refractionSupported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    /** Снимок прямоугольника (left, top, w, h) корня в масштабе scale. Null при ошибке. */
    public static Bitmap capture(View root, int left, int top, int w, int h, float scale) {
        if (root == null || w <= 0 || h <= 0 || root.getWidth() <= 0) return null;
        try {
            int bw = Math.max(1, Math.round(w * scale));
            int bh = Math.max(1, Math.round(h * scale));
            Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(scale, scale);
            c.translate(-left, -top);
            root.draw(c);
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Фон панели: скруглённый прямоугольник со стеклом (или полупрозрачная тонировка). */
    public static final class Panel extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final RectF rimRect = new RectF();
        private final RectF dst = new RectF();
        private final Object[] cache = new Object[2];
        private final float[] q = new float[8];
        private final int tint;
        private final float radius;
        private final float rimPx;
        private int tintAlpha = 0xB0;      // плотность тонировки (0..255)
        private boolean translucent = false;
        private Object node;
        private Bitmap crop;

        public Panel(int tintColor, float radiusPx, float rimWidthPx) {
            this.tint = tintColor;
            this.radius = radiusPx;
            this.rimPx = rimWidthPx;
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(rimWidthPx);
            rimPaint.setColor(0x40FFFFFF);
        }

        /** Плотность тонировки: 0..255 (3.8.5, из настройки «Плотность стекла»). */
        public void setTintAlpha(int a) {
            tintAlpha = Math.max(0, Math.min(255, a));
            invalidateSelf();
        }

        /** Полупрозрачная панель без снимка фона (строки над страницей). */
        public void setTranslucent(boolean t) {
            translucent = t;
            invalidateSelf();
        }

        /** Записывает снимок фона и параметры преломления (в пикселях снимка). */
        public void setBackdrop(Bitmap backdrop, float blurPx, float strengthPx) {
            crop = null;
            node = null;
            if (backdrop != null && refractionSupported()) {
                try {
                    if (node == null) node = LiquidMotion.Gpu.newNode();
                    int w = backdrop.getWidth();
                    int h = backdrop.getHeight();
                    q[0] = 0; q[1] = 0; q[2] = w; q[3] = 0;
                    q[4] = w; q[5] = h; q[6] = 0; q[7] = h;
                    LiquidMotion.Gpu.record(node, backdrop, w, h, paint, dst,
                            blurPx, strengthPx, q, true, cache);
                    crop = backdrop;
                } catch (Throwable t) {
                    node = null;
                    crop = null;
                }
            }
            invalidateSelf();
        }

        @Override public void draw(Canvas cv) {
            android.graphics.Rect b = getBounds();
            if (b.isEmpty()) return;
            rect.set(b);
            boolean glass = node != null && crop != null;
            boolean glassy = glass || translucent;
            path.reset();
            path.addRoundRect(rect, radius, radius, Path.Direction.CW);
            cv.save();
            cv.clipPath(path);
            if (glass) {
                cv.save();
                cv.translate(b.left, b.top);
                cv.scale(b.width() / (float) crop.getWidth(), b.height() / (float) crop.getHeight());
                LiquidMotion.Gpu.draw(cv, node);
                cv.restore();
            }
            paint.setColor(glassy ? ((tint & 0x00FFFFFF) | (tintAlpha << 24)) : (tint | 0xFF000000));
            cv.drawRect(rect, paint);
            cv.restore();
            if (glassy && rimPx > 0f) {
                float inset = rimPx / 2f;
                rimRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
                // 3.8.5: контур нейтральный во всех темах; радуга в теме RGB — только полоска акцента (Rgb.Stripe)
                rimPaint.setColor(0x40FFFFFF);
                cv.drawRoundRect(rimRect, radius, radius, rimPaint);
            }
        }

        // тень панели (elevation) строится по контуру фона — без него тень пропадает
        @Override public void getOutline(Outline o) {
            o.setRoundRect(getBounds(), radius);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
