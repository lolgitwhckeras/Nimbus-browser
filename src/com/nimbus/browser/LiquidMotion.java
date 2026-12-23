package com.nimbus.browser;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Liquid Motion 3.7.1: «жидкая» поверхность из реальной точки нажатия.
 *
 * Физика (без изменений с 3.7.0): четыре угла движутся независимыми пружинами
 * (12 пружин: x, y и радиус для каждого угла), задержка дальнего угла до 100 мс,
 * прерывание сохраняет скорость.
 *
 * Слой стекла (3.7.1):
 *  - живой фон: снимок контента под стеклом (без самого стекла и панели-источника),
 *    уменьшенный в 6 раз, обновляется с частотой 15/30/60 Гц; геометрия — на частоте дисплея;
 *  - пересчёт пропускается, если фон не изменился (сравнение выборки пикселей);
 *  - размытие: RenderEffect на GPU (Android 12+), преломление краёв: AGSL (Android 13+);
 *  - до Android 12 размытие считается в фоновом потоке, а не на UI-потоке;
 *  - преломление и динамическое обновление фона выключаются отдельно (настройки).
 * Текст и иконки рисуются поверх стекла и не размываются.
 */
public final class LiquidMotion {

    public static final String PREFS = "nimbus_settings";
    static final float MAX_DELAY_MS = 100f;     // запаздывание дальнего угла
    static final float OPEN_MAX_MS = 550f;      // открытие 420–550 мс
    static final float CLOSE_MAX_MS = 380f;     // закрытие 280–380 мс
    static final float SNAP = 1f / 6f;          // даунсэмплинг снимка фона

