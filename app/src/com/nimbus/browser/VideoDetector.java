package com.nimbus.browser;

import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

/**
 * Детектор играющего видео. Три независимых канала, чтобы состояние надёжно
 * доходило до нативного кода:
 *  1) события страницы play/playing/pause/ended + MutationObserver (SPA-плееры);
 *  2) опрос внутри страницы каждые 700мс (фолбэк, если события потерялись);
 *  3) нативный зонд через evaluateJavascript каждые 1.5с — работает даже если
 *     внутристраничный скрипт по какой-то причине умер.
 * При старте воспроизведения внедряется «удержание видимости»: страница считает
 * документ всегда видимым, и плееры уровня YouTube не ставят звук на паузу при
 * уходе приложения — фон продолжает играть.
 */
public class VideoDetector {

    public interface Listener {
        void onVideoState(WebView web, boolean playing);
    }

    private static final String HOLD_JS =
            "(function(){if(window.__nvHold)return;window.__nvHold=1;"
          + "try{Object.defineProperty(document,'visibilityState',{configurable:true,"
          + "get:function(){return 'visible';}});}catch(e){}"
          + "try{Object.defineProperty(document,'hidden',{configurable:true,"
          + "get:function(){return false;}});}catch(e){}"
          + "try{Object.defineProperty(document,'webkitVisibilityState',{configurable:true,"
          + "get:function(){return 'visible';}});}catch(e){}"
          + "try{Object.defineProperty(document,'webkitHidden',{configurable:true,"
          + "get:function(){return false;}});}catch(e){}})();";

    private static final String JS =
            "(function(){if(window.__nvT)return;"
          + "function report(){try{"
          + "var els=document.querySelectorAll('video,audio');var any=false;"
          + "for(var i=0;i<els.length;i++){var v=els[i];"
          + "if(!v.paused&&!v.ended&&(v.readyState>=2||v.currentTime>0.5)){any=true;break;}}"
          + "if(any!==window.__nvLast){window.__nvLast=any;window.AndroidVideo.onState(any);}"
          + "}catch(e){}}"
          + "window.__nvT=setInterval(report,700);"
          + "document.addEventListener('play',report,true);"
          + "document.addEventListener('playing',report,true);"
          + "document.addEventListener('pause',report,true);"
          + "document.addEventListener('ended',report,true);"
          + "if(window.MutationObserver){try{new MutationObserver(function(){setTimeout(report,300);})"
          + ".observe(document.documentElement,{childList:true,subtree:true});}catch(e){}}"
          + "report();})();";

    private static final String PROBE_JS =
            "(function(){try{var els=document.querySelectorAll('video,audio');"
          + "for(var i=0;i<els.length;i++){var v=els[i];"
          + "if(!v.paused&&!v.ended&&(v.readyState>=2||v.currentTime>0.5))return '1';}"
          + "return '0';}catch(e){return '0';}})()";

    public static void start(final WebView web, final Listener l) {
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onState(boolean playing) {
                if (playing) hold(web);
                l.onVideoState(web, playing);
            }
        }, "AndroidVideo");
        web.evaluateJavascript(JS, null);
        startProbe(web, l);
    }

    /** «Удержание видимости»: документ всегда visible — фон продолжает играть. */
    private static void hold(WebView web) {
        try { web.evaluateJavascript(HOLD_JS, null); } catch (Exception ignored) {}
    }

    /** Нативный зонд: страховка от смерти внутристраничного скрипта. */
    private static void startProbe(final WebView web, final Listener l) {
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Probe(web, l, h));
    }

    private static class Probe implements Runnable {
        private final WebView web;
        private final Listener l;
        private final Handler h;
        private boolean last = false;
        private int fails = 0;

        Probe(WebView w, Listener l, Handler h) {
            this.web = w;
            this.l = l;
            this.h = h;
        }

        @Override public void run() {
            try {
                web.evaluateJavascript(PROBE_JS, val -> {
                    if (val == null || val.length() < 2) {
                        fails++;
                    } else {
                        fails = 0;
                        boolean any = val.contains("1");
                        if (any != last) {
                            last = any;
                            if (any) hold(web);
                            l.onVideoState(web, any);
                        }
                    }
                    if (fails < 3) h.postDelayed(this, 1500);
                });
            } catch (Exception e) {
                // WebView уничтожен — зонд больше не нужен
            }
        }
    }
}
