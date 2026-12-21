package com.nimbus.browser;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * Библиотека Nimbus 2.0: закладки, история, фавиконки.
 * Хранение: prefs-JSON (закладки до 500, история до 500 записей — контролируемый минус,
 * чтобы список не рос бесконечно), фавиконки — PNG в files/favicons/<sha1>.png
 * плюсLRU-кэш в памяти (48 шт., максимум 96px на иконку).
 */
public final class Library {

    private static final int BOOK_CAP = 500;
    private static final int HIST_CAP = 500;
    private static final int ICON_PX = 96;

    private static volatile Library inst;

    public static Library get(Context c) {
        if (inst == null) synchronized (Library.class) {
            if (inst == null) inst = new Library(c.getApplicationContext());
        }
        return inst;
    }

    private final SharedPreferences prefs;
    private final File iconDir;
    private final LruCache<String, Bitmap> mem = new LruCache<>(48);

    private Library(Context ctx) {
        prefs = ctx.getSharedPreferences("nimbus_settings", Context.MODE_PRIVATE);
        iconDir = new File(ctx.getFilesDir(), "favicons");
        if (!iconDir.exists()) iconDir.mkdirs();
    }

    // ---------- закладки ----------

    public JSONArray bookmarks() { return arr("bookmarks"); }

    public boolean isBookmarked(String url) {
        JSONArray a = bookmarks();
        for (int i = 0; i < a.length(); i++) {
            try {
                if (url.equals(a.getJSONObject(i).optString("u"))) return true;
            } catch (Exception ignored) {}
        }
        return false;
    }

    public void addBookmark(String url, String title) {
        if (url == null || url.isEmpty()) return;
        JSONArray a = bookmarks();
        JSONArray out = new JSONArray();
        try {
            for (int i = 0; i < a.length(); i++) {
                if (!url.equals(a.getJSONObject(i).optString("u"))) out.put(a.getJSONObject(i));
            }
            JSONObject o = new JSONObject();
            o.put("u", url);
            o.put("t", title == null ? url : title);
            o.put("d", System.currentTimeMillis());
            JSONArray head = new JSONArray();
            head.put(o);
            for (int i = 0; i < out.length() && i < BOOK_CAP - 1; i++) head.put(out.getJSONObject(i));
            prefs.edit().putString("bookmarks", head.toString()).apply();
        } catch (Exception ignored) {}
    }

    public void removeBookmark(String url) { removeBy("bookmarks", url); }

    // ---------- история ----------

    public JSONArray history() { return arr("history"); }

    public void addHistory(String url, String title) {
        if (url == null || !url.startsWith("http")) return;
        JSONArray a = history();
        try {
            if (a.length() > 0 && url.equals(a.getJSONObject(0).optString("u"))) return;
        } catch (Exception ignored) {}
        JSONArray out = new JSONArray();
        try {
            JSONObject o = new JSONObject();
            o.put("u", url);
            o.put("t", title == null || title.isEmpty() ? url : title);
            o.put("d", System.currentTimeMillis());
            out.put(o);
            for (int i = 0; i < a.length() && i < HIST_CAP - 1; i++) out.put(a.getJSONObject(i));
            prefs.edit().putString("history", out.toString()).apply();
        } catch (Exception ignored) {}
    }

    public void removeHistory(String url) { removeBy("history", url); }

    public void clearHistory() { prefs.edit().putString("history", "[]").apply(); }

    private void removeBy(String key, String url) {
        JSONArray a = arr(key);
        JSONArray out = new JSONArray();
        try {
            for (int i = 0; i < a.length(); i++) {
                if (!url.equals(a.getJSONObject(i).optString("u"))) out.put(a.getJSONObject(i));
            }
            prefs.edit().putString(key, out.toString()).apply();
        } catch (Exception ignored) {}
    }

    private JSONArray arr(String key) {
        try {
            String s = prefs.getString(key, null);
            if (s != null) return new JSONArray(s);
        } catch (Exception ignored) {}
        return new JSONArray();
    }

    // ---------- фавиконки ----------

    public void saveFavicon(String url, Bitmap b) {
        if (url == null || b == null) return;
        try {
            Bitmap small = Bitmap.createScaledBitmap(
                    b, Math.min(ICON_PX, b.getWidth()), Math.min(ICON_PX, b.getHeight()), true);
            File f = new File(iconDir, key(url) + ".png");
            try (FileOutputStream out = new FileOutputStream(f)) {
                small.compress(Bitmap.CompressFormat.PNG, 90, out);
            }
            if (small != b) small.recycle();
            mem.put(key(url), b);
        } catch (Exception ignored) {}
    }

    public Bitmap favicon(String url) {
        if (url == null) return null;
        String k = key(url);
        Bitmap b = mem.get(k);
        if (b != null) return b;
        try {
            File f = new File(iconDir, k + ".png");
            if (!f.exists()) return null;
            b = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b != null) mem.put(k, b);
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private static String key(String url) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toString(url.hashCode());
        }
    }
}
