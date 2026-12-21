package com.nimbus.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Экран загрузок в духе Яндекс.Браузера: чипы-фильтры (Все/Аудио/Документы/Прочее),
 * группировка по датам («СЕГОДНЯ, 3 ДЕКАБРЯ»), строка = плитка-тип + имя + «размер • хост»,
 * меню строки через ⋮, поиск по имени. Без гугловского DownloadManager — свой движок.
 */
public class DownloadsActivity extends Activity {

    private static final int C_ALL = 0, C_AUDIO = 1, C_DOC = 2, C_OTHER = 3;

    private LinearLayout list, chipsRow;
    private EditText searchEdit;
    private String filterId = "ALL";
    private String query = "";
    // ссылки на виджеты строк для точечного обновления
    private final java.util.HashMap<Long, TextView> subViews = new java.util.HashMap<>();
    private final java.util.HashMap<Long, TextView> nameViews = new java.util.HashMap<>();
    private final java.util.HashMap<Long, Integer> renderedStatus = new java.util.HashMap<>();
    private final Downloader.Listener refresh = item -> runOnUiThread(() -> {
        // 3.7.3: после выхода/уничтожения экрана ничего не трогаем
        if (isFinishing() || isDestroyed()) return;
        // на каждый прогресс-тик список НЕ пересобираем: пересобранная под
        // пальцем строка проглатывает тап. Меняем только текст, если статус тот же
        if (item != null
                && subViews.containsKey(item.id)
                && nameViews.containsKey(item.id)
                && Downloader.get(DownloadsActivity.this).get(item.id) != null
                && renderedStatus.getOrDefault(item.id, -1) == item.status) {
            TextView sv = subViews.get(item.id);
            TextView nv = nameViews.get(item.id);
            if (sv != null) sv.setText(cap(statusLine(item)));
            if (nv != null && nv.getText() != null
                    && !android.text.TextUtils.equals(item.name, nv.getText())) nv.setText(cap(item.name));
            return;
        }
        refreshList();
    });


    @Override
    public void onBackPressed() {
        if (!Ui.morphFinish(this)) super.onBackPressed();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        NimbusApp.add(this, "Загрузки: вход (onCreate)");
        NimbusApp.showCrashReport(this);
        NimbusApp.showFreezeReport(this);   // 3.7.5: диагностика прошлого зависания
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.SURF);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // ---- шапка ----
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        ImageView back = icon(R.drawable.ic_back, 22);
        back.setOnClickListener(v -> finish());
        bar.addView(wrap(back, dp(48)));

        TextView title = new TextView(this);
        title.setText("Загрузки");
        title.setTextColor(Ui.TXT);
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        ImageView search = icon(R.drawable.ic_search, 20);
        search.setColorFilter(Ui.TXT2);
        search.setOnClickListener(v -> toggleSearch());
        bar.addView(wrap(search, dp(48)));

        ImageView more = icon(R.drawable.ic_menu, 20);
        more.setColorFilter(Ui.TXT2);
        more.setOnClickListener(v -> topMenu());
        bar.addView(wrap(more, dp(48)));

        root.addView(bar);

