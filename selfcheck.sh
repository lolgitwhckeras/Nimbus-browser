#!/bin/bash
# Самопроверка Nimbus: версии, системные зоны, сохранялки, подпись. Код не должен деградировать.
set -u
cd /home/user/browser || exit 1
source /home/user/android-env.sh
APK=/home/user/NimbusBrowser-v3.8.5.apk
FAIL=0
say() { printf '%s\n' "$*"; }
bad() { say "FAIL: $*"; FAIL=1; }

# 1. версии согласованы: manifest <-> build.sh <-> README
VC=$(grep -o 'android:versionCode="[0-9]*"' AndroidManifest.xml | grep -o '[0-9]*')
VC2=$(grep -o -- '--version-code [0-9]*' build.sh | grep -o '[0-9]*')
VN=$(grep -o 'android:versionName="[^"]*"' AndroidManifest.xml | cut -d'"' -f2)
VN2=$(grep -o -- '--version-name [^ ]*' build.sh | cut -d' ' -f2)
[ "$VC" = "$VC2" ] || bad "versionCode mismatch: manifest=$VC build=$VC2"
[ "$VN" = "$VN2" ] || bad "versionName mismatch: manifest=$VN build=$VN2"

# 2. ни один активити не лезет под системные панели без insets
for f in MainActivity DownloadsActivity SettingsActivity ExtensionsActivity; do
  grep -q "setOnApplyWindowInsetsListener" src/com/nimbus/browser/$f.java \
    || bad "$f: нет window insets listener (risk: overlap с systemui)"
done

# 3. сохранялки сессии и загрузок
grep -q "saveSession()" src/com/nimbus/browser/MainActivity.java || bad "MainActivity: нет saveSession"
grep -q "onPause" src/com/nimbus/browser/MainActivity.java || bad "MainActivity: session не пишется в onPause"
grep -q "loadPersisted" src/com/nimbus/browser/Downloader.java || bad "Downloader: нет восстановления загрузок"

# 4. планшетные масштабы и кадрирование панелей
grep -q "private boolean tablet" src/com/nimbus/browser/MainActivity.java || bad "нет tablet-масштаба"
grep -q "contentWidth()" src/com/nimbus/browser/MainActivity.java || bad "нет кадрирования панелей"

# 5. блокировка рекламы, плитки, масштаб
grep -q "shouldInterceptRequest" src/com/nimbus/browser/TabManager.java || bad "TabManager: нет shouldInterceptRequest"
grep -q "class FilterEngine" src/com/nimbus/browser/FilterEngine.java || bad "нет FilterEngine"
grep -q "class HomeContent" src/com/nimbus/browser/HomeContent.java || bad "нет HomeContent"
grep -q "nimbus://newtab" src/com/nimbus/browser/TabManager.java || bad "нет HOME-схемы"
grep -q "uiscale" src/com/nimbus/browser/SettingsActivity.java || bad "нет ползунка масштаба"
grep -q "uiscale" src/com/nimbus/browser/MainActivity.java || bad "MainActivity не применяет uiscale"

# 6. релиз 2.0: библиотека, полоса вкладок, фавиконки, force-dark
grep -q "class Library" src/com/nimbus/browser/Library.java || bad "нет Library"
grep -q "LibraryActivity" AndroidManifest.xml || bad "LibraryActivity не в манифесте"
grep -q "onReceivedIcon" src/com/nimbus/browser/TabManager.java || bad "нет onReceivedIcon"
grep -q "tabsStrip" src/com/nimbus/browser/MainActivity.java || bad "нет полосы вкладок"
grep -q "forcedark" src/com/nimbus/browser/SettingsActivity.java || bad "нет force-dark тумблера"

# 7. разрешения и файлы 2.1
grep -q "onShowFileChooser" src/com/nimbus/browser/TabManager.java || bad "нет файлового пикера"
grep -q "onGeolocationPermissionsShowPrompt" src/com/nimbus/browser/TabManager.java || bad "нет геолокации"
grep -q "onPermissionRequest" src/com/nimbus/browser/TabManager.java || bad "нет запроса камеры/микрофона"
grep -q "ACCESS_FINE_LOCATION" AndroidManifest.xml || bad "нет location в манифесте"

# 8. масштаб страниц и надёжный инсет 2.2
grep -q "pagezoom" src/com/nimbus/browser/SettingsActivity.java || bad "нет ползунка масштаба страниц"
grep -q "pagezoom" src/com/nimbus/browser/TabManager.java || bad "WebView не применяет pagezoom"
grep -q "topStack.setPadding" src/com/nimbus/browser/MainActivity.java || bad "inset не на topStack"

# 9. страница ошибки, иммерсив, геометрия 2.3
grep -q "onPageError" src/com/nimbus/browser/TabManager.java || bad "нет onPageError в TabManager"
grep -q "buildErrorPanel" src/com/nimbus/browser/MainActivity.java || bad "нет страницы ошибки"
grep -q "applyImmersive" src/com/nimbus/browser/MainActivity.java || bad "нет иммерсива"
test -f res/drawable/ic_alert.xml || bad "нет иконки ошибки"

# 10. лента с «+» справа и кинотеатр-иммерсив 2.4
grep -q "stripRow" src/com/nimbus/browser/MainActivity.java || bad "нет строки ленты с «+» справа"
grep -q "systemBars(true, true)" src/com/nimbus/browser/MainActivity.java || bad "видео не прячет системные панели"

