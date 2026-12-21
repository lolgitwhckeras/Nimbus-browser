package com.nimbus.browser;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Message;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebViewClient;
import android.webkit.WebResourceResponse;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Менеджер вкладок: создание, переключение, закрытие, настройка WebView. */
public class TabManager {

    /** Внутренняя адрес стартовой страницы с плитками. */
    public static final String HOME = "nimbus://newtab";

    public interface Host {
        void onActiveChanged(Tab t);
        void onTabsChanged();
        void onUrlChanged(Tab t, String url);
        void onProgress(int progress);
        void onVideoState(Tab t, boolean playing);
        void onNavigateAwayFromVideo(Tab t, String newUrl);
        void onNewWindow(String url);
        void onShowFullscreen(View v, WebChromeClient.CustomViewCallback cb);
        void onHideFullscreen();
        void onNoTabs();
        void onFavicon(String url);
        void onPageError(String url, String reason);
        void onTabClosed(Tab t);
    }

    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    private final Activity act;
    private final ViewGroup container;
    private final Host host;
    private final ExtensionEngine ext;
    private final List<Tab> tabs = new ArrayList<>();
    private int activeIdx = -1;
    private boolean desktopMode = false;

    public TabManager(Activity act, ViewGroup container, Host host, ExtensionEngine ext) {
        this.act = act;
        this.container = container;
        this.host = host;
        this.ext = ext;
        stuckWatch.postDelayed(stuckCheck, 5000);
    }

    // 3.0.21: сторож зависаний — страница «тупо не грузится» без ошибки
    private final android.os.Handler stuckWatch =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable stuckCheck = new Runnable() {
        @Override
        public void run() {
            try {
                checkStuck();
            } catch (Exception ignored) {}
            stuckWatch.postDelayed(this, 5000);
        }
    };

    private void checkStuck() {
        Tab t = active();
        if (t == null || t.web == null || !t.loading) return;
        long age = System.currentTimeMillis() - t.loadStartedAt;
        if (age < 20000) return;
        if (t.autoReloads >= 1) {
            t.autoReloads = 2;   // больше не трогаем — покажем панель ошибки
            t.loading = false;
            NimbusApp.add(act, "nav: страница не отвечает: " + t.url);
            host.onPageError(t.url, "страница не отвечает");
            return;
        }
        t.autoReloads++;
        NimbusApp.add(act, "nav: зависание >20с, авто-перезагрузка: " + t.url);
        try {
            t.web.reload();
        } catch (Exception ignored) {}
    }

    public void setDesktopMode(boolean d) { desktopMode = d; }

    public int count() { return tabs.size(); }
    public java.util.List<Tab> all() { return tabs; }
    public int activeIndex() { return activeIdx; }

    /** Перестановка вкладки (drag&drop в ленте): порядок в tabs, видимость через select. */
    public void moveTab(int from, int to) {
        if (from == to || from < 0 || to < 0) return;
        if (from >= tabs.size() || to >= tabs.size()) return;
        Tab moved = tabs.remove(from);
        tabs.add(to, moved);
        Tab act = active();
        activeIdx = tabs.indexOf(act);
        select(activeIdx < 0 ? 0 : activeIdx);
        host.onTabsChanged();
    }
    public boolean isEmpty() { return tabs.isEmpty(); }
    public Tab get(int i) { return i >= 0 && i < tabs.size() ? tabs.get(i) : null; }
    public Tab active() { return get(activeIdx); }
    public int indexOf(Tab t) { return tabs.indexOf(t); }

    public Tab newTab(String url) {
        WebView web = new WebView(act);
        setupWeb(web);
        Tab t = new Tab(web);
        container.addView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        t.lastContainerIndex = container.getChildCount() - 1;
        web.setVisibility(View.GONE);
        tabs.add(t);
        select(tabs.size() - 1);
        if (HOME.equals(url)) {
            resetToHome(web);
            t.url = HOME;
            t.title = "Новая вкладка";
        } else {
            // URL ставим сразу: если процесс умрёт до onPageStarted, сессия
            // сохранит пустой URL и при восстановлении все вкладки станут
            // начальной страницей (инцидент: «папки» остались, сайты — нет)
            t.url = url;
            t.title = url;
            web.loadUrl(url);
        }
        return t;
    }

    // nimbus://newtab нельзя отдавать в loadUrl: WebView не знает схему и
    // показывает ERR_UNKNOWN_URL_SCHEME (инцидент на устройстве, скриншот
    // 12:20). Домашняя — локальная HTML, перерисовываем её на месте.
    private final java.util.WeakHashMap<WebView, Boolean> homeJs = new java.util.WeakHashMap<>();

    public void resetToHome(WebView web) {
        if (!homeJs.containsKey(web)) {
            web.addJavascriptInterface(new Object() {
                @android.webkit.JavascriptInterface public void open(String u) {
                    act.runOnUiThread(() -> host.onNewWindow(u));
                }
                @android.webkit.JavascriptInterface public void remove(String u) {
                    HomeContent.removeTile(act, u);
                }
            }, "NimbusHome");
            homeJs.put(web, true);
        }
        web.loadDataWithBaseURL(null, HomeContent.build(act), "text/html", "utf-8", null);
    }

