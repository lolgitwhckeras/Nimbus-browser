package com.nimbus.browser;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Соборный лёгкий фильтр-движок Nimbus («мини»-блокировка, своя реализация):
 *  - сетевой уровень: правила вида ||domain^ и domain — набор доменов + обход по суффиксам хоста;
 *  - косметический уровень: правила ##selector возвращаются для инъекции JS (скрытие блоков);
 *  - исключения @@rule снимают домен с блокировки.
 * Списки фильтров подключает пользователь сам (URL-ами); чужих списков в поставке нет —
 * движок и правила пишут с нуля, ответственность за списки на пользователе.
 */
public final class FilterEngine {

    private static volatile FilterEngine inst;

    public static FilterEngine get(Context c) {
        if (inst == null) synchronized (FilterEngine.class) {
            if (inst == null) inst = new FilterEngine(c.getApplicationContext());
        }
        return inst;
    }

    private final SharedPreferences prefs;
    private final File dir;
    private final Set<String> block = ConcurrentHashMap.newKeySet();
    private final Set<String> allow = ConcurrentHashMap.newKeySet();
    private final Map<String, List<String>> cosmetic = new ConcurrentHashMap<>();
    private volatile boolean parsed = false;

    private FilterEngine(Context ctx) {
        prefs = ctx.getSharedPreferences("nimbus_settings", Context.MODE_PRIVATE);
        dir = new File(ctx.getFilesDir(), "filters");
        if (!dir.exists()) dir.mkdirs();
        reloadCache();
        refresh(false);
    }

    public boolean enabled() { return prefs.getBoolean("blockads", false); }

    // ---------- правила ----------

    private void reloadCache() {
        block.clear();
        allow.clear();
        cosmetic.clear();
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) parse(read(f));
        parsed = true;
    }

    private static String read(File f) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) sb.append(l).append('\n');
        } catch (Exception ignored) {}
        return sb.toString();
    }

    private void parse(String text) {
        for (String raw : text.split("\n")) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("!")) continue;
            if (l.startsWith("@@")) {
                String h = hostOf(l.substring(2));
                if (h != null) allow.add(h);
                continue;
            }
            int cos = l.indexOf("##");
            if (cos > 0) {
                String h = hostOf(l.substring(0, cos));
                String sel = l.substring(cos + 2).trim();
                if (h != null && !sel.isEmpty())
                    cosmetic.computeIfAbsent(h, k -> new ArrayList<>()).add(sel);
                continue;
            }
            String h = hostOf(l);
            if (h != null) block.add(h);
        }
    }

    /** Из правила вытаскиваем домен: ||domain^, domain.com, *://sub.domain/path и т.п. */
    private static String hostOf(String rule) {
        String s = rule;
        if (s.startsWith("||")) s = s.substring(2);
        int cut = s.length();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '^' || c == '/' || c == '*') { cut = i; break; }
        }
        s = s.substring(0, cut).replace("*", "").toLowerCase();
        while (s.startsWith(".")) s = s.substring(1);
        if (s.isEmpty() || s.indexOf('.') < 0 || s.indexOf(' ') >= 0) return null;
        return s;
    }

    private static boolean match(Set<String> set, String host) {
        String h = host;
        while (true) {
            if (set.contains(h)) return true;
            int i = h.indexOf('.');
            if (i < 0) return false;
            h = h.substring(i + 1);
        }
    }

    public boolean shouldBlock(String url) {
        if (!enabled() || url == null) return false;
        String host;
        try {
            host = Uri.parse(url).getHost();
        } catch (Exception e) {
            return false;
        }
        if (host == null) return false;
        host = host.toLowerCase();
        if (match(allow, host)) return false;
        return match(block, host);
    }

    /** Селекторы ##для хоста страницы (или пустой список). */
    public List<String> cosmeticFor(String url) {
        List<String> out = new ArrayList<>();
        if (!enabled() || url == null) return out;
        String host;
        try {
            host = Uri.parse(url).getHost();
        } catch (Exception e) {
            return out;
        }
        if (host == null) return out;
        String h = host.toLowerCase();
        while (true) {
            List<String> l = cosmetic.get(h);
            if (l != null) out.addAll(l);
            int i = h.indexOf('.');
            if (i < 0) break;
            h = h.substring(i + 1);
        }
        return out;
    }

    // ---------- списки ----------

    /** Добавить URL-ы списков (по строке на каждый) и перечитать. */
    public void addLists(String raw) {
        String old = prefs.getString("filterlists", "");
        StringBuilder nb = new StringBuilder(old);
        for (String t : raw.split("[\\s,]+")) {
            if (t.startsWith("http") && nb.indexOf(t) < 0) {
                if (nb.length() > 0) nb.append('\n');
                nb.append(t);
            }
        }
        prefs.edit().putString("filterlists", nb.toString()).apply();
        refresh(true);
    }

    public String lists() { return prefs.getString("filterlists", ""); }

    private void refresh(boolean force) {
        new Thread(() -> {
            String raw = prefs.getString("filterlists", "");
            boolean got = false;
            for (String t : raw.split("\\s+")) {
                if (!t.startsWith("http")) continue;
                File f = new File(dir, Integer.toString(t.hashCode()));
                if (force || !f.exists()) got |= download(t, f);
            }
            if (got || force) reloadCache();
        }).start();
    }

    private static boolean download(String url, File to) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "NimbusBrowser/3.8.5");
            if (c.getResponseCode() != 200) return false;
            try (InputStream in = c.getInputStream();
                 FileOutputStream out = new FileOutputStream(to)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public boolean isParsed() { return parsed; }

    private FilterEngine() { throw new AssertionError(); }
}