grep -q "историей загрузок" src/com/nimbus/browser/Downloader.java || bad "история ошибок больше не должна выбрасываться"
# история ошибок переживает перезапуск (проверка выше)
grep -q "дубликат" src/com/nimbus/browser/Downloader.java || bad "нет дедупликации загрузок"
for f in DownloadsActivity SettingsActivity ExtensionsActivity LibraryActivity; do
  grep -q "topMargin" src/com/nimbus/browser/$f.java || bad "$f: бар режется инсетом"
done

# 12. пилюля загрузок 3.0.16
grep -q "notifyUi" src/com/nimbus/browser/Downloader.java || bad "нет уведомлений загрузок"
grep -q "Загрузка завершена" src/com/nimbus/browser/MainActivity.java || bad "нет пилюли о завершении"
grep -q "Сбой загрузки" src/com/nimbus/browser/MainActivity.java || bad "нет пилюли о сбое"

# 13. регрессии 2.8: загрузчики, drag&drop, авто-PiP, живучесть плавающего окна
grep -q "snapshotItems()" src/com/nimbus/browser/Downloader.java || bad "дедуп по живому HashMap (3.7.3: копия под локом)"
if grep -q "progressNotification" src/com/nimbus/browser/Downloader.java; then bad "дубли уведомлений загрузок"; fi
grep -q "Chrome/126" src/com/nimbus/browser/Downloader.java || bad "не браузерный User-Agent у загрузчика"
grep -q "attachChipDrag" src/com/nimbus/browser/MainActivity.java || bad "нет кастомного drag&drop вкладок"
grep -q "tk.floating) ? View.VISIBLE" src/com/nimbus/browser/TabManager.java || bad "select() гасит плавающее окно (чёрный экран, только звук)"
grep -q "public boolean floating" src/com/nimbus/browser/Tab.java || bad "нет флага floating у вкладки"
grep -q "setPictureInPictureParams" src/com/nimbus/browser/MainActivity.java || bad "нет авто-PiP (autoEnter)"
grep -q "enterPipLayout" src/com/nimbus/browser/FloatingPlayer.java || bad "нет PiP-раскладки плавающего окна"
grep -q "onTabClosed" src/com/nimbus/browser/TabManager.java || bad "закрытие вкладки не чистит оверлей"
grep -q "newCachedThreadPool" src/com/nimbus/browser/Downloader.java || bad "фиксированный пул загрузок (зависания в очереди)"
grep -q "MutationObserver" src/com/nimbus/browser/VideoDetector.java || bad "детектор видео без событий/MutationObserver"
grep -q "querySelectorAll('video,audio')" src/com/nimbus/browser/VideoDetector.java || bad "детектор не видит audio-элементы"
grep -q "dispatchEvent(new Event('resize'))" src/com/nimbus/browser/FloatingPlayer.java || bad "нет кика surface после репарентинга"
grep -q "slotLeft" src/com/nimbus/browser/MainActivity.java || bad "драг без превью в целевой слот"
grep -q "web.setVisibility(View.VISIBLE)" src/com/nimbus/browser/FloatingPlayer.java || bad "floatTab не включает видимость WebView"
grep -q "visibilityState" src/com/nimbus/browser/VideoDetector.java || bad "нет удержания видимости (фон не играет)"
grep -q "filename=" src/com/nimbus/browser/Downloader.java || bad "нет парсинга Content-Disposition"
grep -q 'setRequestProperty("Cookie"' src/com/nimbus/browser/Downloader.java || bad "нет cookie в загрузчике (403)"
grep -q "SYSTEM_UI_FLAG_FULLSCREEN" src/com/nimbus/browser/MainActivity.java || bad "нет fullscreen-гейта для PiP"
grep -q '"Download/"' src/com/nimbus/browser/Downloader.java || bad "сохранение не в Download/ (как Яндекс)"
grep -q "getErrorStream" src/com/nimbus/browser/Downloader.java || bad "нет тела ошибки в причине сбоя"
grep -q "Открыть в браузере" src/com/nimbus/browser/DownloadsActivity.java || bad "нет обходного пути для 403"
grep -q "watchCheckpoint" src/com/nimbus/browser/DownloadsActivity.java || bad "нет авто-продолжения после bot-check"
grep -q "движок: " src/com/nimbus/browser/Downloader.java || bad "нет движкового фолбэка с причиной"
grep -q "engineFallback" src/com/nimbus/browser/Downloader.java || bad "нет движкового фолбэка"
grep -q "__nimbusSink" src/com/nimbus/browser/Downloader.java || bad "нет JS-моста движка"
test -f src/com/nimbus/browser/NimbusApp.java || bad "нет чёрного ящика"
grep -q "Диагностика" src/com/nimbus/browser/DownloadsActivity.java || bad "нет экрана диагностики"
grep -q 'o.put("ref"' src/com/nimbus/browser/Downloader.java || bad "referer не сохраняется"
grep -q "resetToHome" src/com/nimbus/browser/TabManager.java || bad "нет перерисовки домашней"
grep -q "goHome" src/com/nimbus/browser/MainActivity.java || bad "нет goHome"
grep -q "сессия: сохранено" src/com/nimbus/browser/MainActivity.java || bad "нет журнала сессии"
grep -q "Загрузки: вход" src/com/nimbus/browser/DownloadsActivity.java || bad "нет журнала входа в загрузки"
grep -q "showCrashReport" src/com/nimbus/browser/NimbusApp.java || bad "нет авто-отчёта о вылете"
grep -q "backup.json" src/com/nimbus/browser/Downloader.java || bad "нет резервной копии списка"
grep -q "watchHandler()" src/com/nimbus/browser/DownloadsActivity.java || bad "Handler не ленивый — вылет при входе"
grep -q "copyReport" src/com/nimbus/browser/NimbusApp.java || bad "нет кнопки копирования отчёта"
grep -q "rowTap" src/com/nimbus/browser/DownloadsActivity.java || bad "нет тапа по строке"
grep -q "mimeFor" src/com/nimbus/browser/Downloader.java || bad "нет MIME по расширению"
grep -q "Начинается загрузка" src/com/nimbus/browser/MainActivity.java || bad "нет пилюли старта"
grep -q "В Загрузки" src/com/nimbus/browser/MainActivity.java || bad "нет действия В Загрузки"
grep -q "lastref_" src/com/nimbus/browser/Downloader.java || bad "нет памяти страниц сайта"
grep -q "nameFromCd" src/com/nimbus/browser/Downloader.java || bad "нет имени из Content-Disposition"
grep -q "sniffApk" src/com/nimbus/browser/Downloader.java || bad "нет сниффинга APK"
grep -q "probePageName" src/com/nimbus/browser/Downloader.java || bad "нет опроса имени со страницы"
grep -q "probePageName" src/com/nimbus/browser/TabManager.java || bad "слушатель не зовёт опрос имени"
grep -q "setPillListener" src/com/nimbus/browser/Downloader.java || bad "нет пилюли загрузок"
grep -q "onDownloadPill" src/com/nimbus/browser/MainActivity.java || bad "нет пилюли в MainActivity"
grep -q "canRequestPackageInstalls" src/com/nimbus/browser/Downloader.java || bad "нет проверки установки неизвестных приложений"
grep -q "subViews" src/com/nimbus/browser/DownloadsActivity.java || bad "нет точечного обновления строк"
grep -q "тап: сбой" src/com/nimbus/browser/DownloadsActivity.java || bad "нет логирования сбоя тапа"
grep -q "открыть: отправлено" src/com/nimbus/browser/Downloader.java || bad "нет лога результата открытия"
grep -q "открыть: сбой VIEW" src/com/nimbus/browser/Downloader.java || bad "нет лога сбоя открытия"
grep -q "INSTALL_PACKAGE" src/com/nimbus/browser/Downloader.java || bad "нет прямого запуска установщика"
grep -q "REQUEST_INSTALL_PACKAGES" AndroidManifest-dev.xml || bad "в личном манифесте потерялось разрешение установщика APK"

