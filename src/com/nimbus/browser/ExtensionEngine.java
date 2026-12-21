package com.nimbus.browser;

import android.content.Context;
import android.util.Log;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Движок расширений Nimbus. Формат: обычные .json-файлы в
 * /data/data/com.nimbus.browser/files/extensions/
 *
 * {
 *   "name":    "Название",
 *   "matches": ["*://*.example.com/*"],   // wildcard-паттерны по полному URL
 *   "css":     ["body{...}"],             // инъекция <style>
 *   "js":      ["(function(){...})()"],    // выполнение в странице
 *   "enabled": true
 * }
 */
public class ExtensionEngine {

    public static class Ext {
        public String file;
        public String name;
        public final List<String> matches = new ArrayList<>();
        public final List<String> css = new ArrayList<>();
        public final List<String> js = new ArrayList<>();
        public boolean enabled = true;
        public final List<Pattern> patterns = new ArrayList<>();
    }

    private final Context ctx;
    private final File dir;
    private final List<Ext> exts = new ArrayList<>();

    public ExtensionEngine(Context ctx) {
        this.ctx = ctx;
        dir = new File(ctx.getFilesDir(), "extensions");
        if (!dir.exists()) dir.mkdirs();
        ensureSample();
        load();
    }

    public File dir() { return dir; }
    public List<Ext> list() { return exts; }

    public void load() {
        exts.clear();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) return;
        for (File f : files) {
            try {
                String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                JSONObject o = new JSONObject(s);
                Ext e = new Ext();
                e.file = f.getName();
                e.name = o.optString("name", f.getName());
                JSONArray m = o.optJSONArray("matches");
                if (m != null) {
                    for (int i = 0; i < m.length(); i++) {
                        String p = m.getString(i);
                        e.matches.add(p);
                        e.patterns.add(Pattern.compile(wildcardToRegex(p), Pattern.CASE_INSENSITIVE));
                    }
                }
                JSONArray c = o.optJSONArray("css");
                if (c != null) for (int i = 0; i < c.length(); i++) e.css.add(c.getString(i));
                JSONArray j = o.optJSONArray("js");
                if (j != null) for (int i = 0; i < j.length(); i++) e.js.add(j.getString(i));
                e.enabled = o.optBoolean("enabled", true);
                applyUi(o.optJSONObject("ui"));
                exts.add(e);
            } catch (Exception ex) {
                Log.w("NimbusExt", "битый файл расширения " + f.getName(), ex);
            }
        }
    }

    /** Инъекция всех включенных расширений, подходящих под URL. */
    public void apply(WebView web, String url) {
        for (Ext e : exts) {
            if (!e.enabled || url == null) continue;
            boolean hit = false;
            for (Pattern p : e.patterns) {
                if (p.matcher(url).matches()) { hit = true; break; }
            }
            if (!hit) continue;
            for (String css : e.css) {
                String j = "(function(){try{var s=document.createElement('style');"
                        + "s.textContent=" + q(css) + ";"
                        + "document.documentElement.appendChild(s);}catch(e){}})();";
                web.evaluateJavascript(j, null);
            }
            for (String js : e.js) {
                try { web.evaluateJavascript(js, null); } catch (Exception ignored) {}
            }
        }
    }

    /** Переключить расширение (enabled пишется обратно в json-файл). */
    public void setEnabled(String file, boolean enabled) {
        try {
            File f = new File(dir, file);
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            JSONObject o = new JSONObject(s);
            o.put("enabled", enabled);
            Files.write(f.toPath(), o.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            Log.w("NimbusExt", "setEnabled", ex);
        }
        load();
    }

    /** Импорт внешнего .json (из проводника). */
    public void importFile(String srcName, InputStream in) throws Exception {
        byte[] buf = new byte[8192];
        File out = new File(dir, "imported_" + System.currentTimeMillis() + ".json");
        FileOutputStream fo = new FileOutputStream(out);
        int n;
        while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
        fo.close();
        in.close();
        load();
    }

    /** 3.2.2: раздел «ui» — нативный дизайн браузера: палитра и
     *  иконки пунктов меню. Расширение теперь может менять не только
     *  страницы, но и сам интерфейс. */
    private static void applyUi(JSONObject ui) {
        if (ui == null) return;
        try {
            Ui.applyTheme(ui.optString("accent", null), ui.optString("bg", null),
                    ui.optString("surface", null), ui.optString("surface2", null),
                    ui.optString("text", null), ui.optString("text2", null));
            JSONObject ic = ui.optJSONObject("icons");
            if (ic != null) {
                java.util.Iterator<String> keys = ic.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = ic.optString(k, "");
                    if (!v.isEmpty()) Ui.menuIcons.put(k, v);
                }
            }
        } catch (Exception ignored) {}
    }

    private static String q(String s) {
        try { return new JSONObject(s).toString(); } catch (Exception e) { return "\"\""; }
    }

    static String wildcardToRegex(String p) {
        StringBuilder sb = new StringBuilder();
        for (char ch : p.toCharArray()) {
            if (ch == '*') sb.append(".*");
            else if (ch == '?') sb.append('.');
            else if (".+()[]{}^$|\\".indexOf(ch) >= 0) sb.append('\\').append(ch);
            else sb.append(ch);
        }
        return sb.toString();
    }

    private void ensureSample() {
        String[] files = dir.list((d, n) -> n.endsWith(".json"));
        if (files != null && files.length > 0) return;
        String sample = "{\n"
                + "  \"name\": \"Демо: без автоплеев\",\n"
                + "  \"matches\": [\"*://*/*\"],\n"
                + "  \"css\": [],\n"
                + "  \"js\": [\"(function(){try{var vs=document.querySelectorAll('video[autoplay]');for(var i=0;i<vs.length;i++){vs[i].autoplay=false;}}catch(e){}})();\"],\n"
                + "  \"enabled\": true\n"
                + "}\n";
        try {
            Files.write(new File(dir, "nimbus-demo.json").toPath(),
                    sample.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }
}
