package com.nimbus.browser;

import android.webkit.WebView;

/** Одна вкладка = один WebView со своим состоянием. */
public class Tab {
    public final WebView web;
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