# 14. подпись и выравнивание
[ -f "$APK" ] || bad "APK нет: $APK"
if [ -f "$APK" ]; then
  zipalign -c -P 16 4 "$APK" || bad "zipalign"
  apksigner verify "$APK" || bad "apksigner"
fi

# (вердикт — в самом конце файла, после всех блоков 3.6.2)
grep -q "опубликован в Download/" src/com/nimbus/browser/Downloader.java || bad "нет лога публикации в Download/"
grep -q "orphan" src/com/nimbus/browser/Downloader.java || bad "нет повторной публикации при старте"
grep -q "onRenderProcessGone" src/com/nimbus/browser/TabManager.java || bad "нет реакции на смерть рендер-процесса"
grep -q "зависание" src/com/nimbus/browser/TabManager.java || bad "нет сторожа зависаний"
grep -q "nav: старт" src/com/nimbus/browser/TabManager.java || bad "нет журнала навигации"
grep -q "menuIconRes" src/com/nimbus/browser/Ui.java || bad "нет иконок меню"
grep -q 'optJSONObject("ui")' src/com/nimbus/browser/ExtensionEngine.java || bad "расширения не читают раздел ui"
test -f res/drawable/ic_settings.xml || bad "нет иконки настроек"
grep -q "ic_bookmark" src/com/nimbus/browser/Ui.java || bad "нет дефолтных иконок меню"
test -f res/drawable/ic_fullscreen.xml || bad "нет иконки полноэкрана"
test -f res/drawable/ic_info.xml || bad "нет иконки инфо"
grep -q "menuRow" src/com/nimbus/browser/MainActivity.java || bad "нет сетки меню в 2 колонки"
grep -q "refreshMenuColors" src/com/nimbus/browser/MainActivity.java || bad "нет перекраски ячеек меню под палитру"
grep -q "setMaxLines(2)" src/com/nimbus/browser/MainActivity.java || bad "подписи меню без переноса"

# 15. анимации 3.3.0: везде
test -f res/values/styles.xml || bad "нет темы с анимациями (styles.xml)"
test -f res/anim/dialog_pop_in.xml || bad "нет pop-анимации диалогов"
grep -q "NimbusAppTheme" AndroidManifest.xml || bad "тема NimbusAppTheme не подключена в манифесте"
grep -q "windowAnimationStyle" res/values/styles.xml || bad "нет анимаций переходов активити"
grep -q "tapFx" src/com/nimbus/browser/Ui.java || bad "нет Ui.tapFx (пружинка нажатия)"
grep -q "tapFx" src/com/nimbus/browser/MainActivity.java || bad "кнопки MainActivity без пружинки"
grep -q "animMenuIn" src/com/nimbus/browser/MainActivity.java || bad "меню без анимации появления"
grep -q "hideOverview" src/com/nimbus/browser/MainActivity.java || bad "обзор вкладок без анимации"
grep -q "fgen" src/com/nimbus/browser/FloatingPlayer.java || bad "плавающее окно без анимации/защиты гонок"
grep -q "@keyframes" src/com/nimbus/browser/HomeContent.java || bad "домашняя страница без CSS-анимаций"
grep -q "class MenuPanel" src/com/nimbus/browser/MainActivity.java || bad "нет свайпа влево для закрытия меню"
grep -q "tic.setClickable(false)" src/com/nimbus/browser/MainActivity.java || bad "иконка чипа вкладок глотает тап"
grep -q "menuScrim" src/com/nimbus/browser/MainActivity.java || bad "нет пелены: тап/свайп вне меню не закрывает"
grep -q "menuPanel.setClickable(true)" src/com/nimbus/browser/MainActivity.java || bad "панель меню не потребляет тапы в зазорах — свайп в зазоре мёртв"