    // фоновый поток для размытия на старых версиях (до Android 12)
    static final ExecutorService BLUR_EX = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "nimbus-blur");
        t.setDaemon(true);
        return t;
    });

    // ---- настройки (0..100, по умолчанию 60/50) ----
    public static int glass(Context c) { return pref(c).getInt("lq_glass", 60); }
    public static int blurHz(Context c) { return pref(c).getInt("lq_blurhz", 30); }
    public static float springFactor(Context c) { return 0.5f + pref(c).getInt("lq_spring", 50) / 100f; }
    public static float speedFactor(Context c) { return 0.5f + pref(c).getInt("lq_speed", 50) / 100f; }
    public static float elasticity(Context c) { return pref(c).getInt("lq_elastic", 50) / 100f; }
    public static boolean haptic(Context c) { return pref(c).getBoolean("lq_haptic", true); }
    /** 3.7.1: преломление краёв (AGSL, Android 13+). */
    public static boolean refractOn(Context c) { return pref(c).getBoolean("lq_refract", true); }
    /** 3.7.1: динамическое обновление фона под стеклом (частота lq_blurhz). */
    public static boolean dynBlurOn(Context c) { return pref(c).getBoolean("lq_dynblur", true); }
    static android.content.SharedPreferences pref(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public interface Frame { void onProgress(float p); }

    /** Пружина: x → target с демпфированием. Скорость хранится между сменами цели. */
    static final class Spring {
        float x, v, target, k, c;
        void step(float dt) {
            float a = -k * (x - target) - c * v;
            v += a * dt;
            x += v * dt;
        }
        boolean settled() { return Math.abs(x - target) < 0.4f && Math.abs(v) < 6f; }
    }

    /**
     * Слой GPU-вызовов (RenderNode, RenderEffect, RuntimeShader). Вызывается только при
     * SDK >= 31; класс-обёртка держит API-зависимые типы отдельно от основной логики.
     */
    static final class Gpu {
        // Преломление: сэмплируем фон со смещением к центру у краёв четырёхугольника.
        static final String SKSL =
                "uniform shader content;\n"
                + "uniform float2 q0; uniform float2 q1; uniform float2 q2; uniform float2 q3;\n"
                + "uniform float strength;\n"
                + "float2 nrm(float2 a, float2 b) {\n"
                + "  float2 e = b - a;\n"
                + "  return float2(e.y, -e.x) / max(length(e), 0.0001);\n"
                + "}\n"
                + "half4 main(float2 p) {\n"
                + "  float2 n0 = nrm(q0, q1); float2 n1 = nrm(q1, q2);\n"
                + "  float2 n2 = nrm(q2, q3); float2 n3 = nrm(q3, q0);\n"
                + "  float dmax = dot(p - q0, n0); float2 nb = n0;\n"
                + "  float d1 = dot(p - q1, n1); if (d1 > dmax) { dmax = d1; nb = n1; }\n"
                + "  float d2 = dot(p - q2, n2); if (d2 > dmax) { dmax = d2; nb = n2; }\n"
                + "  float d3 = dot(p - q3, n3); if (d3 > dmax) { dmax = d3; nb = n3; }\n"
                + "  float edge = 1.0 - smoothstep(0.0, 2.0 * strength, -dmax);\n"
                + "  return content.eval(p - nb * edge * strength);\n"
                + "}\n";

        static Object newNode() {
            return new android.graphics.RenderNode("nimbus-glass");
        }

        /**
         * Записывает снимок фона в узел и задаёт эффект: blur → (опционально) преломление.
         * cache[0] хранит RuntimeShader, чтобы не пересоздавать его на каждом тике.
         */
        static void record(Object o, Bitmap nb, int w, int h, Paint p, RectF dst,
                           float blurPx, float strength, float[] q, boolean refract, Object[] cache) {
            android.graphics.RenderNode n = (android.graphics.RenderNode) o;
            n.setPosition(0, 0, w, h);
            android.graphics.Canvas rc = n.beginRecording(w, h);
            dst.set(0, 0, w, h);
            rc.drawBitmap(nb, null, dst, p);
            n.endRecording();
            android.graphics.RenderEffect blur =
                    android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
            android.graphics.RenderEffect fx = blur;
            if (refract && Build.VERSION.SDK_INT >= 33) {
                try {
                    if (cache[0] == null) cache[0] = new android.graphics.RuntimeShader(SKSL);
                    android.graphics.RuntimeShader rt = (android.graphics.RuntimeShader) cache[0];
                    rt.setFloatUniform("q0", q[0], q[1]);
                    rt.setFloatUniform("q1", q[2], q[3]);
                    rt.setFloatUniform("q2", q[4], q[5]);
                    rt.setFloatUniform("q3", q[6], q[7]);
                    rt.setFloatUniform("strength", strength);
                    fx = android.graphics.RenderEffect.createChainEffect(
                            android.graphics.RenderEffect.createRuntimeShaderEffect(rt, "content"), blur);
                } catch (Exception ignored) {
                    fx = blur; // шейдер не скомпилировался — остаётся размытие
                }
            }
            cache[1] = fx;
            n.setRenderEffect(fx);
        }

        /** Обновляет координаты преломления на КАЖДОМ кадре: углы движутся независимо от смены фона. */
        static void setUniforms(Object o, Object[] cache, float[] q, float strength) {
            if (cache[0] == null || cache[1] == null) return;
            android.graphics.RuntimeShader rt = (android.graphics.RuntimeShader) cache[0];
            rt.setFloatUniform("q0", q[0], q[1]);
            rt.setFloatUniform("q1", q[2], q[3]);
            rt.setFloatUniform("q2", q[4], q[5]);
            rt.setFloatUniform("q3", q[6], q[7]);
            rt.setFloatUniform("strength", strength);
            ((android.graphics.RenderNode) o).setRenderEffect((android.graphics.RenderEffect) cache[1]);
        }

        static void draw(Canvas cv, Object o) {
            cv.drawRenderNode((android.graphics.RenderNode) o);
        }

        static void release(Object o) {
            ((android.graphics.RenderNode) o).discardDisplayList();
        }
    }

    public static final class Morph {
        final FrameLayout host;
        final Surface surf;
        final Spring[] sx = new Spring[4], sy = new Spring[4], sr = new Spring[4];
        final float[] fx = new float[4], fy = new float[4], fr = new float[4];
        final float[] tx = new float[4], ty = new float[4], tr = new float[4];
        final float[] delay = new float[4];
        final float dpx;
        final int glass, blurPeriodMs;
        int tickMs;                           // текущий шаг тика фона (адаптивный)
        final float springF, speedF, elastic;
        final boolean useNode, dynBlur, refract;
        final Bitmap src;          // начальный кадр (снимок вызывающего)
        final View live;           // источник живого фона; null — только src
        final View exclude;        // панель, из которой вызван морф (не попадает в фон)
        final Handler h = new Handler(Looper.getMainLooper());
        final Choreographer.FrameCallback cb = this::onFrame;
        final Runnable blurTick = this::blurTick;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint spec = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final RectF dst = new RectF();
        final Path pth = new Path();          // переиспользуется каждый кадр
        final float[] pX = new float[4], pY = new float[4], pR = new float[4], pCX = new float[4], pCY = new float[4];
        final Matrix mx = new Matrix();
        LinearGradient lg; RadialGradient rg; int lgW = -1, lgH = -1, rgW = -1, rgH = -1;
        final float[] q = new float[8];
        float strengthPx;                     // сила преломления, px (фиксирована на морф)
        final Object[] rtCache = new Object[2];
        final Bitmap[] buf = new Bitmap[2];   // двойной буфер захвата (GPU-узел держит один из них)
        Object node;                          // RenderNode (SDK >= 31)
        Bitmap ref;                           // буфер, на который сейчас ссылается узел
        int[] lastSample;
        boolean nodeReady;
        Bitmap blurred;                       // результат CPU-размытия (SDK < 31)
        Frame frame;
        Runnable end;
        boolean opening, running;
        float maxMs, springK, springC;
        long t0, lastNanos;
        float ox, oy;

        Morph(FrameLayout host, Bitmap src, View live, View exclude) {
            this.host = host;
            this.src = src;
            this.live = live;
            this.exclude = exclude;
            this.dpx = host.getResources().getDisplayMetrics().density;
            this.glass = glassLevel;
            this.springF = springFactor(host.getContext());
            this.speedF = speedFactor(host.getContext());
            this.elastic = elasticity(host.getContext());
            this.dynBlur = dynBlurOn(host.getContext());
            this.refract = refractOn(host.getContext());
            this.useNode = Build.VERSION.SDK_INT >= 31 && host.isHardwareAccelerated();
            this.blurPeriodMs = Math.max(8, 1000 / Math.max(15, blurHzLevel));
            this.tickMs = this.blurPeriodMs;
            for (int i = 0; i < 4; i++) {
                sx[i] = new Spring(); sy[i] = new Spring(); sr[i] = new Spring();
            }
            border.setStyle(Paint.Style.STROKE);
            border.setColor(Color.argb(150, 255, 255, 255));
            shadow.setStyle(Paint.Style.STROKE);
            shadow.setColor(Color.argb(70, 0, 0, 0));
            shadow.setMaskFilter(new BlurMaskFilter(8 * dpx, BlurMaskFilter.Blur.NORMAL));
            fill.setStyle(Paint.Style.FILL);
            hl.setStyle(Paint.Style.FILL);
            spec.setStyle(Paint.Style.FILL);
            surf = new Surface(host.getContext(), this);
            host.addView(surf, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            if (useNode) node = Gpu.newNode();
        }

        boolean isRunning() { return running; }

        // Текущие значения пружин: ничего не сбрасываем, чтобы прерывание шло с текущей скоростью.
        void retarget(RectF from, RectF to, boolean open, Frame f, Runnable e) {
            frame = f;
            end = e;
            opening = open;
            RectF anchor = area(from) <= area(to) ? from : to;
            RectF big = area(from) <= area(to) ? to : from;
            ox = anchor.centerX();
            oy = anchor.centerY();
            float[] bx = cornersX(big), by = cornersY(big);
            float maxD = 1f;
            float[] d = new float[4];
            for (int i = 0; i < 4; i++) {
                d[i] = (float) Math.hypot(bx[i] - ox, by[i] - oy);
                maxD = Math.max(maxD, d[i]);
            }
            float[] ax = cornersX(from), ay = cornersY(from), zx = cornersX(to), zy = cornersY(to);
            float ar0 = Math.min(anchor.width(), anchor.height()) / 2f;
            float ar1 = 14f * dpx;
            float fromR = open ? ar0 : ar1, toR = open ? ar1 : ar0;
            for (int i = 0; i < 4; i++) {
                // открытие: дальний угол запаздывает; закрытие: дальний угол уходит первым
                delay[i] = open ? (d[i] / maxD) * MAX_DELAY_MS
                                : (1f - d[i] / maxD) * (MAX_DELAY_MS * 0.6f);
                fx[i] = ax[i]; fy[i] = ay[i]; fr[i] = fromR;
                tx[i] = zx[i]; ty[i] = zy[i]; tr[i] = toR;
                if (!running) {
                    sx[i].x = ax[i]; sy[i].x = ay[i]; sr[i].x = fromR;
                    sx[i].v = sy[i].v = sr[i].v = 0f;
                }
            }
            // частоты пружин: открытие упругое, закрытие короче и суше
            float freq = (open ? 2.6f : 3.2f) * speedF;
            float w = (float) (2 * Math.PI * freq) * springF;
            float zeta = open ? (0.66f - 0.2f * elastic) : (0.92f - 0.2f * elastic);
            maxMs = open ? OPEN_MAX_MS : CLOSE_MAX_MS;
            springK = w * w;
            springC = 2f * zeta * w;
            for (int i = 0; i < 4; i++) {
                sx[i].k = sy[i].k = sr[i].k = springK;
                sx[i].c = sy[i].c = sr[i].c = springC;
            }
            t0 = System.nanoTime();
            lastNanos = 0;
            if (!running) {
                running = true;
                Choreographer.getInstance().postFrameCallback(cb);
                Bitmap first = live != null ? captureLive() : src;
                if (first != null) update(first, true);
                h.post(blurTick);
            }
        }

        void onFrame(long now) {
            if (!running) return;
            if (lastNanos == 0) lastNanos = now;
            float dt = Math.min((now - lastNanos) / 1e9f, 1f / 30f);
            lastNanos = now;
            float el = (now - t0) / 1e6f;
            for (int i = 0; i < 4; i++) {
                boolean go = el >= delay[i];
                sx[i].target = go ? tx[i] : fx[i];
                sy[i].target = go ? ty[i] : fy[i];
                sr[i].target = go ? tr[i] : fr[i];
            }
            float step = dt / 4f;
            for (int s = 0; s < 4; s++) {
                for (int i = 0; i < 4; i++) {
                    sx[i].step(step); sy[i].step(step); sr[i].step(step);
                }
            }
            surf.invalidate();
            if (frame != null) frame.onProgress(progress(el));
            boolean settled = el >= MAX_DELAY_MS;
            for (int i = 0; i < 4 && settled; i++) {
                settled = sx[i].settled() && sy[i].settled() && sr[i].settled();
            }
            if ((settled && el >= 0) || el >= maxMs) {
                finish();
            } else {
                Choreographer.getInstance().postFrameCallback(cb);
            }
        }

        float progress(float el) {
            float t = Math.min(1f, el / maxMs);
            return 1f - (1f - t) * (1f - t) * (1f - t); // easeOutCubic
        }

        void finish() {
            if (!running) return;
            running = false;
            h.removeCallbacks(blurTick);
            for (int i = 0; i < 4; i++) {
                sx[i].x = tx[i]; sy[i].x = ty[i]; sr[i].x = tr[i];
                sx[i].v = sy[i].v = sr[i].v = 0f;
            }
            if (frame != null) frame.onProgress(1f); // открытие: контент виден; закрытие: скрыт
            try { host.removeView(surf); } catch (Exception ignored) {}
            if (node != null && Build.VERSION.SDK_INT >= 31) {
                try { Gpu.release(node); } catch (Exception ignored) {}
            }
            blurred = null;
            ref = null;
            Runnable e = end;
            end = null;
            if (e != null) e.run();
        }

        /** Тик фона: при динамическом режиме — каждые 1000/Гц мс; без него — один раз, пока узел не готов. */
        void blurTick() {
            if (!running) return;
            if (dynBlur || !nodeReady) {
                Bitmap nb = live != null ? captureLive() : src;
                boolean changed = nb != null && update(nb, !nodeReady);
                // адаптивная частота (как LTPO): фон меняется — полная частота; статичен — реже
                tickMs = (changed || !nodeReady) ? blurPeriodMs : Math.min(tickMs * 2, blurPeriodMs * 4);
            }
            if (dynBlur || !nodeReady) h.postDelayed(blurTick, tickMs);
        }

        /** Снимок контента под стеклом в уменьшенный буфер; панель-источник и сам стеклянный слой скрыты. */
        Bitmap captureLive() {
            View s = live;
            if (s == null || s.getWidth() <= 0 || surf.getWidth() <= 0) return null;
            int sw = Math.max(1, Math.round(surf.getWidth() * SNAP));
            int sh = Math.max(1, Math.round(surf.getHeight() * SNAP));
            int slot = (buf[0] == ref) ? 1 : 0;   // не трогаем буфер, который держит узел
            Bitmap t = buf[slot];
            if (t == null || t.getWidth() != sw || t.getHeight() != sh) {
                t = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
                buf[slot] = t;
            }
            t.eraseColor(Color.TRANSPARENT);
            int[] a = new int[2], b = new int[2];
            s.getLocationOnScreen(a);
            surf.getLocationOnScreen(b);
            Canvas c = new Canvas(t);
            c.scale(SNAP, SNAP);
            c.translate(-(b[0] - a[0]), -(b[1] - a[1]));
            c.clipRect(0, 0, surf.getWidth(), surf.getHeight()); // снимок только области морфа
            int sv = surf.getVisibility();
            int ev = exclude != null ? exclude.getVisibility() : View.VISIBLE;
            surf.setVisibility(View.INVISIBLE);
            if (exclude != null) exclude.setVisibility(View.INVISIBLE);
            try {
                s.draw(c);
            } finally {
                surf.setVisibility(sv);
                if (exclude != null) exclude.setVisibility(ev);
            }
            return t;
        }

        /** Текущие координаты углов (пружины) — для шейдера преломления. */
        void fillQ() {
            q[0] = sx[0].x; q[1] = sy[0].x; q[2] = sx[1].x; q[3] = sy[1].x;
            q[4] = sx[2].x; q[5] = sy[2].x; q[6] = sx[3].x; q[7] = sy[3].x;
        }

        /** Применяет новый фон: пропускает, если выборка пикселей не изменилась. */
        boolean update(Bitmap nb, boolean force) {
            int w = surf.getWidth(), hh = surf.getHeight();
            if (w <= 0 || hh <= 0) return false;
            int[] smp = sample(nb);
            if (!force && lastSample != null && Arrays.equals(smp, lastSample)) return false;
            lastSample = smp;
            if (useNode) {
                strengthPx = 4f * dpx * (0.5f + glass / 100f);
                float blurPx = (6f + 10f * glass / 100f) * dpx;
                fillQ();
                try {
                    Gpu.record(node, nb, w, hh, bmp, dst, blurPx, strengthPx, q, refract, rtCache);
                    ref = nb;
                    nodeReady = true;
                    surf.invalidate();
                } catch (Exception ignored) {
                    // GPU-путь не сработал: CPU-размытие в фоне
                    cpuBlur(nb);
                }
            } else {
                cpuBlur(nb);
            }
            return true;
        }

        /** Размытие в фоновом потоке (SDK < 31). Пиксели копируются на UI-потоке, считаются вне его. */
        void cpuBlur(Bitmap nb) {
            final int bw = nb.getWidth(), bh = nb.getHeight();
            final int[] px = new int[bw * bh];
            nb.getPixels(px, 0, bw, 0, 0, bw, bh);
            nodeReady = true;
            BLUR_EX.execute(() -> {
                try {
                    final Bitmap out = blurArray(px, bw, bh, 3);
                    h.post(() -> {
                        if (!running) return;
                        blurred = out;
                        surf.invalidate();
                    });
                } catch (Exception ignored) {}
            });
        }

        Path path() {
            Path p = pth;
            p.rewind();
            float[] X = pX, Y = pY, R = pR, CX = pCX, CY = pCY;
            float wobMax = 14f * dpx * (0.4f + elastic);   // предел смещения «хвоста» жидкости
            for (int i = 0; i < 4; i++) {
                X[i] = sx[i].x; Y[i] = sy[i].x; R[i] = Math.max(0f, sr[i].x);
                // контрольная точка угла тянется скоростью: край изгибается при движении
                float vx = sx[i].v, vy = sy[i].v, sp = (float) Math.hypot(vx, vy);
                float dd = Math.min(sp * 0.0045f, wobMax);
                CX[i] = X[i] + (sp > 0 ? vx / sp * dd : 0f);
                CY[i] = Y[i] + (sp > 0 ? vy / sp * dd : 0f);
            }
            for (int i = 0; i < 4; i++) {
                int pv = (i + 3) % 4, nx = (i + 1) % 4;
                float lp = (float) Math.hypot(X[pv] - X[i], Y[pv] - Y[i]);
                float ln = (float) Math.hypot(X[nx] - X[i], Y[nx] - Y[i]);
                float r = Math.min(R[i], Math.min(lp, ln) / 2f);
                float ux1 = lp > 0 ? (X[pv] - X[i]) / lp : 0, uy1 = lp > 0 ? (Y[pv] - Y[i]) / lp : 0;
                float ux2 = ln > 0 ? (X[nx] - X[i]) / ln : 0, uy2 = ln > 0 ? (Y[nx] - Y[i]) / ln : 0;
                float ex = X[i] + ux1 * r, ey = Y[i] + uy1 * r;
                float xx = X[i] + ux2 * r, xy = Y[i] + uy2 * r;
                if (i == 0) p.moveTo(ex, ey); else p.lineTo(ex, ey);
                p.quadTo(CX[i], CY[i], xx, xy);
            }
            p.close();
            return p;
        }

        void draw(Canvas cv, int w, int h) {
            Path p = path();
            float gi = glass / 100f;
            cv.save();
            cv.clipPath(p);
            if (useNode && nodeReady) {
                try {
                    if (refract) {
                        fillQ();
                        Gpu.setUniforms(node, rtCache, q, strengthPx);
                    }
                    Gpu.draw(cv, node);
                } catch (Exception ignored) {}
            } else if (blurred != null) {
                dst.set(0, 0, w, h);
                cv.drawBitmap(blurred, null, dst, bmp);
            }
            fill.setColor(Color.argb((int) (95 * gi), 12, 16, 28));
            cv.drawPath(p, fill);
            fill.setColor(Color.argb((int) (42 * gi), 255, 255, 255));
            cv.drawPath(p, fill);
            // диагональная преломляющая подсветка
            if (lg == null || lgW != w || lgH != h) {
                lg = new LinearGradient(0, 0, w, h,
                        Color.argb((int) (110 * gi), 255, 255, 255), Color.argb(0, 255, 255, 255),
                        Shader.TileMode.CLAMP);
                hl.setShader(lg); lgW = w; lgH = h;
            }
            cv.drawPath(p, hl);
            // динамический блик: следует за прогрессом по ширине
            float t = progress(Math.max(0, (System.nanoTime() - t0) / 1e6f));
            float sxPos = w * (0.2f + 0.6f * t);
            if (rg == null || rgW != w || rgH != h) {
                rg = new RadialGradient(0, 0, Math.max(w, h) * 0.45f,
                        Color.argb((int) (80 * gi), 255, 255, 255), Color.argb(0, 255, 255, 255),
                        Shader.TileMode.CLAMP);
                spec.setShader(rg); rgW = w; rgH = h;
            }
            mx.setTranslate(sxPos, h * 0.12f);
            rg.setLocalMatrix(mx);
            cv.drawRect(0, 0, w, h, spec);
            // внутренняя тень у краёв
            shadow.setStrokeWidth(10 * dpx);
            cv.drawPath(p, shadow);
            cv.restore();
            border.setStrokeWidth(1.2f * dpx);
            cv.drawPath(p, border);
        }
    }

    static final class Surface extends View {
        final Morph m;
        Surface(Context c, Morph m) { super(c); this.m = m; setClickable(false); }
        @Override protected void onDraw(Canvas cv) { m.draw(cv, getWidth(), getHeight()); }
    }

    static int glassLevel = 60;
    static int blurHzLevel = 30;

    /** Запуск (open=true) или обратный морф (open=false) между прямоугольниками, статичный фон. */
    public static Morph run(FrameLayout host, RectF from, RectF to, boolean open,
                            Bitmap src, Frame progress, Runnable end) {
        return run(host, from, to, open, src, null, null, progress, end);
    }

    /**
     * Запуск с живым фоном: live — контент под стеклом, exclude — панель, из которой морф
     * (не попадает в фон). Если live == null, используется src.
     */
    public static Morph run(FrameLayout host, RectF from, RectF to, boolean open,
                            Bitmap src, View live, View exclude, Frame progress, Runnable end) {
        Context c = host.getContext();
        glassLevel = glass(c);
        blurHzLevel = blurHz(c);
        if (open && haptic(c)) host.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        Morph m = new Morph(host, src, live, exclude);
        m.retarget(from, to, open, progress, end);
        return m;
    }

    /** Снимок области (уменьшенный) — статичный фон. */
    public static Bitmap snapshot(View v, float scale) {
        if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0) return null;
        int w = Math.max(1, Math.round(v.getWidth() * scale));
        int h = Math.max(1, Math.round(v.getHeight() * scale));
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(scale, scale);
        v.draw(c);
        return b;
    }

    /** Выборка 8×8 пикселей: по ней решаем, изменился ли фон. */
    static int[] sample(Bitmap b) {
        int[] s = new int[64];
        int w = b.getWidth(), hh = b.getHeight(), k = 0;
        for (int j = 0; j < 8; j++) {
            for (int i = 0; i < 8; i++) {
                s[k++] = b.getPixel(clamp((2 * i + 1) * w / 16, 0, w - 1),
                        clamp((2 * j + 1) * hh / 16, 0, hh - 1));
            }
        }
        return s;
    }

    // ---- геометрия ----
    static float area(RectF r) { return r.width() * r.height(); }
    static float[] cornersX(RectF r) { return new float[]{r.left, r.right, r.right, r.left}; }
    static float[] cornersY(RectF r) { return new float[]{r.top, r.top, r.bottom, r.bottom}; }

    // ---- blur на CPU (только SDK < 31, в фоновом потоке): 2 прохода box-blur по каналам ----
    static Bitmap blurArray(int[] a, int w, int h, int r) {
        int[] b = new int[w * h];
        boxH(a, b, w, h, r);
        boxV(b, a, w, h, r);
        boxH(a, b, w, h, r);
        boxV(b, a, w, h, r);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(a, 0, w, 0, 0, w, h);
        return out;
    }

    static void boxH(int[] in, int[] out, int w, int h, int r) {
        int d = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int x = -r; x <= r; x++) {
                int p = in[row + clamp(x, 0, w - 1)];
                sa += p >>> 24; sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = ((sa / d) << 24) | ((sr / d) << 16) | ((sg / d) << 8) | (sb / d);
                int pa = in[row + clamp(x + r + 1, 0, w - 1)];
                int pr = in[row + clamp(x - r, 0, w - 1)];
                sa += (pa >>> 24) - (pr >>> 24);
                sr += ((pa >> 16) & 255) - ((pr >> 16) & 255);
                sg += ((pa >> 8) & 255) - ((pr >> 8) & 255);
                sb += (pa & 255) - (pr & 255);
            }
        }
    }

    static void boxV(int[] in, int[] out, int w, int h, int r) {
        int d = 2 * r + 1;
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int y = -r; y <= r; y++) {
                int p = in[clamp(y, 0, h - 1) * w + x];
                sa += p >>> 24; sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((sa / d) << 24) | ((sr / d) << 16) | ((sg / d) << 8) | (sb / d);
                int pa = in[clamp(y + r + 1, 0, h - 1) * w + x];
                int pr = in[clamp(y - r, 0, h - 1) * w + x];
                sa += (pa >>> 24) - (pr >>> 24);
                sr += ((pa >> 16) & 255) - ((pr >> 16) & 255);
                sg += ((pa >> 8) & 255) - ((pr >> 8) & 255);
                sb += (pa & 255) - (pr & 255);
            }
        }
    }

    static int clamp(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

    private LiquidMotion() {}
}
