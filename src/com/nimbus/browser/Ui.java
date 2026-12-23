package com.nimbus.browser;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;
import java.util.HashMap;

/** Общие цвета и утилиты темы.
 *  Палитра v1.5 (теория цвета): тёмная нейтрально-холодная база без чистого чёрного
 *  (галация на OLED), правило 60-30-10: база 60% / поверхности 30% / акцент ≤10%.
 *  Акцент — тёплый красный «Яндекс»-семейства (крупные элементы, контраст ≥4.5:1 на базе),
 *  вторичный — янтарный (прогресс, подсветки). Текст — высокий контраст.
 *  3.2.2: цвета настраиваемые — раздел «ui» расширения меняет палитру.
 *  3.2.3: дефолтные иконки пунктов меню встроены. */
public final class Ui {
    public static int BG     = 0xFF10131A;
    public static int SURF   = 0xFF191D26;
    public static int SURF2  = 0xFF232937;
    public static int TXT    = 0xFFE9ECF2;
    public static int TXT2   = 0xFF98A2B3;
    public static int ACC    = 0xFFFA3E1E;
    public static int ACC2   = 0xFFFFC24A;
    public static int ERR    = 0xFFEF4444;
    public static int OK     = 0xFF22C55E;

    /** 3.5.0 пасхалка: светлая тема (3 тапа по «Яндекс» в настройках). */
    public static boolean light = false;
    /** Одноразовый флаг: после recreate() активити бросает конфетти. */
    public static boolean confettiPending = false;

    private static final int[] DARK  = {0xFFFA3E1E, 0xFF10131A, 0xFF191D26, 0xFF232937, 0xFFE9ECF2, 0xFF98A2B3};
    private static final int[] LIGHT = {0xFFFA3E1E, 0xFFF2F4F8, 0xFFFFFFFF, 0xFFE6EAF1, 0xFF171B23, 0xFF5B6573};

    /** Переключение палитры; сохраняется в prefs, ACC2 подстраивается под тему. */
    public static void setLight(boolean on, android.content.SharedPreferences p) {
        setTheme(on ? 1 : 0, p);   // 3.8.1: ночная и светлая — это пресеты 0 и 1
    }

    /** 3.8.1–3.8.5: пресеты тем. Порядок цветов: акцент, фон, поверхность, поверхность 2, текст, второй текст, акцент 2. */
    public static final String[] THEME_NAMES = {
        "Ночная", "Светлая", "Океан", "Лес", "Янтарь", "OLED Black", "Deep Purple", "Gamer RGB", "Свои цвета"};
    public static final int RGB = 7;      // тема Gamer RGB: радуга
    public static final int CUSTOM = 8;   // свои цвета (из prefs custom_acc / custom_bg / custom_surf)
    private static final int[][] THEME_COLORS = {
        {0xFFFA3E1E, 0xFF10131A, 0xFF191D26, 0xFF232937, 0xFFE9ECF2, 0xFF98A2B3, 0xFFFFC24A},
        {0xFFFA3E1E, 0xFFF2F4F8, 0xFFFFFFFF, 0xFFE6EAF1, 0xFF171B23, 0xFF5B6573, 0xFFC77700},
        {0xFF2BB3FF, 0xFF0B1620, 0xFF13222F, 0xFF1B2F3F, 0xFFE6F3FA, 0xFF8FA9B8, 0xFF7FD8FF},
        {0xFF4ADE80, 0xFF0E1A14, 0xFF152620, 0xFF1E3229, 0xFFE8F5EC, 0xFF96B3A2, 0xFFBFF7D0},
        {0xFFFFB020, 0xFF1A130C, 0xFF261D12, 0xFF33281A, 0xFFF7EEDD, 0xFFB7A584, 0xFFFFE08A},
        {0xFFFA3E1E, 0xFF000000, 0xFF0B0B0B, 0xFF161616, 0xFFFFFFFF, 0xFF9A9A9A, 0xFFFFC24A},
        {0xFFB57BFF, 0xFF12081F, 0xFF1C0F2E, 0xFF281741, 0xFFF3EAFF, 0xFFAE9BC9, 0xFFE0C3FF},
        {0xFFFF2E63, 0xFF000000, 0xFF0A0A0A, 0xFF151515, 0xFFFFFFFF, 0xFF8A8A8A, 0xFF00E5FF},
    };
    public static int themeId = 0;

