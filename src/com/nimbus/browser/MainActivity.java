package com.nimbus.browser;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Rational;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.widget.EditText;
import android.widget.PopupWindow;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;

import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Nimbus Browser — личный браузер (Opera GX × Яндекс, без чужого железа и брендинга).
 * v1.5 «design pass»:
 *  - палитра: тёмная база 60-30-10, акцент — тёплый красный семейства Яндекс, вторичный — янтарный;
 *  - геометрия: скругления ≥16dp/пилюли, тач-цели ≥48dp (правило пальца), контент панелей
 *    капируется по центру структурно (ширина контейнера), а не паддингами;
 *  - масштаб под планшет (меньшая сторона ≥600dp): панели/иконки/шрифты крупнее;
 *  - ни один вид не заезжает под системные панели (insets во всех активити);
 *  - сохранялка сессии: вкладки переживают перезапуск и обновление приложения.
 */
public class MainActivity extends Activity implements TabManager.Host {

    private SharedPreferences prefs;
    private ExtensionEngine ext;
    private TabManager tabs;
    private FloatingPlayer floating;

    private FrameLayout rootFrame;
    private LinearLayout topBar, bottomBar;
    private LinearLayout tabsChip;
    private TextView tabsCount;
    private ImageView menuBtn, reloadBtn, navBack, navFwd;
    private EditText urlEdit;
    private FrameLayout content;
    private LoadLine progress; // 3.4.1: бегущая линия загрузки вместо системного бара
    private LinearLayout menuPanel;
    private Glass.Panel menuGlass;          // 3.8.1: фон меню со стеклом
    private Glass.Panel overviewGlass;      // 3.8.2: фон обзора вкладок со стеклом
    private Glass.Panel barGlass;           // 3.8.5: подложка адресной строки (полупрозрачная)
    private Glass.Panel stripGlass;         // 3.8.5: подложка ленты вкладок (полупрозрачная)
    private Rgb.Stripe rgbStripe;           // 3.8.5: радужная полоска (тема Gamer RGB)
    private EditText ovSearch;              // 3.8.5: поиск по вкладкам (от 10 вкладок)
    private String ovQuery = "";
    private PopupWindow urlPop;             // 3.8.5: окошко под адресной строкой
    private final android.os.Handler sleepH = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable sleepTick = new Runnable() {
        @Override public void run() {
            int m = prefs == null ? 0 : prefs.getInt("sleep_min", 0);
            if (m > 0 && tabs != null) tabs.sleepIdle(m * 60_000L);
            sleepH.postDelayed(this, 60_000L);
        }
    };
    private int themeAtBuild = Ui.themeId; // 3.8.1: пресет темы, в который построен экран
    private LinearLayout menuRow; // 3.2.4: текущий ряд сетки меню (по 2 ячейки)
    private View menuScrim;       // 3.3.2: лёгкая пелена под меню — тап/свайп вне меню закрывает
    private int menuGen = 0;      // 3.3.0: поколение анимаций меню (end-action не «вернет» закрытое меню)
    // 3.4.0: мелкие детали
    private boolean spinRunning = false;     // иконка reload крутится
    private boolean reloadStopIcon = false;  // на reload-кнопке показан «крестик» (стоп)
    private ObjectAnimator spinAnim;
    private ImageView errIcon;               // иконка панели ошибки (кивает при появлении)
    private ObjectAnimator errPulse;
    private GradientDrawable urlBg;          // фон адресной строки (свечется в фокусе)
    private ValueAnimator urlGlow;
    private int lastCount = -1;              // счётчик вкладок «пульсирует» при изменении
    private int lastActiveIdx = -1;          // активный чип «подпрыгивает» при переключении
    private boolean lightAtBuild = Ui.light; // 3.5.0: тема, в которую построен экран
    private View menuAnchor;  // 3.6.0: иконка ячейки под тапом — экран растёт из неё
    private TextView ovTitle; // 3.6.0: заголовок «Вкладки» — буквы проявляются
    private TextView errTitle; // 3.6.0: заголовок ошибки — буквы проявляются
    private int ovGen = 0;        // 3.3.0: поколение анимаций обзора вкладок
    private int lastStripCount = -1; // 3.3.0:chip новой вкладки «влетает» в ленту
    private LinearLayout overviewPanel;
    private LinearLayout ovGrid;
    private String ovSig = null;   // 3.8: перестраиваем обзор только при изменении состава
    private FrameLayout fsHolder;
    private WebChromeClient.CustomViewCallback fsCallback;
    private TextView desktopItem;
    private boolean inPip = false;
    private int pipTopVis = View.GONE;
    private int pipStripVis = View.GONE;
    private boolean tablet = false;
    private String shownUrl = "";
    private Tab shownTab;
    private float lastSc = 1f;
    private TextView blockItem;
    private LinearLayout tabsStrip;
    private HorizontalScrollView stripView;
    private LinearLayout topStack;
    private LinearLayout stripRow;
    private ImageView stripPlus;
    private int lastZoom = 100;
    private TextView immersiveItem;
    private LinearLayout errorPanel;
    private TextView errUrl, errReason;
    private String failedUrl;
    private Tab lastActiveTab;
    private android.graphics.drawable.Drawable searchD, lockD;
    private android.webkit.ValueCallback<Uri[]> pendingFileCb;
    private static final int REQ_FILE = 0xC001;
    private static final int REQ_GEO = 0xC002;
    private static final int REQ_MEDIA = 0xC003;

