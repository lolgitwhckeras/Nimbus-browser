package com.nimbus.browser;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Движок расширений Nimbus 2.0 (3.7.0). Формат: .json-файлы в
 * /data/data/com.nimbus.browser/files/extensions/
 *
 * Старые файлы (name, matches, css, js, enabled, ui) работают без изменений.
 * Новые необязательные поля:
 *   "id"              стабильный идентификатор (иначе — от имени файла)
 *   "version", "author", "description", "icon"
 *   "exclude_matches" не запускать на подходящих URL
 *   "run_at"          document_start | document_end | document_idle (по умолчанию idle)
 *
 * Расширение не получает доступа к Android API, файлам и приватным данным
 * браузера: только CSS/JS внутри страницы и раздел ui (палитра и иконки меню).
 */
public class ExtensionEngine {

    public static final String RUN_START = "document_start";
    public static final String RUN_END = "document_end";
    public static final String RUN_IDLE = "document_idle";

    static final int MAX_BYTES = 512 * 1024;
    private static final int JOURNAL_MAX = 200;
    private static final List<String> JOURNAL = new ArrayList<>();
    private static final Object JLOCK = new Object();
    private static File journalFile;

    public static class Ext {
        public String file;
        public String id;
        public String name;
        public String version = "1.0";
        public String author = "";
        public String description = "";
        public String icon = "🧩";
        public String runAt = RUN_IDLE;
        public boolean explicitId;
        public boolean enabled = true;
        public JSONObject ui;
        public final List<String> matches = new ArrayList<>();
        public final List<String> excludes = new ArrayList<>();
        public final List<String> css = new ArrayList<>();
        public final List<String> js = new ArrayList<>();
        public final List<Pattern> patterns = new ArrayList<>();
        public final List<Pattern> excludePatterns = new ArrayList<>();
        /** Хосты, на которых расширение выключено (хранятся в SharedPreferences). */
        public final Set<String> disabledSites = new HashSet<>();
    }

    private final Context ctx;
    private final File dir;
    private final SharedPreferences prefs;
    private final List<Ext> exts = new ArrayList<>();

    public ExtensionEngine(Context ctx) {
        this.ctx = ctx;
        dir = new File(ctx.getFilesDir(), "extensions");
        if (!dir.exists()) dir.mkdirs();
        prefs = ctx.getSharedPreferences("ext_state", Context.MODE_PRIVATE);
        journalFile = new File(ctx.getFilesDir(), "ext-journal.log");
        loadJournalOnce();
        ensureSample();
        load();
    }

    public File dir() { return dir; }
    public List<Ext> list() { return exts; }

    public Ext find(String id) {
        for (Ext x : exts) if (x.id.equals(id)) return x;
        return null;
    }

