package com.nimbus.browser;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Свой загрузчик: пауза/продолжение через Range, прогресс, уведомления,
 * по завершении файл кладется в публичную папку Download/Nimbus (MediaStore,
 * без всяких WRITE_EXTERNAL_STORAGE).
 */
public class Downloader {

    public static final int ST_QUEUED = 0, ST_RUNNING = 1, ST_PAUSED = 2, ST_DONE = 3, ST_ERROR = 4;

    public interface Listener { void onChanged(DownloadItem item); }

    /** Пилюля загрузок: MainActivity показывает статус внизу экрана (паттерн Яндекса). */
    public interface PillListener { void onPill(DownloadItem it); }
    private static PillListener pillListener;
    public static void setPillListener(PillListener l) { pillListener = l; }

    public static class DownloadItem {
        public long id;
        public String url;
        public String referer;   // страница-источник ссылки (для CDN-проверок)
        public String ua;        // точный User-Agent WebView с места тапа
        public String name;
        public String mime;
        public long total = -1, received = 0;
        public int status = ST_QUEUED;
        public String path;          // приватный файл, пока качается
        public Uri contentUri;       // MediaStore, после заверщения
        public String error;
    }

    private static Downloader instance;
    public static synchronized Downloader get(Context ctx) {
        if (instance == null) instance = new Downloader(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    // кэшированный пул: несколько загрузок параллельно и одна зависшая
    // не блокирует остальные (в 2.5–2.8 фиксированный пул из 2 потоков
    // наглухо вставал, и новые задачи висели в очереди навсегда)
    private final ExecutorService pool = Executors.newCachedThreadPool();
    // 3.7.3: доступ к items — только под lock (пишут рабочие потоки, читает UI)
    private final Object lock = new Object();
    private final HashMap<Long, DownloadItem> items = new HashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<Long, Boolean> cancelFlags = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<Long, Boolean> pauseFlags = new java.util.concurrent.ConcurrentHashMap<>();
    private final List<Listener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Object persistLock = new Object();
    private final java.util.concurrent.atomic.AtomicBoolean persistQueued = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final Runnable flushPersist = () -> {
        persistQueued.set(false);
        pool.execute(this::persist);
    };

    private void putItem(long id, DownloadItem it) { synchronized (lock) { items.put(id, it); } }
    private void removeItem(long id) { synchronized (lock) { items.remove(id); } }
    private DownloadItem getItem(long id) { synchronized (lock) { return items.get(id); } }
    private List<DownloadItem> snapshotItems() {
        synchronized (lock) { return new ArrayList<>(items.values()); }
    }
    private final File dir;
    private final android.content.SharedPreferences dprefs;
    // активное окно нужно движковому фолбэку: WebView создаётся только с Activity
    private volatile java.lang.ref.WeakReference<android.app.Activity> lastAct;
    private final android.os.Handler main =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private Downloader(Context ctx) {
        this.ctx = ctx;
        dir = new File(ctx.getFilesDir(), "downloads");
        if (!dir.exists()) dir.mkdirs();
        dprefs = ctx.getSharedPreferences("nimbus_dl", Context.MODE_PRIVATE);
        if (ctx instanceof android.app.Application) {
            ((android.app.Application) ctx).registerActivityLifecycleCallbacks(
                    new android.app.Application.ActivityLifecycleCallbacks() {
                        @Override public void onActivityResumed(android.app.Activity a) {
                            lastAct = new java.lang.ref.WeakReference<>(a);
                        }
                        @Override public void onActivityCreated(android.app.Activity a,
                                android.os.Bundle b) {}
                        @Override public void onActivityStarted(android.app.Activity a) {}
                        @Override public void onActivityPaused(android.app.Activity a) {}
                        @Override public void onActivityStopped(android.app.Activity a) {}
                        @Override public void onActivitySaveInstanceState(
                                android.app.Activity a, android.os.Bundle b) {}
                        @Override public void onActivityDestroyed(android.app.Activity a) {}
                    });
        }
        loadPersisted();
    }

    /** 3.7.6: имя файла не длиннее 120 символов. Длинное имя без пробелов (например, токен из query)
     *  заставляло TextView строить разбивку на главном потоке: «Загрузки» зависали на 2–3 с. */
    static String clampName(String n) {
        if (n == null) return null;
        if (n.length() <= 120) return n;
        int dot = n.lastIndexOf('.');
        String ext = (dot > 0 && dot > n.length() - 12) ? n.substring(dot) : "";
        return n.substring(0, 120 - ext.length()) + ext;
    }

    /** Восстановление списка загрузок после перезапуска/обновления приложения. */
    private void loadPersisted() {
        String s = dprefs.getString("items", null);
        if (s == null || s.isEmpty()) s = readBackup();
        if (s == null) return;
        final List<DownloadItem> orphan = new ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                DownloadItem it = new DownloadItem();
                it.id = o.getLong("id");
                it.url = o.optString("url");
                it.name = clampName(o.optString("name"));   // 3.7.6: и старые записи тоже
                it.mime = o.optString("mime", "application/octet-stream");
                it.total = o.optLong("total", -1);
                it.received = o.optLong("received", 0);
                it.status = o.optInt("st", ST_PAUSED);
                it.path = o.has("path") ? o.getString("path") : null;
                it.referer = o.has("ref") ? o.optString("ref") : null;
                it.ua = o.has("ua") ? o.optString("ua") : null;
                if (o.has("cu")) it.contentUri = Uri.parse(o.getString("cu"));
                if (it.status == ST_RUNNING || it.status == ST_QUEUED) {
                    it.status = ST_PAUSED;   // зомби не авто-запускаем: ручное «Продолжить»
                }
                putItem(it.id, it);
                // 3.0.20: готовый файл остался в приватной папке — значит
                // копия в публичный Download/ не сделалась; пробуем ещё раз
                if (it.status == ST_DONE && it.path != null) orphan.add(it);
            }
        } catch (Exception ignored) {}
        if (!orphan.isEmpty()) {
            new Thread(() -> {
                for (DownloadItem it : orphan) {
                    try {
                        publishToMediaStore(it);
                        final DownloadItem f = it;
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .post(() -> notifyChange(f));
                    } catch (Exception ignored) {}
                }
            }, "dl-publish").start();
        }
        // строки ошибок больше НЕ выбрасываем при старте: пользователь solит
        // это историей загрузок, «сброс папок» после вылета выглядел как
        // потеря сохранялки
    }

