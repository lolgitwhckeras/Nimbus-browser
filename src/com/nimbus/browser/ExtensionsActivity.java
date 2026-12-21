package com.nimbus.browser;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Экран расширений: список, вкл/выкл, импорт .json из проводника. */
public class ExtensionsActivity extends Activity {

    private ExtensionEngine engine;
    private LinearLayout list;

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
        imp.setOnClickListener(v -> importDialog());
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
                + "{ \"name\": ..., \"matches\": [\"*://*.site.com/*\"],\n"
                + "  \"css\": [\"...\"], \"js\": [\"(function(){...})()\"], \"enabled\": true }\n"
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
        Ui.morphIn(this); // 3.6.0: экран растёт из иконки, которой его открыли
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

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(x.name);
            name.setTextColor(Ui.TXT);
            name.setTextSize(15);
            name.setTypeface(null, Typeface.BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            TextView mt = new TextView(this);
            mt.setText(TextUtils.join(", ", x.matches));
            mt.setTextColor(Ui.TXT2);
            mt.setTextSize(11);
            mt.setSingleLine(true);
            mt.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(name);
            info.addView(mt);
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
            list.addView(card, clp);
        }
    }

    private void importDialog() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, 42);
        } catch (Exception e) {
            Toast.makeText(this, "Не-openable", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 42 && res == RESULT_OK && data != null && data.getData() != null) {
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                engine.importFile("import", in);
                refresh();
                Toast.makeText(this, "Импортировано", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Не вышло: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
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