    /** 3.8.5: выбрана ли тема RGB (радуга). */
    public static boolean isRgb() { return themeId == RGB; }

    private static float lum(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    /** 3.8.1: выбрать пресет темы и запомнить его. */
    public static void setTheme(int id, android.content.SharedPreferences p) {
        if (id < 0 || id >= THEME_NAMES.length) id = 0;
        themeId = id;
        light = (id == 1);
        int[] c;
        if (id == CUSTOM) {
            int acc = p == null ? 0xFFFA3E1E : p.getInt("custom_acc", 0xFFFA3E1E);
            int bg = p == null ? 0xFF10131A : p.getInt("custom_bg", 0xFF10131A);
            int surf = p == null ? 0xFF191D26 : p.getInt("custom_surf", 0xFF191D26);
            boolean dark = lum(bg) < 0.5f;
            c = new int[]{acc, bg, surf, mix(surf, dark ? 0xFFFFFFFF : 0xFF000000, 0.06f),
                    dark ? 0xFFE9ECF2 : 0xFF171B23, dark ? 0xFF98A2B3 : 0xFF5B6573, acc};
        } else {
            c = THEME_COLORS[id];
        }
        applyTheme(hex(c[0]), hex(c[1]), hex(c[2]), hex(c[3]), hex(c[4]), hex(c[5]));
        ACC2 = c[6];
        if (p != null) p.edit().putInt("themeId", id).putBoolean("lightMode", light).apply();
    }

    /** Вызывается при старте приложения: возвращает сохранённую тему. */
    public static void restoreTheme(Context c) {
        android.content.SharedPreferences p =
                c.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE);
        if (p.contains("themeId")) setTheme(p.getInt("themeId", 0), p);
        else setLight(p.getBoolean("lightMode", false), p);
    }

    /** Тема активити (системная оконная/диалоговая часть) — до setContentView. */
    public static void actTheme(Activity a) {
        a.setTheme(light ? R.style.NimbusAppThemeLight : R.style.NimbusAppTheme);
    }

    /** Пасхалка: если флаг висит — бросить конфетти и погасить флаг. */
    public static void spawnConfetti(Activity a) {
        if (!confettiPending) return;
        confettiPending = false;
        ConfettiView.burst(a);
    }

    public static String hex(int c) {
        return String.format(java.util.Locale.US, "#%06X", c & 0xFFFFFF);
    }

    /** Картинки пунктов меню: точный текст → имя drawable.
     *  Дефолты встроены (3.2.3), расширение может переопределить. */
    public static final HashMap<String, String> menuIcons = new HashMap<>();
    private static final HashMap<String, Integer> iconResCache = new HashMap<>();

    private static final HashMap<String, String> menuIconsDefault = new HashMap<>();

    static {
        menuIcons.put("Новая вкладка", "ic_plus");
        menuIcons.put("Все вкладки", "ic_tabs");
        menuIcons.put("Домой", "ic_home");
        menuIcons.put("Мини-плеер видео", "ic_pip");
        menuIcons.put("Закладки", "ic_bookmark");
        menuIcons.put("История", "ic_list");
        menuIcons.put("Добавить в закладки", "ic_bookmark");
        menuIcons.put("Загрузки", "ic_download");
        menuIcons.put("Печать / PDF", "ic_download");
        menuIcons.put("Расширения", "ic_extension");
        menuIcons.put("Настройки", "ic_settings");
        menuIcons.put("Версия для ПК", "ic_resize");
        menuIcons.put("Полноэкранный режим", "ic_fullscreen");
        menuIcons.put("Блокировка рекламы", "ic_lock");
        menuIcons.put("Добавить плитку", "ic_plus");
        menuIcons.put("Очистить кэш и куки", "ic_close");
        menuIcons.put("О программе", "ic_info");
        menuIcons.put("Очистить завершённые", "ic_close");
        menuIcons.put("Диагностика", "ic_alert");
        menuIcons.put("Закрыть", "ic_close");
        menuIcons.put("Удалить", "ic_close");
        menuIcons.put("Открыть", "ic_open");
        menuIcons.put("Открыть в браузере", "ic_open");
        menuIcons.put("Пройти проверку в браузере", "ic_lock");
        menuIcons.put("Пауза", "ic_pause");
        menuIcons.put("Продолжить", "ic_play");
        menuIconsDefault.putAll(menuIcons);
    }