    // ---------- жизненный цикл ----------

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences(SettingsActivity.PREFS, MODE_PRIVATE);
        ext = new ExtensionEngine(this);
        Downloader.get(this); // канал уведомлений + восстановление загрузок

        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Ui.SURF);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);

        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        tablet = Math.min(dm.widthPixels, dm.heightPixels) / (int) dm.density >= 600;

        buildUi();

        tabs = new TabManager(this, content, this, ext);
        tabs.setDesktopMode(prefs.getBoolean("desktop", false));

        floating = new FloatingPlayer(this, rootFrame, new FloatingPlayer.Host() {
            @Override public void reattach(Tab t, int idx) { tabs.reattach(t, idx); }
            @Override public void destroyTab(Tab t) { tabs.closeByTab(t); }
        });

        // пилюля загрузок внизу экрана вместо уведомлений в шторке (паттерн Яндекса)
        Downloader.setPillListener(this::onDownloadPill);
        // сохранялка сессии: вкладки переживают перезапуск и обновление приложения
        NimbusApp.add(this, "MainActivity: onCreate, восстановление сессии");
        NimbusApp.showCrashReport(this);
        NimbusApp.showFreezeReport(this);   // 3.7.5: диагностика прошлого зависания
        if (!restoreSession()) tabs.newTab(home());

        handleViewIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleViewIntent(i);
    }

    // ---- пилюля загрузок внизу экрана (паттерн Яндекса, вместо шторки) ----
    private android.view.View dlPill;
    private android.widget.TextView dlPillText, dlPillAct;
    private android.os.Handler pillHandler;
    private Runnable pillHide;

    private void onDownloadPill(Downloader.DownloadItem it) {
        if (it == null || isFinishing() || isDestroyed()) return;
        if (pillHandler == null)
            pillHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        if (dlPill == null) buildPill();
        String size = Ui.fmtBytes(it.received);
        String left;
        long hideAfter = -1;
        switch (it.status) {
            case Downloader.ST_DONE:
                left = "Загрузка завершена"; hideAfter = 4000; break;
            case Downloader.ST_ERROR:
                left = "Сбой загрузки"; hideAfter = 6000; break;
            case Downloader.ST_PAUSED:
                left = "Загрузка на паузе"; hideAfter = 4000; break;
            case Downloader.ST_QUEUED:
                left = "Начинается загрузка"; break;
            default:
                left = it.total > 0
                        ? it.name + " • " + (it.received * 100 / it.total) + "%"
                        : it.name + " • " + size;
                break;
        }
        dlPillText.setText(left);
        dlPillAct.setText("В Загрузки");
        pillHandler.removeCallbacksAndMessages(null);
        dlPill.animate().cancel();
        boolean wasGone = dlPill.getVisibility() != android.view.View.VISIBLE;
        dlPill.setVisibility(android.view.View.VISIBLE);
        if (wasGone) { dlPill.setAlpha(0f); dlPill.setTranslationY(dp(16)); }
        // 3.4.1: пилюля «приземляется» с пружиной — чуть перескакивает и мягко садится
        dlPill.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(1.8f)).start();
        if (hideAfter > 0) {
            pillHide = () -> dlPill.animate().alpha(0f).translationY(dp(16)).setDuration(200)
                    .withEndAction(() ->
                            dlPill.setVisibility(android.view.View.GONE)).start();
            pillHandler.postDelayed(pillHide, hideAfter);
        }
    }

    private void buildPill() {
        android.widget.LinearLayout p = new android.widget.LinearLayout(this);
        p.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        p.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF2E3138);
        bg.setCornerRadius(dp(28));
        p.setBackground(bg);
        p.setElevation(dp(12));
        p.setPadding(dp(22), dp(13), dp(22), dp(13));
        dlPillText = new android.widget.TextView(this);
        dlPillText.setTextColor(0xFFFFFFFF);
        dlPillText.setTextSize(16);
        dlPillText.setSingleLine(true);
        dlPillText.setEllipsize(android.text.TextUtils.TruncateAt.START);
        dlPillText.setMaxWidth(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.6f));
        dlPillAct = new android.widget.TextView(this);
        dlPillAct.setTextColor(0xFF6FA4FF);
        dlPillAct.setTextSize(16);
        dlPillAct.setSingleLine(true);
        dlPillAct.setPadding(dp(18), 0, 0, 0);
        p.addView(dlPillText, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));
        p.addView(dlPillAct, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));
        android.widget.FrameLayout.LayoutParams fl =
                new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
        fl.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL;
        fl.bottomMargin = dp(76);
        rootFrame.addView(p, fl);
        p.setOnClickListener(v -> {
            try {
                Intent i = new Intent(this, DownloadsActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(i);
            } catch (Exception ignored) {}
        });
        p.setVisibility(android.view.View.GONE);
        dlPill = p;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 3.5.0 пасхалка: вернулись из настроек после смены темы — перерисоваться
        if (Ui.light != lightAtBuild || Ui.themeId != themeAtBuild) { recreate(); return; }
        Rgb.start();                                          // 3.8.5: радуга — только на экране
        sleepH.removeCallbacks(sleepTick);
        sleepH.postDelayed(sleepTick, 60_000L);               // 3.8.5: сон вкладок по настройке
        float sc = prefs == null ? 1f : prefs.getFloat("uiscale", 1f);
        if (Math.abs(sc - lastSc) > 0.001f) { recreate(); return; }
        int z = prefs == null ? 100 : prefs.getInt("pagezoom", 100);
        if (z != lastZoom && tabs != null) {
            lastZoom = z;
            for (int i = 0; i < tabs.count(); i++)
                if (tabs.get(i).web != null) tabs.get(i).web.getSettings().setTextZoom(z);
        }
        applyImmersive();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (tabs != null && level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            tabs.suspendInactive();   // 3.8: выгрузка WebView неактивных вкладок
        } else if (tabs != null && level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            tabs.freezeInactive();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Rgb.stop();                 // 3.8.5
        hideUrlPopup();             // 3.8.5: окошко не должно висеть над чужим экраном (утечка окна)
        sleepH.removeCallbacks(sleepTick);
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
        saveSession();
    }

    @Override
    protected void onDestroy() {
        // 3.4.0: не оставляем вращалки/пульсары крутиться после уничтожения активити
        setReloadSpin(false);
        if (errPulse != null) { errPulse.cancel(); errPulse = null; }
        if (urlGlow != null) { urlGlow.cancel(); urlGlow = null; }
        super.onDestroy();
    }

    private void handleViewIntent(Intent i) {
        Uri d = i == null ? null : i.getData();
        if (d != null && tabs != null) {
            // 3.6.4: интент может прислать любое приложение — схема только web
            if (!Ui.safeWebUrl(d.toString())) {
                NimbusApp.add(this, "интент отклонён (схема): " + d.getScheme());
                return;
            }
            tabs.newTab(d.toString());
        }
    }

    private String home() {
        String h = prefs.getString("homepage", TabManager.HOME);
        return (h == null || h.isEmpty()) ? "https://ya.ru" : h;
    }

    /** Домой: nimbus://newtab — локальная страница, в loadUrl её отдавать
     *  нельзя (ERR_UNKNOWN_URL_SCHEME), перерисовываем на месте. */
    private void goHome() {
        String h = home();
        Tab a = tabs == null ? null : tabs.active();
        if (TabManager.HOME.equals(h)) {
            if (a != null) tabs.resetToHome(a.web);
            else if (tabs != null) tabs.newTab(TabManager.HOME);
        } else if (a != null) {
            tabs.loadMain(a.web, h);     // 3.7.3: https первым
        } else if (tabs != null) {
            tabs.newTab(h);
        }
    }

    // ---------- построение UI ----------

    private void buildUi() {
        // масштабы под планшет: панели и тач-зоны крупнее, а не микро
        float sc = prefs.getFloat("uiscale", 1f);
        lastSc = sc;
        // спецификация вёрстки 2.0: на планшете — десктопные пропорции Яндекса,
        // на телефоне — мобильные; всё умножается на пользовательский масштаб
        final int stripH = Math.round((tablet ? 48 : 0) * sc);
        final int topH = Math.round(56 * sc);
        final int botH = Math.round((tablet ? 64 : 60) * sc);
        final int iconSz = Math.round(22 * sc);
        final int urlH = Math.round(40 * sc);
        final int chipH = Math.round((tablet ? 44 : 40) * sc);
        final int icoSz = Math.round((tablet ? 22 : 20) * sc);
        final float urlTs = 15 * sc;
        final int menuW = Math.round((tablet ? 44 : 48) * sc);

        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Ui.BG);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // верхняя панель: фон на всю ширину, контент капируется по центру структурно
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        topBar.setBackgroundColor(Ui.SURF);
        topBar.setPadding(dp(6), 0, dp(6), 0);
        topBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(topH)));
        LinearLayout topInner = new LinearLayout(this);
        topInner.setOrientation(LinearLayout.HORIZONTAL);
        topInner.setGravity(Gravity.CENTER_VERTICAL);
        topInner.setLayoutParams(new LinearLayout.LayoutParams(
                contentWidth(), ViewGroup.LayoutParams.MATCH_PARENT));

        // планшет: навигация слева в тулбаре, как в десктопном Яндексе;
        // телефон: те же кнопки живут в нижней панели
        navBack = icon(R.drawable.ic_back, iconSz);
        navBack.setOnClickListener(v -> {
            Tab a = tabs.active();
            if (a != null && a.web.canGoBack()) a.web.goBack();
        });
        navFwd = icon(R.drawable.ic_forward, iconSz);
        navFwd.setOnClickListener(v -> {
            Tab a = tabs.active();
            if (a != null && a.web.canGoForward()) a.web.goForward();
        });
        reloadBtn = icon(R.drawable.ic_refresh, iconSz);
        reloadBtn.setOnClickListener(v -> {
            Tab a = tabs.active();
            if (a == null) return;
            if (a.loading) {
                a.web.stopLoading();
                reloadStopIcon = false;
                reloadBtn.setImageResource(R.drawable.ic_refresh);
            } else {
                a.web.reload();
                reloadStopIcon = true;
                reloadBtn.setImageResource(R.drawable.ic_close);
            }
            setReloadSpin(false); // 3.4.0
        });
        if (tablet) {
            topInner.addView(navBack, new LinearLayout.LayoutParams(dp(40),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            topInner.addView(navFwd, new LinearLayout.LayoutParams(dp(40),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            topInner.addView(reloadBtn, new LinearLayout.LayoutParams(dp(40),
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        tabsChip = new LinearLayout(this);
        tabsChip.setOrientation(LinearLayout.HORIZONTAL);
        tabsChip.setGravity(Gravity.CENTER);
        tabsChip.setClickable(true);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setColor(Ui.SURF2);
        tbg.setCornerRadius(dp(chipH / 2));
        tabsChip.setBackground(tbg);
        LinearLayout.LayoutParams tcp = new LinearLayout.LayoutParams(dp(76), dp(chipH));
        tcp.setMargins(dp(4), 0, dp(6), 0);
        tabsChip.setLayoutParams(tcp);
        ImageView tic = icon(R.drawable.ic_tabs, icoSz);
        int ticPad = tablet ? 14 : 10;
        tic.setPadding(ticPad, ticPad, 0, ticPad);
        // 3.3.1: иконка не должна глотать тап — клик по всей «таблетке» открывает обзор
        tic.setClickable(false);
        tabsChip.addView(tic);
        tabsCount = new TextView(this);
        tabsCount.setTextColor(Ui.TXT);
        tabsCount.setTextSize(tablet ? 16 : 14);
        tabsCount.setPadding(dp(6), 0, dp(10), 0);
        tabsChip.addView(tabsCount);
        tabsChip.setOnClickListener(v -> showOverview());
        Ui.tapFx(tabsChip); // 3.3.0
        if (!tablet) topInner.addView(tabsChip);

        urlEdit = new EditText(this);
        urlEdit.setSingleLine(true);
        urlEdit.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlEdit.setHint("Поиск или адрес");
        urlEdit.setHintTextColor(Ui.TXT2);
        urlEdit.setTextColor(Ui.TXT);
        urlEdit.setTextSize(urlTs);
        int urlPad = tablet ? 20 : 16;
        urlEdit.setPadding(urlPad, 0, urlPad, 0);
        GradientDrawable ubg = new GradientDrawable();
        ubg.setColor(Ui.SURF2);
        ubg.setCornerRadius(dp(urlH / 2));
        ubg.setStroke(dp(1), 0xFF2A3040);
        // 3.8.5: адресная строка — полупрозрачная подложка стекла под рамкой
        ubg.setColor((Ui.SURF2 & 0x00FFFFFF) | 0xB8000000);
        barGlass = new Glass.Panel(Ui.SURF2, dp(urlH / 2), dp(1));
        barGlass.setTranslucent(true);
        barGlass.setTintAlpha(tintAlpha());
        urlEdit.setBackground(new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{barGlass, ubg}));
        urlBg = ubg; // 3.4.0: свечение в фокусе
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(urlH), 1f);
        ulp.setMargins(dp(4), 0, dp(4), 0);
        urlEdit.setLayoutParams(ulp);
        urlEdit.setOnClickListener(v -> showUrlPopup());   // 3.8.5: окошко со ссылкой и копированием
        urlEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                goFromInput(urlEdit.getText().toString());
                hideKb();
                urlEdit.clearFocus();
                return true;
            }
            return false;
        });
        // лупа внутри адресной строки (вайбы Яндекс.Умной строки)
        android.graphics.drawable.Drawable si = getDrawable(R.drawable.ic_search);
        if (si != null) {
            si = si.mutate();
            si.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    Ui.TXT2, android.graphics.PorterDuff.Mode.SRC_ATOP));
            si.setBounds(0, 0, dp(18), dp(18));
            urlEdit.setCompoundDrawablesRelative(si, null, null, null);
            urlEdit.setCompoundDrawablePadding(dp(10));
            searchD = si;
        }
        lockD = getDrawable(R.drawable.ic_lock);
        if (lockD != null) {
            lockD = lockD.mutate();
            lockD.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    Ui.OK, android.graphics.PorterDuff.Mode.SRC_ATOP));
            lockD.setBounds(0, 0, dp(18), dp(18));
        }
        // в простое — «домен › заголовок», в фокусе — полный адрес
        urlEdit.setOnFocusChangeListener((v, has) -> {
            if (has) { urlEdit.setText(shownUrl); urlEdit.setSelection(shownUrl.length()); }
            else renderUrl();
            urlGlow(has); // 3.4.0: строка плавно светится акцентом
        });
        topInner.addView(urlEdit);

        menuBtn = icon(R.drawable.ic_menu, tablet ? 34 : 30);   // 3.6.0: ещё крупнее
        menuBtn.setOnClickListener(v -> toggleMenu());
        topInner.addView(menuBtn, new LinearLayout.LayoutParams(menuW,
                ViewGroup.LayoutParams.MATCH_PARENT));
        topBar.addView(topInner);

        // полоса вкладок в стиле десктопа — только на планшете (контролируемый минус:
        // на телефоне она съела бы высоту, там остаётся чип вкладок)
        tabsStrip = new LinearLayout(this);
        tabsStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabsStrip.setGravity(Gravity.BOTTOM);
        tabsStrip.setPadding(dp(6), 0, dp(6), 0);
        tabsStrip.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        stripView = hsv;
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        hsv.addView(tabsStrip);
        // «+» у правого края ленты — как в десктопном Яндексе
        stripRow = new LinearLayout(this);
        stripRow.setOrientation(LinearLayout.HORIZONTAL);
        stripRow.setGravity(Gravity.CENTER_VERTICAL);
        stripGlass = new Glass.Panel(Ui.SURF, 0f, 0f);   // 3.8.5: лента — полупрозрачная подложка
        stripGlass.setTranslucent(true);
        stripGlass.setTintAlpha(tintAlpha());
        stripRow.setBackground(stripGlass);
        stripRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(stripH)));
        stripRow.addView(hsv);
        stripPlus = icon(R.drawable.ic_plus, 20);
        stripPlus.setColorFilter(Ui.TXT2);
        stripPlus.setPadding(dp(12), dp(12), dp(12), dp(12));
        stripPlus.setOnClickListener(v -> newTabMorph(v));
        stripPlus.setLayoutParams(new LinearLayout.LayoutParams(
                dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
        stripRow.addView(stripPlus);
        if (!tablet) stripRow.setVisibility(View.GONE);

        progress = new LoadLine(this);
        progress.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));
        progress.setVisibility(View.GONE);

        content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // нижняя панель: навигация под пальцем (консенсус Fenix/Яндекс mobile)
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        bottomBar.setBackgroundColor(Ui.SURF);
        bottomBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(botH)));
        LinearLayout botInner = new LinearLayout(this);
        botInner.setOrientation(LinearLayout.HORIZONTAL);
        botInner.setGravity(Gravity.CENTER_VERTICAL);
        botInner.setLayoutParams(new LinearLayout.LayoutParams(
                contentWidth(), ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView homeB = icon(R.drawable.ic_home, iconSz);
        homeB.setOnClickListener(v -> goHome());
        ImageView dl = icon(R.drawable.ic_download, iconSz);
        dl.setOnClickListener(v ->
                openMorphFrom(new Intent(this, DownloadsActivity.class), dl));
        ImageView pip = icon(R.drawable.ic_pip, iconSz);
        pip.setOnClickListener(v -> enterPipSmart());

        if (!tablet) {
            View[] btns = {navBack, navFwd, reloadBtn, homeB, dl, pip};
            for (View v : btns) {
                v.setLayoutParams(new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                botInner.addView(v);
            }
        }
        bottomBar.addView(botInner);
        if (tablet) bottomBar.setVisibility(View.GONE);

        topStack = new LinearLayout(this);
        topStack.setOrientation(LinearLayout.VERTICAL);
        topStack.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        topStack.addView(stripRow);
        rgbStripe = new Rgb.Stripe(this);                  // 3.8.5: радуга под лентой (только тема RGB)
        topStack.addView(rgbStripe, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        rgbStripe.setVisibility(Ui.isRgb() ? View.VISIBLE : View.GONE);
        View hair = new View(this);
        hair.setBackgroundColor(Ui.SURF2);   // 3.8.5: разделитель из темы (а не жёсткий цвет)
        hair.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        topStack.addView(hair);
        topStack.addView(topBar);
        mainCol.addView(topStack);
        mainCol.addView(progress);
        mainCol.addView(content);
        mainCol.addView(bottomBar);
        rootFrame.addView(mainCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // полноэкранное видео
        fsHolder = new FrameLayout(this);
        fsHolder.setBackgroundColor(Color.BLACK);
        fsHolder.setElevation(dp(20));
        fsHolder.setVisibility(View.GONE);
        rootFrame.addView(fsHolder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildMenu();
        buildOverview();
        rootFrame.addView(menuPanel);
        // 3.3.2: пелена сразу под меню (но над всем остальным)
        rootFrame.addView(menuScrim, rootFrame.indexOfChild(menuPanel));
        rootFrame.addView(overviewPanel);

        // edge-to-edge (Android 15+ форсится): системные зоны остаются системными,
        // ни один наш вид не заезжает под статус-бар/навигацию
        rootFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            // статус-бар забирает верхний контейнер (лента + тулбар) целиком
            topStack.setPadding(topStack.getPaddingLeft(), top,
                    topStack.getPaddingRight(), topStack.getPaddingBottom());
            bottomBar.setPadding(bottomBar.getPaddingLeft(), 0,
                    bottomBar.getPaddingRight(), bottom);
            if (overviewPanel != null) overviewPanel.setPadding(0, top, 0, 0);
            return insets;
        });

        buildErrorPanel();
        Ui.actTheme(this); // 3.5.0
        setContentView(rootFrame);
        Ui.spawnConfetti(this); // 3.5.0 пасхалка
        Ui.morphIn(this); // 3.6.0
        Ui.registerBack(this, this::handleBack);
    }

    /** Своя страница ошибки вместо сырой ошибки WebView (структура как у Chrome, палитра наша). */
    private void buildErrorPanel() {
        errorPanel = new LinearLayout(this);
        errorPanel.setOrientation(LinearLayout.VERTICAL);
        errorPanel.setGravity(Gravity.CENTER);
        errorPanel.setBackgroundColor(Ui.BG);
        errorPanel.setElevation(dp(8));
        errorPanel.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        errorPanel.setVisibility(View.GONE);

        ImageView ei = icon(R.drawable.ic_alert, 56);
        ei.setColorFilter(Ui.TXT2);
        errIcon = ei; // 3.4.0: кивает при появлении ошибки
        errorPanel.addView(ei);
        TextView et = new TextView(this);
        errTitle = et; // 3.6.0
        et.setText("Не удалось открыть страницу");
        et.setTextColor(Ui.TXT);
        et.setTextSize(20);
        et.setTypeface(null, Typeface.BOLD);
        et.setPadding(0, dp(18), 0, 0);
        errorPanel.addView(et);
        errUrl = new TextView(this);
        errUrl.setTextColor(Ui.TXT2);
        errUrl.setTextSize(13);
        errUrl.setSingleLine(true);
        errUrl.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        errUrl.setGravity(Gravity.CENTER);
        errUrl.setPadding(dp(28), dp(8), dp(28), 0);
        errorPanel.addView(errUrl);
        errReason = new TextView(this);
        errReason.setTextColor(Ui.TXT2);
        errReason.setTextSize(14);
        errReason.setGravity(Gravity.CENTER);
        errReason.setPadding(dp(28), dp(4), dp(28), 0);
        errorPanel.addView(errReason);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(24);
        row.setLayoutParams(rlp);
        row.addView(pillBtn("Повторить", v -> {
            errorPanel.setVisibility(View.GONE);
            Tab a = tabs.active();
            boolean homeBroken = (a != null && TabManager.HOME.equals(a.url))
                    || (failedUrl != null && failedUrl.startsWith("nimbus://"));
            if (homeBroken) {
                if (a != null) tabs.resetToHome(a.web);
                else tabs.newTab(TabManager.HOME);
            } else if (a != null) a.web.reload();
            else if (failedUrl != null) tabs.newTab(failedUrl);
        }));
        row.addView(pillBtn("Домой", v -> {
            errorPanel.setVisibility(View.GONE);
            goHome();
        }));
        errorPanel.addView(row);
        rootFrame.addView(errorPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private TextView pillBtn(String label, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Ui.TXT);
        b.setTextSize(15);
        b.setClickable(true);
        b.setPadding(dp(26), dp(12), dp(26), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.SURF2);
        g.setCornerRadius(dp(22));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, dp(8), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    @Override public void onPageError(String url, String reason) {
        failedUrl = url;
        if (errUrl != null) errUrl.setText(url);
        if (errReason != null) errReason.setText(reason);
        if (errorPanel != null) {
            // 3.3.0: панель ошибки «выезжает» сверху с пружинакой
            errorPanel.setAlpha(0f);
            errorPanel.setTranslationY(-dp(30));
            errorPanel.setVisibility(View.VISIBLE);
            errorPanel.animate().alpha(1f).translationY(0f).setDuration(260)
                    .setInterpolator(new OvershootInterpolator(1.2f)).start();
            // 3.4.0: иконка «кивает» — мягко привлекает внимание (3 колебания, затухает в 1.0)
            if (errPulse != null) errPulse.cancel();
            if (errIcon != null) {
                errPulse = ObjectAnimator.ofPropertyValuesHolder(errIcon,
                        PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.16f),
                        PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.16f));
                errPulse.setDuration(130);
                errPulse.setRepeatCount(3);
                errPulse.setRepeatMode(ObjectAnimator.REVERSE);
                errPulse.start();
            }
            if (errTitle != null) Ui.rise(errTitle, Ui.TXT, Ui.BG, 18); // 3.6.0
        }
    }

    private void buildMenu() {
        menuPanel = new MenuPanel(this);
        menuPanel.setOrientation(LinearLayout.VERTICAL);
        menuPanel.setElevation(dp(12));
        // 3.2.3: шире и скруглённее — меню читается как карточка
        // 3.8.1: фон — стекло (преломление по краям на API 33+, иначе сплошной цвет)
        menuGlass = new Glass.Panel(Ui.SURF, dp(22), dp(1));
        menuPanel.setBackground(menuGlass);
        menuGlass.setTintAlpha(tintAlpha());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(360),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.topMargin = dp(84);
        lp.rightMargin = dp(8);
        menuPanel.setLayoutParams(lp);
        menuPanel.setVisibility(View.GONE);
        // 3.2.4: отступ карточки под сетку 2×N
        menuPanel.setPadding(dp(10), dp(10), dp(10), dp(12));
        // 3.3.2: панель сама потребляет касания в зазорах между ячейками —
        // иначе свайп, начатый в зазоре, умирает вместе с ACTION_DOWN
        menuPanel.setClickable(true);

        menuAdd("Новая вкладка", () -> { tabs.newTab(home()); hideMenu(); });
        menuAdd("Все вкладки", this::showOverview);
        menuAdd("Домой", () -> {
            goHome();
            hideMenu();
        });
        menuAdd("Мини-плеер видео", () -> { enterPipSmart(); hideMenu(); });
        menuAdd("Закладки", () -> {
            openMorphFrom(new Intent(this, LibraryActivity.class)
                    .putExtra("tab", 0), menuAnchor);
            hideMenu();
        });
        menuAdd("История", () -> {
            openMorphFrom(new Intent(this, LibraryActivity.class)
                    .putExtra("tab", 1), menuAnchor);
            hideMenu();
        });
        menuAdd("Добавить в закладки", () -> {
            Tab a = tabs.active();
            if (a != null) {
                Library.get(this).addBookmark(a.url, a.title);
                Toast.makeText(this, "Добавлено в закладки", Toast.LENGTH_SHORT).show();
            }
            hideMenu();
        });
        menuAdd("Печать / PDF", () -> {
            Tab a = tabs.active();
            if (a != null) tabs.printWeb(a.web);
            hideMenu();
        });
        menuAdd("Загрузки", () -> {
            openMorphFrom(new Intent(this, DownloadsActivity.class), menuAnchor); hideMenu(); });
        menuAdd("Расширения", () -> {
            openMorphFrom(new Intent(this, ExtensionsActivity.class), menuAnchor); hideMenu(); });
        menuAdd("Настройки", () -> {
            openMorphFrom(new Intent(this, SettingsActivity.class), menuAnchor); hideMenu(); });
        desktopItem = menuAdd("Версия для ПК: "
                + (prefs.getBoolean("desktop", false) ? "Вкл" : "Выкл"), () -> {
            boolean nv = !prefs.getBoolean("desktop", false);
            prefs.edit().putBoolean("desktop", nv).apply();
            tabs.setDesktopMode(nv);
            desktopItem.setText("Версия для ПК: " + (nv ? "Вкл" : "Выкл"));
            hideMenu();
            Toast.makeText(this, "Применится к новым вкладкам", Toast.LENGTH_SHORT).show();
        });
        immersiveItem = menuAdd("Полноэкранный режим: "
                + (immersive() ? "Вкл" : "Выкл"), () -> {
            boolean nv = !immersive();
            prefs.edit().putBoolean("immersive", nv).apply();
            immersiveItem.setText("Полноэкранный режим: " + (nv ? "Вкл" : "Выкл"));
            applyImmersive();
            hideMenu();
        });
        blockItem = menuAdd("Блокировка рекламы: "
                + (FilterEngine.get(this).enabled() ? "Вкл" : "Выкл"), () -> {
            boolean nv = !FilterEngine.get(this).enabled();
            prefs.edit().putBoolean("blockads", nv).apply();
            blockItem.setText("Блокировка рекламы: " + (nv ? "Вкл" : "Выкл"));
            hideMenu();
            Toast.makeText(this, nv ? "Перечитайте страницу для эффекта" : "Выключено",
                    Toast.LENGTH_SHORT).show();
        });
        menuAdd("Добавить плитку", this::dialogAddTile);
        menuAdd("Очистить кэш и куки", () -> { clearCache(); hideMenu(); });
        menuAdd("О программе", () -> {
            Toast.makeText(this, "Nimbus 1.6 — личная открытая сборка",
                    Toast.LENGTH_SHORT).show();
            hideMenu();
        });

        // 3.3.2: пелена под меню — тап или свайп влево ВЕЗДЕ вне панели закрывает меню.
        // Добавляется в onCreate индексом ниже menuPanel, поэтому Z-порядок верный.
        menuScrim = new View(this);
        menuScrim.setBackgroundColor(0x55000000);
        menuScrim.setVisibility(View.GONE);
        menuScrim.setClickable(true);
        final float[] sx = new float[1];
        menuScrim.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx[0] = e.getRawX();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (sx[0] - e.getRawX() > Ui.dp(v.getContext(), 40)) hideMenu();
                    break;
                default:
                    break;
            }
            return false; // клик по пелене обрабатывает слушатель ниже
        });
        menuScrim.setOnClickListener(v -> hideMenu());
    }

    private TextView menuAdd(String label, Runnable r) {
        // 3.2.4: сетка в 2 колонки: иконка в «кругвадрате» + компактная подпись
        if (menuRow == null) {
            menuRow = new LinearLayout(this);
            menuRow.setOrientation(LinearLayout.HORIZONTAL);
            menuRow.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            menuPanel.addView(menuRow);
        }
        float sc = prefs.getFloat("uiscale", 1f);
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setClickable(true);
        cell.setPadding(dp(6), dp(5), dp(6), dp(5));
        cell.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ui.tapFx(cell); // 3.3.0

        int ic = Ui.menuIconRes(this, label);
        if (ic == 0) ic = R.drawable.ic_list;
        int chip = dp((tablet ? 44 : 40) * sc);
        FrameLayout chipView = new FrameLayout(this);
        GradientDrawable cg = new GradientDrawable();
        cg.setColor((Ui.ACC & 0x00FFFFFF) | 0x2E000000); // акцент ~18%
        cg.setCornerRadius(chip * 0.33f); // скруглённый «кругвадрат»
        chipView.setBackground(cg);
        chipView.setLayoutParams(new LinearLayout.LayoutParams(chip, chip));
        ImageView iv = new ImageView(this);
        iv.setImageResource(ic);
        iv.setColorFilter(Ui.ACC);
        iv.setLayoutParams(new FrameLayout.LayoutParams(
                dp((tablet ? 24 : 22) * sc), dp((tablet ? 24 : 22) * sc), Gravity.CENTER));
        chipView.addView(iv);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(chip, chip);
        clp.bottomMargin = dp(4);
        cell.addView(chipView, clp);

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Ui.TXT);
        // 3.2.4: подписи ещё компактнее (было 15/14)
        t.setTextSize(tablet ? 12 : 11);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // 3.6.0: экраны-«росты» начинают расти из иконки ячейки
        cell.setOnClickListener(v -> { menuAnchor = chipView; r.run(); menuAnchor = null; });
        menuRow.addView(cell);
        if (menuRow.getChildCount() >= 2) menuRow = null; // ряд полон — начнём новый
        return t;
    }

    // 3.2.4: при открытии меню подкрашиваем ячейки под текущую палитру (расширение «ui»)
    private void refreshMenuColors() {
        for (int i = 0; i < menuPanel.getChildCount(); i++) {
            View rowV = menuPanel.getChildAt(i);
            if (!(rowV instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) rowV;
            for (int j = 0; j < row.getChildCount(); j++) {
                View cellV = row.getChildAt(j);
                if (!(cellV instanceof LinearLayout)) continue;
                LinearLayout cell = (LinearLayout) cellV;
                View chipV = cell.getChildAt(0);
                if (chipV instanceof FrameLayout) {
                    FrameLayout chip = (FrameLayout) chipV;
                    if (chip.getBackground() instanceof GradientDrawable) {
                        GradientDrawable cg = (GradientDrawable) chip.getBackground();
                        cg.setColor((Ui.ACC & 0x00FFFFFF) | 0x2E000000);
                    }
                    if (chip.getChildAt(0) instanceof ImageView)
                        ((ImageView) chip.getChildAt(0)).setColorFilter(Ui.ACC);
                }
                if (cell.getChildAt(1) instanceof TextView)
                    ((TextView) cell.getChildAt(1)).setTextColor(Ui.TXT);
            }
        }
    }

    private void dialogAddTile() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);
        EditText nm = new EditText(this);
        nm.setHint("Название");
        nm.setTextColor(Ui.TXT);
        EditText un = new EditText(this);
        un.setHint("Адрес (например github.com)");
        un.setTextColor(Ui.TXT);
        box.addView(nm);
        box.addView(un);
        new android.app.AlertDialog.Builder(this)
                .setTitle("Новая плитка")
                .setView(box)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Добавить", (d, w) -> {
                    HomeContent.addTile(this, nm.getText().toString(), un.getText().toString());
                    Toast.makeText(this, "Плитка добавлена", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    /** 3.8.1: снимок фона под меню — до его показа, чтобы само меню не попало в снимок. */
    private void prepareGlass() {
        if (menuGlass == null || rootFrame == null || !Glass.refractionSupported()) return;
        float dens = getResources().getDisplayMetrics().density;
        menuPanel.measure(View.MeasureSpec.makeMeasureSpec(dp(360), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int w = menuPanel.getMeasuredWidth();
        int h = menuPanel.getMeasuredHeight();
        int left = rootFrame.getWidth() - dp(8) - w;   // как в lp меню: правый край, отступ 8dp
        int top = dp(84);                               // как в lp меню: topMargin 84dp
        float scale = 1f / 3f;
        android.graphics.Bitmap cap = Glass.capture(rootFrame, left, top, w, h, scale);
        int sp = prefs == null ? 60 : prefs.getInt("lq_glass", 60);
        float strengthPx = (3f + 6f * sp / 100f) * dens * scale;
        float blurPx = 10f * dens * scale;
        menuGlass.setTintAlpha(tintAlpha());
        menuGlass.setBackdrop(cap, blurPx, strengthPx);
    }

    private void toggleMenu() {
        if (menuPanel.getVisibility() == View.VISIBLE) hideMenu();
        else {
            if (overviewPanel.getVisibility() == View.VISIBLE) hideOverview();
            menuGen++; // отменяет отложенное закрытие, если меню быстро открыли заново
            refreshMenuColors();
            // 3.3.2: пелена проявляется вместе с меню
            if (menuScrim != null) {
                menuScrim.animate().cancel();
                if (menuScrim.getVisibility() != View.VISIBLE) {
                    menuScrim.setVisibility(View.VISIBLE);
                    menuScrim.setAlpha(0f);
                }
                menuScrim.animate().alpha(1f).setDuration(140).start();
            }
            prepareGlass();
            menuPanel.setVisibility(View.VISIBLE);
            animMenuIn();
            animMenuBtn(true); // 3.4.1: «⋮» доворачивается с перескоком
        }
    }

    /** 3.6.1: запуск экрана с ростом из якоря + призрак иконки на месте якоря. */
    /** 3.7.0: новая вкладка разворачивается из «+»; текущая страница слегка уменьшается. */
    private void newTabMorph(View anchor) {
        final Tab cur = tabs == null ? null : tabs.active();
        int[] al = new int[2], rl = new int[2];
        anchor.getLocationOnScreen(al);
        rootFrame.getLocationOnScreen(rl);
        android.graphics.RectF from = new android.graphics.RectF(
                al[0] - rl[0], al[1] - rl[1], al[0] - rl[0] + anchor.getWidth(), al[1] - rl[1] + anchor.getHeight());
        android.graphics.RectF to = new android.graphics.RectF(0, 0, rootFrame.getWidth(), rootFrame.getHeight());
        android.graphics.Bitmap bk = LiquidMotion.snapshot(rootFrame, 1f / 6f);
        if (cur != null && cur.web != null) cur.web.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.9f).setDuration(420).start();
        tabs.newTab(home());
        LiquidMotion.run((android.widget.FrameLayout) rootFrame, from, to, true, bk, rootFrame, null, p -> { },
                () -> {
                    if (cur != null && cur.web != null) cur.web.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).start();
                });
    }

    private void openMorphFrom(Intent i, View anchor) {
        ghostAnchor(anchor);
        Ui.openMorph(this, i, anchor);
    }

    /** 3.6.1: призрак иконки — чип остаётся на месте, пока новый экран растёт
     *  из той же точки: движение «иконка → приложение» без разрыва. */
    private void ghostAnchor(View anchor) {
        if (anchor == null || anchor.getWidth() <= 0 || rootFrame == null) return;
        int[] al = new int[2], rl = new int[2];
        anchor.getLocationOnScreen(al);
        rootFrame.getLocationOnScreen(rl);
        FrameLayout g = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((Ui.ACC & 0x00FFFFFF) | 0x33000000);
        bg.setCornerRadius(anchor.getWidth() * 0.33f);
        g.setBackground(bg);
        g.setLayoutParams(new FrameLayout.LayoutParams(anchor.getWidth(), anchor.getHeight()));
        g.setTranslationX(al[0] - rl[0]);
        g.setTranslationY(al[1] - rl[1]);
        g.setElevation(dp(8));
        android.graphics.drawable.Drawable d = null;
        if (anchor instanceof FrameLayout && ((FrameLayout) anchor).getChildCount() > 0
                && ((FrameLayout) anchor).getChildAt(0) instanceof ImageView)
            d = ((ImageView) ((FrameLayout) anchor).getChildAt(0)).getDrawable();
        else if (anchor instanceof ImageView)
            d = ((ImageView) anchor).getDrawable();
        if (d != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(d);
            iv.setColorFilter(Ui.ACC);
            int s = anchor.getWidth() * 55 / 100;
            iv.setLayoutParams(new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            g.addView(iv);
        }
        rootFrame.addView(g);
        g.post(() -> g.animate().alpha(0f).scaleX(1.3f).scaleY(1.3f).setDuration(380)
                .withEndAction(() -> rootFrame.removeView(g)).start());
    }

    /** 3.4.1: кнопка меню поворачивается на 90° с overshoot — «перескочила и вернулась». */
    private void animMenuBtn(boolean opening) {
        if (menuBtn == null) return;
        menuBtn.animate().cancel();
        menuBtn.animate().rotation(opening ? 90f : 0f).setDuration(300)
                .setInterpolator(new OvershootInterpolator(2.2f)).start();
    }

    // 3.3.0: меню «вырастает» из угла с тремя точками, ячейки pops-ают по очереди
    /** 3.7.0: жидкая поверхность от якоря до панели (меню, обзор). Прерываема: пружины сохраняют скорость. */
    private LiquidMotion.Morph panelMorph;

    private void liquidPanel(final View panel, final View anchor, final boolean open, final Runnable end) {
        if (panel == null || anchor == null || rootFrame == null) {
            if (end != null) end.run();
            return;
        }
        panel.post(() -> {
            if (anchor.getWidth() <= 0 || panel.getWidth() <= 0) {
                panel.setAlpha(open ? 1f : 0f);
                if (end != null) end.run();
                return;
            }
            int[] al = new int[2], rl = new int[2], pl = new int[2];
            anchor.getLocationOnScreen(al);
            rootFrame.getLocationOnScreen(rl);
            panel.getLocationOnScreen(pl);
            android.graphics.RectF a = new android.graphics.RectF(al[0] - rl[0], al[1] - rl[1],
                    al[0] - rl[0] + anchor.getWidth(), al[1] - rl[1] + anchor.getHeight());
            android.graphics.RectF p = new android.graphics.RectF(pl[0] - rl[0], pl[1] - rl[1],
                    pl[0] - rl[0] + panel.getWidth(), pl[1] - rl[1] + panel.getHeight());
            android.graphics.RectF from = open ? a : p, to = open ? p : a;
            android.graphics.Bitmap bk = null; // 3.7.1: живой фон, см. LiquidMotion
            LiquidMotion.Frame fr = pr -> panel.setAlpha(open ? pr : 1f - pr);
            if (panelMorph != null && panelMorph.isRunning()) panelMorph.retarget(from, to, open, fr, end);
            else panelMorph = LiquidMotion.run((android.widget.FrameLayout) rootFrame, from, to, open, bk, rootFrame, panel, fr, end);
        });
    }

    private View overviewSource() {
        return tabsChip != null && tabsChip.getVisibility() == View.VISIBLE ? tabsChip : menuBtn;
    }

    private void animMenuIn() {
        menuPanel.setAlpha(0f);
        final ArrayList<View> cells = new ArrayList<>();
        for (int i = 0; i < menuPanel.getChildCount(); i++) {
            View rowV = menuPanel.getChildAt(i);
            if (rowV instanceof LinearLayout)
                for (int j = 0; j < ((LinearLayout) rowV).getChildCount(); j++)
                    cells.add(((LinearLayout) rowV).getChildAt(j));
        }
        for (View c : cells) {
            c.animate().cancel();
            c.setAlpha(0f);
            c.setScaleX(0.7f);
            c.setScaleY(0.7f);
        }
        menuPanel.post(() -> {
            if (menuPanel.getVisibility() != View.VISIBLE) return;
            liquidPanel(menuPanel, menuBtn, true, null); // 3.7.0: панель растёт из «⋮» жидкой поверхностью
            int d = 0;
            for (View c : cells) {
                c.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setStartDelay(d).setDuration(190)
                        .setInterpolator(new OvershootInterpolator(1.2f)).start();
                // 3.6.0: подписи ячеек — буквы проявляются по очереди
                if (c instanceof LinearLayout && ((LinearLayout) c).getChildCount() > 1) {
                    View lv = ((LinearLayout) c).getChildAt(1);
                    if (lv instanceof TextView) Ui.rise((TextView) lv, Ui.TXT, Ui.SURF, 16);
                }
                d += 12;
            }
        });
    }

    private void hideMenu() {
        if (menuPanel == null || menuPanel.getVisibility() != View.VISIBLE) return;
        final int g = ++menuGen;
        liquidPanel(menuPanel, menuBtn, false, () -> {
            if (g != menuGen) return; // меню уже открыли заново — не трогаем
            menuPanel.setVisibility(View.GONE);
            menuPanel.setAlpha(1f);
        });
        // 3.3.2: пелена тает синхронно
        if (menuScrim != null && menuScrim.getVisibility() == View.VISIBLE) {
            menuScrim.animate().alpha(0f).setDuration(130)
                    .withEndAction(() -> {
                        if (g == menuGen) menuScrim.setVisibility(View.GONE);
                    }).start();
        }
        animMenuBtn(false); // 3.4.1: «⋮» доворачивается обратно
    }

    /** 3.3.1: меню закрывается свайпом влево. Жест ловится НАД панелью и её
     *  ячейками (dispatchTouchEvent видит все события до детей): тап не ломается —
     *  закрываем только если палец ушёл влево дальше 44dp и горизонталь явно
     *  доминирует над вертикалью. Остаток жеста проглатываем, чтобы тап по
     *  ячейке не сработал после свайпа. */
    private class MenuPanel extends LinearLayout {
        private float downX, downY;
        private boolean tracking;

        MenuPanel(Context c) { super(c); }

        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            // 3.3.2: raw-координаты — не зависят от scale-анимации панели
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX(); downY = ev.getRawY(); tracking = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (tracking) {
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        if (dx < -Ui.dp(getContext(), 36) && Math.abs(dx) > Math.abs(dy)) {
                            tracking = false;
                            hideMenu();
                            return true; // жест наш — дальше не отдаём детям
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    tracking = false;
                    break;
                default:
                    break;
            }
            return super.dispatchTouchEvent(ev);
        }
    }

    private void buildOverview() {
        overviewPanel = new LinearLayout(this);
        overviewPanel.setOrientation(LinearLayout.VERTICAL);
        overviewGlass = new Glass.Panel(Ui.BG, 0f, 0f);   // 3.8.2: стекло обзора (без скруглений и контура)
        overviewPanel.setBackground(overviewGlass);
        overviewPanel.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overviewPanel.setVisibility(View.GONE);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setBackgroundColor(Ui.SURF);
        hdr.setPadding(dp(16), 0, dp(8), 0);
        hdr.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(tablet ? 60 : 52)));
        TextView t = new TextView(this);
        ovTitle = t; // 3.6.0
        t.setText("Вкладки");
        t.setTextColor(Ui.TXT);
        t.setTextSize(tablet ? 20 : 18);
        t.setTypeface(null, Typeface.BOLD);
        hdr.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        ImageView x = icon(R.drawable.ic_close, tablet ? 20 : 18);
        x.setOnClickListener(v -> hideOverview());
        hdr.addView(x, new LinearLayout.LayoutParams(dp(48),
                ViewGroup.LayoutParams.MATCH_PARENT));
        overviewPanel.addView(hdr);
        // 3.8.5: поиск по вкладкам, появляется плавно от 10 вкладок
        ovSearch = new EditText(this);
        ovSearch.setSingleLine(true);
        ovSearch.setHint("Найти вкладку");
        ovSearch.setHintTextColor(Ui.TXT2);
        ovSearch.setTextColor(Ui.TXT);
        ovSearch.setTextSize(14);
        ovSearch.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(Ui.SURF2);
        sbg.setCornerRadius(dp(14));
        ovSearch.setBackground(sbg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        slp.setMargins(dp(12), dp(8), dp(12), dp(4));
        ovSearch.setLayoutParams(slp);
        ovSearch.setVisibility(View.GONE);
        ovSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                ovQuery = s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                ovSig = null;
                rebuildOverview();
            }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        overviewPanel.addView(ovSearch);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        ovGrid = new LinearLayout(this);
        ovGrid.setOrientation(LinearLayout.VERTICAL);
        ovGrid.setPadding(dp(8), dp(8), dp(8), dp(8));
        sv.addView(ovGrid, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        overviewPanel.addView(sv);

        LinearLayout ftr = new LinearLayout(this);
        ftr.setOrientation(LinearLayout.HORIZONTAL);
        ftr.setGravity(Gravity.CENTER);
        ftr.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(76)));
        ImageView plus = icon(R.drawable.ic_plus, tablet ? 30 : 26);
        plus.setColorFilter(Color.WHITE);
        plus.setClickable(true);
        GradientDrawable pg = new GradientDrawable();
        pg.setShape(GradientDrawable.OVAL);
        pg.setColor(Ui.ACC);
        plus.setBackground(pg);
        int s = dp(56);
        plus.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        plus.setPadding(dp(14), dp(14), dp(14), dp(14));
        plus.setOnClickListener(v -> {
            hideOverview();
            tabs.newTab(home());
        });
        ftr.addView(plus);
        overviewPanel.addView(ftr);
    }

    // ---------- 3.8.5 ----------
    private int tintAlpha() {
        int v = getSharedPreferences(LiquidMotion.PREFS, MODE_PRIVATE).getInt("lq_tint", 69);
        return Math.round(v * 255f / 100f);
    }

    private boolean ovMatches(Tab t) {
        if (ovQuery.isEmpty()) return true;
        String s = ((t.title == null ? "" : t.title) + " " + (t.url == null ? "" : t.url))
                .toLowerCase(java.util.Locale.ROOT);
        return s.contains(ovQuery);
    }

    /** Поиск появляется плавно, когда вкладок 10 и больше; при меньшем числе прячется.
     *  Состояние — отдельным флагом: анимация скрытия не должна «перебивать» повторное появление. */
    private boolean ovSearchOn = false;

    private void updateOvSearch() {
        if (ovSearch == null || tabs == null) return;
        boolean need = tabs.count() >= 10;
        if (need == ovSearchOn) return;
        ovSearchOn = need;
        ovSearch.animate().cancel();
        if (need) {
            ovSearch.setVisibility(View.VISIBLE);
            ovSearch.setAlpha(0f);
            ovSearch.setTranslationY(-dp(10));
            ovSearch.animate().alpha(1f).translationY(0f).setDuration(240).start();
        } else {
            // ovQuery не трогаем здесь: сбросит TextWatcher при setText("") в конце анимации
            ovSearch.animate().alpha(0f).translationY(-dp(10)).setDuration(180)
                    .withEndAction(() -> {
                        if (ovSearchOn) return;        // успели включить снова
                        ovSearch.setVisibility(View.GONE);
                        ovSearch.setText("");          // TextWatcher: ovQuery = "" и перестройка обзора
                    }).start();
        }
    }

    /** Окошко под адресной строкой: ссылка текущей вкладки (тап — вернуться к ней) и кнопка «копировать». */
    private void showUrlPopup() {
        Tab a = tabs == null ? null : tabs.active();
        if (a == null || a.url == null || a.url.isEmpty() || urlEdit == null) return;
        final String u = a.url;
        hideUrlPopup();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(12), dp(6), dp(6), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.SURF);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), 0xFF2A3040);
        box.setBackground(bg);
        TextView link = new TextView(this);
        link.setText(u);
        link.setSingleLine(true);
        link.setEllipsize(TextUtils.TruncateAt.END);
        link.setTextColor(Ui.ACC);
        link.setTextSize(13);
        // 3.8.5: тап по адресу возвращает на текущую страницу — без перезагрузки и без нового перехода
        link.setOnClickListener(v -> {
            hideUrlPopup();
            hideKb();
            urlEdit.clearFocus();
        });
        box.addView(link, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView copy = icon(R.drawable.ic_copy, 18);
        copy.setColorFilter(Ui.TXT2);
        copy.setPadding(dp(8), dp(8), dp(8), dp(8));
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Nimbus", u));
            Toast.makeText(this, "Ссылка скопирована", Toast.LENGTH_SHORT).show();
            hideUrlPopup();
        });
        box.addView(copy, new LinearLayout.LayoutParams(dp(36), dp(36)));
        urlPop = new PopupWindow(box, Math.max(dp(200), urlEdit.getWidth()),
                ViewGroup.LayoutParams.WRAP_CONTENT, false);
        urlPop.setOutsideTouchable(true);
        urlPop.setElevation(dp(8));
        urlPop.showAsDropDown(urlEdit, 0, dp(4));
    }

    private void hideUrlPopup() {
        if (urlPop != null && urlPop.isShowing()) urlPop.dismiss();
    }

    /** Меню вкладки (долгое нажатие на карточку): закрепить / открепить, закрыть. */
    private void showTabMenu(final Tab t) {
        final String[] items = {t.pinned ? "Открепить" : "Закрепить", "Закрыть вкладку"};
        new android.app.AlertDialog.Builder(this)
                .setItems(items, (d, which) -> {
                    if (which == 0) tabs.setPinned(t, !t.pinned);
                    else tabs.closeByTab(t);
                })
                .show();
    }

    /** 3.8.2: снимок экрана в 1/4 под обзор — до его показа. Только API 33+. */
    private void prepareOverviewGlass() {
        if (overviewGlass == null || rootFrame == null || !Glass.refractionSupported()) return;
        float dens = getResources().getDisplayMetrics().density;
        float scale = 0.25f;
        android.graphics.Bitmap cap = Glass.capture(rootFrame, 0, 0,
                rootFrame.getWidth(), rootFrame.getHeight(), scale);
        overviewGlass.setTintAlpha(tintAlpha());
        overviewGlass.setBackdrop(cap, 14f * dens * scale, 6f * dens * scale);
    }

    private void showOverview() {
        hideMenu();
        rebuildOverview();
        ovGen++; // отменяет отложенное скрытие
        overviewPanel.animate().cancel();
        overviewPanel.setScaleX(1f);
        overviewPanel.setScaleY(1f);
        overviewPanel.setAlpha(0f);
        prepareOverviewGlass();
        updateOvSearch();   // 3.8.5
        overviewPanel.setVisibility(View.VISIBLE);
        // 3.7.0: обзор растёт из чипа «вкладки» (или из «⋮») жидкой поверхностью
        liquidPanel(overviewPanel, overviewSource(), true, null);
        if (ovTitle != null) Ui.rise(ovTitle, Ui.TXT, Ui.BG, 22);
        // 3.3.0: карточки вкладок «выпрыгивают» по очереди
        int d = 0;
        for (int i = 0; i < ovGrid.getChildCount(); i++) {
            View rowV = ovGrid.getChildAt(i);
            if (!(rowV instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) rowV;
            for (int j = 0; j < row.getChildCount(); j++) {
                View c = row.getChildAt(j);
                ViewGroup.LayoutParams clp = c.getLayoutParams();
                if (clp == null || clp.height <= 1) continue; // пустой заполнитель
                c.animate().cancel();
                c.setAlpha(0f);
                c.setScaleX(0.85f);
                c.setScaleY(0.85f);
                c.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setStartDelay(d).setDuration(200)
                        .setInterpolator(new OvershootInterpolator(1.3f)).start();
                d += 25;
            }
        }
    }

    private void hideOverview() {
        if (overviewPanel == null || overviewPanel.getVisibility() != View.VISIBLE) return;
        if (ovSearch != null && ovSearch.hasFocus()) { hideKb(); ovSearch.clearFocus(); }   // 3.8.5: не оставляем клавиатуру поиска
        final int g = ++ovGen;
        liquidPanel(overviewPanel, overviewSource(), false, () -> {
            if (g != ovGen) return;
            overviewPanel.setVisibility(View.GONE);
            overviewPanel.setAlpha(1f);
        });
    }

    private void rebuildOverview() {
        updateOvSearch();
        // 3.8.5: показываем только совпавшие с поиском вкладки; индексы — настоящие (для select)
        java.util.List<Integer> shown = new java.util.ArrayList<>();
        for (int k = 0; k < tabs.count(); k++) if (ovMatches(tabs.get(k))) shown.add(k);
        // 3.8.2: перестраиваем обзор только при изменении состава, активной вкладки или заголовков
        StringBuilder sb = new StringBuilder();
        sb.append(tabs.activeIndex()).append('|').append(getResources().getDisplayMetrics().widthPixels)
          .append('|').append(ovQuery);
        for (int k : shown) {
            Tab tk = tabs.get(k);
            sb.append('\n').append(System.identityHashCode(tk)).append('|').append(tk.title)
              .append('|').append(tk.url).append('|').append(tk.pinned);
        }
        String sig = sb.toString();
        if (sig.equals(ovSig) && ovGrid.getChildCount() > 0) return;
        ovSig = sig;
        ovGrid.removeAllViews();
        int cols = getResources().getDisplayMetrics().widthPixels >= dp(600) ? 3 : 2;
        int i = 0;
        while (i < shown.size()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            int end = Math.min(i + cols, shown.size());
            for (int k = i; k < end; k++) {
                int ti = shown.get(k);
                View c = tabCard(tabs.get(ti), ti);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                p.setMargins(dp(6), dp(6), dp(6), dp(6));
                row.addView(c, p);
            }
            for (int k = end; k < i + cols; k++) {
                View sp = new View(this);
                sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                row.addView(sp);
            }
            ovGrid.addView(row);
            i = end;
        }
        if (shown.isEmpty() && !ovQuery.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("Ничего не найдено");
            e.setTextColor(Ui.TXT2);
            e.setTextSize(14);
            e.setPadding(dp(16), dp(24), dp(16), dp(24));
            ovGrid.addView(e);
        }
    }

    private View tabCard(final Tab t, final int i) {
        FrameLayout card = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.SURF2);
        g.setCornerRadius(dp(16));
        card.setBackground(g);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(12), dp(34), dp(12));
        TextView title = new TextView(this);
        String ti = (t.title == null || t.title.isEmpty()) ? t.url : t.title;
        title.setText(t.pinned ? "● " + ti : ti);   // 3.8.5: закреплённая помечена точкой
        title.setTextColor(Ui.TXT);
        title.setTextSize(tablet ? 17 : 15);
        title.setTypeface(null, Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        TextView url = new TextView(this);
        url.setText(t.url);
        url.setTextColor(Ui.TXT2);
        url.setTextSize(tablet ? 13 : 11);
        url.setSingleLine(true);
        url.setEllipsize(TextUtils.TruncateAt.END);
        url.setPadding(0, dp(4), 0, 0);
        col.addView(title);
        col.addView(url);
        card.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView x = icon(R.drawable.ic_close, tablet ? 16 : 14);
        x.setColorFilter(Ui.TXT2);
        FrameLayout.LayoutParams xlp = new FrameLayout.LayoutParams(dp(36), dp(36));
        xlp.gravity = Gravity.TOP | Gravity.END;
        x.setLayoutParams(xlp);
        x.setPadding(dp(10), dp(11), dp(10), dp(11));
        x.setOnClickListener(v -> tabs.closeByTab(t));
        card.addView(x);

        card.setClickable(true);
        Ui.tapFx(card); // 3.3.0
        card.setOnLongClickListener(v -> { showTabMenu(t); return true; });   // 3.8.5
        card.setOnClickListener(v -> {
            selectTab(i);
            hideOverview();
        });
        return card;
    }

    // ---------- навигация ----------

    private void goFromInput(String s) {
        s = s.trim();
        if (s.isEmpty()) return;
        String url;
        if (s.contains(" ") || !(s.contains(".") || s.toLowerCase().startsWith("localhost"))) {
            String tpl = prefs.getString("engine", SettingsActivity.DEFAULT_ENGINE);
            try {
                url = String.format(tpl, URLEncoder.encode(s, "UTF-8"));
            } catch (Exception e) {
                url = String.format(tpl, s);
            }
        } else {
            url = s.contains("://") ? s : "https://" + s;
        }
        if (url != null && url.startsWith("nimbus://")) url = TabManager.HOME;
        // 3.6.4: адресная строка — тоже только web-схемы: вставленный
        // «javascript:...» или «data:...» больше не исполнится в странице
        if (!Ui.safeWebUrl(url)) {
            NimbusApp.add(this, "адрес отклонён (схема): " + s);
            Toast.makeText(this, "Поддерживаются только http/https-адреса",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Tab a = tabs.active();
        if (a != null && a.videoPlaying && !url.equals(a.url)) {
            floating.floatTab(a, a.lastContainerIndex);
            tabs.newTab(url);
        } else if (a != null && TabManager.HOME.equals(url)) {
            tabs.resetToHome(a.web);
        } else if (a != null) {
            tabs.loadMain(a.web, url);   // 3.7.3: https первым
        } else {
            tabs.newTab(url);
        }
    }

    private void clearCache() {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) {}
        deleteDir(getCacheDir());
        Toast.makeText(this, "Кэш и куки очищены", Toast.LENGTH_SHORT).show();
    }

    private static void deleteDir(File d) {
        if (d == null) return;
        File[] ch = d.listFiles();
        if (ch != null) for (File f : ch) {
            if (f.isDirectory()) deleteDir(f);
            else f.delete();
        }
    }

    private void hideKb() {
        View v = getCurrentFocus();
        if (v == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    // ---------- PiP ----------

    private void enterPipSmart() {
        Tab a = tabs.active();
        if (a != null && !floating.isFloating()) {
            floating.floatTab(a, a.lastContainerIndex);
            updateAutoPip(true);
        }
        // на Android 12+ системный PiP поднимется сам при уходе из приложения;
        // на старых — просим сразу
        if (Build.VERSION.SDK_INT < 31) enterPip();
    }

    private void enterPip() {
        PictureInPictureParams.Builder bld = new PictureInPictureParams.Builder();
        bld.setAspectRatio(new Rational(16, 9));
        if (Build.VERSION.SDK_INT >= 31) bld.setAutoEnterEnabled(true);
        // системный PiP разрешён только из мультиокна/fullscreen — на время
        // вызова временно переводим окно в fullscreen-состояние
        View d = getWindow().getDecorView();
        int old = d.getSystemUiVisibility();
        d.setSystemUiVisibility(old | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        try {
            enterPictureInPictureMode(bld.build());
        } catch (Throwable ignored) {
        }
        d.setSystemUiVisibility(old);
    }

    /** Авто-PiP (Android 12+): параметры обновляются при старте/паузе видео. */
    private void updateAutoPip(boolean videoActive) {
        if (Build.VERSION.SDK_INT < 31) return;
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder();
        b.setAspectRatio(new Rational(16, 9));
        b.setAutoEnterEnabled(videoActive);
        try {
            setPictureInPictureParams(b.build());
        } catch (Throwable ignored) {}
    }

    /** Переход на вкладку; если она в плавающем окне — возвращаем её в браузер. */
    private void selectTab(int i) {
        Tab t = (tabs == null || i < 0 || i >= tabs.count()) ? null : tabs.get(i);
        if (t != null && floating != null && floating.getTab() == t) floating.unfloat();
        tabs.select(i);
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        Tab a = tabs.active();
        boolean vid = floating.isFloating() || (a != null && a.videoPlaying);
        if (!vid) return;
        if (!floating.isFloating() && a != null) floating.floatTab(a, a.lastContainerIndex);
        updateAutoPip(true);
        enterPip();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration cfg) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, cfg);
        inPip = isInPictureInPictureMode;
        if (isInPictureInPictureMode) {
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            setBarsVisible(false);
            pipTopVis = topStack != null ? topStack.getVisibility() : View.GONE;
            pipStripVis = stripRow != null ? stripRow.getVisibility() : View.GONE;
            if (topStack != null) topStack.setVisibility(View.GONE);
            if (stripRow != null) stripRow.setVisibility(View.GONE);
            Tab a = tabs.active();
            if (!floating.isFloating() && a != null && a.videoPlaying)
                floating.floatTab(a, a.lastContainerIndex);
            if (floating.isFloating()) floating.enterPipLayout();
        } else {
            getWindow().setBackgroundDrawable(new ColorDrawable(Ui.BG));
            setBarsVisible(true);
            if (topStack != null) topStack.setVisibility(pipTopVis);
            if (stripRow != null) stripRow.setVisibility(pipStripVis);
            floating.exitPipLayout();
        }
    }

    private void setBarsVisible(boolean vis) {
        int v = vis ? View.VISIBLE : View.GONE;
        topBar.setVisibility(v);
        bottomBar.setVisibility(v);
        if (!vis) progress.setVisibility(View.GONE);
    }

    // ---------- иммерсивный режим ----------

    private boolean immersive() {
        // на планшете системную нижнюю панель прячем по умолчанию (вайбы Яндекса);
        // возврат — свайп снизу, тумблер в меню возвращает привычное поведение
        return prefs.contains("immersive")
                ? prefs.getBoolean("immersive", false) : tablet;
    }

    /** Прячем системную нижнюю панель навигации (свайп снизу возвращает её).
     *  Док десктоп-режима OnePlus — системный слой, его прячет сама система. */
    private void applyImmersive() { systemBars(immersive(), false); }

    /** systemBars(true, true) — «кинотеатр»: системные панели скрыты полностью. */
    private void systemBars(boolean hideNav, boolean hideStatus) {
        if (Build.VERSION.SDK_INT < 30) return;
        android.view.WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        if (hideNav || hideStatus) {
            int types = 0;
            if (hideNav) types |= android.view.WindowInsets.Type.navigationBars();
            if (hideStatus) types |= android.view.WindowInsets.Type.statusBars();
            c.hide(types);
            c.setSystemBarsBehavior(
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_SWIPE);
        } else {
            c.show(android.view.WindowInsets.Type.systemBars());
        }
    }

    // ---------- полноэкранное видео ----------

    private void showFullscreen(View v, WebChromeClient.CustomViewCallback cb) {
        fsHolder.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fsHolder.setVisibility(View.VISIBLE);
        fsCallback = cb;
        setBarsVisible(false);
        systemBars(true, true);
    }

    private void hideFullscreen() {
        if (fsCallback != null) {
            try { fsCallback.onCustomViewHidden(); } catch (Exception ignored) {}
            fsCallback = null;
        }
        fsHolder.removeAllViews();
        fsHolder.setVisibility(View.GONE);
        if (!inPip) { setBarsVisible(true); applyImmersive(); }
    }

    // ---------- TabManager.Host ----------

    @Override public void onActiveChanged(Tab t) {
        if (t == null) return;
        // авто-мини-плеер (паттерн опенсорсных браузеров, напр. Tarn): при уходе
        // с вкладки, где играет видео, видео само уезжает в плавающее окно
        if (lastActiveTab != null && lastActiveTab != t
                && lastActiveTab.videoPlaying && !floating.isFloating()) {
            floating.floatTab(lastActiveTab, lastActiveTab.lastContainerIndex);
        }
        lastActiveTab = t;
        setUrlText(t.url);
        setTabsCount();
        updateNav();
        rebuildTabsStrip();
    }

    @Override public void onTabsChanged() {
        setTabsCount();
        if (overviewPanel.getVisibility() == View.VISIBLE) rebuildOverview();
        rebuildTabsStrip();
        requestSave();
    }

    @Override public void onFavicon(String url) { stripSig = null; ovSig = null; rebuildTabsStrip(); }

    // ---------- перетаскивание вкладок в ленте (кастомное: призрак под пальцем, соседние уступают) ----------

    private final List<View> stripChips = new ArrayList<>();
    private final List<GradientDrawable> stripBgs = new ArrayList<>();
    private final List<TextView> stripTexts = new ArrayList<>();
    private List<String> stripSig = null;
    // сохранение сессии: не чаще раза в 400 мс (раньше — на каждое переключение с записью файла)
    private final android.os.Handler saveHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable saveRunnable = () -> saveSession();
    private int dragFromIdx = -1;
    private int dragTargetIdx = -1;
    private int dragChipWidth = 0;
    private View dragGhost;
    private float[] dragMids;
    private float[] dragLefts;
    private float[] dragWs;
    private int dragTop;
    private int dragChipW;

    private void attachChipDrag(final LinearLayout chip, final int idx) {
        chip.setLongClickable(true);
        chip.setOnLongClickListener(v -> { startChipDrag(chip, idx); return true; });
        chip.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if (dragFromIdx == idx && dragGhost != null) {
                        moveChipDrag(e.getRawX(), e.getRawY());
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragFromIdx == idx) { endChipDrag(); return true; }
                    return false;
                default:
                    return false;
            }
        });
    }

    private void startChipDrag(View chip, int idx) {
        if (tabs == null || tabs.count() < 2 || rootFrame == null) return;
        dragFromIdx = idx;
        dragTargetIdx = idx;
        dragChipWidth = chip.getWidth() + dp(6);
        dragChipW = chip.getWidth();
        dragLefts = new float[stripChips.size()];
        dragWs = new float[stripChips.size()];
        dragTop = 0;
        for (int i = 0; i < stripChips.size(); i++) {
            int[] m = new int[2];
            stripChips.get(i).getLocationOnScreen(m);
            dragLefts[i] = m[0];
            dragWs[i] = stripChips.get(i).getWidth();
            if (i == idx) dragTop = m[1];
        }
        chip.setAlpha(0.35f);
        chip.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        if (stripView != null) stripView.requestDisallowInterceptTouchEvent(true);
        Tab t = tabs.get(idx);
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(Ui.SURF2);
        gbg.setCornerRadius(dp(12));
        g.setBackground(gbg);
        g.setElevation(dp(10));
        g.setAlpha(0.95f);
        ImageView gf = icon(R.drawable.ic_tabs, 18);
        android.graphics.Bitmap fb = (t == null) ? null : Library.get(this).favicon(t.url);
        if (fb != null) gf.setImageBitmap(fb);
        else gf.setColorFilter(Ui.TXT2);
        TextView gt = new TextView(this);
        String s = (t == null || t.title == null || t.title.isEmpty())
                ? (t == null ? "" : t.url) : t.title;
        gt.setText(s);
        gt.setTextColor(Ui.TXT);
        gt.setTextSize(14);
        gt.setSingleLine(true);
        gt.setEllipsize(TextUtils.TruncateAt.END);
        gt.setMaxWidth(dp(150));
        gt.setPadding(dp(8), 0, dp(10), 0);
        g.addView(gf);
        g.addView(gt);
        int[] rloc = new int[2];
        rootFrame.getLocationOnScreen(rloc);
        int[] cloc = new int[2];
        chip.getLocationOnScreen(cloc);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        glp.leftMargin = cloc[0] - rloc[0];
        glp.topMargin = cloc[1] - rloc[1];
        dragGhost = g;
        rootFrame.addView(g, glp);
        dragMids = new float[stripChips.size()];
        for (int i = 0; i < stripChips.size(); i++)
            dragMids[i] = dragLefts[i] + dragWs[i] / 2f;
        g.post(() -> {
            if (dragGhost == g) moveChipDrag(cloc[0] + chip.getWidth() / 2f, cloc[1] + dp(20));
        });
    }

    private void moveChipDrag(float rawX, float rawY) {
        if (dragGhost == null || rootFrame == null || dragLefts == null) return;
        int target = dragFromIdx;
        if (dragMids != null) {
            for (int i = 0; i < dragMids.length; i++) {
                if (i == dragFromIdx) continue;
                if (i < dragFromIdx && rawX < dragMids[i]) target = Math.min(target, i);
                if (i > dragFromIdx && rawX > dragMids[i]) target = Math.max(target, i);
            }
        }
        dragTargetIdx = target;
        shiftChips(target);
        // призрак сам встаёт в слот, куда вкладка ляжет после отпускания пальца
        int[] rloc = new int[2];
        rootFrame.getLocationOnScreen(rloc);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dragGhost.getLayoutParams();
        lp.width = Math.max(dp(80), dragChipW);
        lp.leftMargin = slotLeft(target) - rloc[0];
        lp.topMargin = dragTop - rloc[1];
        dragGhost.setLayoutParams(lp);
    }

    /** Левый край (screen) слота вкладки в финальном порядке — превью без отпускания. */
    private int slotLeft(int target) {
        int n = stripChips.size();
        if (n == 0 || dragLefts == null) return 0;
        if (target <= dragFromIdx) return Math.round(dragLefts[target]);
        if (target + 1 < n) return Math.round(dragLefts[target + 1]);
        return Math.round(dragLefts[n - 1] + dragWs[n - 1] + dp(6));
    }

    private void shiftChips(int target) {
        for (int i = 0; i < stripChips.size(); i++) {
            View c = stripChips.get(i);
            if (i == dragFromIdx) { c.animate().cancel(); c.setTranslationX(0); continue; }
            float tx = 0;
            if (target > dragFromIdx && i > dragFromIdx && i <= target) tx = -dragChipWidth;
            else if (target < dragFromIdx && i >= target && i < dragFromIdx) tx = dragChipWidth;
            c.animate().translationX(tx).setDuration(130).start();
        }
    }

    private void endChipDrag() {
        if (dragGhost != null && dragGhost.getParent() != null)
            ((ViewGroup) dragGhost.getParent()).removeView(dragGhost);
        dragGhost = null;
        dragMids = null;
        for (View c : stripChips) { c.animate().cancel(); c.setTranslationX(0); c.setAlpha(1f); }
        int from = dragFromIdx, target = dragTargetIdx;
        dragFromIdx = -1;
        dragTargetIdx = -1;
        if (stripView != null) stripView.requestDisallowInterceptTouchEvent(false);
        if (target >= 0 && target != from && tabs != null) tabs.moveTab(from, target);
        else rebuildTabsStrip();
    }

    /** Полоса вкладок (десктоп-стиль): фавиконка, заголовок, крестик; активная — обводка. */
    private void rebuildTabsStrip() {
        if (tabsStrip == null || tabs == null) return;
        if (tablet && !inPip && stripRow != null
                && stripRow.getVisibility() != View.VISIBLE)
            stripRow.setVisibility(View.VISIBLE);
        List<String> sig = new ArrayList<>();
        for (int i = 0; i < tabs.count(); i++) {
            Tab st = tabs.get(i);
            sig.add(System.identityHashCode(st) + "|" + st.title + "|" + st.url);
        }
        if (sig.equals(stripSig) && stripBgs.size() == tabs.count() && stripTexts.size() == tabs.count()) {
            // быстрый путь: состав тот же, меняется только активная — перекрашиваем без пересоздания
            int ai0 = tabs.activeIndex();
            for (int i = 0; i < stripBgs.size(); i++) {
                boolean on = i == ai0;
                stripBgs.get(i).setColor(on ? Ui.SURF2 : 0xFF202634);
                stripTexts.get(i).setTextColor(on ? Ui.TXT : Ui.TXT2);
            }
            animateStrip();
            return;
        }
        stripSig = sig;
        tabsStrip.removeAllViews();
        stripChips.clear();
        stripBgs.clear();
        stripTexts.clear();
        for (int i = 0; i < tabs.count(); i++) {
            final Tab t = tabs.get(i);
            final int idx = i;
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setClickable(true);
            boolean act = (i == tabs.activeIndex());
            GradientDrawable cbg = new GradientDrawable();
            cbg.setColor(act ? Ui.SURF2 : 0xFF202634);
            cbg.setCornerRadius(dp(12));
            chip.setBackground(cbg);
            stripBgs.add(cbg);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            clp.setMargins(dp(3), 0, dp(3), 0);
            chip.setLayoutParams(clp);
            ImageView fv = new ImageView(this);
            android.graphics.Bitmap fb = Library.get(this).favicon(t.url);
            if (fb != null) fv.setImageBitmap(fb);
            else {
                fv.setImageResource(R.drawable.ic_tabs);
                fv.setColorFilter(Ui.TXT2);
            }
            int fs = dp(18);
            fv.setLayoutParams(new LinearLayout.LayoutParams(fs, fs));
            chip.addView(fv);
            TextView tt = new TextView(this);
            String s = (t.title == null || t.title.isEmpty()) ? t.url : t.title;
            tt.setText(s);
            tt.setTextColor(act ? Ui.TXT : Ui.TXT2);
            stripTexts.add(tt);
            tt.setTextSize(14);
            tt.setSingleLine(true);
            tt.setEllipsize(TextUtils.TruncateAt.END);
            tt.setMaxWidth(dp(150));
            tt.setPadding(dp(8), 0, dp(2), 0);
            chip.addView(tt);
            ImageView cx = icon(R.drawable.ic_close, 16);
            cx.setColorFilter(Ui.TXT2);
            cx.setPadding(dp(5), dp(6), dp(6), dp(6));
            cx.setOnClickListener(v -> tabs.closeByTab(t));
            chip.addView(cx, new LinearLayout.LayoutParams(dp(28), dp(28)));
            chip.setMinimumWidth(dp(120));
            attachChipDrag(chip, idx);
            chip.setOnClickListener(v -> selectTab(idx));
            stripChips.add(chip);
            tabsStrip.addView(chip);
        }
        // 3.3.0: чип новой вкладки «влетает» в ленту
        if (lastStripCount >= 0 && tabs.count() > lastStripCount && !stripChips.isEmpty()) {
            final View last = stripChips.get(stripChips.size() - 1);
            last.setAlpha(0f);
            last.setScaleX(0.5f);
            last.setScaleY(0.5f);
            last.post(() -> {
                last.setPivotX(last.getWidth() / 2f);
                last.setPivotY(last.getHeight() / 2f);
                last.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
                        .setInterpolator(new OvershootInterpolator(1.7f)).start();
            });
        }
        animateStrip();
    }

    private void animateStrip() {
        lastStripCount = tabs.count();
        // 3.4.0: при переключении активный чип «подпрыгивает» пружинкой
        int ai = tabs.activeIndex();
        if (lastActiveIdx >= 0 && ai != lastActiveIdx && ai >= 0 && ai < stripChips.size()) {
            View c = stripChips.get(ai);
            c.animate().cancel();
            c.setScaleX(0.9f);
            c.setScaleY(0.9f);
            c.animate().scaleX(1f).scaleY(1f).setDuration(230)
                    .setInterpolator(new OvershootInterpolator(2f)).start();
        }
        lastActiveIdx = ai;
    }

    @Override public void onUrlChanged(Tab t, String url) {
        if (errorPanel != null && errorPanel.getVisibility() == View.VISIBLE
                && url != null && url.startsWith("http"))
            errorPanel.setVisibility(View.GONE);
        if (t == tabs.active()) { setUrlText(url); updateNav(); }
    }

    @Override public void onProgress(int p) {
        if (p >= 100) {
            progress.setVisibility(View.GONE);
            // 3.4.0: загрузка кончилась — кнопка «разворачивается» обратно в обновление
            boolean was = spinRunning || reloadStopIcon;
            setReloadSpin(false);
            reloadStopIcon = false;
            if (was && reloadBtn != null)
                reloadBtn.setImageResource(R.drawable.ic_refresh);
        } else {
            // 3.3.0: полоса прогресса плавно проявляется
            if (progress.getVisibility() != View.VISIBLE) {
                progress.setAlpha(0f);
                progress.setVisibility(View.VISIBLE);
            }
            progress.animate().alpha(1f).setDuration(160).start();
            progress.setProgress(p);
            // 3.4.0: пока грузится — иконка крутится (если не показан «стоп-крест»)
            setReloadSpin(!reloadStopIcon);
        }
    }

    @Override public void onVideoState(Tab t, boolean playing) {
        // Android 12+: авто-PiP включается только пока играет видео —
        // при уходе из приложения система сама поднимет PiP-окно
        Tab a = tabs.active();
        updateAutoPip((a != null && a.videoPlaying) || floating.isFloating());
    }

    @Override public void onNavigateAwayFromVideo(Tab t, String newUrl) {
        floating.floatTab(t, t.lastContainerIndex);
        tabs.newTab(newUrl);
    }

    @Override public void onNewWindow(String url) {
        // 3.6.4: новое окно может попросить любая страница через JS-мост
        if (!Ui.safeWebUrl(url)) {
            NimbusApp.add(this, "onNewWindow отклонён: " + url);
            return;
        }
        tabs.newTab(url);
    }

    @Override public void onTabClosed(Tab t) {
        if (floating != null) floating.onTabDestroyed(t);
    }

    @Override public void onShowFullscreen(View v, WebChromeClient.CustomViewCallback cb) {
        showFullscreen(v, cb);
    }

    @Override public void onHideFullscreen() { hideFullscreen(); }

    @Override public void onNoTabs() { tabs.newTab(home()); }

    // ---------- back ----------

    @Override
    public void onBackPressed() {
        handleBack();
    }

    void handleBack() {
        if (fsHolder.getVisibility() == View.VISIBLE) { hideFullscreen(); return; }
        if (overviewPanel.getVisibility() == View.VISIBLE) {
            hideOverview(); return; // 3.3.0: не Резко, а с fade
        }
        if (menuPanel.getVisibility() == View.VISIBLE) { hideMenu(); return; }
        Tab a = tabs.active();
        if (a != null && a.web.canGoBack()) { a.web.goBack(); return; }
        if (tabs.count() > 1) { tabs.closeByTab(a); return; }
        super.onBackPressed();
    }

    // ---------- утилиты ----------

    /** Контент панелей капируется по центру: на планшете не расползается на всю ширину. */
    private int contentWidth() {
        int w = getResources().getDisplayMetrics().widthPixels;
        // планшет: контент на всю ширину окна (как десктопный Яндекс), tiny поля задаёт
        // паддинг панели; телефон: кадр 760dp, чтобы строка не растягивалась на весь экран
        if (tablet) return ViewGroup.LayoutParams.MATCH_PARENT;
        float sc = prefs == null ? 1f : prefs.getFloat("uiscale", 1f);
        return Math.min(w, dp(760 * sc));
    }

    /** Гасим стрелки назад/вперёд, когда идти некуда. */
    private void updateNav() {
        Tab a = tabs == null ? null : tabs.active();
        // 3.4.0: стрелки загораются плавно, а не мгновенно
        if (navBack != null) fadeAlpha(navBack, a != null && a.web.canGoBack() ? 1f : 0.35f);
        if (navFwd != null) fadeAlpha(navFwd, a != null && a.web.canGoForward() ? 1f : 0.35f);
    }

    private void fadeAlpha(View v, float to) {
        if (Math.abs(v.getAlpha() - to) < 0.01f) return;
        v.animate().alpha(to).setDuration(160).start();
    }

    /** 3.4.0: иконка «обновить» крутится, пока страница грузится. */
    private void setReloadSpin(boolean on) {
        if (reloadBtn == null || on == spinRunning) return;
        spinRunning = on;
        if (on) {
            spinAnim = ObjectAnimator.ofFloat(reloadBtn, View.ROTATION, 0f, 360f);
            spinAnim.setDuration(900);
            spinAnim.setRepeatCount(ObjectAnimator.INFINITE);
            spinAnim.setInterpolator(new LinearInterpolator());
            spinAnim.start();
        } else {
            if (spinAnim != null) { spinAnim.cancel(); spinAnim = null; }
            reloadBtn.animate().cancel();
            reloadBtn.setRotation(0f);
        }
    }

    /** 3.4.0: адресная строка в фокусе плавно светится акцентом (бордер + подложка). */
    private void urlGlow(boolean focus) {
        if (urlBg == null) return;
        if (urlGlow != null) urlGlow.cancel();
        urlGlow = ValueAnimator.ofFloat(focus ? 0f : 1f, focus ? 1f : 0f);
        urlGlow.setDuration(220);
        final GradientDrawable bg = urlBg;
        urlGlow.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            bg.setColor(Ui.mix(Ui.SURF2, Ui.ACC, 0.09f * f));
            bg.setStroke(dp(1), Ui.mix(0xFF2A3040, Ui.ACC, 0.75f * f));
        });
        urlGlow.start();
    }

    /** 3.4.0: маленький «импульс» вида (счётчик вкладок и др.). */
    private void pulse(View v) {
        v.animate().cancel();
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.animate().scaleX(1.35f).scaleY(1.35f).setDuration(110)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(150)
                        .setInterpolator(new OvershootInterpolator(2.2f)).start())
                .start();
    }

    /** 3.4.0: счётчик вкладок с «пульсом» при изменении числа. */
    private void setTabsCount() {
        if (tabsCount == null || tabs == null) return;
        int n = tabs.count();
        tabsCount.setText(String.valueOf(n));
        if (lastCount >= 0 && n != lastCount) pulse(tabsCount);
        lastCount = n;
    }

    /** Адрес показываем «хвостом» (домен и путь), а не началом длинного query. */
    private void setUrlText(String url) {
        shownUrl = url == null ? "" : url;
        shownTab = tabs == null ? null : tabs.active();
        renderUrl();
    }

    /** В простое — «домен › заголовок» (вайбы Яндекс.Умной строки), в фокусе — полный адрес. */
    private void renderUrl() {
        if (urlEdit == null || urlEdit.isFocused()) return;
        String full = shownUrl;
        updateUrlIcon(full);
        if (full.isEmpty() || TabManager.HOME.equals(full)) { urlEdit.setText(""); return; }
        String pretty = prettyUrl(full, shownTab);
        urlEdit.setText(pretty);
        urlEdit.setSelection(pretty.length());
    }

    /** Замок для https, лупа для всего остального. */
    private void updateUrlIcon(String url) {
        if (urlEdit == null) return;
        android.graphics.drawable.Drawable d =
                (url != null && url.startsWith("https://")) ? lockD : searchD;
        if (d != null) urlEdit.setCompoundDrawablesRelative(d, null, null, null);
    }

    private String prettyUrl(String u, Tab t) {
        String s = u.replaceFirst("^(https?://)", "").replaceFirst("^(www\\.)?", "");
        int cut = s.indexOf('/');
        String host = cut >= 0 ? s.substring(0, cut) : s;
        String title = (t == null || t.title == null) ? "" : t.title.trim();
        if (!title.isEmpty() && !title.equals(host) && !title.equals(s))
            return host + "  ›  " + title;
        return host;
    }

    // ---------- сохранялка сессии ----------

    private void requestSave() {
        saveHandler.removeCallbacks(saveRunnable);
        saveHandler.postDelayed(saveRunnable, 400);
    }

    private void saveSession() {
        if (tabs == null) return;
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (Tab t : tabs.all()) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("url", (t.url != null && !t.url.isEmpty()) ? t.url : home());
                o.put("title", t.title);
                o.put("pinned", t.pinned);      // 3.8.5
                arr.put(o);
            }
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("tabs", arr);
            root.put("active", tabs.activeIndex());
            prefs.edit().putString("session", root.toString()).apply();
            // 3.8.2: подробный список — только для малого числа вкладок (иначе журнал пишется на каждое сохранение)
            StringBuilder j = new StringBuilder("сессия: сохранено " + arr.length()
                    + ", активная " + tabs.activeIndex());
            if (arr.length() <= 5) for (int i = 0; i < arr.length(); i++) {
                String u = arr.getJSONObject(i).optString("url");
                j.append("\n  ").append(i).append(": ")
                 .append(u.length() > 70 ? u.substring(0, 70) : u);
            }
            NimbusApp.add(this, j.toString());
        } catch (Exception ignored) {}
    }

    private boolean restoreSession() {
        String s = prefs.getString("session", null);
        if (s == null) return false;
        try {
            org.json.JSONObject root = new org.json.JSONObject(s);
            org.json.JSONArray arr = root.optJSONArray("tabs");
            if (arr == null || arr.length() == 0) return false;
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject so = arr.getJSONObject(i);
                tabs.addRestored(so.optString("url", home()), so.optString("title", "")).pinned = so.optBoolean("pinned", false); // 3.8: без WebView, 3.8.5: закрепление
            }
            tabs.select(Math.max(0, Math.min(arr.length() - 1, root.optInt("active", 0))));
            NimbusApp.add(this, "сессия: восстановлено вкладок " + arr.length());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- разрешения и файловый пикер (2.1) ----------

    // 3.6.3: память решений сайтов — geo/cam ключуются по хосту origin
    private String permKey(String origin, String what) {
        String host = origin;
        try {
            String h = Uri.parse(origin).getHost();
            if (h != null && !h.isEmpty()) host = h;
        } catch (Exception ignored) {}
        return what + "/" + host;
    }

    private void permSave(String key, boolean allow) {
        try { prefs.edit().putString(key, allow ? "allow" : "deny").apply(); }
        catch (Exception ignored) {}
    }

    /** <input type=file> на сайтах: SAF-выбор одного/нескольких файлов.
     *  3.6.3: accept-типы фильтруются до настоящих MIME (расширения вроде
     *  ".pdf" больше не убивают пикер), мульти-выбор берётся из атрибута
     *  multiple, есть запасной GET_CONTENT и антизалипание инпута. */
    public void openFilePicker(android.webkit.ValueCallback<Uri[]> cb,
            android.webkit.WebChromeClient.FileChooserParams p) {
        // 3.6.3: антизалипание — если предыдущий инпут не отвечает, гасим его
        if (pendingFileCb != null && pendingFileCb != cb) {
            try { pendingFileCb.onReceiveValue(null); } catch (Exception ignored) {}
            pendingFileCb = null;
        }
        pendingFileCb = cb;
        String[] types = null;
        try { types = p.getAcceptTypes(); } catch (Exception ignored) {}
        boolean multi = false;
        try {
            multi = p.getMode() ==
                    android.webkit.WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
        } catch (Exception ignored) {}
        java.util.List<String> mimes = new java.util.ArrayList<>();
        if (types != null)
            for (String t : types)
                if (t != null && t.contains("/") && !t.contains("*/*"))
                    mimes.add(t.toLowerCase(java.util.Locale.ROOT));
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multi);
        if (mimes.size() == 1) i.setType(mimes.get(0));
        else {
            i.setType("*/*");
            if (mimes.size() > 1)
                i.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toArray(new String[0]));
        }
        try {
            startActivityForResult(i, REQ_FILE);
        } catch (Exception e) {
            // запасной путь: классический GET_CONTENT — SAF может отсутствовать
            try {
                Intent g = new Intent(Intent.ACTION_GET_CONTENT)
                        .addCategory(Intent.CATEGORY_OPENABLE);
                g.setType(mimes.size() == 1 ? mimes.get(0) : "*/*");
                g.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multi);
                startActivityForResult(g, REQ_FILE);
            } catch (Exception e2) {
                pendingFileCb = null;
                NimbusApp.add(this, "выбор файлов: нечем открыть — " + e2);
                try { cb.onReceiveValue(null); } catch (Exception ignored) {}
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILE) return;
        android.webkit.ValueCallback<Uri[]> cb = pendingFileCb;
        pendingFileCb = null;
        if (cb == null) return;
        if (res == RESULT_OK && data != null) {
            java.util.List<Uri> uris = new java.util.ArrayList<>();
            if (data.getData() != null) uris.add(data.getData());
            if (data.getClipData() != null) {
                for (int k = 0; k < data.getClipData().getItemCount(); k++)
                    uris.add(data.getClipData().getItemAt(k).getUri());
            }
            // 3.6.3: постоянные права на чтение — страница использует файлы
            // и после перезапуска, а не только пока жив выбор
            for (Uri u : uris)
                try {
                    getContentResolver().takePersistableUriPermission(u,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {}
            cb.onReceiveValue(uris.isEmpty() ? null : uris.toArray(new Uri[0]));
        } else {
            cb.onReceiveValue(null);
        }
    }

    public void askGeolocation(final String origin,
            final android.webkit.GeolocationPermissions.Callback cb) {
        // 3.6.3: сайт с сохранённым решением не переспрашиваем
        final String key = permKey(origin, "geo");
        String saved = prefs.getString(key, null);
        if (saved != null) {
            final boolean allow = "allow".equals(saved);
            runOnUiThread(() -> cb.invoke(origin, allow, false));
            return;
        }
        runOnUiThread(() -> new android.app.AlertDialog.Builder(this)
                .setTitle("Геолокация")
                .setMessage("Разрешить сайту " + origin + " определять геопозицию?")
                .setNegativeButton("Нет", (d, w) -> {
                    permSave(key, false);
                    cb.invoke(origin, false, false);
                })
                .setPositiveButton("Разрешить", (d, w) -> {
                    permSave(key, true);
                    if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{
                                android.Manifest.permission.ACCESS_FINE_LOCATION,
                                android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_GEO);
                    }
                    cb.invoke(origin, true, false);
                })
                .show());
    }

    // 3.7.3: камера и микрофон — раздельные решения по хосту; grant() только после ответа ОС
    private android.webkit.PermissionRequest pendingMedia;
    private java.util.List<String> pendingMediaWant;

    private String permHost(String origin) {
        try {
            String h = Uri.parse(origin).getHost();
            if (h != null && !h.isEmpty()) return h;
        } catch (Exception ignored) {}
        return origin;
    }

    public void askMediaPermission(final android.webkit.PermissionRequest r) {
        final String org = r.getOrigin() != null ? r.getOrigin().toString() : "";
        final String host = permHost(org);
        final java.util.List<String> want = new java.util.ArrayList<>();
        boolean cam = false, mic = false;
        for (String res : r.getResources()) {
            if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) { want.add(res); cam = true; }
            else if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) { want.add(res); mic = true; }
        }
        if (want.isEmpty()) { runOnUiThread(r::deny); return; }
        final boolean needCam = cam, needMic = mic;
        final String kCam = permKey(org, "cam"), kMic = permKey(org, "mic");
        String sCam = needCam ? prefs.getString(kCam, null) : "allow";
        String sMic = needMic ? prefs.getString(kMic, null) : "allow";
        if ("deny".equals(sCam) || "deny".equals(sMic)) { runOnUiThread(r::deny); return; }
        if (sCam != null && sMic != null) { runOnUiThread(() -> requireOsMedia(r, want)); return; }
        final String what = (needCam && needMic) ? "камере и микрофону"
                : (needCam ? "камере" : "микрофону");
        runOnUiThread(() -> new android.app.AlertDialog.Builder(this)
                .setTitle("Доступ к " + what)
                .setMessage(host + " просит доступ к " + what + ". Разрешить?")
                .setNegativeButton("Запретить", (d, w) -> {
                    if (needCam) permSave(kCam, false);
                    if (needMic) permSave(kMic, false);
                    r.deny();
                })
                .setPositiveButton("Разрешить", (d, w) -> {
                    if (needCam) permSave(kCam, true);
                    if (needMic) permSave(kMic, true);
                    requireOsMedia(r, want);
                })
                .setOnCancelListener(d -> r.deny())
                .show());
    }

    /** Системные разрешения: grant() только после того, как ОС их выдала. */
    private void requireOsMedia(final android.webkit.PermissionRequest r, final java.util.List<String> want) {
        java.util.List<String> need = new java.util.ArrayList<>();
        for (String res : want) {
            if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)
                    && checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                need.add(android.Manifest.permission.CAMERA);
            if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                need.add(android.Manifest.permission.RECORD_AUDIO);
        }
        if (need.isEmpty()) { r.grant(want.toArray(new String[0])); return; }
        pendingMedia = r;
        pendingMediaWant = want;
        requestPermissions(need.toArray(new String[0]), REQ_MEDIA);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] grants) {
        super.onRequestPermissionsResult(code, perms, grants);
        if (code != REQ_MEDIA || pendingMedia == null) return;
        android.webkit.PermissionRequest r = pendingMedia;
        java.util.List<String> want = pendingMediaWant;
        pendingMedia = null;
        pendingMediaWant = null;
        java.util.List<String> ok = new java.util.ArrayList<>();
        for (String res : want) {
            boolean g;
            if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res))
                g = checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
            else
                g = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            if (g) ok.add(res);
        }
        // ОС отказала — сайт получает deny; решение пользователя в настройках браузера не меняем
        if (ok.isEmpty()) r.deny();
        else r.grant(ok.toArray(new String[0]));
    }

    private ImageView icon(int res, float sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int s = dp(sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        iv.setColorFilter(Ui.TXT);
        iv.setClickable(true);
        Ui.tapFx(iv); // 3.3.0: все кнопки браузера пружинят под пальцем
        return iv;
    }

    private int dp(float v) { return Ui.dp(this, v); }
}