# 16. микроанимации 3.4.0
grep -q "setReloadSpin" src/com/nimbus/browser/MainActivity.java || bad "нет вращения иконки загрузки"
grep -q "urlGlow" src/com/nimbus/browser/MainActivity.java || bad "нет свечения адресной строки в фокусе"
grep -q "pulse(tabsCount)" src/com/nimbus/browser/MainActivity.java || bad "нет пульса счётчика вкладок"
grep -q "errPulse" src/com/nimbus/browser/MainActivity.java || bad "нет «кивка» иконки ошибки"
grep -q "lastActiveIdx" src/com/nimbus/browser/MainActivity.java || bad "нет подпрыгивания активного чипа"
grep -q "public static int mix" src/com/nimbus/browser/Ui.java || bad "нет Ui.mix (интерполяция цветов)"
grep -q "box-shadow" src/com/nimbus/browser/HomeContent.java || bad "домашняя без свечения поиска"
grep -q "onDestroy" src/com/nimbus/browser/MainActivity.java || bad "аниматоры не гасятся в onDestroy"

# 17. 3.4.1: бегущая линия, пружинные детали, посимвольный ввод
test -f src/com/nimbus/browser/LoadLine.java || bad "нет LoadLine (бегущая линия загрузки)"
grep -q "new LoadLine" src/com/nimbus/browser/MainActivity.java || bad "MainActivity не использует LoadLine"
grep -q "animMenuBtn" src/com/nimbus/browser/MainActivity.java || bad "нет поворота «⋮» с перескоком"
grep -q "OvershootInterpolator(1.8f)" src/com/nimbus/browser/MainActivity.java || bad "пилюля без пружинного приземления"
grep -q "@keyframes chr" src/com/nimbus/browser/HomeContent.java || bad "нет посимвольной анимации букв"
grep -q "focus-within" src/com/nimbus/browser/HomeContent.java || bad "нет свечения поиска через :focus-within"

# 18. пасхалка 3.5.0: светлая тема + конфетти
test -f src/com/nimbus/browser/ConfettiView.java || bad "нет ConfettiView (салют)"
grep -q "public static void setLight" src/com/nimbus/browser/Ui.java || bad "нет Ui.setLight"
grep -q "NimbusAppThemeLight" res/values/styles.xml || bad "нет светлой темы в стилях"
grep -q "eggTap" src/com/nimbus/browser/SettingsActivity.java || bad "нет пасхалки в настройках"
grep -q "__BG__" src/com/nimbus/browser/HomeContent.java || bad "домашняя страница не следует палитре"
grep -q "confettiPending" src/com/nimbus/browser/Ui.java || bad "нет флага конфетти"
grep -q "Ui.actTheme" src/com/nimbus/browser/MainActivity.java || bad "активити не берут тему"
grep -q "restoreTheme" src/com/nimbus/browser/NimbusApp.java || bad "тема не восстанавливается при старте"

# 19. морф-переходы и буквы 3.6.0
grep -q "public static void morphIn" src/com/nimbus/browser/Ui.java || bad "нет Ui.morphIn (рост экрана из иконки)"
grep -q "public static void openMorph" src/com/nimbus/browser/Ui.java || bad "нет Ui.openMorph"
grep -q "public static void rise" src/com/nimbus/browser/Ui.java || bad "нет посимвольного Ui.rise"
grep -q "RiseSpan" src/com/nimbus/browser/Ui.java || bad "нет mutable-спана для букв"
grep -q "Ui.morphIn" src/com/nimbus/browser/SettingsActivity.java || bad "настройки не растут из иконки"
grep -q "Ui.morphIn" src/com/nimbus/browser/DownloadsActivity.java || bad "загрузки не растут из иконки"
grep -q "h1 span" src/com/nimbus/browser/HomeContent.java || bad "заголовок домашней не посимвольный"
grep -q "windowBackground" res/values/styles.xml || bad "нет прозрачного окна под морф"
grep -q "19.14" res/drawable/ic_settings.xml || bad "настройки — не шестерёнка"
grep -q "menuAnchor" src/com/nimbus/browser/MainActivity.java || bad "нет якоря тапа по ячейке меню"

# 20. флагманский морф 3.6.1
grep -q "ghostAnchor" src/com/nimbus/browser/MainActivity.java || bad "нет призрака иконки (разрыв движения иконка→экран)"
grep -q "openMorphFrom" src/com/nimbus/browser/MainActivity.java || bad "нет обёртки морфа с призраком"
test -f res/anim/hold.xml || bad "нет hold-анимации для морф-перехода"
grep -q "R.anim.hold" src/com/nimbus/browser/Ui.java || bad "морф-переход не отключает window-фейды"
grep -q "liquidPanel(menuPanel, menuBtn, true" src/com/nimbus/browser/MainActivity.java || bad "меню не растёт из «⋮» (этап 3a: жидкий морф)"

