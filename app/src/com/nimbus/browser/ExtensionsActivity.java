package com.nimbus.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Экран расширений 2.0: карточки, вкл/выкл, сайты, JSON-редактор, журнал, импорт и экспорт. */
public class ExtensionsActivity extends Activity {

    private static final int REQ_IMPORT = 42;
    private static final int REQ_EXPORT = 43;

    private ExtensionEngine engine;
    private LinearLayout list;
    private ExtensionEngine.Ext exportExt;

    @Override
    public void onBackPressed() {
        if (!Ui.morphFinish(this)) super.onBackPressed();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        engine = new ExtensionEngine(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.SURF);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Ui.SURF);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(8), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        TextView back = btn("←", 20);
        back.setOnClickListener(v -> finish());
        TextView title = new TextView(this);
        title.setText("Расширения");
        title.setTextColor(Ui.TXT);
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        bar.addView(back);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        TextView imp = btn("＋ Импорт", 13);
        imp.setOnClickListener(v -> importPick());
        bar.addView(imp);
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(12), dp(12), dp(24));

        TextView hint = new TextView(this);
        hint.setText("Формат Nimbus-расширений — .json:\n"
                + "{ \"id\": \"...\", \"name\": \"...\", \"version\": \"1.0\", \"author\": \"...\",\n"
                + "  \"description\": \"...\", \"icon\": \"🧩\",\n"
                + "  \"matches\": [\"*://*.site.com/*\"], \"exclude_matches\": [],\n"
                + "  \"run_at\": \"document_idle\",\n"
                + "  \"css\": [\"...\"], \"js\": [\"(function(){...})()\"], \"enabled\": true }\n"
                + "Старые файлы работают без изменений. Нажми на расширение — меню действий.\n"
                + "Файлы: " + engine.dir().getAbsolutePath());
        hint.setTextColor(Ui.TXT2);
        hint.setTextSize(12);
        hint.setPadding(dp(4), 0, dp(4), dp(12));
        col.addView(hint);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);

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
                    col.getPaddingRight(), bottom + dp(24));
            return insets;
        });
        Ui.actTheme(this); // 3.5.0
        setContentView(root);
        Ui.spawnConfetti(this); // 3.5.0 пасхалка
        Ui.morphIn(this);
        Ui.registerBack(this, () -> { if (!Ui.morphFinish(this)) finish(); }); // 3.6.0: экран растёт из иконки
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        List<ExtensionEngine.Ext> exts = engine.list();
        if (exts.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("Расширений нет. Импортируй .json или кидай файлы в папку выше.");
            e.setTextColor(Ui.TXT2);
            list.addView(e);
            return;
        }
        for (final ExtensionEngine.Ext x : exts) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable g = new GradientDrawable();
            g.setColor(Ui.SURF2);
            g.setCornerRadius(dp(14));
            card.setBackground(g);
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, 0, 0, dp(10));

            TextView icon = new TextView(this);
            icon.setText(x.icon);
            icon.setTextSize(20);
            icon.setGravity(Gravity.CENTER);
            card.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(10), 0, dp(8), 0);
            TextView name = new TextView(this);
            name.setText(x.name);
            name.setTextColor(Ui.TXT);
            name.setTextSize(15);
            name.setTypeface(null, Typeface.BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            String meta = "v" + x.version + (x.author.isEmpty() ? "" : " · " + x.author)
                    + " · " + runLabel(x.runAt);
            TextView mt = new TextView(this);
            mt.setText(meta);
            mt.setTextColor(Ui.TXT2);
            mt.setTextSize(11);
            mt.setSingleLine(true);
            mt.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(name);
            info.addView(mt);
            if (!x.description.isEmpty()) {
                TextView d = new TextView(this);
                d.setText(x.description);
                d.setTextColor(Ui.TXT2);
                d.setTextSize(12);
                d.setMaxLines(2);
                d.setEllipsize(TextUtils.TruncateAt.END);
                info.addView(d);
            }
            String sites = "сайты: " + TextUtils.join(", ", x.matches);
            if (!x.excludes.isEmpty()) sites += " · кроме: " + TextUtils.join(", ", x.excludes);
            if (!x.disabledSites.isEmpty()) sites += " · выкл. на " + x.disabledSites.size();
            TextView st = new TextView(this);
            st.setText(sites);
            st.setTextColor(Ui.TXT2);
            st.setTextSize(11);
            st.setSingleLine(true);
            st.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(st);
            card.addView(info, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Switch sw = new Switch(this);
            sw.setChecked(x.enabled);
            sw.setOnCheckedChangeListener((v, ch) -> {
                engine.setEnabled(x.file, ch);
                refresh();
                Toast.makeText(this, (ch ? "Вкл: " : "Выкл: ") + x.name,
                        Toast.LENGTH_SHORT).show();
            });
            card.addView(sw);
            card.setOnClickListener(v -> optionsDialog(x));
            list.addView(card, clp);
        }
    }

    private static String runLabel(String runAt) {
        if (ExtensionEngine.RUN_START.equals(runAt)) return "при старте";
        if (ExtensionEngine.RUN_END.equals(runAt)) return "после разбора DOM";
        return "после загрузки";
    }

    private void optionsDialog(final ExtensionEngine.Ext x) {
        final String[] items = {"Сайты: исключения", "Редактировать JSON", "Дублировать",
                "Экспорт", "Журнал ошибок", "Обновить из файла"};
        new AlertDialog.Builder(this).setTitle(x.name).setItems(items, (d, which) -> {
            switch (which) {
                case 0: sitesDialog(x); break;
                case 1: jsonDialog(x); break;
                case 2:
                    try {
                        engine.duplicate(x);
                        refresh();
                        toast("Создана копия");
                    } catch (Exception ex) {
                        toast("Не вышло: " + ex.getMessage());
                    }
                    break;
                case 3: startExport(x); break;
                case 4: journalDialog(); break;
                case 5: importPick(); break;
                default: break;
            }
        }).show();
    }

    private void sitesDialog(final ExtensionEngine.Ext x) {
        final List<String> disabled = new ArrayList<>(x.disabledSites);
        Collections.sort(disabled);
        List<String> labels = new ArrayList<>();
        labels.add("＋ Выключить на сайте…");
        for (String h : disabled) labels.add("✕ " + h + " — включить обратно");
        new AlertDialog.Builder(this).setTitle("Сайты: " + x.name)
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    if (w == 0) {
                        addSiteDialog(x);
                    } else {
                        engine.setSiteOff(x, disabled.get(w - 1), false);
                        refresh();
                        toast("Включено обратно: " + disabled.get(w - 1));
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void addSiteDialog(final ExtensionEngine.Ext x) {
        final EditText et = new EditText(this);
        et.setHint("example.com");
        et.setTextColor(Ui.TXT);
        et.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle("Выключить на сайте")
                .setMessage("Хост без https:// и пути. Поддомены тоже выключаются.")
                .setView(et)
                .setPositiveButton("Выключить", (d, w) -> {
                    String h = et.getText().toString();
                    if (h.trim().isEmpty()) { toast("Пустой адрес"); return; }
                    engine.setSiteOff(x, h, true);
                    refresh();
                    toast("Выключено на " + h.trim());
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void jsonDialog(final ExtensionEngine.Ext x) {
        final EditText et = new EditText(this);
        et.setTypeface(Typeface.MONOSPACE);
        et.setTextSize(12);
        et.setTextColor(Ui.TXT);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setMinLines(14);
        et.setHorizontallyScrolling(true);
        try {
            et.setText(engine.readRaw(x));
        } catch (Exception ex) {
            toast("Не открылось: " + ex.getMessage());
            return;
        }
        ScrollView sv = new ScrollView(this);
        sv.setPadding(dp(12), dp(4), dp(12), 0);
        sv.addView(et);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("JSON: " + x.name)
                .setView(sv)
                .setNeutralButton("Проверить", null)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null)
                .create();
        dlg.setOnShowListener(d -> {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String err = ExtensionEngine.syntaxError(et.getText().toString());
                toast(err == null ? "JSON корректен" : err);
            });
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                try {
                    engine.saveRaw(x, et.getText().toString());
                    refresh();
                    dlg.dismiss();
                    toast("Сохранено");
                } catch (Exception ex) {
                    toast("Не сохранено: " + ex.getMessage());
                }
            });
        });
        dlg.show();
    }

    private void journalDialog() {
        List<String> lines = ExtensionEngine.journalLines();
        StringBuilder sb = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) sb.append(lines.get(i)).append('\n');
        TextView tv = new TextView(this);
        tv.setText(lines.isEmpty() ? "Ошибок нет." : sb.toString());
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(11);
        tv.setTextColor(Ui.TXT);
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        tv.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("Журнал расширений")
                .setView(sv)
                .setNeutralButton("Очистить", (d, w) -> {
                    ExtensionEngine.clearJournal();
                    toast("Журнал очищен");
                })
                .setPositiveButton("Закрыть", null)
                .show();
    }

    private void importPick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            toast("Выбор файла недоступен");
        }
    }

    private void startExport(ExtensionEngine.Ext x) {
        exportExt = x;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, x.id + ".json");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (Exception e) {
            toast("Сохранение недоступно");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_IMPORT) {
            byte[] bytes;
            try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                bytes = readLimited(in);
            } catch (Exception e) {
                toast("Не прочитано: " + e.getMessage());
                return;
            }
            confirmInstall(bytes);
        } else if (req == REQ_EXPORT && exportExt != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                out.write(engine.exportBytes(exportExt));
                toast("Экспортировано");
            } catch (Exception e) {
                toast("Не сохранено: " + e.getMessage());
            }
        }
    }

    /** Проверка перед установкой: что расширение делает и какие у него права. */
    private void confirmInstall(final byte[] bytes) {
        final ExtensionEngine.Ext e;
        final ExtensionEngine.Ext existing;
        try {
            e = ExtensionEngine.check(bytes);
            existing = engine.existingFor(bytes);
        } catch (Exception ex) {
            toast("Не установлено: " + ex.getMessage());
            return;
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(8), dp(16), dp(8));

        if (existing != null) {
            TextView up = text("Это обновление «" + existing.name + "». Вкл/выкл и исключения сайтов сохранятся.", 13, Ui.TXT);
            col.addView(up);
        }
        String rights = "Имя: " + e.name + "\n"
                + "ID: " + e.id + "\n"
                + "Версия: " + e.version + (e.author.isEmpty() ? "" : " · " + e.author) + "\n"
                + (e.description.isEmpty() ? "" : e.description + "\n")
                + "Запуск: " + runLabel(e.runAt) + "\n\n"
                + "Сайты: " + TextUtils.join(", ", e.matches) + "\n"
                + "Исключения: " + (e.excludes.isEmpty() ? "нет" : TextUtils.join(", ", e.excludes)) + "\n"
                + "CSS: " + e.css.size() + " блок(ов). JS: " + e.js.size()
                + " блок(ов), выполняется внутри страниц.\n"
                + "Оформление браузера: " + (e.ui != null ? "да (палитра и иконки меню)" : "нет") + "\n\n"
                + "Доступа к Android API, файлам и приватным данным браузера расширение не получает.";
        col.addView(text(rights, 13, Ui.TXT2));
        if (e.ui != null) {
            col.addView(text("Предпросмотр темы", 12, Ui.TXT));
            col.addView(themePreview(e.ui));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(col);

        new AlertDialog.Builder(this)
                .setTitle(existing != null ? "Обновить расширение?" : "Установить расширение?")
                .setView(sv)
                .setPositiveButton(existing != null ? "Обновить" : "Установить", (d, w) -> {
                    try {
                        engine.install(bytes);
                        refresh();
                        toast("Готово: " + e.name);
                    } catch (Exception ex) {
                        toast("Не установлено: " + ex.getMessage());
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private View themePreview(JSONObject ui) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        String[] keys = {"bg", "surface", "surface2", "accent", "text"};
        for (String k : keys) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            View chip = new View(this);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dp(8));
            int c = 0xFF808080;
            String hex = ui.optString(k, "");
            if (!hex.isEmpty()) {
                try { c = Color.parseColor(hex); } catch (Exception ignored) {}
            }
            gd.setColor(c);
            chip.setBackground(gd);
            cell.addView(chip, new LinearLayout.LayoutParams(dp(36), dp(36)));
            TextView lbl = text(k, 10, Ui.TXT2);
            lbl.setGravity(Gravity.CENTER);
            cell.addView(lbl);
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    private static byte[] readLimited(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
            if (bo.size() > ExtensionEngine.MAX_BYTES) throw new IllegalArgumentException("файл больше 512 КБ");
        }
        return bo.toByteArray();
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private TextView btn(String s, float size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Ui.TXT);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.SURF2);
        g.setCornerRadius(dp(10));
        t.setBackground(g);
        int h = dp(34);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                Math.max(h, dp(10 + s.length() * 8)), h));
        return t;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