    private void setupWeb(WebView web) {
        // 3.6.4: веб-отладка ВЫКЛЮЧЕНА — при true любой с adb-доступом читал
        // бы DOM и куки любой страницы (в релизе это открытая отладочная консоль)
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(desktopMode);
        s.setLoadWithOverviewMode(desktopMode);
        if (desktopMode) s.setUserAgentString(DESKTOP_UA);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        // 3.6.4: mixed-контент запрещён явно (не полагаемся на дефолт платформы)
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        // масштаб страниц (размер текста и вёрстки), как «размер текста» в Яндексе
        s.setTextZoom(act.getSharedPreferences("nimbus_settings",
                android.content.Context.MODE_PRIVATE).getInt("pagezoom", 100));
        // алгоритмическое затемнение сайтов (Android 10+), через рефлексию чтобы не падать на старых
        boolean fd = act.getSharedPreferences("nimbus_settings",
                android.content.Context.MODE_PRIVATE).getBoolean("forcedark", true);
        try {
            s.getClass().getMethod("setAlgorithmicDarkeningAllowed", boolean.class).invoke(s, fd);
        } catch (Throwable ignored) {}
        web.setWebViewClient(new AppClient(web));
        web.setWebChromeClient(new AppChrome(web));
        // ссылки на файлы (apk, zip, видео) уходят в свой загрузчик
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            String ref = null;
            try { ref = web.getUrl(); } catch (Exception ignored) {}
            if (cd != null && !cd.isEmpty())
                NimbusApp.add(act, "слушатель: cd=" + cd);
            Downloader d = Downloader.get(act);
            long id = d.enqueue(url, cd, mime, ref, ua);
            // сервер может не отдать имя — спросим у страницы
            if (id >= 0) d.probePageName(web, url, id);
        });
    }

    public void select(int i) {
        if (i < 0 || i >= tabs.size()) return;
        activeIdx = i;
        for (int k = 0; k < tabs.size(); k++) {
            // WebView плавающего окна прятать нельзя: select() гасил его в GONE
            // и получалось чёрное окно с одним звуком
            tabs.get(k).web.setVisibility(
                    (k == i || tabs.get(k).floating) ? View.VISIBLE : View.GONE);
        }
        host.onActiveChanged(tabs.get(i));
        host.onTabsChanged();
    }

    public void close(int i) {
        if (i < 0 || i >= tabs.size()) return;
        Tab t = tabs.get(i);
        ViewParent p = t.web.getParent();
        if (p != null) ((ViewGroup) p).removeView(t.web);
        t.web.destroy();
        tabs.remove(i);
        if (activeIdx == i) activeIdx = tabs.isEmpty() ? -1 : (i > 0 ? i - 1 : 0);
        else if (activeIdx > i) activeIdx--;
        host.onTabClosed(t);
        host.onTabsChanged();
        if (tabs.isEmpty()) host.onNoTabs();
        else select(activeIdx);
    }

    public void closeByTab(Tab t) { close(indexOf(t)); }

    /** Вернуть WebView вкладки обратно в контейнер (из плавающего окна). */
    public void reattach(Tab t, int idx) {
        ViewParent p = t.web.getParent();
        if (p != null) ((ViewGroup) p).removeView(t.web);
        if (idx < 0) idx = 0;
        if (idx > container.getChildCount()) idx = container.getChildCount();
        container.addView(t.web, idx, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        t.lastContainerIndex = idx;
        t.floating = false;
        t.web.setVisibility(View.GONE);
        Tab a = active();
        if (a != null && a != t) a.web.setVisibility(View.VISIBLE);
    }

    private Tab tabOf(WebView web) {
        for (Tab t : tabs) if (t.web == web) return t;
        return null;
    }

    private class AppClient extends WebViewClient {
        private final WebView web;
        AppClient(WebView w) { web = w; }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
            if (FilterEngine.get(act).shouldBlock(url)) {
                return new WebResourceResponse("text/plain", "utf-8",
                        new java.io.ByteArrayInputStream(new byte[0]));
            }
            return super.shouldInterceptRequest(view, url);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri u = request.getUrl();
            String url = u.toString();
            String scheme = u.getScheme();
            if (scheme != null && !"http".equals(scheme) && !"https".equals(scheme)) {
                // mailto/tel/market/intent — наружу
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, u);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    act.startActivity(i);
                } catch (Exception ignored) {}
                return true;
            }
            Tab t = tabOf(web);
            // уход со страницы с играющим видео: старую вкладку в плавающее окно, новую — в новую вкладку
            if (t != null && t.videoPlaying && !url.equals(t.url)) {
                host.onNavigateAwayFromVideo(t, url);
                return true;
            }
            return false;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                android.webkit.WebResourceError error) {
            if (request.isForMainFrame()) {
                CharSequence d = error.getDescription();
                NimbusApp.add(act, "nav: ошибка "
                        + clip(request.getUrl().toString()) + " — "
                        + (d == null ? "" : d));
                host.onPageError(request.getUrl().toString(),
                        d == null ? "" : d.toString());
            }
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            Tab t = tabOf(view);
            if (t != null) {
                if (url != null && url.startsWith("about:")) return;
                t.url = url;
                t.loading = true;
                t.loadStartedAt = System.currentTimeMillis();
                // новый переход (другой URL) — счётчик авто-перезагруз обнуляется
                if (url == null || !url.equals(t.navUrl)) {
                    t.navUrl = url == null ? "" : url;
                    t.autoReloads = 0;
                }
                NimbusApp.add(act, "nav: старт " + clip(url));
                if (t == active()) host.onUrlChanged(t, url);
            }
        }

        /** URL в журнал режем, чтобы не забивать чёрный ящик. */
        private String clip(String url) {
            if (url == null) return "(null)";
            return url.length() <= 90 ? url : url.substring(0, 90) + "…";
        }

        @Override
        public boolean onRenderProcessGone(WebView view,
                RenderProcessGoneDetail detail) {
            // 3.0.21: рендер-процесс убит системой — страница остаётся
            // белой навсегда, если не перезапустить загрузку
            Tab t = tabOf(view);
            NimbusApp.add(act, "nav: рендер-процесс убит"
                    + (t == null ? "" : ": " + clip(t.url)) + ", перезапуск");
            if (t != null) t.loading = false;
            try {
                view.reload();
            } catch (Exception ignored) {}
            return true;
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request,
                android.webkit.WebResourceResponse error) {
            if (request.isForMainFrame()) {
                NimbusApp.add(act, "nav: http-ошибка "
                        + clip(request.getUrl().toString()));
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            Tab t = tabOf(view);
            if (t != null) {
                t.loading = false;
                t.autoReloads = 0;
                NimbusApp.add(act, "nav: финиш " + clip(url));
                CharSequence ti = view.getTitle();
                if (ti != null && ti.length() > 0) t.title = ti.toString();
                if (t == active()) host.onActiveChanged(t);
                Library.get(act).addHistory(t.url, t.title);
                if (!t.videoHooked) {
                    t.videoHooked = true;
                    VideoDetector.start(view, (w, playing) -> {
                        t.videoPlaying = playing;
                        host.onVideoState(t, playing);
                    });
                }
            }
            ext.apply(view, url);
            List<String> sels = FilterEngine.get(act).cosmeticFor(url);
            if (sels != null && !sels.isEmpty()) {
                StringBuilder js = new StringBuilder();
                for (String s : sels) {
                    js.append("try{var __e=document.querySelectorAll(")
                      .append(JSONObject.quote(s))
                      .append(");for(var i=0;i<__e.length;i++)__e[i].style.display='none';}catch(x){}");
                }
                view.evaluateJavascript(js.toString(), null);
            }
        }
    }

    private class AppChrome extends WebChromeClient {
        private final WebView web;
        AppChrome(WebView w) { web = w; }

        @Override
        public void onProgressChanged(WebView view, int progress) {
            Tab t = tabOf(view);
            if (t != null && progress >= 100) t.loading = false;
            if (t == active()) host.onProgress(progress);
        }

        @Override
        public boolean onShowFileChooser(WebView view,
                android.webkit.ValueCallback<Uri[]> cb,
                android.webkit.WebChromeClient.FileChooserParams params) {
            try {
                ((MainActivity) act).openFilePicker(cb, params);
                return true;
            } catch (Exception e) {
                // 3.6.3: освобождаем инпут — иначе <input type=file> залипает
                try { cb.onReceiveValue(null); } catch (Exception ignored) {}
                return false;
            }
        }

        @Override
        public void onGeolocationPermissionsShowPrompt(String origin,
                android.webkit.GeolocationPermissions.Callback cb) {
            ((MainActivity) act).askGeolocation(origin, cb);
        }

        @Override
        public void onPermissionRequest(final android.webkit.PermissionRequest request) {
            ((MainActivity) act).askMediaPermission(request);
        }

        @Override
        public void onReceivedIcon(WebView view, Bitmap icon) {
            Tab t = tabOf(view);
            if (t != null && t.url != null) {
                Library.get(act).saveFavicon(t.url, icon);
                host.onFavicon(t.url);
            }
        }

        @Override
        public void onReceivedTitle(WebView view, String title) {
            Tab t = tabOf(view);
            if (t != null && t == active()) host.onActiveChanged(t);
        }

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog,
                                      boolean isUserGesture, Message resultMsg) {
            // target=_blank: временный WebView перехватывает адрес и открывает новую вкладку
            WebView temp = new WebView(act);
            temp.getSettings().setJavaScriptEnabled(true);
            temp.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    host.onNewWindow(r.getUrl().toString());
                    WebView.WebViewTransport tr = (WebView.WebViewTransport) resultMsg.obj;
                    tr.setWebView(v);
                    resultMsg.sendToTarget();
                    return true;
                }
            });
            WebView.WebViewTransport tr = (WebView.WebViewTransport) resultMsg.obj;
            tr.setWebView(temp);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            host.onShowFullscreen(view, callback);
        }

        @Override
        public void onHideCustomView() {
            host.onHideFullscreen();
        }
    }
}