# 21. развилка личный/официальный 3.6.2 (готовность к Play)
grep -q "hasPermDecl" src/com/nimbus/browser/Downloader.java || bad "Downloader не различает флейвор установщика"
grep -q 'uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"' AndroidManifest-dev.xml || bad "личный манифест без разрешения установщика APK"
if grep -q 'uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"' AndroidManifest.xml; then bad "официальный манифест: Play не одобряет это разрешение браузерам"; fi
grep -q -- "release)" build.sh || bad "build.sh: нет флейвора release"
grep -q "nimbus-release.keystore" build.sh || bad "build.sh: не подключён релизный keystore"
[ -f /home/user/nimbus-release.keystore ] || bad "нет релизного keystore"
[ -f /home/user/nimbus-release-keystore.txt ] || bad "нет файла паролей keystore"
[ -f /home/user/play/privacy-policy.html ] || bad "нет политики конфиденциальности для Play"
[ -f /home/user/play/PLAY-CHECKLIST.md ] || bad "нет чек-листа Play"
RAPK=/home/user/play/NimbusBrowser-v3.7.0-release.apk
if [ -f "$RAPK" ]; then apksigner verify "$RAPK" >/dev/null 2>&1 || bad "релизный APK: подпись невалидна"; fi
AAB=/home/user/play/NimbusBrowser-v3.7.0-release.aab
if [ -f "$AAB" ]; then unzip -l "$AAB" | grep -q "BundleConfig.pb" || bad "AAB: нет BundleConfig.pb"; fi

# 22. понимание сайтов 3.6.3: выбор файлов и разрешения
grep -q "EXTRA_MIME_TYPES" src/com/nimbus/browser/MainActivity.java || bad "выбор файлов не понимает несколько accept-типов"
grep -q "takePersistableUriPermission" src/com/nimbus/browser/MainActivity.java || bad "нет постоянных прав на выбранные файлы"
grep -q "pendingFileCb.onReceiveValue(null)" src/com/nimbus/browser/MainActivity.java || bad "нет антизалипания файлового инпута"
grep -q "MODE_OPEN_MULTIPLE" src/com/nimbus/browser/MainActivity.java || bad "выбор не различает один/несколько файлов"
grep -q "permKey" src/com/nimbus/browser/MainActivity.java || bad "нет памяти решений сайтов"
grep -q "cb.onReceiveValue(null)" src/com/nimbus/browser/TabManager.java || bad "TabManager не освобождает инпут при сбое"

# 23. безопасность 3.6.4: отладка выкл, web-only схемы
grep -q "setWebContentsDebuggingEnabled(false)" src/com/nimbus/browser/TabManager.java || bad "веб-отладка WebView включена (adb-аттака на куки/DOM)"
grep -q "MIXED_CONTENT_NEVER_ALLOW" src/com/nimbus/browser/TabManager.java || bad "mixed-контент не запрещён явно"
grep -q "public static boolean safeWebUrl" src/com/nimbus/browser/Ui.java || bad "нет Ui.safeWebUrl"
N=$(grep -c "Ui.safeWebUrl" src/com/nimbus/browser/MainActivity.java)
[ "$N" -ge 3 ] || bad "safeWebUrl не на всех входах (интент/адрес/окно): $N"

# 24. Liquid Motion 3.7.0: пружинные углы, blur, морф открытия/закрытия, настройки
grep -q "class LiquidMotion" src/com/nimbus/browser/LiquidMotion.java || bad "нет LiquidMotion"
grep -q "Choreographer.getInstance().postFrameCallback" src/com/nimbus/browser/LiquidMotion.java || bad "морф не на Choreographer"
grep -q "Ui.morphFinish(this)" src/com/nimbus/browser/LibraryActivity.java || bad "закрытие Library не морфом"
grep -q "Ui.morphFinish(this)" src/com/nimbus/browser/SettingsActivity.java || bad "закрытие Settings не морфом"
grep -q "lq_glass" src/com/nimbus/browser/SettingsActivity.java || bad "нет настроек стекла"
grep -q "newTabMorph" src/com/nimbus/browser/MainActivity.java || bad "новая вкладка не из «+»"

# 25. Liquid Motion 3.7.0 этап 3a: меню, обзор, плеер, предиктивный «назад»
grep -q "liquidPanel(menuPanel, menuBtn, true" src/com/nimbus/browser/MainActivity.java || bad "меню «⋮» не открывается морфом"
grep -q "liquidPanel(menuPanel, menuBtn, false" src/com/nimbus/browser/MainActivity.java || bad "меню «⋮» не закрывается морфом"
grep -q "liquidPanel(overviewPanel, overviewSource(), true" src/com/nimbus/browser/MainActivity.java || bad "обзор вкладок не открывается морфом"
grep -q "liquidPanel(overviewPanel, overviewSource(), false" src/com/nimbus/browser/MainActivity.java || bad "обзор вкладок не закрывается морфом"
grep -q "liquidCard(true" src/com/nimbus/browser/FloatingPlayer.java || bad "плеер не открывается морфом"
grep -q "liquidCard(false" src/com/nimbus/browser/FloatingPlayer.java || bad "плеер не закрывается морфом"
grep -q "registerOnBackInvokedCallback" src/com/nimbus/browser/Ui.java || bad "нет регистрации предиктивного «назад»"
grep -q "Ui.registerBack(this, this::handleBack)" src/com/nimbus/browser/MainActivity.java || bad "MainActivity не регистрирует «назад»"
grep -q "enableOnBackInvokedCallback=\"true\"" AndroidManifest.xml || bad "манифест: предиктивный «назад» выключен"