    /** 3.7.3: запись не чаще раза в 500 мс, на фоновом потоке (не на UI). */
    private void schedulePersist() {
        if (persistQueued.compareAndSet(false, true)) main.postDelayed(flushPersist, 500);
    }

    private void persist() {
      synchronized (persistLock) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (DownloadItem it : snapshotItems()) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("id", it.id);
                o.put("url", it.url);
                o.put("name", it.name);
                o.put("mime", it.mime);
                o.put("total", it.total);
                o.put("received", it.received);
                o.put("st", it.status);
                if (it.referer != null) o.put("ref", it.referer);
                if (it.ua != null) o.put("ua", it.ua);
                if (it.path != null) o.put("path", it.path);
                if (it.contentUri != null) o.put("cu", it.contentUri.toString());
                arr.put(o);
            }
            String json = arr.toString();
            dprefs.edit().putString("items", json).apply();
            // резервная копия: если prefs потеряются при вылете, список
            // загрузок восстановится из файла (инцидент «сброс сохранялки»)
            java.io.FileWriter w = new java.io.FileWriter(new File(dir, "backup.json"));
            w.write(json);
            w.close();
        } catch (Exception ignored) {}
      }
    }

    private String readBackup() {
        try {
            File f = new File(dir, "backup.json");
            if (!f.exists()) return null;
            java.io.FileInputStream fi = new java.io.FileInputStream(f);
            byte[] b = new byte[(int) Math.min(f.length(), 512 * 1024)];
            int n = fi.read(b);
            fi.close();
            String s = new String(b, 0, Math.max(n, 0), "UTF-8");
            return s.isEmpty() ? null : s;
        } catch (Exception e) { return null; }
    }

    public void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    public List<DownloadItem> all() {
        List<DownloadItem> l = snapshotItems();
        l.sort((a, b) -> Long.compare(b.id, a.id));
        return l;
    }

    public DownloadItem get(long id) { return getItem(id); }

    public long enqueue(String url, String nameHint, String mimeHint) {
        return enqueue(url, nameHint, mimeHint, null, null);
    }

    public long enqueue(String url, String nameHint, String mimeHint, String referer) {
        return enqueue(url, nameHint, mimeHint, referer, null);
    }

    public long enqueue(String url, String nameHint, String mimeHint, String referer, String ua) {
        if (url == null) return -1;
        url = url.trim();
        if (url.contains(" ")) url = url.replace(" ", "%20");
        // повторная попытка для упавшей записи не создаёт дубликат
        for (DownloadItem d : snapshotItems()) {
            if (url.equals(d.url) && d.status != ST_DONE
                    && (d.status == ST_ERROR || d.received <= 0)) {
                d.status = ST_QUEUED;
                d.received = 0;
                d.error = null;
                notifyChange(d);
                pool.execute(() -> run(d));
                return d.id;
            }
        }
        DownloadItem it = new DownloadItem();
        it.id = System.currentTimeMillis();
        it.url = url;
        it.referer = referer;
        it.ua = ua;
        // запоминаем последнюю страницу сайта: если у старой записи пропал
        // источник, движку всё равно будет откуда тянуть файл
        try {
            String h = Uri.parse(url).getHost();
            if (h != null && !h.isEmpty() && referer != null && !referer.isEmpty())
                dprefs.edit().putString("lastref_" + h, referer).apply();
        } catch (Exception ignored) {}
        it.mime = (mimeHint != null && !mimeHint.isEmpty()) ? mimeHint : "application/octet-stream";
        String name = nameHint;
        // Content-Disposition из слушателя загрузок: имя берём ТОЛЬКО если в
        // заголовке реально есть filename=; «inline»/«attachment» без имени —
        // это не имя файла (регрессия 2.10: элемент получался «inline»)
        if (name != null) {
            String low = name.toLowerCase();
            int q = low.indexOf("filename=");
            if (q < 0 && low.indexOf("filename*=") < 0) name = null;
            if (name != null && q >= 0) {
                String f = name.substring(q + 9);
                int sc = f.indexOf(';');
                if (sc > 0) f = f.substring(0, sc);
                f = f.trim();
                if (f.startsWith("\"") && f.length() > 2) f = f.substring(1, f.length() - 1);
                if (f.toLowerCase().startsWith("utf-8''")) f = f.substring(7);
                try { f = java.net.URLDecoder.decode(f, "UTF-8"); } catch (Exception ignored) {}
                if (!f.trim().isEmpty()) name = f.trim();
            }
        }
        if (name == null || name.isEmpty()) {
            // имя может прятаться в query-параметрах URL
            java.util.regex.Matcher mp = java.util.regex.Pattern
                    .compile("[?&](?:filename|file|name)=([^&]+)",
                            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(url);
            while (mp.find()) {
                String f = mp.group(1);
                try { f = java.net.URLDecoder.decode(f, "UTF-8"); } catch (Exception ignored) {}
                if (f.contains(".") && !f.endsWith(".") && f.length() < 200) {
                    name = f;
                    break;
                }
            }
        }
        if (name == null || name.isEmpty()) {
            name = url;
            int cut = name.indexOf('?');
            if (cut > 0) name = name.substring(0, cut);
            name = name.substring(name.lastIndexOf('/') + 1);
        }
        if (name == null || name.isEmpty()) name = "file_" + it.id;
        // «голые» id без расширения (43-символьные токены и прочий мусор) прячем за
        // читаемым именем: хост_дата.расширение из mime
        if (!name.contains(".")
                && (name.length() > 32 || name.matches("[A-Za-z0-9_\\-]{24,}"))) {
            String host = url;
            try {
                String h = Uri.parse(url).getHost();
                if (h != null) host = h;
            } catch (Exception ignored) {}
            String ext = ".bin";
            String m = it.mime == null ? "" : it.mime;
            if (m.contains("mp4")) ext = ".mp4";
            else if (m.contains("webm")) ext = ".webm";
            else if (m.contains("mpeg")) ext = ".mp3";
            else if (m.contains("audio")) ext = ".m4a";
            else if (m.contains("pdf")) ext = ".pdf";
            else if (m.contains("zip")) ext = ".zip";
            else if (m.contains("image")) ext = ".jpg";
            name = host + "_" + new java.text.SimpleDateFormat(
                    "yyyyMMdd_HHmm", java.util.Locale.US).format(new java.util.Date()) + ext;
        }
        if (name == null || name.trim().isEmpty()) name = "download";
        it.name = clampName(name.replaceAll("[^\\w.\\- ]", "_"));
        it.path = new File(dir, it.id + "_" + it.name).getAbsolutePath();
        it.status = ST_QUEUED;
        putItem(it.id, it);
        NimbusApp.add(ctx, "в очередь: " + it.name + " <- " + it.url);
        notifyChange(it);
        pool.execute(() -> run(it));
        return it.id;
    }

    /** Сервер отдал голый токен без имени и без Content-Disposition (CAS Arena).
     *  Но имя файла знает сама страница: a[download], data-file-name, title.
     *  Асинхронно спрашиваем DOM; если имя найдено, пока файл ещё качается,
     *  заменяем обезличенное (публикация в MediaStore ещё не прошла). */
    void probePageName(android.webkit.WebView wv, String url, final long id) {
        try {
            String tok = null;
            java.util.regex.Matcher mq = java.util.regex.Pattern
                    .compile("[?&](?:token|key|id|file|filename|name)=([^&]+)",
                            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(url);
            while (mq.find()) {
                String v = mq.group(1);
                if (v.length() >= 8 && v.matches("[A-Za-z0-9_.\\-]+")) { tok = v; break; }
            }
            if (tok == null) {
                String p = url;
                int c = p.indexOf('?');
                if (c > 0) p = p.substring(0, c);
                String seg = p.substring(p.lastIndexOf('/') + 1);
                if (seg.length() >= 8 && seg.matches("[A-Za-z0-9_.\\-]+")) tok = seg;
            }
            if (tok == null) return;
            final String t = tok;
            String js = "(function(){var tok=" + org.json.JSONObject.quote(t) + ";"
                    + "function ok(s){return s&&s.length>0&&s.length<200"
                    + "&&s.indexOf('/')<0&&s.indexOf('\\\\')<0;}"
                    + "var sels=['a[download]','[data-file-name]','[data-filename]','[data-name]'];"
                    + "for(var i=0;i<sels.length;i++){var els=document.querySelectorAll(sels[i]);"
                    + "for(var j=0;j<els.length;j++){var el=els[j];"
                    + "var dn=el.getAttribute('download')||el.getAttribute('data-file-name')"
                    + "||el.getAttribute('data-filename')||el.getAttribute('data-name');"
                    + "if(!ok(dn))continue;"
                    + "var h=el.getAttribute('href')||'';var oh=(el.outerHTML||'').slice(0,3000);"
                    + "if(h.indexOf(tok)>=0||oh.indexOf(tok)>=0)return dn;}}"
                    + "var as=document.querySelectorAll('a[href],[data-url],[data-href]');"
                    + "for(var k=0;k<as.length;k++){var a=as[k];"
                    + "var ah=a.getAttribute('href')||a.getAttribute('data-url')"
                    + "||a.getAttribute('data-href')||'';"
                    + "if(ah.indexOf(tok)<0)continue;"
                    + "if(a.title&&ok(a.title))return a.title;"
                    + "var p=a.closest('[title]');"
                    + "if(p&&p.title&&ok(p.title))return p.title;"
                    + "var d2=a.getAttribute('download');if(ok(d2))return d2;}"
                    + "return null;})()";
            wv.evaluateJavascript(js, value -> {
                try {
                    String got = null;
                    if (value != null && !value.equals("null") && value.length() >= 2)
                        got = value.substring(1, value.length() - 1)
                                .replace("\\\"", "\"").replace("\\\\", "\\");
                    DownloadItem it = getItem(id);
                    if (got == null || it == null || !isGenericName(it.name)) return;
                    if (it.status != ST_QUEUED && it.status != ST_RUNNING) {
                        NimbusApp.add(ctx, "имя из страницы пришло поздно: " + got);
                        return;
                    }
                    String clean = got.replaceAll("[^\\w.\\- ]", "_");
                    if (clean.isEmpty() || clean.equals(it.name)) return;
                    it.name = clampName(clean);
                    NimbusApp.add(ctx, "имя из страницы: " + clean);
                    notifyChange(it);
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }

    private void run(DownloadItem it) {
        it.status = ST_RUNNING;
        it.error = null;
        NimbusApp.add(ctx, "старт: " + it.name);
        notifyChange(it);
        HttpURLConnection conn = null;
        RandomAccessFile raf = null;
        final long deadline = System.currentTimeMillis() + 15 * 60 * 1000L;
        try {
            String lu = it.url == null ? "" : it.url.toLowerCase();
            if (!lu.startsWith("http://") && !lu.startsWith("https://"))
                throw new java.io.IOException("ссылка не http(s): "
                        + (lu.contains(":") ? lu.substring(0, lu.indexOf(':')) : lu));
            URL u = new URL(it.url);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(45000);
            // точный UA WebView с места тапа — WAF сверяет UA с отпечатком
            conn.setRequestProperty("User-Agent",
                    (it.ua != null && !it.ua.isEmpty()) ? it.ua
                            : "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36");
            // сессия сайта и referer: без них защищённые ссылки отдают 403
            if (it.referer != null && !it.referer.isEmpty())
                conn.setRequestProperty("Referer", it.referer);
            try {
                String ck = android.webkit.CookieManager.getInstance().getCookie(it.url);
                if (ck != null && !ck.isEmpty()) conn.setRequestProperty("Cookie", ck);
            } catch (Exception ignored) {}
            // browser-like headers: часть CDN режет запросы без привычных
            // заголовков (Accept / язык / Sec-Fetch-*)
            conn.setRequestProperty("Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            conn.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8");
            conn.setRequestProperty("Sec-Fetch-Site", "same-origin");
            conn.setRequestProperty("Sec-Fetch-Mode", "navigate");
            long start = new File(it.path).length();
            if (start > 0) conn.setRequestProperty("Range", "bytes=" + start + "-");
            int code = conn.getResponseCode();
            if (code >= 400) {
                // кусок тела ошибки в причину: кто отказал (WAF / API / CDN) видно сразу
                String body = "";
                try {
                    java.io.InputStream es = conn.getErrorStream();
                    if (es == null) es = conn.getInputStream();
                    if (es != null) {
                        byte[] b = new byte[400];
                        int n = es.read(b);
                        if (n > 0) body = new String(b, 0, n, "UTF-8")
                                .replaceAll("<[^>]*>", " ").replaceAll("<[^>]*$", " ")
                                .replaceAll("[ \\t]+", " ").trim();
                        if (body.length() > 240) body = body.substring(0, 240);
                    }
                } catch (Exception ignored) {}
                String h = "";
                try { h = Uri.parse(it.url).getHost(); } catch (Exception ignored) {}
                String hp = (h == null || h.isEmpty()) ? "" : h + ": ";
                if (code == 403 && h != null && h.contains("drive.google.com"))
                    throw new java.io.IOException("Drive 403: файл приватный или ссылка устарела");
                String lb = body.toLowerCase(java.util.Locale.ROOT);
                boolean botCheck = lb.contains("checkpoint") || lb.contains("captcha")
                        || lb.contains("are you a robot") || lb.contains("verify you are human");
                if ((code == 403 && botCheck) || code == 401) {
                    // прямой клиент JS-проверку не решит и отпечаток чужой:
                    // файл забирает сетевой стек самого WebView (сессия + чекпоинт)
                    NimbusApp.add(ctx, "403/bot-check -> движок: " + it.name);
                    engineFallback(it, code == 401 ? "HTTP 401" : "bot-check");
                    return;
                }
                throw new java.io.IOException(hp + "HTTP " + code
                        + (body.isEmpty() ? "" : ": " + body));
            }
            // нормальное имя от сервера заменяет обезличенное
            String cdn = nameFromCd(conn.getHeaderField("Content-Disposition"));
            if (cdn != null && isGenericName(it.name) && !cdn.equals(it.name)) {
                it.name = cdn;
                NimbusApp.add(ctx, "имя от сервера: " + it.name);
            }
            if (start > 0 && code != 206) start = 0; // сервер не умеет Range — с начала
            long total = conn.getContentLengthLong();
            if (total > 0 && code == 206 && start > 0) total += start;
            it.total = total > 0 ? total : -1;
            it.received = start;

            raf = new RandomAccessFile(it.path, "rw");
            raf.seek(start);
            InputStream in = conn.getInputStream();
            byte[] buf = new byte[16384];
            int n;
            long lastNotify = 0;
            while (true) {
                if (Boolean.TRUE.equals(cancelFlags.get(it.id))
                        || Boolean.TRUE.equals(pauseFlags.get(it.id))) {
                    throw new java.io.IOException("interrupted");
                }
                if (System.currentTimeMillis() > deadline)
                    throw new java.io.IOException("загрузка зависла (15 минут)");
                n = in.read(buf);
                if (n < 0) break;
                raf.write(buf, 0, n);
                it.received += n;
                long now = System.currentTimeMillis();
                if (now - lastNotify > 300) {
                    lastNotify = now;
                    notifyChange(it);
                }
            }
            in.close();
            raf.close();
            raf = null;

            if (Boolean.TRUE.equals(cancelFlags.get(it.id))) {
                deleteFile(it);
                removeItem(it.id);
                // UI обновляем без перепубликации уведомления: записи уже нет
                for (Listener l : new ArrayList<>(listeners)) {
                    try { l.onChanged(it); } catch (Exception ignored) {}
                }
                return;
            }
            if (Boolean.TRUE.equals(pauseFlags.get(it.id))) {
                it.status = ST_PAUSED;
                notifyChange(it);
                return;
            }
            sniffApk(it);
            NimbusApp.add(ctx, "готов: " + it.name + " " + it.received + " Б");
            it.status = ST_DONE;
            publishToMediaStore(it);
            notifyChange(it);
        } catch (Exception e) {
            try { if (raf != null) raf.close(); } catch (Exception ignored) {}
            boolean paused = Boolean.TRUE.equals(pauseFlags.get(it.id));
            it.status = paused ? ST_PAUSED : ST_ERROR;
            it.error = paused ? null : String.valueOf(e.getMessage());
            if (!paused) Log.w("NimbusDL", "ошибка загрузки", e);
            String msg = String.valueOf(e.getMessage());
            NimbusApp.add(ctx, paused ? "прервано (пауза): " + it.name
                    : msg.contains("interrupted") ? "прервано (отмена): " + it.name
                    : "сбой: " + it.name + ": " + msg);
            notifyChange(it);
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Exception ignored) {}
        }
    }

    // ---------- движковый фолбэк: файл через сетевой стек WebView ----------
    // Для сайтов с bot-check (Vercel Security Checkpoint и подобные) прямой
    // клиент бесперспективен: проверка — это JS, а отпечаток TLS — не браузерный.
    // Решение: служебный WebView 1x1 открывает страницу-источник (там сеанс
    // пользователя и решённая проверка), а файл забирает fetch() из самой
    // страницы; байты chunks идут в файл через JS-мост.

    private void engineFallback(final DownloadItem it, final String why) {
        Log.i("NimbusDL", "движковый фолбэк (" + why + "): " + it.url);
        main.post(() -> {
         try { engineFallbackInner(it, why); }
         catch (Exception e) {
             NimbusApp.add(ctx, "движок: сбой запуска " + e);
             it.status = ST_ERROR;
             it.error = "движок: " + e;
             notifyChange(it);
         }
        });
    }

    private void engineFallbackInner(final DownloadItem it, final String why) {
            android.app.Activity act = lastAct == null ? null : lastAct.get();
            if (act == null || act.isFinishing()) {
                NimbusApp.add(ctx, "движок: нет окна, " + it.name);
                it.status = ST_ERROR;
                it.error = "сайт закрыт от роботов (" + why
                        + "), нет окна браузера — откройте ссылку в браузере";
                notifyChange(it);
                return;
            }
            String ref = it.referer == null ? "" : it.referer;
            if (!ref.startsWith("http://") && !ref.startsWith("https://")) {
                try {
                    String h = Uri.parse(it.url).getHost();
                    if (h != null && !h.isEmpty()) {
                        String lr = dprefs.getString("lastref_" + h, null);
                        if (lr != null
                                && (lr.startsWith("http://") || lr.startsWith("https://")))
                            ref = lr;
                    }
                } catch (Exception ignored) {}
            }
            if (!ref.startsWith("http://") && !ref.startsWith("https://")) {
                NimbusApp.add(ctx, "движок: нет страницы-источника, " + it.name);
                it.status = ST_ERROR;
                it.error = "сайт закрыт от роботов (" + why
                        + "), нет страницы-источника — скачайте с открытой страницы";
                notifyChange(it);
                return;
            }
            NimbusApp.add(ctx, "движок: старт для " + it.name + ", источник " + ref);
            startEngine(act, it, ref);
    }

    private void startEngine(final android.app.Activity act, final DownloadItem it,
            final String ref) {
        try {
            startEngineInner(act, it, ref);
        } catch (Exception e) {
            NimbusApp.add(ctx, "движок: исключение сборки " + e);
            it.status = ST_ERROR;
            it.error = "движок: " + e;
            notifyChange(it);
        }
    }

    private void startEngineInner(final android.app.Activity act, final DownloadItem it,
            final String ref) {
        final android.webkit.WebView wv = new android.webkit.WebView(act);
        // оторванный от окна WebView капризен: JS может не крутиться, а
        // evaluateJavascript по такому — падать. Кладём в 1x1-контейнер.
        try {
            android.view.View root = act.findViewById(android.R.id.content);
            if (root instanceof android.widget.FrameLayout) {
                android.widget.FrameLayout box = new android.widget.FrameLayout(act);
                ((android.widget.FrameLayout) root).addView(box,
                        new android.widget.FrameLayout.LayoutParams(1, 1));
                box.addView(wv, new android.widget.FrameLayout.LayoutParams(1, 1));
            }
        } catch (Exception ignored) {}
        final java.io.FileOutputStream[] out = new java.io.FileOutputStream[1];
        final boolean[] finished = new boolean[1];
        try {
            out[0] = new java.io.FileOutputStream(it.path, false);
        } catch (Exception e) {
            it.status = ST_ERROR;
            it.error = "движок: не могу открыть файл: " + e.getMessage();
            notifyChange(it);
            return;
        }
        it.received = 0;
        it.error = null;
        notifyChange(it);

        wv.getSettings().setJavaScriptEnabled(true);
        wv.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void name(String fn) {
                if (finished[0] || fn == null || fn.trim().isEmpty()) return;
                final String f = fn.replaceAll("[^\\w.\\- ]", "_");
                main.post(() -> {
                    if (finished[0]) return;
                    if (isGenericName(it.name) && !f.equals(it.name)) {
                        it.name = f;
                        NimbusApp.add(ctx, "движок: имя от сервера: " + it.name);
                        notifyChange(it);
                    }
                });
            }
            @android.webkit.JavascriptInterface
            public void meta(String mime, long size) {
                if (finished[0]) return;
                if (mime != null && !mime.isEmpty()
                        && (it.mime == null || it.mime.isEmpty() || it.mime.contains("octet")))
                    it.mime = mime;
                it.total = size > 0 ? size : it.total;
                NimbusApp.add(ctx, "движок: " + it.name + " размер " + it.total);
                notifyChange(it);
            }
            @android.webkit.JavascriptInterface
            public void chunk(String b64) {
                if (finished[0]) return;
                if (Boolean.TRUE.equals(cancelFlags.get(it.id))) {
                    finished[0] = true;
                    try { out[0].close(); } catch (Exception ignored) {}
                    deleteFile(it);
                    removeItem(it.id);
                    for (Listener l : new ArrayList<>(listeners)) {
                        try { l.onChanged(it); } catch (Exception ignored) {}
                    }
                    killWv(wv);
                    return;
                }
                try {
                    byte[] b = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                    out[0].write(b);
                    it.received += b.length;
                    notifyChange(it);
                } catch (Exception e) {
                    finished[0] = true;
                    try { out[0].close(); } catch (Exception ignored) {}
                    it.status = ST_ERROR;
                    it.error = "движок: запись файла: " + e.getMessage();
                    notifyChange(it);
                    killWv(wv);
                }
            }
            @android.webkit.JavascriptInterface
            public void fin() {
                if (finished[0]) return;
                finished[0] = true;
                main.post(() -> {
                    try { out[0].close(); } catch (Exception ignored) {}
                    sniffApk(it);
                    it.status = ST_DONE;
                    NimbusApp.add(ctx, "движок: готов " + it.name + " " + it.received + " Б");
                    publishToMediaStore(it);
                    notifyChange(it);
                    killWv(wv);
                });
            }
            @android.webkit.JavascriptInterface
            public void err(String why) {
                if (finished[0]) return;
                finished[0] = true;
                main.post(() -> {
                    try { out[0].close(); } catch (Exception ignored) {}
                    it.status = ST_ERROR;
                    it.error = "движок: " + (why == null || why.isEmpty()
                            ? "сайт не отдал файл" : why);
                    NimbusApp.add(ctx, "движок: ошибка " + it.name + ": " + why);
                    notifyChange(it);
                    killWv(wv);
                });
            }
        }, "__nimbusSink");

        wv.setWebViewClient(new android.webkit.WebViewClient() {
            boolean injected = false;
            @Override public void onPageFinished(android.webkit.WebView v, String url) {
                if (injected) return;
                injected = true;
                v.postDelayed(() -> {
                    try { v.evaluateJavascript(buildFetchJs(it), null); }
                    catch (Exception ignored) {}
                }, 400);
            }
        });

        // сторож: окно закрылось / страница молчит / прошёл Limit
        final int[] tick = {0};
        final Runnable wd = new Runnable() {
            @Override public void run() {
             try {
                if (finished[0]) return;
                tick[0]++;
                if (act.isFinishing() || act.isDestroyed()) {
                    engineFail(it, wv, out, finished, "окно браузера закрылось");
                    return;
                }
                if (tick[0] == 8 && it.received == 0 && it.total <= 0) {
                    try {
                        wv.evaluateJavascript("String(window.__ndErr||'')", v -> {
                            String probe = v == null ? "" : v.replaceAll("^\"|\"$", "");
                            if (!probe.isEmpty() && !probe.equals("null"))
                                engineFail(it, wv, out, finished, "страница ответила: " + probe);
                        });
                    } catch (Exception ignored) {}
                }
                if (tick[0] >= 60) {
                    engineFail(it, wv, out, finished,
                            "движок не получил файл за 2 минуты");
                    return;
                }
                main.postDelayed(this, 2000);
             } catch (Exception e) {
                 NimbusApp.add(ctx, "движок: сторож упал " + e);
             }
            }
        };
        main.postDelayed(wd, 2000);

        wv.loadUrl(ref);
    }

    private void engineFail(DownloadItem it, android.webkit.WebView wv,
            java.io.FileOutputStream[] out, boolean[] finished, String why) {
        if (finished[0]) return;
        finished[0] = true;
        try { out[0].close(); } catch (Exception ignored) {}
        it.status = ST_ERROR;
        it.error = "движок: " + why;
        notifyChange(it);
        killWv(wv);
    }

    private void killWv(android.webkit.WebView wv) {
        main.post(() -> {
            try {
                // 3.7.7: мост загрузчика (name/meta/chunk) снимаем до уничтожения WebView
                wv.removeJavascriptInterface("name");
                wv.removeJavascriptInterface("meta");
                wv.removeJavascriptInterface("chunk");
            } catch (Exception ignored) {}
            try {
                android.view.ViewParent p = wv.getParent();
                if (p instanceof android.view.ViewGroup)
                    ((android.view.ViewGroup) p).removeView(wv);
                wv.destroy();
                if (p instanceof android.view.View) {
                    android.view.ViewParent gp = ((android.view.View) p).getParent();
                    if (gp instanceof android.view.ViewGroup)
                        ((android.view.ViewGroup) gp).removeView((android.view.View) p);
                }
            } catch (Exception ignored) {}
        });
    }

    // fetch из страницы-источника: та же.origin, что и у файла, поэтому куки
    // сеанса уходят; 401/403 ретраим — чекпоинт мог ещё решаться
    private static String buildFetchJs(DownloadItem it) {
        String u = org.json.JSONObject.quote(it.url);
        return "(function(){var tries=0;"
                + "function fail(m){window.__ndErr=m;try{window.__nimbusSink.err(m);}catch(e){}}"
                + "function go(){"
                + "fetch(" + u + ",{credentials:'include',cache:'no-store'}).then(function(r){"
                + "if((r.status===401||r.status===403)&&tries++<10){setTimeout(go,1500);return;}"
                + "if(!r.ok){fail('HTTP '+r.status);return;}"
                + "var cd=r.headers.get('Content-Disposition')||'';"
                + "if(cd){var m=/filename[*]=UTF-8''([^;]+)/i.exec(cd);"
                + "if(!m)m=/filename=([^;]+)/i.exec(cd);"
                + "if(m){var fn=m[1].trim();var q=String.fromCharCode(34);"
                + "if(fn.charAt(0)===q)fn=fn.substring(1);"
                + "if(fn.charAt(fn.length-1)===q)fn=fn.substring(0,fn.length-1);"
                + "try{fn=decodeURIComponent(fn);}catch(e){}"
                + "if(fn)window.__nimbusSink.name(fn);}}"
                + "var ct=r.headers.get('Content-Type')||'';"
                + "var cl=parseInt(r.headers.get('Content-Length')||'0')||0;"
                + "return r.blob().then(function(b){"
                + "window.__nimbusSink.meta(ct,cl||b.size);"
                + "var CH=524288,i=0;"
                + "function next(){if(i>=b.size){window.__nimbusSink.fin();return;}"
                + "var fr=new FileReader();"
                + "fr.onload=function(){var s=fr.result;s=s.substring(s.indexOf(',')+1);"
                + "window.__nimbusSink.chunk(s);i+=CH;next();};"
                + "fr.onerror=function(){fail('ошибка чтения потока');};"
                + "fr.readAsDataURL(b.slice(i,Math.min(i+CH,b.size)));}"
                + "next();});})"
                + ".catch(function(e){fail(String(e));});}"
                + "go();})()";
    }

    /** Копия в публичный Download/Nimbus через MediaStore (API 29+). */
    private void publishToMediaStore(DownloadItem it) {
        if (Build.VERSION.SDK_INT < 29 || it.path == null) return;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, it.name);
            cv.put(MediaStore.Downloads.MIME_TYPE, it.mime);
            // как Яндекс: прямо в публичный Downloads, без подпапки
            cv.put(MediaStore.Downloads.RELATIVE_PATH, "Download/");
            Uri uri = ctx.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) {
                NimbusApp.add(ctx, "публикация в Download/: MediaStore вернул null");
                return;
            }
            InputStream in = new FileInputStream(it.path);
            java.io.OutputStream out = ctx.getContentResolver().openOutputStream(uri);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            out.close();
            it.contentUri = uri;
            new File(it.path).delete();
            it.path = null;
            // 3.0.20: успех тоже в журнал — раньше тишина не позволяла
            // понять, дошёл ли файл до публичной папки Download/
            NimbusApp.add(ctx, "опубликован в Download/: " + it.name);
        } catch (Exception e) {
            Log.w("NimbusDL", "publish", e);
            NimbusApp.add(ctx, "публикация в Download/: сбой " + e);
        }
    }

    public void pause(long id) {
        DownloadItem it = getItem(id);
        // очередь тоже accepting flag: run() поймаст его на первой итерации
        if (it != null && (it.status == ST_RUNNING || it.status == ST_QUEUED))
            pauseFlags.put(id, true);
    }

    public void resume(long id) {
        DownloadItem it = getItem(id);
        if (it == null) return;
        if (it.status != ST_PAUSED && it.status != ST_ERROR) return;
        pauseFlags.remove(id);
        cancelFlags.remove(id);
        it.status = ST_QUEUED;
        pool.execute(() -> run(it));
    }

    public void cancel(long id) {
        DownloadItem it = getItem(id);
        if (it == null) return;
        NimbusApp.add(ctx, "отмена: " + it.name);
        if (it.status == ST_RUNNING) {
            cancelFlags.put(id, true);
            pauseFlags.remove(id);
        } else {
            deleteByItem(it);
            removeItem(id);
            notifyChange(it);
        }
    }

    private void deleteFile(DownloadItem it) {
        if (it.path != null) new File(it.path).delete();
    }

    private void deleteByItem(DownloadItem it) {
        deleteFile(it);
        if (it.contentUri != null) {
            try { ctx.getContentResolver().delete(it.contentUri, null, null); }
            catch (Exception ignored) {}
        }
    }

    public void clearFinished() {
        List<Long> done = new ArrayList<>();
        for (DownloadItem it : snapshotItems()) {
            if (it.status == ST_DONE || it.status == ST_ERROR) done.add(it.id);
        }
        for (Long id : done) {
            DownloadItem it = getItem(id);
            if (it != null) deleteByItem(it);
            removeItem(id);
        }
        notifyChange(null);
    }

    /** Имя файла из Content-Disposition (filename* UTF-8 или filename=). */
    static String nameFromCd(String cd) {
        if (cd == null || cd.isEmpty()) return null;
        String q = String.valueOf((char) 34);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("filename[*]=UTF-8''([^;]+)",
                        java.util.regex.Pattern.CASE_INSENSITIVE).matcher(cd);
        if (!m.find())
            m = java.util.regex.Pattern.compile("filename=([^;]+)",
                    java.util.regex.Pattern.CASE_INSENSITIVE).matcher(cd);
        if (!m.find()) return null;
        String fn = m.group(1).trim();
        while (fn.startsWith(q)) fn = fn.substring(1);
        while (fn.endsWith(q)) fn = fn.substring(0, fn.length() - 1);
        try { fn = java.net.URLDecoder.decode(fn, "UTF-8"); } catch (Exception ignored) {}
        fn = fn.replaceAll("[^\\w.\\- ]", "_");
        return fn.isEmpty() ? null : fn;
    }

    /** Имя обезличенное: фолбэк host_дата.bin или голый токен без точек. */
    static boolean isGenericName(String name) {
        if (name == null || name.isEmpty()) return true;
        return name.toLowerCase().endsWith(".bin")
                || name.matches("[A-Za-z0-9_.\\-]{24,}");
    }

    /** Если имя обезличенное (.bin), но внутри APK — возвращаем расширение:
     *  CAS-эндпоинт Arena отдаёт всё как .bin, а APK как .bin не установится.
     *  Детект: ZIP-магия + AndroidManifest.xml в первых 256 КБ. */
    private void sniffApk(DownloadItem it) {
        try {
            if (it.path == null || it.name == null
                    || !it.name.toLowerCase().endsWith(".bin")) return;
            java.io.RandomAccessFile r = new java.io.RandomAccessFile(it.path, "r");
            try {
                if (r.length() < 64) return;
                byte[] h = new byte[4];
                r.read(h);
                boolean pk = (h[0] & 0xFF) == 0x50 && (h[1] & 0xFF) == 0x4B
                        && (h[2] & 0xFF) == 0x03 && (h[3] & 0xFF) == 0x04;
                if (!pk) return;
                byte[] buf = new byte[(int) Math.min(r.length(), 262144)];
                r.seek(0);
                r.read(buf);
                if (new String(buf, "ISO-8859-1").contains("AndroidManifest.xml")) {
                    it.name = it.name.substring(0, it.name.length() - 4) + ".apk";
                    if (it.mime == null || it.mime.isEmpty() || it.mime.contains("octet"))
                        it.mime = "application/vnd.android.package-archive";
                    NimbusApp.add(ctx, "APK распознан по содержимому: " + it.name);
                }
            } finally {
                r.close();
            }
        } catch (Exception ignored) {}
    }

    /** MIME для «чем открыть»: если тип неизвестен — определяем по расширению,
     *  чтобы APK уходил в установщик, а zip — не «без приложения». */
    private static String mimeFor(DownloadItem it) {
        String m = it.mime == null ? "" : it.mime.toLowerCase();
        String n = it.name == null ? "" : it.name.toLowerCase();
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (m.isEmpty() || m.contains("octet") || m.contains("unknown")
                || m.contains("binary")) {
            if (n.endsWith(".zip")) return "application/zip";
            if (n.endsWith(".pdf")) return "application/pdf";
            if (n.endsWith(".mp4")) return "video/mp4";
            if (n.endsWith(".webm")) return "video/webm";
            if (n.endsWith(".mp3")) return "audio/mpeg";
            if (n.endsWith(".m4a")) return "audio/mp4";
            if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
            if (n.endsWith(".png")) return "image/png";
            if (n.endsWith(".json")) return "application/json";
            if (n.endsWith(".txt")) return "text/plain";
        }
        return m.isEmpty() ? "application/octet-stream" : m;
    }

    public void open(DownloadItem it) {
        NimbusApp.add(ctx, "открыть файл: " + it.name);
        try {
            // Android 8+: установщик APK отказывает, если приложению-источнику
            // не разрешена установка неизвестных приложений. Яндекс такое
            // разрешение имеет, а мы просим его сами — один раз в настройках.
            // 3.0.19: проверка обёрнута в try/catch — на всякий случай,
            // чтобы сбой самой проверки не мешал попытке открыть установщик
            // 3.6.2: весь танец с разрешениями — только для ЛИЧНОЙ сборки (где
            // разрешение объявлено в манифесте). Официальная идёт без
            // REQUEST_INSTALL_PACKAGES (требование Play) и APK отдаёт
            // системному установщику через ACTION_VIEW + content:// (MediaStore).
            boolean hasPermDecl = false;
            try {
                android.content.pm.PackageInfo pi = ctx.getPackageManager()
                        .getPackageInfo(ctx.getPackageName(), 0);
                if (pi.requestedPermissions != null)
                    for (String pn : pi.requestedPermissions)
                        if ("android.permission.REQUEST_INSTALL_PACKAGES".equals(pn))
                            hasPermDecl = true;
            } catch (Exception pe) {
                NimbusApp.add(ctx, "проверка манифеста (установщик): " + pe);
            }
            boolean needPerm = false;
            try {
                needPerm = hasPermDecl && mimeFor(it).contains("package-archive")
                        && !ctx.getPackageManager().canRequestPackageInstalls();
            } catch (Exception pe) {
                NimbusApp.add(ctx, "проверка «неизвестных приложений»: " + pe);
            }
            if (needPerm) {
                NimbusApp.add(ctx, "нужно разрешение «установка неизвестных приложений»");
                Intent st = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:" + ctx.getPackageName()));
                st.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    ctx.startActivity(st);
                } catch (Exception e2) {
                    NimbusApp.add(ctx, "страница установки не открылась: " + e2);
                    try {
                        Intent d = new Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + ctx.getPackageName()));
                        d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ctx.startActivity(d);
                    } catch (Exception e3) {
                        android.widget.Toast.makeText(ctx,
                                "Разрешите установку в настройках приложения",
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                }
                try {
                    android.widget.Toast.makeText(ctx,
                            "Разрешите установку и повторите",
                            android.widget.Toast.LENGTH_LONG).show();
                } catch (Exception ignored) {}
                return;
            }
            Uri uri = it.contentUri;
            if (uri == null && it.path != null) {
                publishToMediaStore(it);
                uri = it.contentUri;
            }
            if (uri == null) {
                // 3.0.18: раньше это был молчаливый return — в журнале нечего
                NimbusApp.add(ctx, "открыть: сбой — файл не найден (uri=null, path=" + it.path + ")");
                try {
                    android.widget.Toast.makeText(ctx, "Файл не найден — возможно, загрузки очищены",
                            android.widget.Toast.LENGTH_LONG).show();
                } catch (Exception ignored) {}
                return;
            }
            boolean apk = mimeFor(it).contains("package-archive");
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mimeFor(it));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(i);
                NimbusApp.add(ctx, "открыть: отправлено " + uri);
            } catch (Exception e) {
                // 3.0.18: раньше это проглатывалось в logcat — юзер не видел ничего
                NimbusApp.add(ctx, "открыть: сбой VIEW: " + e);
                if (apk && hasPermDecl) {
                    // APK — сразу в установщик, минуя «выберите приложение»
                    // (3.6.2: только личная сборка; официальная идёт через ACTION_VIEW)
                    try {
                        Intent p = new Intent("android.intent.action.INSTALL_PACKAGE");
                        p.setDataAndType(uri, "application/vnd.android.package-archive");
                        p.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        p.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ctx.startActivity(p);
                        NimbusApp.add(ctx, "открыть: установщик запущен напрямую");
                    } catch (Exception e2) {
                        NimbusApp.add(ctx, "открыть: сбой установщика: " + e2);
                    }
                }
            }
        } catch (Exception e) {
            Log.w("NimbusDL", "open", e);
            NimbusApp.add(ctx, "открыть: сбой: " + e);
        }
    }

    // ---------- уведомления ----------

    /** Уведомления как в Яндексе: начало с прогрессом, готово, сбой, пауза.
     *  Тап по итоговому уведомлению открывает экран загрузок. */
    private void notifyUi(DownloadItem it) {
        // 3.0.16: вместо уведомлений в шторке — пилюля внизу экрана (паттерн Яндекса)
        final PillListener l = pillListener;
        if (l == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try { l.onPill(it); } catch (Exception ignored) {}
        });
    }

    private android.app.PendingIntent pendingToDownloads() {
        Intent i = new Intent(ctx, DownloadsActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return android.app.PendingIntent.getActivity(ctx, 0, i,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                        | android.app.PendingIntent.FLAG_IMMUTABLE);
    }

    private void notifyChange(DownloadItem it) {
        schedulePersist();
        notifyUi(it);
        for (Listener l : new ArrayList<>(listeners)) {
            try { l.onChanged(it); } catch (Exception ignored) {}
        }
    }
}
