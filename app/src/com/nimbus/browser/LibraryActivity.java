package com.nimbus.browser;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Библиотека 2.0: закладки и история одним экраном с переключателем.
 * Строка: фавиконка, заголовок, адрес (+дата для истории), крестик удаления.
 * Тап по строке открывает адрес в браузере.
 */
public class LibraryActivity extends Activity {

    private LinearLayout chips;
    private LinearLayout list;
    private TextView title;
    private int mode = 0; // 0 — закладки, 1 — история
    private final SimpleDateFormat fmt =
            new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());

    @Override
    public void onBackPressed() {
        if (!Ui.morphFinish(this)) super.onBackPressed();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mode = getIntent().getIntExtra("tab", 0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.SURF);
        bar.setPadding(dp(8), 0, dp(8), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(22);
        back.setTextColor(Ui.TXT);
        back.setGravity(Gravity.CENTER);
        back.setClickable(true);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        title = new TextView(this);
        title.setTextColor(Ui.TXT);
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(bar);

        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(chips, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), 0, dp(12), dp(16));
        sv.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv);

        // edge-to-edge: шапка под статус-бар, список над системной навигацией
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            android.view.ViewGroup.MarginLayoutParams bl =
                    (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            bl.topMargin = top;
            bar.setLayoutParams(bl);
            list.setPadding(list.getPaddingLeft(), 0,
                    list.getPaddingRight(), bottom + dp(12));
            return insets;
        });

        Ui.actTheme(this); // 3.5.0
        setContentView(root);
        Ui.spawnConfetti(this); // 3.5.0 пасхалка
        Ui.morphIn(this);
        Ui.registerBack(this, () -> { if (!Ui.morphFinish(this)) finish(); }); // 3.6.0: экран растёт из иконки, которой его открыли
        draw();
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private void draw() {
        chips.removeAllViews();
        chip("Закладки", 0);
        chip("История", 1);
        title.setText(mode == 0 ? "Закладки" : "История");

        list.removeAllViews();
        JSONArray a = mode == 0 ? Library.get(this).bookmarks() : Library.get(this).history();
        if (a.length() == 0) {
            TextView e = new TextView(this);
            e.setText(mode == 0
                    ? "Пока пусто. Добавьте страницу через меню браузера."
                    : "Пока пусто. Посещённые страницы появятся здесь.");
            e.setTextColor(Ui.TXT2);
            e.setTextSize(15);
            e.setPadding(dp(4), dp(16), dp(4), 0);
            list.addView(e);
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            try {
                list.addView(row(a.getJSONObject(i), mode == 1));
            } catch (Exception ignored) {}
        }
    }

    private void chip(String label, final int m) {
        TextView c = new TextView(this);
        c.setText(label);
        c.setTextSize(14);
        c.setSingleLine(true);
        int padx = dp(16);
        c.setPadding(padx, dp(9), padx, dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(m == mode ? Ui.ACC : Ui.SURF2);
        c.setBackground(g);
        c.setTextColor(m == mode ? Color_white() : Ui.TXT2);
        c.setClickable(true);
        c.setOnClickListener(v -> { mode = m; draw(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(8), 0);
        c.setLayoutParams(lp);
        chips.addView(c);
    }

    private int Color_white() { return 0xFFFFFFFF; }

    private View row(JSONObject o, boolean showDate) {
        String url = o.optString("u");
        String t = o.optString("t");
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setClickable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.SURF);
        g.setCornerRadius(dp(14));
        r.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        r.setLayoutParams(lp);
        int pad = dp(12);
        r.setPadding(pad, dp(10), pad, dp(10));

        ImageView fv = new ImageView(this);
        android.graphics.Bitmap b = Library.get(this).favicon(url);
        if (b != null) fv.setImageBitmap(b);
        else {
            fv.setImageResource(R.drawable.ic_file);
            fv.setColorFilter(Ui.TXT2);
        }
        int s = dp(24);
        fv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        r.addView(fv);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView tt = new TextView(this);
        tt.setText(t == null || t.isEmpty() ? url : t);
        tt.setTextColor(Ui.TXT);
        tt.setTextSize(15);
        tt.setSingleLine(true);
        tt.setEllipsize(TextUtils.TruncateAt.END);
        TextView uu = new TextView(this);
        uu.setText(url + (showDate && o.has("d")
                ? "  •  " + fmt.format(new Date(o.optLong("d"))) : ""));
        uu.setTextColor(Ui.TXT2);
        uu.setTextSize(12);
        uu.setSingleLine(true);
        uu.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(tt);
        col.addView(uu);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMargins(dp(10), 0, dp(10), 0);
        col.setLayoutParams(clp);
        r.addView(col);

        ImageView x = new ImageView(this);
        x.setImageResource(R.drawable.ic_close);
        x.setColorFilter(Ui.TXT2);
        x.setClickable(true);
        int xs = dp(36);
        x.setLayoutParams(new LinearLayout.LayoutParams(xs, xs));
        x.setPadding(dp(10), dp(11), dp(10), dp(11));
        x.setOnClickListener(v -> {
            if (mode == 0) Library.get(this).removeBookmark(url);
            else Library.get(this).removeHistory(url);
            draw();
        });
        r.addView(x);

        r.setOnClickListener(v -> {
            try {
                startActivity(new Intent(this, MainActivity.class)
                        .setAction(Intent.ACTION_VIEW)
                        .setData(Uri.parse(url)));
            } catch (Exception ignored) {}
        });
        return r;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