# 26. Extension Engine 2.0 (3.7.0): метаданные, run_at, сайты, журнал, установка с проверкой
E=src/com/nimbus/browser/ExtensionEngine.java
grep -q '"exclude_matches"' $E || bad "расширения: нет exclude_matches"
grep -q 'RUN_START = "document_start"' $E || bad "расширения: нет run_at document_start"
grep -q 'RUN_IDLE = "document_idle"' $E || bad "расширения: нет run_at document_idle"
grep -q 'public static String syntaxError' $E || bad "расширения: нет проверки синтаксиса JSON"
grep -q 'public Ext install' $E || bad "расширения: нет установки/обновления по id"
grep -q 'public Ext duplicate' $E || bad "расширения: нет дубликата"
grep -q 'public void setSiteOff' $E || bad "расширения: нет выключения по сайтам"
grep -q 'public static void journalRaw' $E || bad "расширения: нет журнала ошибок"
grep -q 'addJavascriptInterface' $E && bad "расширения: появился JS-мост к Android (запрещено)"
grep -q 'ext.apply(view, url)' src/com/nimbus/browser/TabManager.java || bad "TabManager: раннее внедрение по run_at не подключено"
grep -q 'nimbus-ext|' src/com/nimbus/browser/TabManager.java || bad "TabManager: журнал из JS-консоли не подключён"
grep -q 'confirmInstall' src/com/nimbus/browser/ExtensionsActivity.java || bad "экран расширений: нет проверки разрешений перед установкой"
grep -q 'themePreview' src/com/nimbus/browser/ExtensionsActivity.java || bad "экран расширений: нет предпросмотра темы"

# 27. финальный аудит 3.7.0: мост домашней страницы отзывается при переходе
grep -q 'removeJavascriptInterface("NimbusHome")' src/com/nimbus/browser/TabManager.java || bad "NimbusHome доступен сайтам (мост не отзывается)"

# 28. Liquid Motion 3.7.1: RenderEffect + AGSL, живой фон 30 Гц, переключатели, переиспользование
L=src/com/nimbus/browser/LiquidMotion.java
grep -q 'RenderEffect.createBlurEffect' $L || bad "3.7.1: нет RenderEffect-размытия"
grep -q 'RuntimeShader(SKSL)' $L || bad "3.7.1: нет AGSL-преломления"
grep -q 'SNAP = 1f / 6f' $L || bad "3.7.1: снимок фона не 1/6"
grep -q 'Arrays.equals(smp, lastSample)' $L || bad "3.7.1: нет пропуска неизменённого фона"
grep -q 'BLUR_EX' $L || bad "3.7.1: CPU-размытие не в фоновом потоке"
grep -q 'final Path pth' $L || bad "3.7.1: Path не переиспользуется"
grep -q 'lq_refract' $L && grep -q 'lq_dynblur' $L || bad "3.7.1: нет переключателей в LiquidMotion"
grep -q 'lq_refract' src/com/nimbus/browser/SettingsActivity.java || bad "3.7.1: нет переключателя преломления"
grep -q 'lq_dynblur' src/com/nimbus/browser/SettingsActivity.java || bad "3.7.1: нет переключателя динамического размытия"
grep -q 'LiquidMotion.run((android.widget.FrameLayout) rootFrame, from, to, true, bk, rootFrame, null' src/com/nimbus/browser/MainActivity.java || bad "3.7.1: новая вкладка без живого фона"
grep -q 'bk, rootFrame, panel, fr, end' src/com/nimbus/browser/MainActivity.java || bad "3.7.1: меню без живого фона"
grep -q 'overlay.getParent(), overlay, fr, end' src/com/nimbus/browser/FloatingPlayer.java || bad "3.7.1: плеер без живого фона"

# 29. Liquid Motion 3.7.2: адаптивная частота фона, обрезка захвата, «хвост» жидкости
grep -q 'tickMs = (changed' $L || bad "3.7.2: нет адаптивной частоты фона"
grep -q 'clipRect(0, 0, surf.getWidth()' $L || bad "3.7.2: захват фона не обрезан областью морфа"
grep -q 'CX\[i\] = X\[i\]' $L || bad "3.7.2: нет «хвоста» жидкости у углов"
grep -q 'p.quadTo(CX\[i\]' $L || bad "3.7.2: контур не использует смещённые контрольные точки"

# 30. 3.7.3: преломление на каждом кадре, потокобезопасные загрузки, права камеры/микрофона, мосты
L=src/com/nimbus/browser/LiquidMotion.java
D=src/com/nimbus/browser/Downloader.java
DA=src/com/nimbus/browser/DownloadsActivity.java
MA=src/com/nimbus/browser/MainActivity.java
TM=src/com/nimbus/browser/TabManager.java
VD=src/com/nimbus/browser/VideoDetector.java
grep -q 'Gpu.setUniforms(node, rtCache' $L || bad "3.7.3: преломление не обновляется на каждом кадре"
grep -q 'if (refract) {' $L || bad "3.7.3: нет условия преломления в draw()"
grep -q 'private final Object lock' $D || bad "3.7.3: загрузки без общего лока"
grep -q 'CopyOnWriteArrayList' $D || bad "3.7.3: слушатели загрузок не потокобезопасны"
grep -q 'ConcurrentHashMap<Long, Boolean> pauseFlags' $D || bad "3.7.3: флаги пауз не потокобезопасны"
grep -q 'schedulePersist()' $D || bad "3.7.3: запись загрузок не троттлится"
grep -q 'for (DownloadItem it : items.values())' $D && bad "3.7.3: прямой обход items без лока"
[ "$(grep -c 'new ArrayList<>(items.values())' $D)" = "1" ] || bad "3.7.3: копия items вне snapshotItems (без лока)"
grep -q 'synchronized (lock) { return items.get(id); }' $D || bad "3.7.3: getItem не читает items (рекурсия или потеря лока)"
grep -q 'synchronized (lock) { items.remove(id); }' $D || bad "3.7.3: removeItem не удаляет из items"
grep -q 'synchronized (lock) { return new ArrayList<>(items.values()); }' $D || bad "3.7.3: snapshotItems не копирует items"
grep -q 'protected void onDestroy' $DA || bad "3.7.3: «Загрузки» не снимают слушатель в onDestroy"
grep -q 'isFinishing() || isDestroyed()' $DA || bad "3.7.3: слушатель «Загрузок» трогает уничтоженный экран"
grep -q 'void requireOsMedia' $MA || bad "3.7.3: камера/микрофон без системного запроса"
grep -q 'public void onRequestPermissionsResult' $MA || bad "3.7.3: нет обработки ответа ОС на камеру/микрофон"
grep -q 'permKey(org, \"mic\")' $MA || bad "3.7.3: микрофон и камера делят один ключ решения"
[ "$(grep -c 'resultMsg.sendToTarget()' $TM)" = "1" ] || bad "3.7.3: onCreateWindow отправляет transport не один раз"
grep -q 'v.post(v::destroy)' $TM || bad "3.7.3: временный WebView для target=_blank не уничтожается"
grep -q 'Ui.safeWebUrl(u)' $TM || bad "3.7.3: NimbusHome.open без проверки схемы"
grep -q 'addJavascriptInterface' $VD && bad "3.7.3: window.AndroidVideo доступен страницам"