    /** Откат расширенного UI к умолчаниям: иконки меню и тема по настройке. */
    public static void resetUi(Context c) {
        menuIcons.clear();
        menuIcons.putAll(menuIconsDefault);
        iconResCache.clear();
        restoreTheme(c);
    }

    /** res-id картинки для пункта меню; 0 если не задана. */
    public static int menuIconRes(Context c, String item) {
        if (c == null || item == null) return 0;
        String name = menuIcons.get(item);
        if (name == null) {
            // динамические подписи («Версия для ПК: Вкл») — по префиксу
            for (HashMap.Entry<String, String> e : menuIcons.entrySet()) {
                if (item.startsWith(e.getKey())) {
                    name = e.getValue();
                    break;
                }
            }
        }
        if (name == null || name.isEmpty()) return 0;
        String key = name + "@" + c.getPackageName();
        Integer cached = iconResCache.get(key);
        if (cached != null) return cached;
        int id = c.getResources().getIdentifier(name, "drawable",
                c.getPackageName());
        iconResCache.put(key, id);
        return id;
    }

    /** #RGB / #RRGGBB / #AARRGGBB → int; кривой строки — дефолт. */
    public static int parseColor(String s, int def) {
        if (s == null) return def;
        try {
            String h = s.startsWith("#") ? s.substring(1) : s;
            if (h.length() == 3) {
                StringBuilder sb = new StringBuilder();
                for (char ch : h.toCharArray()) sb.append(ch).append(ch);
                h = sb.toString();
            }
            if (h.length() == 6) h = "FF" + h;
            if (h.length() != 8) return def;
            return (int) Long.parseLong(h, 16);
        } catch (Exception e) {
            return def;
        }
    }

    /** Тема из расширения: null-поля не трогаем. */
    public static void applyTheme(String accent, String bg, String surf,
            String surf2, String txt, String txt2) {
        ACC   = parseColor(accent, ACC);
        BG    = parseColor(bg, BG);
        SURF  = parseColor(surf, SURF);
        SURF2 = parseColor(surf2, SURF2);
        TXT   = parseColor(txt, TXT);
        TXT2  = parseColor(txt2, TXT2);
    }

    /** Список строк меню с иконками (для AlertDialog.setAdapter). */
    public static class MenuAdapter extends android.widget.ArrayAdapter<String> {
        public MenuAdapter(Context c, String[] items) {
            super(c, android.R.layout.simple_list_item_1, items);
        }

        @Override
        public android.view.View getView(int position, android.view.View cv,
                android.view.ViewGroup parent) {
            Context c = getContext();
            android.widget.LinearLayout row = new android.widget.LinearLayout(c);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(dp(c, 16), dp(c, 9), dp(c, 16), dp(c, 9));
            int ic = menuIconRes(c, getItem(position));
            if (ic != 0) {
                android.widget.ImageView iv = new android.widget.ImageView(c);
                iv.setImageResource(ic);
                iv.setColorFilter(TXT2);
                android.widget.LinearLayout.LayoutParams ilp =
                        new android.widget.LinearLayout.LayoutParams(
                                dp(c, 20), dp(c, 20));
                ilp.setMargins(0, 0, dp(c, 12), 0);
                row.addView(iv, ilp);
            }
            android.widget.TextView tv = new android.widget.TextView(c);
            tv.setText(getItem(position));
            tv.setTextSize(15);
            tv.setTextColor(TXT);
            row.addView(tv);
            return row;
        }
    }

