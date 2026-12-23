package com.nimbus.browser;

import android.app.Application;
import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Приложение с «чёрным ящиком». На устройстве нет logcat, а 3.0.5 вылетала
 * без понятной причины («кинуло в Яндекс, потом выбросило из браузера»).
 * Теперь все ключевые действия записи в actions.log, а последний вылет —
 * в last_crash.txt с полным стеком. Смотрится в Загрузках → меню → Диагностика.
 */
public class NimbusApp extends Application {

    private static final Object LOCK = new Object();

    @Override
    public void onCreate() {
        super.onCreate();
        add(this, "=== запуск ===");
        startFreezeWatch(this);      // 3.7.4: наблюдатель зависаний главного потока
        Ui.restoreTheme(this); // 3.5.0: возвращаем сохранённую тему (пасхалка)
        final Context ctx = this;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                File f = new File(ctx.getFilesDir(), "last_crash.txt");
                FileOutputStream fo = new FileOutputStream(f, false);
                String head = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",
                        java.util.Locale.US).format(new Date())
                        + "  поток: " + t.getName() + "\n";
                fo.write(head.getBytes("UTF-8"));
                fo.write(sw.toString().getBytes("UTF-8"));
                fo.close();
                add(ctx, "!!! ВЫЛЕТ: " + t.getName() + ": " + e);
            } catch (Exception ignored) {}
            if (prev != null) {
                try { prev.uncaughtException(t, e); } catch (Exception ignored) {}
            }
        });
    }

    // ---- 3.7.5: наблюдатель зависаний главного потока ----
    private static volatile long pongAt = System.currentTimeMillis();
    private static boolean freezeWatchOn = false;

    /** Если главный поток не отвечает >2 с, его стек пишется в last_freeze.txt. */
    static void startFreezeWatch(final Context ctx) {
        if (freezeWatchOn) return;
        freezeWatchOn = true;
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        final Thread mainThread = android.os.Looper.getMainLooper().getThread();
        final Context app = ctx.getApplicationContext();
        main.post(new Runnable() {
            @Override public void run() {
                pongAt = System.currentTimeMillis();
                main.postDelayed(this, 500);
            }
        });
        Thread w = new Thread(() -> {
            boolean written = false;
            while (true) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                long lag = System.currentTimeMillis() - pongAt;
                if (lag < 2000) { written = false; continue; }
                if (written) continue;          // одна запись на один эпизод зависания
                written = true;
                try { writeFreeze(app, mainThread, lag); } catch (Throwable ignored) {}
            }
        }, "nimbus-freeze-watch");
        w.setDaemon(true);
        w.start();
    }

    private static void writeFreeze(Context app, Thread mainThread, long lag) throws Exception {
        StackTraceElement[] st = mainThread.getStackTrace();
        StringBuilder sb = new StringBuilder();
        sb.append("Nimbus ").append(appVersion(app)).append("\n");
        sb.append("Зависание главного потока: ").append(lag).append(" мс\n");
        sb.append("Время: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                .format(new Date())).append("\n\nСтек главного потока:\n");
        for (int i = 0; i < st.length && i < 60; i++) sb.append("\tat ").append(st[i]).append('\n');
        FileOutputStream fo = new FileOutputStream(new File(app.getFilesDir(), "last_freeze.txt"), false);
        fo.write(sb.toString().getBytes("UTF-8"));
        fo.close();
        add(app, "!!! ЗАВИС главного потока " + lag + " мс: стек записан");
    }

    private static String appVersion(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) { return "?"; }
    }

    /** Показывает диагностику прошлого зависания один раз (как авто-отчёт о вылете). */
    public static void showFreezeReport(final android.app.Activity act) {
        final File f = new File(act.getFilesDir(), "last_freeze.txt");
        if (!f.exists()) return;
        final String text;
        try {
            byte[] b = new byte[(int) Math.min(f.length(), 20000)];
            FileInputStream fi = new FileInputStream(f);
            int n = fi.read(b);
            fi.close();
            text = new String(b, 0, Math.max(n, 0), "UTF-8");
        } catch (Exception e) { return; }
        f.renameTo(new File(act.getFilesDir(), "last_freeze_seen.txt"));
        add(act, "показана диагностика зависания");
        act.findViewById(android.R.id.content).post(() -> {
            try {
                android.widget.ScrollView sv = new android.widget.ScrollView(act);
                android.widget.TextView tv = new android.widget.TextView(act);
                tv.setTypeface(android.graphics.Typeface.MONOSPACE);
                tv.setTextSize(11);
                tv.setPadding(48, 48, 48, 48);
                tv.setText("Прошлый запуск зависал: экран не отвечал. Нажми «Копировать» и пришли текст.\n\n" + text);
                sv.addView(tv);
                new android.app.AlertDialog.Builder(act)
                        .setTitle("Диагностика зависания")
                        .setView(sv)
                        .setNeutralButton("Копировать", (d, w) -> {
                            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                    act.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("nimbus-freeze", text));
                            android.widget.Toast.makeText(act, "Скопировано", android.widget.Toast.LENGTH_SHORT).show();
                        })
                        .setPositiveButton("Понятно", null)
                        .show();
            } catch (Exception e) {
                add(act, "диагностика зависания не показалась: " + e);
            }
        });
    }

    /** Журнал действий: дописывает строку, держит последние 300 строк. */
    public static void add(Context ctx, String msg) {
        synchronized (LOCK) {
            try {
                File f = new File(ctx.getApplicationContext().getFilesDir(), "actions.log");
                String line = new SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
                        .format(new Date()) + "  " + msg + "\n";
                RandomAccessFile raf = new RandomAccessFile(f, "rw");
                raf.seek(raf.length());
                raf.write(line.getBytes("UTF-8"));
                raf.close();
                // 3.8.2: файл перечитываем только когда он заметно вырос (раньше — на каждую запись)
                if (f.length() > 48 * 1024) {
                List<String> lines = readLines(f);
                if (lines.size() > 300) {
                    FileOutputStream fo = new FileOutputStream(f, false);
                    for (int i = lines.size() - 300; i < lines.size(); i++)
                        fo.write(lines.get(i).getBytes("UTF-8"));
                    fo.write("\n".getBytes("UTF-8"));
                    fo.close();
                }
                }
            } catch (Exception ignored) {}
        }
    }

    /** Хвост журнала для экрана диагностики. */
    public static String tail(Context ctx, int n) {
        synchronized (LOCK) {
            try {
                File f = new File(ctx.getApplicationContext().getFilesDir(), "actions.log");
                if (!f.exists()) return "(журнал пуст)\n";
                List<String> lines = readLines(f);
                StringBuilder sb = new StringBuilder();
                for (int i = Math.max(0, lines.size() - n); i < lines.size(); i++)
                    sb.append(lines.get(i)).append('\n');
                return sb.toString();
            } catch (Exception e) {
                return "(журнал не читается: " + e + ")\n";
            }
        }
    }

    /** Последний вылет целиком (до 20 КБ). */
    public static String lastCrash(Context ctx) {
        synchronized (LOCK) {
            try {
                File f = new File(ctx.getApplicationContext().getFilesDir(), "last_crash.txt");
                if (!f.exists()) return "(вылетов не записано)\n";
                FileInputStream fi = new FileInputStream(f);
                byte[] b = new byte[(int) Math.min(f.length(), 20000)];
                int n = fi.read(b);
                fi.close();
                return new String(b, 0, Math.max(n, 0), "UTF-8") + "\n";
            } catch (Exception e) {
                return "(журнал вылета не читается: " + e + ")\n";
            }
        }
    }

    /** Был ли вылет, о котором пользователь ещё не предупреждён. */
    public static boolean crashUnseen(Context ctx) {
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), "last_crash.txt");
            if (!f.exists()) return false;
            long ts = ctx.getSharedPreferences("nimbus_diag", Context.MODE_PRIVATE)
                    .getLong("crash_ack", 0);
            return f.lastModified() > ts;
        } catch (Exception e) { return false; }
    }

    public static void ackCrash(Context ctx) {
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), "last_crash.txt");
            long ts = f.exists() ? f.lastModified() : System.currentTimeMillis();
            ctx.getSharedPreferences("nimbus_diag", Context.MODE_PRIVATE).edit()
                    .putLong("crash_ack", ts).apply();
        } catch (Exception ignored) {}
    }

    /** Полный текст отчёта: версия, журнал, последний вылет. */
    public static String reportText(Context ctx) {
        String ver = "?", code = "?";
        try {
            android.content.pm.PackageInfo pi = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0);
            ver = pi.versionName;
            code = String.valueOf(pi.versionCode);
        } catch (Exception ignored) {}
        return "Nimbus " + ver + " (code " + code + ")\n\n"
                + "=== Действия ===\n" + tail(ctx, 120)
                + "\n=== Последний вылет ===\n" + lastCrash(ctx);
    }

    /** Отчёт в буфер обмена: вставить и отправить, без скриншотов. */
    public static void copyReport(Context ctx, String text) {
        try {
            android.content.ClipboardManager cb = (android.content.ClipboardManager)
                    ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            cb.setPrimaryClip(android.content.ClipData.newPlainText("nimbus_diag", text));
            android.widget.Toast.makeText(ctx, "Скопировано — вставь и пришли",
                    android.widget.Toast.LENGTH_LONG).show();
            add(ctx, "отчёт скопирован в буфер");
        } catch (Exception e) {
            add(ctx, "копирование не удалось: " + e);
        }
    }

    /** Авто-отчёт: после вылета открывается сам при следующем запуске —
     *  пользователю не надо знать про меню «Диагностика». */
    public static void showCrashReport(final android.app.Activity act) {
        if (!crashUnseen(act)) return;
        ackCrash(act);
        add(act, "показан авто-отчёт о вылете");
        try {
            act.findViewById(android.R.id.content).post(() -> {
                try {
                    String ver = "?";
                    try {
                        ver = act.getPackageManager().getPackageInfo(
                                act.getPackageName(), 0).versionName;
                    } catch (Exception ignored) {}
                    android.widget.ScrollView sv = new android.widget.ScrollView(act);
                    android.widget.TextView tv = new android.widget.TextView(act);
                    tv.setTypeface(android.graphics.Typeface.MONOSPACE);
                    tv.setTextSize(11);
                    tv.setPadding(48, 48, 48, 48);
                    String text = reportText(act);
                    tv.setText("Nimbus " + ver
                            + "\n\nПрошлый запуск завершился вылетом."
                            + " Нажми «Копировать» и пришли текст сюда."
                            + "\n\n" + text);
                    sv.addView(tv);
                    new android.app.AlertDialog.Builder(act)
                            .setTitle("Диагностика вылета")
                            .setView(sv)
                            .setNeutralButton("Копировать", (d, w) -> copyReport(act, text))
                            .setPositiveButton("Понятно", null)
                            .show();
                } catch (Exception e) {
                    add(act, "авто-отчёт не показался: " + e);
                }
            });
        } catch (Exception e) {
            add(act, "авто-отчёт: окно не готово " + e);
        }
    }

    private static List<String> readLines(File f) throws Exception {
        List<String> out = new ArrayList<>();
        BufferedReader br = new BufferedReader(new java.io.FileReader(f), 8192);
        String s;
        while ((s = br.readLine()) != null) out.add(s);
        br.close();
        return out;
    }
}