grep -q 'public void loadMain' $TM || bad "3.7.3: нет единой загрузки адреса (https первым)"
grep -q 'loadMain(a.web, url)' src/com/nimbus/browser/MainActivity.java || bad "3.7.3: адрес из адресной строки грузится минуя https"
grep -q 'httpFallback.get(view)' $TM || bad "3.7.3: нет отката на http при сбое https"
grep -q 'Соединение не зашифровано' $TM || bad "3.7.3: нет предупреждения о http"

# 31. 3.7.5: диагностика зависаний главного потока
N=src/com/nimbus/browser/NimbusApp.java
grep -q 'static void startFreezeWatch' $N || bad "3.7.5: нет наблюдателя зависаний"
grep -q 'last_freeze.txt' $N || bad "3.7.5: зависание не пишется в файл"
grep -q 'public static void showFreezeReport' $N || bad "3.7.5: нет показа диагностики зависания"
grep -q 'NimbusApp.showFreezeReport(this)' src/com/nimbus/browser/DownloadsActivity.java || bad "3.7.5: «Загрузки» не показывают диагностику зависания"
grep -q 'NimbusApp.showFreezeReport(this)' src/com/nimbus/browser/MainActivity.java || bad "3.7.5: главный экран не показывает диагностику зависания"

# 32. 3.7.6: длинные имена не тормозят «Загрузки»
grep -q 'static String clampName(String n)' $D || bad "3.7.6: нет ограничения длины имени файла"
grep -q 'it.name = clampName(o.optString("name"));' $D || bad "3.7.6: сохранённые имена не ограничиваются при загрузке"
grep -q 'it.name = clampName(name.replaceAll' $D || bad "3.7.6: имя новой загрузки не ограничивается"
grep -q 'it.name = clampName(clean);' $D || bad "3.7.6: имя из страницы не ограничивается"
grep -q 'private static CharSequence cap(String s)' $DA || bad "3.7.6: нет ограничения строк списка «Загрузок»"
grep -q 'name.setText(cap(it.name));' $DA || bad "3.7.6: имя в списке выводится без ограничения"
grep -q 'sub.setText(cap(statusLine(it)));' $DA || bad "3.7.6: строка статуса выводится без ограничения"

# 33. 3.7.7: мосты отзываются, репозиторий гигиеничен
grep -q 'removeJavascriptInterface("chunk")' $D || bad "3.7.7: мост загрузчика не снимается перед уничтожением WebView"
grep -q 'homeJs.remove(view) != null) view.removeJavascriptInterface("NimbusHome")' $TM || bad "3.7.7: мост домашней страницы не снимается при навигации"
grep -q 'addJavascriptInterface' $VD && bad "3.7.7: мост детектора видео доступен страницам"
grep -q '^\*\.apk' .gitignore || bad "3.7.7: .gitignore не исключает APK"
grep -q '^\*\.keystore' .gitignore || bad "3.7.7: .gitignore не исключает ключи"
grep -q '^## Разрешения' README.md || bad "3.7.7: в README нет раздела «Разрешения»"

# 34. 3.8: производительность при многих вкладках
TB=src/com/nimbus/browser/TabManager.java
grep -q 'static final int LIVE_LIMIT' $TB || bad "3.8: нет лимита живых WebView"
grep -q 'private void wake(Tab t)' $TB || bad "3.8: выгруженная вкладка не оживает"
grep -q 'private boolean suspend(Tab t)' $TB || bad "3.8: нет выгрузки неактивных вкладок"
grep -q 'private void enforceLive()' $TB || bad "3.8: лимит живых WebView не соблюдается"
grep -q 'public void suspendInactive()' $TB || bad "3.8: нет выгрузки при нехватке памяти"
grep -q 'public Tab addRestored(' $TB || bad "3.8: сессия восстанавливается с WebView на каждую вкладку"
grep -q 'enforceLive();' $TB || bad "3.8: enforceLive не вызывается из select"
grep -q 'if (t.web == null) return;   // 3.8' src/com/nimbus/browser/FloatingPlayer.java || bad "3.8: плавающее окно берёт выгруженную вкладку"
grep -q 'public WebView web;' src/com/nimbus/browser/Tab.java || bad "3.8: Tab.web не может быть выгружен"
grep -q 'tabs.newTab(arr.getJSONObject' $MA && bad "3.8: сессия создаёт WebView на каждую вкладку при запуске"
grep -q 'tabs.addRestored(so.optString' $MA || bad "3.8: сессия не использует ленивые вкладки"
grep -q 'tabs.suspendInactive()' $MA || bad "3.8: onTrimMemory не выгружает вкладки"
grep -q 'ovSig' $MA || bad "3.8: обзор вкладок перестраивается на каждое изменение"