    public void load() {
        exts.clear();
        Ui.resetUi(ctx); // сначала откат темы и иконок к умолчаниям, потом только включённые
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) return;
        Arrays.sort(files);
        for (File f : files) {
            try {
                Ext e = parse(f.getName(), readText(f));
                e.disabledSites.addAll(sitesOf(f.getName()));
                if (e.enabled) applyUi(e.ui);
                exts.add(e);
            } catch (Exception ex) {
                Log.w("NimbusExt", "битый файл расширения " + f.getName(), ex);
                journal(f.getName(), "не загружено: " + ex.getMessage());
            }
        }
    }

    /** Инъекция включённых расширений под URL. Каждое расширение — один раз на документ. */
    public void apply(WebView web, String url) {
        if (url == null) return;
        String host = "";
        try {
            String h = Uri.parse(url).getHost();
            if (h != null) host = h.toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {}
        for (Ext e : exts) {
            if (!e.enabled) continue;
            if (!anyMatch(e.patterns, url) || anyMatch(e.excludePatterns, url)) continue;
            if (siteOff(e, host)) continue;
            String j = build(e);
            if (j != null) web.evaluateJavascript(j, null);
        }
    }

    /** Переключить расширение (enabled пишется обратно в json-файл). */
    public void setEnabled(String file, boolean enabled) {
        try {
            File f = new File(dir, file);
            JSONObject o = new JSONObject(readText(f));
            o.put("enabled", enabled);
            writeText(f, o.toString(2));
        } catch (Exception ex) {
            Log.w("NimbusExt", "setEnabled", ex);
            journal(file, "не удалось переключить: " + ex.getMessage());
        }
        load();
    }

    /** Выключить или включить расширение на отдельном сайте. */
    public void setSiteOff(Ext x, String host, boolean off) {
        String h = host.trim().toLowerCase(Locale.ROOT)
                .replaceFirst("^https?://", "").replaceAll("/.*$", "");
        if (h.isEmpty()) return;
        Set<String> s = sitesOf(x.file);
        if (off) s.add(h); else s.remove(h);
        prefs.edit().putStringSet("dis_" + x.file, s).apply();
        load();
    }

    /**
     * Проверка без установки: синтаксис, типы полей, наличие matches и содержимого.
     * Возвращает разбор для диалога «разрешения и предпросмотр».
     */
    public static Ext check(byte[] data) throws Exception {
        if (data.length == 0) throw new IllegalArgumentException("файл пустой");
        if (data.length > MAX_BYTES) throw new IllegalArgumentException("файл больше 512 КБ");
        String text = new String(data, StandardCharsets.UTF_8);
        JSONObject probe = new JSONObject(text);
        String fn = sanitize(probe.optString("name", "extension")) + ".json";
        Ext e = parse(fn, text);
        if (e.matches.isEmpty()) throw new IllegalArgumentException("нет поля matches: расширению не на что действовать");
        if (e.css.isEmpty() && e.js.isEmpty() && e.ui == null)
            throw new IllegalArgumentException("нет css, js и ui: нечего применять");
        return e;
    }

    /** Уже установленное расширение, которое будет обновлено этим файлом (или null). */
    public Ext existingFor(byte[] data) throws Exception {
        Ext e = check(data);
        for (Ext x : exts) {
            if (e.explicitId ? x.id.equals(e.id) : x.name.equals(e.name)) return x;
        }
        return null;
    }

    /** Установка или обновление. При обновлении сохраняются enabled и исключения сайтов. */
    public Ext install(byte[] data) throws Exception {
        Ext e = check(data);
        JSONObject o = new JSONObject(new String(data, StandardCharsets.UTF_8));
        Ext old = existingFor(data);
        String fname;
        if (old != null) {
            fname = old.file;
            o.put("enabled", old.enabled);
        } else {
            fname = uniqueName(e.id);
        }
        if (!o.has("id")) o.put("id", e.id);
        writeText(new File(dir, fname), o.toString(2));
        journal(e.name, old != null ? "обновлено" : "установлено");
        load();
        return find(old != null ? old.id : e.id);
    }

    /** Копия расширения с новым id; настройки сайтов не копируются. */
    public Ext duplicate(Ext x) throws Exception {
        JSONObject o = new JSONObject(readText(new File(dir, x.file)));
        String nid = x.id + "-copy" + (System.currentTimeMillis() % 100000);
        o.put("id", nid);
        o.put("name", x.name + " (копия)");
        writeText(new File(dir, uniqueName(nid)), o.toString(2));
        load();
        return find(nid);
    }

    public String readRaw(Ext x) throws Exception {
        return readText(new File(dir, x.file));
    }

    /** Сохранение из JSON-редактора: сначала полная проверка, потом запись. */
    public void saveRaw(Ext x, String text) throws Exception {
        parse(x.file, text);
        writeText(new File(dir, x.file), text);
        load();
    }

    public byte[] exportBytes(Ext x) throws Exception {
        return Files.readAllBytes(new File(dir, x.file).toPath());
    }

    /** Текст ошибки синтаксиса или null, если JSON корректен. */
    public static String syntaxError(String text) {
        try {
            parse("check.json", text);
            return null;
        } catch (JSONException ex) {
            return "Ошибка JSON: " + ex.getMessage();
        } catch (Exception ex) {
            return "Ошибка: " + ex.getMessage();
        }
    }

    // ---------- журнал ошибок ----------

    /** Записывает строку в журнал (в памяти и в ext-journal.log). Подряд идущие дубликаты пропускаются. */
    public static void journal(String ext, String msg) {
        String ts = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(new Date());
        String tail = "  " + ext + ": " + msg;
        synchronized (JLOCK) {
            if (!JOURNAL.isEmpty() && JOURNAL.get(JOURNAL.size() - 1).endsWith(tail)) return;
            JOURNAL.add(ts + tail);
            while (JOURNAL.size() > JOURNAL_MAX) JOURNAL.remove(0);
            try {
                if (journalFile != null) {
                    StringBuilder sb = new StringBuilder();
                    for (String l : JOURNAL) sb.append(l).append('\n');
                    Files.write(journalFile.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {}
        }
    }

    /** Сообщение из JS-консоли вида «nimbus-ext|id|текст». */
    public static void journalRaw(String s) {
        String[] p = s.split("\\|", 3);
        journal(p.length > 1 ? p[1] : "?", p.length > 2 ? p[2] : s);
    }

    public static List<String> journalLines() {
        synchronized (JLOCK) { return new ArrayList<>(JOURNAL); }
    }

    public static void clearJournal() {
        synchronized (JLOCK) {
            JOURNAL.clear();
            if (journalFile != null) journalFile.delete();
        }
    }

    private static void loadJournalOnce() {
        synchronized (JLOCK) {
            if (!JOURNAL.isEmpty() || journalFile == null || !journalFile.exists()) return;
            try {
                for (String l : readText(journalFile).split("\n")) if (!l.isEmpty()) JOURNAL.add(l);
                while (JOURNAL.size() > JOURNAL_MAX) JOURNAL.remove(0);
            } catch (Exception ignored) {}
        }
    }

    // ---------- внутреннее ----------

    static Ext parse(String fileName, String s) throws Exception {
        JSONObject o = new JSONObject(s);
        Ext e = new Ext();
        e.file = fileName;
        String id = o.optString("id", "").trim();
        e.explicitId = !id.isEmpty();
        if (id.isEmpty()) id = fileName.replaceFirst("\\.json$", "");
        e.id = id;
        e.name = o.optString("name", fileName);
        e.version = o.optString("version", "1.0");
        e.author = o.optString("author", "");
        e.description = o.optString("description", "");
        String icon = o.optString("icon", "");
        e.icon = icon.isEmpty() ? "🧩" : (icon.length() > 8 ? icon.substring(0, 8) : icon);
        String run = o.optString("run_at", RUN_IDLE);
        if (!RUN_START.equals(run) && !RUN_END.equals(run) && !RUN_IDLE.equals(run))
            throw new IllegalArgumentException("run_at: допустимо document_start, document_end или document_idle");
        e.runAt = run;
        for (String p : strArr(o, "matches")) { e.matches.add(p); e.patterns.add(compile(p)); }
        for (String p : strArr(o, "exclude_matches")) { e.excludes.add(p); e.excludePatterns.add(compile(p)); }
        e.css.addAll(strArr(o, "css"));
        e.js.addAll(strArr(o, "js"));
        e.enabled = o.optBoolean("enabled", true);
        e.ui = o.optJSONObject("ui");
        return e;
    }

    static List<String> strArr(JSONObject o, String key) throws JSONException {
        List<String> r = new ArrayList<>();
        if (!o.has(key) || o.isNull(key)) return r;
        JSONArray a = o.optJSONArray(key);
        if (a == null) throw new JSONException(key + ": ожидается массив строк");
        for (int i = 0; i < a.length(); i++) {
            Object v = a.get(i);
            if (v instanceof JSONObject || v instanceof JSONArray || v == JSONObject.NULL)
                throw new JSONException(key + "[" + i + "]: ожидается строка");
            r.add(String.valueOf(v));
        }
        return r;
    }

    private static Pattern compile(String p) {
        return Pattern.compile(wildcardToRegex(p), Pattern.CASE_INSENSITIVE);
    }

    static boolean anyMatch(List<Pattern> ps, String url) {
        for (Pattern p : ps) if (p.matcher(url).matches()) return true;
        return false;
    }

    static boolean siteOff(Ext e, String host) {
        for (String d : e.disabledSites) {
            if (host.equals(d) || host.endsWith("." + d)) return true;
        }
        return false;
    }

    /**
     * JS-код внедрения. Тело выполняется по run_at: сразу (start), после DOMContentLoaded (end)
     * или после load (idle). Ошибки уходят в журнал через console.warn('nimbus-ext|id|текст').
     */
    static String build(Ext e) {
        if (e.css.isEmpty() && e.js.isEmpty()) return null;
        StringBuilder body = new StringBuilder();
        if (!e.css.isEmpty()) {
            StringBuilder all = new StringBuilder();
            for (String c : e.css) all.append(c).append('\n');
            body.append("try{var st=document.createElement('style');st.textContent=")
                    .append(JSONObject.quote(all.toString()))
                    .append(";(document.head||document.documentElement).appendChild(st);}catch(err){__nimbusErr(err);}");
        }
        for (String js : e.js) {
            body.append("try{").append(js).append("\n;}catch(err){__nimbusErr(err);}");
        }
        int m = RUN_START.equals(e.runAt) ? 0 : RUN_END.equals(e.runAt) ? 1 : 2;
        return "(function(){try{window.__nimbusExt=window.__nimbusExt||{};"
                + "var k=" + JSONObject.quote(e.file) + ";"
                + "if(window.__nimbusExt[k])return;window.__nimbusExt[k]=1;"
                + "var __nimbusErr=function(err){try{console.warn('nimbus-ext|'+" + JSONObject.quote(e.id)
                + "+'|'+(err&&err.message?err.message:err));}catch(x){}};"
                + "var body=function(){" + body + "};"
                + "var m=" + m + ";"
                + "if(m===0){body();}"
                + "else if(m===1){if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',body);}else{body();}}"
                + "else{if(document.readyState==='complete'){setTimeout(body,0);}"
                + "else{window.addEventListener('load',function(){setTimeout(body,0);});}}"
                + "}catch(err){}})();";
    }

    private Set<String> sitesOf(String file) {
        Set<String> s = prefs.getStringSet("dis_" + file, null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    private String uniqueName(String id) {
        String base = sanitize(id);
        String name = base + ".json";
        if (new File(dir, name).exists()) name = base + "-" + System.currentTimeMillis() + ".json";
        return name;
    }

    static String sanitize(String s) {
        String r = s.replaceAll("[^A-Za-z0-9._-]", "_");
        if (r.length() > 60) r = r.substring(0, 60);
        return r.isEmpty() ? "extension" : r;
    }

    private static String readText(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void writeText(File f, String s) throws Exception {
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
    }

    /** 3.2.2: раздел «ui» — нативный дизайн браузера: палитра и иконки пунктов меню. */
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
                + "  \"id\": \"nimbus-demo\",\n"
                + "  \"version\": \"1.0\",\n"
                + "  \"author\": \"Nimbus\",\n"
                + "  \"description\": \"Не даёт видео на страницах запускаться само\",\n"
                + "  \"name\": \"Демо: без автоплеев\",\n"
                + "  \"matches\": [\"*://*/*\"],\n"
                + "  \"exclude_matches\": [],\n"
                + "  \"run_at\": \"document_idle\",\n"
                + "  \"css\": [],\n"
                + "  \"js\": [\"(function(){try{var vs=document.querySelectorAll('video[autoplay]');for(var i=0;i<vs.length;i++){vs[i].autoplay=false;}}catch(e){}})();\"],\n"
                + "  \"enabled\": true\n"
                + "}\n";
        try {
            writeText(new File(dir, "nimbus-demo.json"), sample);
        } catch (Exception ignored) {}
    }
}