    /** 3.6.4: web-схема из внешнего источника (интент, адресная строка,
     *  JS-мост) — только http/https/наш nimbus. javascript:/data:/file:
     *  в loadUrl означали бы инъекцию кода в страницу или чужой контент. */
    public static boolean safeWebUrl(String u) {
        if (u == null) return false;
        String s = u.trim().toLowerCase(java.util.Locale.ROOT);
        return s.startsWith("http://") || s.startsWith("https://")
                || s.startsWith("nimbus://");
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** 3.3.0: «живое» нажатие — кнопка пружинит под пальцем.
     *  Не перехватывает события (return false), клик работает как раньше.
     *  Ставить только на view без своего OnTouchListener (чипы вкладок — нельзя). */
    public static void tapFx(final View v) {
        v.animate().cancel();
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View t, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        t.animate().cancel();
                        t.setPivotX(t.getWidth() / 2f);   // центр — когда размер уже известен
                        t.setPivotY(t.getHeight() / 2f);
                        t.setScaleX(0.9f); t.setScaleY(0.9f);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        t.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(240)
                                .setInterpolator(new OvershootInterpolator(2.4f)).start();
                        break;
                    default:
                        break;
                }
                return false; // клик не ломаем
            }
        });
    }

    /** 3.4.0: линейная интерполяция между двумя ARGB-цветами (для микроанимаций).
     *  f=0 → a, f=1 → b. */
    public static int mix(int a, int b, float f) {
        if (f <= 0f) return a;
        if (f >= 1f) return b;
        int aa = (a >>> 24) & 255, ar = (a >>> 16) & 255, ag = (a >>> 8) & 255, ab = a & 255;
        int ba = (b >>> 24) & 255, br = (b >>> 16) & 255, bg = (b >>> 8) & 255, bb = b & 255;
        return ((Math.round(aa + (ba - aa) * f) << 24)
                | (Math.round(ar + (br - ar) * f) << 16)
                | (Math.round(ag + (bg - ag) * f) << 8)
                | Math.round(ab + (bb - ab) * f));
    }

    public static String fmtBytes(long b) {
        if (b < 0) return "—";
        if (b < 1024) return b + " Б";
        if (b < 1048576) return String.format(java.util.Locale.US, "%.1f КБ", b / 1024.0);
        if (b < 1073741824.0) return String.format(java.util.Locale.US, "%.1f МБ", b / 1024.0 / 1024.0);
        return String.format(java.util.Locale.US, "%.2f ГБ", b / 1024.0 / 1024.0 / 1024.0);
    }

    /** 3.7.0: снимок экрана-отправителя — подложка стекла у нового экрана. */
    public static android.graphics.Bitmap pendingBackdrop;
    private static boolean closingMorph = false;

    /** 3.7.0: обратный вызов «назад» через OnBackInvokedDispatcher (предиктивный жест, Android 13+). */
    public static void registerBack(Activity a, Runnable r) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, r::run);
        }
    }

    public static void captureBackdrop(View anchor) {
        try { pendingBackdrop = LiquidMotion.snapshot(anchor.getRootView(), 1f / 6f); }
        catch (Exception e) { pendingBackdrop = null; }
    }

    /** 3.6.0: экран «вырастает» из иконки, которой его открыли (extras от openMorph). */
    public static void morphIn(Activity a) {
        Intent i = a.getIntent();
        if (i == null) return;
        final float fx = i.getFloatExtra("fx", -1f);
        final float fy = i.getFloatExtra("fy", 0f);
        final float fw = i.getFloatExtra("fw", 0f);
        final float fh = i.getFloatExtra("fh", 0f);
        if (fx < 0f || fw <= 0f || fh <= 0f) return;
        final View decor = a.getWindow().getDecorView();
        decor.post(() -> {
            if (!(decor instanceof android.widget.FrameLayout) || decor.getWidth() <= 0) return;
            int[] dl = new int[2];
            decor.getLocationOnScreen(dl);
            android.graphics.RectF from = new android.graphics.RectF(
                    fx - dl[0], fy - dl[1], fx - dl[0] + fw, fy - dl[1] + fh);
            android.graphics.RectF to = new android.graphics.RectF(0, 0, decor.getWidth(), decor.getHeight());
            final View content = decor.findViewById(android.R.id.content);
            if (content != null) content.setAlpha(0f);
            android.graphics.Bitmap bk = pendingBackdrop;
            pendingBackdrop = null;
            LiquidMotion.run((android.widget.FrameLayout) decor, from, to, true, bk, null, null,
                    p -> { if (content != null) content.setAlpha(Math.max(0f, Math.min(1f, (p - 0.5f) / 0.5f))); },
                    () -> { if (content != null) content.setAlpha(1f); });
        });
    }

    /** 3.7.0: закрытие экрана обратным морфом в иконку. false — экран открыт не из иконки. */
    public static boolean morphFinish(Activity a) {
        Intent i = a.getIntent();
        if (i == null) return false;
        float fx = i.getFloatExtra("fx", -1f), fy = i.getFloatExtra("fy", 0f);
        float fw = i.getFloatExtra("fw", 0f), fh = i.getFloatExtra("fh", 0f);
        if (fx < 0f || fw <= 0f || fh <= 0f) return false;
        if (closingMorph) return true;
        final View decor = a.getWindow().getDecorView();
        if (!(decor instanceof android.widget.FrameLayout) || decor.getWidth() <= 0) return false;
        int[] dl = new int[2];
        decor.getLocationOnScreen(dl);
        android.graphics.RectF from = new android.graphics.RectF(0, 0, decor.getWidth(), decor.getHeight());
        android.graphics.RectF to = new android.graphics.RectF(
                fx - dl[0], fy - dl[1], fx - dl[0] + fw, fy - dl[1] + fh);
        final View content = decor.findViewById(android.R.id.content);
        android.graphics.Bitmap bk = LiquidMotion.snapshot(decor, 1f / 6f);
        closingMorph = true;
        LiquidMotion.run((android.widget.FrameLayout) decor, from, to, false, bk, decor, null,
                p -> { if (content != null) content.setAlpha(Math.max(0f, 1f - p * 1.25f)); },
                () -> {
                    closingMorph = false;
                    a.finish();
                    a.overridePendingTransition(R.anim.hold, R.anim.hold);
                });
        return true;
    }

    /** 3.6.0: запустить активити с «ростом» из view-якоря (иконки меню/кнопки). */
    public static void openMorph(Activity a, Intent i, View anchor) {
        if (anchor != null && anchor.getWidth() > 0) {
            int[] loc = new int[2];
            anchor.getLocationOnScreen(loc);
            i.putExtra("fx", loc[0]);
            i.putExtra("fy", loc[1]);
            i.putExtra("fw", anchor.getWidth());
            i.putExtra("fh", anchor.getHeight());
            captureBackdrop(anchor);
            a.startActivity(i);
            // 3.6.1: window-анимации выключены (hold) — всю работу делает рост контента
            a.overridePendingTransition(R.anim.hold, R.anim.hold);
            return;
        }
        a.startActivity(i);
    }

    /**Mutable-цветовой span для посимвольного появления букв. */
    public static class RiseSpan extends android.text.style.CharacterStyle {
        int color;
        RiseSpan(int c) { color = c; }
        @Override public void updateDrawState(android.text.TextPaint tp) { tp.setColor(color); }
    }

    /** 3.6.0: буквы «проявляются» — посимвольный подъём цвета от фона к целевому.
     *  Длинный/пустой текст ставится сразу; всё обёрнуто в try/catch. */
    public static void rise(TextView tv, int to, int from, long stagger) {
        CharSequence cs = tv.getText();
        int n = cs == null ? 0 : cs.length();
        if (n == 0 || n > 26) { tv.setTextColor(to); return; }
        try {
            android.text.Spannable sp = new android.text.SpannableString(cs.toString());
            final RiseSpan[] spans = new RiseSpan[n];
            for (int i = 0; i < n; i++) {
                spans[i] = new RiseSpan(from);
                sp.setSpan(spans[i], i, i + 1, android.text.Spannable.SPAN_INCLUSIVE_EXCLUSIVE);
            }
            tv.setText(sp);
            final long total = stagger * n + 240;
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(total);
            a.addUpdateListener(an -> {
                float g = (float) an.getAnimatedValue() * total;
                for (int i = 0; i < spans.length; i++) {
                    float local = Math.max(0f, Math.min(1f, (g - i * stagger) / 240f));
                    spans[i].color = mix(from, to, local);
                }
                tv.invalidate();
            });
            a.start();
        } catch (Exception e) {
            tv.setTextColor(to);
        }
    }

    private Ui() {}
}