        // ---- поиск ----
        searchEdit = new EditText(this);
        searchEdit.setHint("Поиск по загрузкам");
        searchEdit.setHintTextColor(Ui.TXT2);
        searchEdit.setTextColor(Ui.TXT);
        searchEdit.setTextSize(14);
        searchEdit.setSingleLine(true);
        searchEdit.setPadding(dp(16), dp(10), dp(16), dp(10));
        searchEdit.setVisibility(View.GONE);
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString().trim().toLowerCase(Locale.ROOT);
                refreshList();
            }
        });
        root.addView(searchEdit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- чипы ----
        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        chipsRow.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(chipsRow, new LinearLayout.LayoutParams(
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

        // edge-to-edge (Android 15+ форсится): шапка не должна лезть под системные панели
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            android.view.ViewGroup.MarginLayoutParams bl =
                    (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            bl.topMargin = top;
            bar.setLayoutParams(bl);
            list.setPadding(list.getPaddingLeft(), list.getPaddingTop(),
                    list.getPaddingRight(), bottom + dp(12));
            return insets;
        });

        Ui.actTheme(this); // 3.5.0
        setContentView(root);
        Ui.spawnConfetti(this); // 3.5.0 пасхалка
        Ui.morphIn(this);
        Ui.registerBack(this, () -> { if (!Ui.morphFinish(this)) finish(); }); // 3.6.0: экран растёт из иконки, которой его открыли
        drawChips();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Downloader.get(this).addListener(refresh);
        refreshList();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Downloader.get(this).removeListener(refresh);
    }

    @Override
    protected void onDestroy() {
        Downloader.get(this).removeListener(refresh);   // 3.7.3: слушатель не живёт после экрана
        super.onDestroy();
    }

    // ---- чипы ----

    private void drawChips() {
        chipsRow.removeAllViews();
        Object[][] defs = {
                {"ALL", "Все", R.drawable.ic_list, 0xFF9AA3B2},
                {"AUDIO", "Аудио", R.drawable.ic_audio, 0xFFE53935},
                {"DOC", "Документы", R.drawable.ic_doc, 0xFF42A5F5},
                {"OTHER", "Прочее", R.drawable.ic_file, 0xFF42A5F5},
        };
        for (Object[] d : defs) {
            final String id = (String) d[0];
            boolean sel = id.equals(filterId);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER);
            chip.setClickable(true);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            if (sel) {
                g.setColor(Ui.SURF2);
            } else {
                g.setColor(0x00000000);
                g.setStroke(dp(1), 0xFF2A3040);
            }
            chip.setBackground(g);
            chip.setPadding(dp(12), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(clp);

            ImageView ic = icon((Integer) d[2], 15);
            ic.setColorFilter((Integer) d[3]);
            chip.addView(ic);

            TextView lb = new TextView(this);
            lb.setText((String) d[1]);
            lb.setTextSize(13);
            lb.setTextColor(sel ? Ui.TXT : Ui.TXT2);
            lb.setPadding(dp(6), 0, 0, 0);
            chip.addView(lb);

            chip.setOnClickListener(v -> {
                filterId = id;
                drawChips();
                refreshList();
            });
            chipsRow.addView(chip);
        }
    }

    // ---- список ----

    private void refreshList() {
     try {
        subViews.clear();
        nameViews.clear();
        renderedStatus.clear();
        list.removeAllViews();
        List<Downloader.DownloadItem> items = Downloader.get(this).all();

        Map<String, List<Downloader.DownloadItem>> groups = new LinkedHashMap<>();
        for (Downloader.DownloadItem it : items) {
            if (!passFilter(it)) continue;
            String key = dayKey(it.id);
            List<Downloader.DownloadItem> g = groups.get(key);
            if (g == null) { g = new ArrayList<>(); groups.put(key, g); }
            g.add(it);
        }

        if (groups.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("Здесь пока пусто. Скачанные файлы появятся тут — с фильтрами и датами.");
            e.setTextColor(Ui.TXT2);
            e.setTextSize(14);
            e.setPadding(dp(8), dp(28), dp(8), 0);
            list.addView(e);
            return;
        }

        for (Map.Entry<String, List<Downloader.DownloadItem>> en : groups.entrySet()) {
            list.addView(header(dayLabel(en.getKey())));
            list.addView(divider());
            for (Downloader.DownloadItem it : en.getValue()) list.addView(row(it));
        }
     } catch (Exception e) {
        // экран загрузок не должен умирать из-за одной битой записи
        NimbusApp.add(this, "Загрузки: сбой списка " + e);
        list.removeAllViews();
        TextView e2 = new TextView(this);
        e2.setText("Сбой отображения списка. Отчёт — в меню (⋮) → Диагностика.");
        e2.setTextColor(Ui.TXT2);
        e2.setTextSize(14);
        e2.setPadding(dp(8), dp(28), dp(8), 0);
        list.addView(e2);
     }
    }

    private boolean passFilter(Downloader.DownloadItem it) {
        if (!query.isEmpty() && !it.name.toLowerCase(Locale.ROOT).contains(query)) return false;
        if (filterId.equals("ALL")) return true;
        int c = category(it);
        if (filterId.equals("AUDIO")) return c == C_AUDIO;
        if (filterId.equals("DOC")) return c == C_DOC;
        return c == C_OTHER;
    }

    private static int category(Downloader.DownloadItem it) {
        String m = it.mime == null ? "" : it.mime.toLowerCase(Locale.ROOT);
        if (m.startsWith("audio/")) return C_AUDIO;
        if (m.startsWith("video/") || m.startsWith("image/")) return C_OTHER;
        if (m.startsWith("application/pdf") || m.startsWith("text/")
                || m.startsWith("application/msword")
                || m.startsWith("application/vnd.openxmlformats-officedocument")
                || m.startsWith("application/vnd.oasis.opendocument")
                || m.equals("application/epub+zip") || m.equals("application/rtf")) return C_DOC;
        return C_OTHER;
    }

    private static int typeIcon(Downloader.DownloadItem it) {
        if (it.status == Downloader.ST_ERROR) return R.drawable.ic_refresh;
        int c = category(it);
        if (c == C_AUDIO) return R.drawable.ic_audio;
        if (c == C_DOC) return R.drawable.ic_doc;
        return R.drawable.ic_file;
    }

    private static int typeTint(Downloader.DownloadItem it) {
        if (it.status == Downloader.ST_ERROR) return 0xFF9AA3B2;
        int c = category(it);
        if (c == C_AUDIO) return 0xFFE53935;
        if (c == C_DOC) return 0xFF42A5F5;
        return 0xFF90A4AE;
    }

    private View row(final Downloader.DownloadItem it) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(10), dp(2), dp(10));

        FrameLayout tile = new FrameLayout(this);
        GradientDrawable tg = new GradientDrawable();
        tg.setColor(Ui.SURF2);
        tg.setCornerRadius(dp(10));
        tile.setBackground(tg);
        tile.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        ImageView ti = icon(typeIcon(it), 19);
        ti.setColorFilter(typeTint(it));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.gravity = Gravity.CENTER;
        tile.addView(ti, tl);
        row.addView(tile);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(12), 0, dp(8), 0);
        TextView name = new TextView(this);
        name.setText(cap(it.name));   // 3.7.6: см. cap()
        name.setTextColor(Ui.TXT);
        name.setTextSize(15);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView sub = new TextView(this);
        sub.setTextSize(12);
        sub.setPadding(0, dp(3), 0, 0);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setText(cap(statusLine(it)));
        sub.setTextColor(subColor(it));
        subViews.put(it.id, sub);
        nameViews.put(it.id, name);
        renderedStatus.put(it.id, it.status);
        mid.addView(name);
        mid.addView(sub);
        row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView m = icon(R.drawable.ic_menu, 16);
        m.setColorFilter(Ui.TXT2);
        m.setOnClickListener(v -> rowMenu(it));
        row.addView(wrap(m, dp(40)));

        // тап по самой строке: пауза/продолжение либо «чем открыть»
        row.setOnClickListener(v -> rowTap(it));

        return row;
    }

    /** 3.7.6: строка для TextView не длиннее 200 символов. Измерение длинного текста идёт на главном потоке. */
    private static CharSequence cap(String s) {
        if (s == null) return "";
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    private String statusLine(Downloader.DownloadItem it) {
        String host = "";
        try {
            Uri u = Uri.parse(it.url);
            if (u.getHost() != null) host = u.getHost();
        } catch (Exception ignored) {}
        String size = Ui.fmtBytes(it.total > 0 ? it.total : it.received);
        switch (it.status) {
            case Downloader.ST_RUNNING:
                return it.total > 0
                        ? (it.received * 100 / it.total) + "% • " + Ui.fmtBytes(it.received) + " / " + size
                        : Ui.fmtBytes(it.received) + " • " + host;
            case Downloader.ST_QUEUED:
                return "В очереди…";
            case Downloader.ST_PAUSED:
                return "Пауза • " + Ui.fmtBytes(it.received) + (host.isEmpty() ? "" : " • " + host);
            case Downloader.ST_DONE:
                return size + (host.isEmpty() ? "" : " • " + host);
            default:
                String why = it.error == null ? "" : it.error.split("\\n")[0].trim();
                if (why.length() > 48) why = why.substring(0, 48);
                return (it.total > 0 ? size : Ui.fmtBytes(it.received))
                        + (why.isEmpty() ? " • Ошибка загрузки" : " • Сбой • " + why);
        }
    }

    private static int subColor(Downloader.DownloadItem it) {
        if (it.status == Downloader.ST_RUNNING || it.status == Downloader.ST_QUEUED) return Ui.ACC2;
        return Ui.TXT2;
    }

    // Тап по строке: идёт/в очереди — на паузу; на паузе/ошибка — продолжить;
    // готов — способы открыть (системный выбор: APK уйдёт в установщик).
    private void rowTap(Downloader.DownloadItem it) {
        NimbusApp.add(this, "тап по строке: " + it.name + " st=" + it.status);
        try {
            switch (it.status) {
                case Downloader.ST_DONE:
                    Downloader.get(this).open(it);
                    break;
                case Downloader.ST_RUNNING:
                case Downloader.ST_QUEUED:
                    Downloader.get(this).pause(it.id);
                    break;
                default:
                    Downloader.get(this).resume(it.id);
                    break;
            }
        } catch (Exception e) {
            NimbusApp.add(this, "тап: сбой: " + e);
        }
    }

    private void rowMenu(final Downloader.DownloadItem it) {
        List<String> actions = new ArrayList<>();
        if (it.status == Downloader.ST_DONE) actions.add("Открыть");
        if (it.status == Downloader.ST_RUNNING) actions.add("Пауза");
        if (it.status == Downloader.ST_PAUSED || it.status == Downloader.ST_ERROR) actions.add("Продолжить");
        boolean ck = it.error != null
                && it.error.toLowerCase(Locale.ROOT).contains("роботов");
        actions.add(ck ? "Пройти проверку в браузере" : "Открыть в браузере");
        actions.add("Удалить");
        String[] arr = actions.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(it.name)
                .setAdapter(new Ui.MenuAdapter(this, arr), (d, which) -> {
                    String a = arr[which];
                    NimbusApp.add(this, "меню строки: " + a + " · " + it.name);
                    if (a.equals("Открыть")) Downloader.get(this).open(it);
                    else if (a.equals("Открыть в браузере")
                            || a.equals("Пройти проверку в браузере")) {
                        // обходной путь для ссылок, которые WAF отдаёт только
                        // «родному» браузерному запросу
                        Intent bi = new Intent(this, MainActivity.class)
                                .setAction(Intent.ACTION_VIEW)
                                .setData(Uri.parse(it.url));
                        bi.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(bi);
                        if (a.equals("Пройти проверку в браузере")) watchCheckpoint(it);
                    }
                    else if (a.equals("Пауза")) Downloader.get(this).pause(it.id);
                    else if (a.equals("Продолжить")) Downloader.get(this).resume(it.id);
                    else { Downloader.get(this).cancel(it.id); refreshList(); }
                })
                .show();
    }

    // Handler создаётся лениво: в конструкторе активити базовый контекст ещё
    // не прикреплён, и getMainLooper() в поле давал NPE («Unable to
    // instantiate activity») — экран загрузок падал при каждом входе.
    private android.os.Handler watchHandler;

    private android.os.Handler watchHandler() {
        if (watchHandler == null)
            watchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        return watchHandler;
    }

    // страница в вкладке решает bot-check (Vercel/captcha); как только куки сайта
    // изменились — проверка пройдена, продолжаем загрузку автоматически
    private void watchCheckpoint(final Downloader.DownloadItem it) {
        final String before = cookieOf(it.url);
        Toast.makeText(this, "Открываю страницу. Как только проверка будет пройдена, "
                + "загрузка продолжится сама", Toast.LENGTH_LONG).show();
        watchHandler().post(new Runnable() {
            int left = 25; // 25 шагов по 2 c
            @Override public void run() {
                Downloader.DownloadItem cur =
                        Downloader.get(DownloadsActivity.this).get(it.id);
                if (cur == null || cur.status == Downloader.ST_DONE
                        || cur.status == Downloader.ST_RUNNING) return;
                String now = cookieOf(it.url);
                if (now != null && !now.equals(before)) {
                    Downloader.get(DownloadsActivity.this).resume(it.id);
                    Toast.makeText(DownloadsActivity.this,
                            "Проверка пройдена — возобновляю загрузку",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (left-- > 0) watchHandler.postDelayed(this, 2000);
            }
        });
    }

    private static String cookieOf(String url) {
        try { return android.webkit.CookieManager.getInstance().getCookie(url); }
        catch (Exception e) { return null; }
    }

    private void topMenu() {
        new AlertDialog.Builder(this)
                .setTitle("Загрузки")
                .setAdapter(new Ui.MenuAdapter(this,
                                new String[]{"Очистить завершённые",
                                        "Диагностика", "Закрыть"}),
                        (d, which) -> {
                            if (which == 0) { Downloader.get(this).clearFinished(); refreshList(); }
                            else if (which == 1) showDiagnostics();
                            else finish();
                        })
                .show();
    }

    // чёрный ящик: журнал действий и последний вылет — прислать скриншотом,
    // и причина «вылета без logcat» станет конкретной
    private void showDiagnostics() {
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(11);
        int pad = dp(16);
        tv.setPadding(pad, pad, pad, pad);
        String text = NimbusApp.reportText(this);
        tv.setText(text);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("Диагностика (загрузки)")
                .setView(sv)
                .setNeutralButton("Копировать", (d, w) -> NimbusApp.copyReport(this, text))
                .setPositiveButton("Закрыть", null)
                .show();
    }

    private void toggleSearch() {
        if (searchEdit.getVisibility() == View.VISIBLE) {
            searchEdit.setVisibility(View.GONE);
            searchEdit.setText("");
        } else {
            searchEdit.setVisibility(View.VISIBLE);
            searchEdit.requestFocus();
        }
    }

    // ---- заголовки дат ----

    private static String dayKey(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return String.format(Locale.ROOT, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
    }

    private String dayLabel(String key) {
        Calendar c = Calendar.getInstance();
        Calendar today = Calendar.getInstance();
        Calendar yest = Calendar.getInstance();
        yest.add(Calendar.DAY_OF_YEAR, -1);
        String df = new SimpleDateFormat("d MMMM", new Locale("ru", "RU")).format(c.getTime())
                .toUpperCase(Locale.ROOT);
        if (dayKey(System.currentTimeMillis()).equals(key)) return "СЕГОДНЯ, " + df;
        if (dayKey(yest.getTimeInMillis()).equals(key)) return "ВЧЕРА, " + df;
        return df;
    }

    private View header(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Ui.TXT2);
        t.setTextSize(12);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(dp(4), dp(14), 0, dp(8));
        return t;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0xFF232937);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.setMargins(0, 0, 0, dp(4));
        v.setLayoutParams(lp);
        return v;
    }

    // ---- утилиты ----

    private ImageView icon(int res, float sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int s = dp(sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        iv.setColorFilter(Ui.TXT);
        iv.setClickable(true);
        return iv;
    }

    private View wrap(View v, int size) {
        FrameLayout f = new FrameLayout(this);
        f.setLayoutParams(new LinearLayout.LayoutParams(size,
                ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        f.addView(v, flp);
        return f;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
