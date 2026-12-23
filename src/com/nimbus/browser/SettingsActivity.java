package com.nimbus.browser;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** Настройки: поисковик (по умолчанию Яндекс), домашняя страница, режим ПК, чистка. */
public class SettingsActivity extends Activity {

    public static final String PREFS = "nimbus_settings";
    public static final String DEFAULT_ENGINE = "https://yandex.ru/search/?text=%s";

    private final Map<String, String> engines = new LinkedHashMap<>();
    private LinearLayout chips;
    private SharedPreferences prefs;

    @Override
    public void onBackPressed() {
        if (!Ui.morphFinish(this)) super.onBackPressed();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        engines.put("Яндекс", DEFAULT_ENGINE);
        engines.put("Google", "https://www.google.com/search?q=%s");
        engines.put("Bing", "https://www.bing.com/search?q=%s");
        engines.put("DuckDuckGo", "https://duckduckgo.com/?q=%s");

        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.SURF);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Ui.SURF);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        TextView back = btn("←", 20);
        back.setOnClickListener(v -> finish());
        TextView title = section("Настройки");
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        bar.addView(back);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(24));

        // --- поисковая система ---
        col.addView(section("Поисковая система"));
        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        col.addView(chips, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- домашняя страница ---
        col.addView(section("Домашняя страница"));
        LinearLayout homeRow = new LinearLayout(this);
        homeRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText home = new EditText(this);
        home.setText(prefs.getString("homepage", TabManager.HOME));
        home.setTextColor(Ui.TXT);
        home.setHintTextColor(Ui.TXT2);
        home.setSingleLine(true);
        home.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable hbg = new GradientDrawable();
        hbg.setColor(Ui.SURF2);
        hbg.setCornerRadius(dp(10));
        home.setBackground(hbg);
        Button save = new Button(this);
        save.setText("Сохранить");
        save.setAllCaps(false);
        save.setOnClickListener(v -> {
            prefs.edit().putString("homepage", home.getText().toString().trim()).apply();
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show();
        });
        homeRow.addView(home, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        homeRow.addView(save);
        col.addView(homeRow);

        // --- режим ПК ---
        Switch desk = new Switch(this);
        desk.setText("Версия сайта для ПК");
        desk.setTextColor(Ui.TXT);
        desk.setChecked(prefs.getBoolean("desktop", false));
        desk.setOnCheckedChangeListener((v, ch) ->
                prefs.edit().putBoolean("desktop", ch).apply());
        LinearLayout deskRow = new LinearLayout(this);
        deskRow.setOrientation(LinearLayout.HORIZONTAL);
        deskRow.setGravity(Gravity.CENTER_VERTICAL);
        deskRow.addView(desk, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(deskRow);

        // --- блокировка рекламы ---
        Switch ads = new Switch(this);
        ads.setText("Блокировка рекламы (фильтр доменов + скрытие блоков)");
        ads.setTextColor(Ui.TXT);
        ads.setChecked(prefs.getBoolean("blockads", false));
        ads.setOnCheckedChangeListener((v, ch) ->
                prefs.edit().putBoolean("blockads", ch).apply());
        LinearLayout adsRow = new LinearLayout(this);
        adsRow.setOrientation(LinearLayout.HORIZONTAL);
        adsRow.setGravity(Gravity.CENTER_VERTICAL);
        adsRow.addView(ads, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(adsRow);

        // --- тёмное оформление сайтов ---
        Switch fd = new Switch(this);
        fd.setText("Тёмное оформление сайтов (algorithmic dark)");
        fd.setTextColor(Ui.TXT);
        fd.setChecked(prefs.getBoolean("forcedark", true));
        fd.setOnCheckedChangeListener((v, ch) ->
                prefs.edit().putBoolean("forcedark", ch).apply());
        LinearLayout fdRow = new LinearLayout(this);
        fdRow.setOrientation(LinearLayout.HORIZONTAL);
        fdRow.setGravity(Gravity.CENTER_VERTICAL);
        fdRow.addView(fd, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(fdRow);

        Button lists = new Button(this);
        lists.setText("Списки фильтров (по одному URL на строку)");
        lists.setAllCaps(false);
        lists.setOnClickListener(v -> {
            EditText le = new EditText(this);
            le.setText(FilterEngine.get(this).lists());
            le.setHint("https://...");
            le.setTextColor(Ui.TXT);
            le.setMinLines(4);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Списки фильтров")
                    .setView(le)
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Сохранить", (d, w) -> {
                        FilterEngine.get(this).addLists(le.getText().toString());
                        Toast.makeText(this, "Списки обновляются в фоне",
                                Toast.LENGTH_SHORT).show();
                    })
                    .show();
        });
        col.addView(lists);

        // --- масштаб интерфейса ---
        // --- Liquid Motion (3.7.0) ---
        // --- 3.8.1: темы оформления ---
        col.addView(section("Тема оформления"));
        final TextView themeRow = new TextView(this);
        themeRow.setText("Тема: " + Ui.THEME_NAMES[Math.max(0, Math.min(Ui.themeId, Ui.THEME_NAMES.length - 1))]);
        themeRow.setTextColor(Ui.TXT);
        themeRow.setTextSize(15);
        themeRow.setPadding(dp(4), dp(12), dp(4), dp(12));
        themeRow.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Тема оформления")
                .setItems(Ui.THEME_NAMES, (d, which) -> {
                    if (which == Ui.CUSTOM) { askCustomColors(); return; }   // 3.8.5
                    Ui.setTheme(which, prefs);
                    recreate();
                })
                .show());
        col.addView(themeRow);

        // --- 3.8.5: сон вкладок (настройка, не кнопка на экране) ---
        col.addView(section("Сон вкладок"));
        final String[] sleepNames = {"Выключен", "Через 15 минут", "Через 30 минут", "Через 60 минут"};
        final int[] sleepVals = {0, 15, 30, 60};
        final TextView sleepRow = new TextView(this);
        int sm = prefs.getInt("sleep_min", 0);
        int si = 0;
        for (int i = 0; i < sleepVals.length; i++) if (sleepVals[i] == sm) si = i;
        sleepRow.setText("Неактивные вкладки выгружаются: " + sleepNames[si]);
        sleepRow.setTextColor(Ui.TXT);
        sleepRow.setTextSize(15);
        sleepRow.setPadding(dp(4), dp(12), dp(4), dp(12));
        sleepRow.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Сон вкладок")
                .setItems(sleepNames, (d, which) -> {
                    prefs.edit().putInt("sleep_min", sleepVals[which]).apply();
                    sleepRow.setText("Неактивные вкладки выгружаются: " + sleepNames[which]);
                })
                .show());
        col.addView(sleepRow);

        col.addView(section("Liquid Motion"));
        addLq(col, "Интенсивность стекла", "lq_glass", 60);
        addLq(col, "Плотность стекла", "lq_tint", 69);   // 3.8.5
        addLq(col, "Упругость пружин", "lq_spring", 50);
        addLq(col, "Скорость анимаций", "lq_speed", 50);
        addLq(col, "Эластичность", "lq_elastic", 50);
        addBlurHz(col);
        final android.content.SharedPreferences lpx = getSharedPreferences(LiquidMotion.PREFS, MODE_PRIVATE);
        final CheckBox rf = new CheckBox(this);
        rf.setText("Преломление краёв стекла (Android 13+)");
        rf.setChecked(lpx.getBoolean("lq_refract", true));
        rf.setOnCheckedChangeListener((v, ch) -> lpx.edit().putBoolean("lq_refract", ch).apply());
        col.addView(rf);
        final CheckBox db = new CheckBox(this);
        db.setText("Живой фон: обновлять размытие (Android 12+)");
        db.setChecked(lpx.getBoolean("lq_dynblur", true));
        db.setOnCheckedChangeListener((v, ch) -> lpx.edit().putBoolean("lq_dynblur", ch).apply());
        col.addView(db);
        final CheckBox hap = new CheckBox(this);
        hap.setText("Виброотклик");
        hap.setChecked(getSharedPreferences(LiquidMotion.PREFS, MODE_PRIVATE).getBoolean("lq_haptic", true));
        hap.setOnCheckedChangeListener((v, ch) ->
                getSharedPreferences(LiquidMotion.PREFS, MODE_PRIVATE).edit().putBoolean("lq_haptic", ch).apply());
        col.addView(hap);

        col.addView(section("Масштаб интерфейса"));
        final TextView scLbl = section("100%");
        SeekBar sb = new SeekBar(this);
        sb.setMax(6);
        float cur = prefs.getFloat("uiscale", 1f);
        sb.setProgress(Math.max(0, Math.min(6, Math.round((cur - 0.8f) / 0.1f))));
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                float v = 0.8f + p * 0.1f;
                scLbl.setText(Math.round(v * 100) + "%");
                if (fromUser) prefs.edit().putFloat("uiscale", v).apply();
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        col.addView(sb);
        col.addView(scLbl);

        // --- масштаб страниц ---
        col.addView(section("Масштаб страниц"));
        final TextView pzLbl = section("100%");
        SeekBar pz = new SeekBar(this);
        pz.setMax(15);
        int curZ = prefs.getInt("pagezoom", 100);
        pz.setProgress(Math.max(0, Math.min(15, (curZ - 50) / 10)));
        pz.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                int v = 50 + p * 10;
                pzLbl.setText(v + "%");
                if (fromUser) prefs.edit().putInt("pagezoom", v).apply();
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        col.addView(pz);
        col.addView(pzLbl);

        // --- чистка ---
        Button clear = new Button(this);
        clear.setText("Очистить кэш и куки");
        clear.setAllCaps(false);
        clear.setOnClickListener(v -> {
            try {
                CookieManager cm = CookieManager.getInstance();
                cm.removeAllCookies(null);
                cm.flush();
            } catch (Exception ignored) {}
            deleteDir(getCacheDir());
            Toast.makeText(this, "Очищено", Toast.LENGTH_SHORT).show();
        });
        col.addView(clear);

        TextView about = section("Nimbus 1.6 • личная открытая сборка\n"
                + "Исходный код не обфусцирован, лежит рядом с APK.\n"
                + "Поиск — Яндекс (только как поисковая строка, без scraping).\n"
                + "Иконка оригинальная, ничего не копирует.");
        about.setTextSize(12);
        about.setPadding(0, dp(24), 0, 0);
        col.addView(about);

        sv.addView(col);
        root.addView(sv);
        // edge-to-edge: шапка под статус-бар не заезжает
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            android.view.ViewGroup.MarginLayoutParams bl =
                    (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            bl.topMargin = top;
            bar.setLayoutParams(bl);
            col.setPadding(col.getPaddingLeft(), col.getPaddingTop(),
                    col.getPaddingRight(), bottom + dp(16));
            return insets;
        });
        Ui.actTheme(this); // 3.5.0
        setContentView(root);
        Ui.spawnConfetti(this); // 3.5.0 пасхалка
        Ui.morphIn(this);
        Ui.registerBack(this, () -> { if (!Ui.morphFinish(this)) finish(); }); // 3.6.0: экран растёт из иконки, которой его открыли
        drawChips();
    }

    private void drawChips() {
        chips.removeAllViews();
        String cur = prefs.getString("engine", DEFAULT_ENGINE);
        for (Map.Entry<String, String> e : engines.entrySet()) {
            TextView c = new TextView(this);
            c.setText(e.getKey());
            c.setTextSize(13);
            c.setGravity(Gravity.CENTER);
            c.setClickable(true);
            boolean sel = e.getValue().equals(cur);
            c.setTextColor(sel ? 0xFFFFFFFF : Ui.TXT2);
            GradientDrawable g = new GradientDrawable();
            g.setColor(sel ? Ui.ACC : Ui.SURF2);
            g.setCornerRadius(dp(16));
            c.setBackground(g);
            int h = dp(34);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, h);
            lp.setMargins(0, 0, dp(8), 0);
            int w = dp(14 + e.getKey().length() * 9);
            lp.width = Math.max(w, dp(70));
            c.setLayoutParams(lp);
            c.setOnClickListener(v -> {
                prefs.edit().putString("engine", e.getValue()).apply();
                drawChips();
                if ("Яндекс".equals(e.getKey())) eggTap(); // 3.5.0 пасхалка
            });
            chips.addView(c);
        }
    }

    private int eggTaps = 0;
    private final Handler eggReset = new Handler(Looper.getMainLooper());

    /** 3.5.0 пасхалка: три быстрых тапа по чипу «Яндекс» — светлая/тёмная тема
     *  и салют конфетти. Счёт гаснет через 1.5 с без тапов. */
    private void eggTap() {
        eggReset.removeCallbacksAndMessages(null);
        eggTaps++;
        eggReset.postDelayed(() -> eggTaps = 0, 1500);
        if (eggTaps < 3) return;
        eggTaps = 0;
        NimbusApp.add(this, "пасхалка: " + (Ui.light ? "возврат в тёмную тему" : "светлая тема + конфетти"));
        Ui.setLight(!Ui.light, prefs);
        Ui.confettiPending = true;
        recreate();
    }

    /** 3.8.5: свои цвета — акцент, фон, поверхность (hex). */
    private void askCustomColors() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        final String[] keys = {"custom_acc", "custom_bg", "custom_surf"};
        final String[] labels = {"Акцент (#RRGGBB)", "Фон (#RRGGBB)", "Поверхность (#RRGGBB)"};
        final int[] defs = {0xFFFA3E1E, 0xFF10131A, 0xFF191D26};
        final android.widget.EditText[] fields = new android.widget.EditText[3];
        for (int i = 0; i < 3; i++) {
            TextView l = new TextView(this);
            l.setText(labels[i]);
            l.setTextColor(Ui.TXT2);
            l.setTextSize(13);
            box.addView(l);
            fields[i] = new android.widget.EditText(this);
            fields[i].setSingleLine(true);
            fields[i].setTextColor(Ui.TXT);
            fields[i].setText(Ui.hex(prefs.getInt(keys[i], defs[i])));
            box.addView(fields[i]);
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Свои цвета")
                .setView(box)
                .setPositiveButton("Применить", (d, w) -> {
                    android.content.SharedPreferences.Editor ed = prefs.edit();
                    boolean bad = false;
                    for (int i = 0; i < 3; i++) {
                        int c = Ui.parseColor(fields[i].getText().toString().trim(), 0);   // 0 = не распознано
                        if (c == 0) { bad = true; c = defs[i]; }
                        ed.putInt(keys[i], c | 0xFF000000);
                    }
                    ed.apply();
                    if (bad) Toast.makeText(this, "Не распознан hex (#RRGGBB) — взят стандартный цвет", Toast.LENGTH_LONG).show();
                    Ui.setTheme(Ui.CUSTOM, prefs);
                    recreate();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private TextView section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Ui.TXT);
        t.setTextSize(15);
        t.setPadding(0, dp(12), 0, dp(10));
        return t;
    }

    private TextView btn(String s, float size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Ui.TXT);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(52),
                ViewGroup.LayoutParams.MATCH_PARENT));
        return t;
    }

    private static void deleteDir(File d) {
        if (d == null) return;
        File[] ch = d.listFiles();
        if (ch != null) for (File f : ch) {
            if (f.isDirectory()) deleteDir(f);
            else f.delete();
        }
    }

    private int dp(float v) { return Ui.dp(this, v); }

    private void addLq(final LinearLayout col, final String label, final String key, int def) {
        final android.content.SharedPreferences lp = getSharedPreferences(LiquidMotion.PREFS, MODE_PRIVATE);
        final TextView lbl = section(label + ": " + lp.getInt(key, def));
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(lp.getInt(key, def));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                lbl.setText(label + ": " + p);
                if (fromUser) lp.edit().putInt(key, p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(lbl);
        col.addView(sb);
    }

    /** Частота обновления blur: 15 / 30 / 60 Гц. */
    private void addBlurHz(final LinearLayout col) {
        final android.content.SharedPreferences lp = getSharedPreferences(LiquidMotion.PREFS, MODE_PRIVATE);
        final int[] hz = {15, 30, 60};
        int cur = lp.getInt("lq_blurhz", 30);
        int idx = cur >= 60 ? 2 : (cur >= 30 ? 1 : 0);
        final TextView lbl = section("Частота обновления blur: " + hz[idx] + " Гц");
        SeekBar sb = new SeekBar(this);
        sb.setMax(2);
        sb.setProgress(idx);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                lbl.setText("Частота обновления blur: " + hz[p] + " Гц");
                if (fromUser) lp.edit().putInt("lq_blurhz", hz[p]).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(lbl);
        col.addView(sb);
    }
}
