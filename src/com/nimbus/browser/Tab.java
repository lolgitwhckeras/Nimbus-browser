package com.nimbus.browser;

import android.webkit.WebView;

/** Одна вкладка = один WebView со своим состоянием. */
public class Tab {
    /** 3.8: null, пока вкладка выгружена (TabManager.suspend). Адрес и история сохраняются. */
    public WebView web;
    /** 3.8: LRU-метка использования (больше — свежее). */
    public long lastUsedAt;
    /** 3.8.5: закреплённая вкладка — стоит первой, не усыпляется по таймеру. */
    public boolean pinned;
    /** 3.8.5: время последнего открытия (SystemClock) — для сна вкладок. */
    public long lastUsedMs = android.os.SystemClock.elapsedRealtime();   // новая вкладка — «только что использована»
    /** 3.8: история выгруженной вкладки (saveState); null — загрузить адрес заново. */
    public android.os.Bundle frozenState;
    public String title = "";
    public String url = "";
    /** Видео в этой вкладке сейчас играет (обновляется JS-детектором). */
    public volatile boolean videoPlaying = false;
    /** Вкладка создана, но первый кадр ещё не нарисован: WebView не показываем (нет чёрной вспышки). */
    public volatile boolean awaitFrame = false;
    /** Страница сейчас грузится. */
    public volatile boolean loading = false;
    /** Когда началась текущая загрузка (сторож зависаний 3.0.21). */
    public volatile long loadStartedAt;
    /** Авто-перезагрузок в текущем переходе (сторож зависаний). */
    public volatile int autoReloads;
    /** URL текущего перехода — для сброса счётчика при новом тапе. */
    public String navUrl = "";
    /** JS-мост к видео уже подключен к этому WebView. */
    public boolean videoHooked = false;
    /** Последний индекс WebView внутри контейнера вкладок (для возврата из плавающего окна). */
    public int lastContainerIndex = -1;

    /** WebView этой вкладки сейчас в окне плавающего плеера. */
    public boolean floating = false;

    public Tab(WebView web) {
        this.web = web;
    }
}