# 35. 3.8.1: Liquid Glass на меню, пресеты тем
grep -q 'class Panel extends Drawable' src/com/nimbus/browser/Glass.java || bad "3.8.1: нет стеклянной панели"
grep -q 'LiquidMotion.Gpu.record' src/com/nimbus/browser/Glass.java || bad "3.8.1: стекло не использует шейдер преломления"
grep -q 'refractionSupported()' src/com/nimbus/browser/Glass.java || bad "3.8.1: нет проверки API для преломления"
grep -q 'menuPanel.setBackground(menuGlass)' $MA || bad "3.8.1: меню не использует стекло"
grep -q 'prepareGlass();' $MA || bad "3.8.1: фон под меню не снимается до показа"
grep -q 'menuPanel.setVisibility(View.VISIBLE);' $MA || bad "3.8.1: меню не показывается"
grep -q 'THEME_NAMES' src/com/nimbus/browser/Ui.java || bad "3.8.1: нет пресетов тем"
grep -q 'public static void setTheme(int id' src/com/nimbus/browser/Ui.java || bad "3.8.1: нет выбора темы"
grep -q 'Ui.setTheme(which, prefs)' src/com/nimbus/browser/SettingsActivity.java || bad "3.8.1: в настройках нет выбора темы"
grep -q 'Ui.themeId != themeAtBuild' $MA || bad "3.8.1: смена темы не перерисовывает главный экран"

# 36. 3.8.2: полировка и исправления
grep -q 't.videoHooked = false;' $TB || bad "3.8.2: после выгрузки видеодетектор не подключается заново"
grep -q 'f.length() > 48 \* 1024' src/com/nimbus/browser/NimbusApp.java || bad "3.8.2: журнал перечитывается на каждую запись"
grep -q 'prepareOverviewGlass();' $MA || bad "3.8.2: стекло обзора не снимается до показа"
grep -q 'overviewPanel.setBackground(overviewGlass)' $MA || bad "3.8.2: обзор не использует стекло"
grep -q 'if (arr.length() <= 5) for' $MA || bad "3.8.2: журнал сессии пишет все вкладки на каждое сохранение"

# 37. 3.8.5: темы, радуга, поиск по вкладкам, закрепление, сон, окошко ссылки
grep -q 'public static final int CUSTOM = 8' src/com/nimbus/browser/Ui.java || bad "3.8.5: нет пункта «Свои цвета»"
grep -q 'public static boolean isRgb()' src/com/nimbus/browser/Ui.java || bad "3.8.5: нет проверки темы RGB"
grep -q '"OLED Black"' src/com/nimbus/browser/Ui.java || bad "3.8.5: нет темы OLED Black"
grep -q '"Deep Purple"' src/com/nimbus/browser/Ui.java || bad "3.8.5: нет темы Deep Purple"
grep -q 'class Stripe extends View' src/com/nimbus/browser/Rgb.java || bad "3.8.5: нет радужной полоски"
grep -q 'Rgb.start();' $MA || bad "3.8.5: радуга не запускается на экране"
grep -q 'Rgb.stop();' $MA || bad "3.8.5: радуга не останавливается при уходе с экрана"
grep -q 'private void showUrlPopup()' $MA || bad "3.8.5: нет окошка под адресной строкой"
grep -q 'R.drawable.ic_copy' $MA || bad "3.8.5: в окошке нет кнопки копирования"
[ -f res/drawable/ic_copy.xml ] || bad "3.8.5: нет иконки копирования"
grep -q 'private boolean ovMatches' $MA || bad "3.8.5: нет поиска по вкладкам"
grep -q 'tabs.count() >= 10' $MA || bad "3.8.5: поиск не появляется от 10 вкладок"
grep -q 'rimPaint.setColor(0x40FFFFFF);' src/com/nimbus/browser/Glass.java || bad "3.8.5: контур стекла не нейтральный (радуга должна быть только у полоски)"
grep -q 'ovSearchOn' $MA || bad "3.8.5: поиск по вкладкам без флага состояния (гонка при скрытии)"
grep -q 'public long lastUsedMs = android.os.SystemClock.elapsedRealtime();' src/com/nimbus/browser/Tab.java || bad "3.8.5: новая вкладка усыпляется сразу (lastUsedMs = 0)"
grep -q 'hideUrlPopup();             // 3.8.5' $MA || bad "3.8.5: окошко ссылки не закрывается в onPause"
grep -q 'public void setPinned' src/com/nimbus/browser/TabManager.java || bad "3.8.5: нет закрепления вкладок"
grep -q 'o.put("pinned", t.pinned)' $MA || bad "3.8.5: закрепление не сохраняется в сессии"
grep -q 'public void sleepIdle' src/com/nimbus/browser/TabManager.java || bad "3.8.5: нет сна вкладок"
grep -q '"sleep_min"' src/com/nimbus/browser/SettingsActivity.java || bad "3.8.5: сон вкладок не в настройках"
grep -q '"lq_tint"' src/com/nimbus/browser/SettingsActivity.java || bad "3.8.5: нет настройки плотности стекла"
grep -q 'askCustomColors()' src/com/nimbus/browser/SettingsActivity.java || bad "3.8.5: нет свободных цветов"

if [ "$FAIL" = 0 ]; then say "SELFCHECK OK (v$VN, code $VC)"; else exit 1; fi
