#!/bin/bash
# Самопроверка Nimbus: версии, системные зоны, сохранялки, подпись. Код не должен деградировать.
set -u
P="$(cd "$(dirname "$0")/.." && pwd)"
cd "$P" || exit 1
[ -n "${ANDROID_ENV:-}" ] && source "$ANDROID_ENV"
OUT_DIR="${OUT_DIR:-$P/dist}"
PLAY_DIR="${NIMBUS_PLAY_DIR:-$HOME/play}"
APK="$OUT_DIR/NimbusBrowser-v3.6.4.apk"
FAIL=0
say() { printf '%s\n' "$*"; }
bad() { say "FAIL: $*"; FAIL=1; }

# 1. версии согласованы: manifest <-> scripts/build.sh <-> README
VC=$(grep -o 'android:versionCode="[0-9]*"' app/AndroidManifest.xml | grep -o '[0-9]*')
VC2=$(grep -o -- '--version-code [0-9]*' scripts/build.sh | grep -o '[0-9]*')
VN=$(grep -o 'android:versionName="[^"]*"' app/AndroidManifest.xml | cut -d'"' -f2)
VN2=$(grep -o -- '--version-name [^ ]*' scripts/build.sh | cut -d' ' -f2)
[ "$VC" = "$VC2" ] || bad "versionCode mismatch: manifest=$VC build=$VC2"
[ "$VN" = "$VN2" ] || bad "versionName mismatch: manifest=$VN build=$VN2"

# 2. ни один активити не лезет под системные панели без insets
for f in MainActivity DownloadsActivity SettingsActivity ExtensionsActivity; do
  grep -q "setOnApplyWindowInsetsListener" app/src/com/nimbus/browser/$f.java \
    || bad "$f: нет window insets listener (risk: overlap с systemui)"
done

# 3. сохранялки сессии и загрузок
grep -q "saveSession()" app/src/com/nimbus/browser/MainActivity.java || bad "MainActivity: нет saveSession"
grep -q "onPause" app/src/com/nimbus/browser/MainActivity.java || bad "MainActivity: session не пишется в onPause"
grep -q "loadPersisted" app/src/com/nimbus/browser/Downloader.java || bad "Downloader: нет восстановления загрузок"

# 4. планшетные масштабы и кадрирование панелей
grep -q "private boolean tablet" app/src/com/nimbus/browser/MainActivity.java || bad "нет tablet-масштаба"
grep -q "contentWidth()" app/src/com/nimbus/browser/MainActivity.java || bad "нет кадрирования панелей"

# 5. блокировка рекламы, плитки, масштаб
grep -q "shouldInterceptRequest" app/src/com/nimbus/browser/TabManager.java || bad "TabManager: нет shouldInterceptRequest"
grep -q "class FilterEngine" app/src/com/nimbus/browser/FilterEngine.java || bad "нет FilterEngine"
grep -q "class HomeContent" app/src/com/nimbus/browser/HomeContent.java || bad "нет HomeContent"
grep -q "nimbus://newtab" app/src/com/nimbus/browser/TabManager.java || bad "нет HOME-схемы"
grep -q "uiscale" app/src/com/nimbus/browser/SettingsActivity.java || bad "нет ползунка масштаба"
grep -q "uiscale" app/src/com/nimbus/browser/MainActivity.java || bad "MainActivity не применяет uiscale"

# 6. релиз 2.0: библиотека, полоса вкладок, фавиконки, force-dark
grep -q "class Library" app/src/com/nimbus/browser/Library.java || bad "нет Library"
grep -q "LibraryActivity" app/AndroidManifest.xml || bad "LibraryActivity не в манифесте"
grep -q "onReceivedIcon" app/src/com/nimbus/browser/TabManager.java || bad "нет onReceivedIcon"
grep -q "tabsStrip" app/src/com/nimbus/browser/MainActivity.java || bad "нет полосы вкладок"
grep -q "forcedark" app/src/com/nimbus/browser/SettingsActivity.java || bad "нет force-dark тумблера"

# 7. разрешения и файлы 2.1
grep -q "onShowFileChooser" app/src/com/nimbus/browser/TabManager.java || bad "нет файлового пикера"
grep -q "onGeolocationPermissionsShowPrompt" app/src/com/nimbus/browser/TabManager.java || bad "нет геолокации"
grep -q "onPermissionRequest" app/src/com/nimbus/browser/TabManager.java || bad "нет запроса камеры/микрофона"
grep -q "ACCESS_FINE_LOCATION" app/AndroidManifest.xml || bad "нет location в манифесте"

# 8. масштаб страниц и надёжный инсет 2.2
grep -q "pagezoom" app/src/com/nimbus/browser/SettingsActivity.java || bad "нет ползунка масштаба страниц"
grep -q "pagezoom" app/src/com/nimbus/browser/TabManager.java || bad "WebView не применяет pagezoom"
grep -q "topStack.setPadding" app/src/com/nimbus/browser/MainActivity.java || bad "inset не на topStack"

# 9. страница ошибки, иммерсив, геометрия 2.3
grep -q "onPageError" app/src/com/nimbus/browser/TabManager.java || bad "нет onPageError в TabManager"
grep -q "buildErrorPanel" app/src/com/nimbus/browser/MainActivity.java || bad "нет страницы ошибки"
grep -q "applyImmersive" app/src/com/nimbus/browser/MainActivity.java || bad "нет иммерсива"
test -f app/res/drawable/ic_alert.xml || bad "нет иконки ошибки"

# 10. лента с «+» справа и кинотеатр-иммерсив 2.4
grep -q "stripRow" app/src/com/nimbus/browser/MainActivity.java || bad "нет строки ленты с «+» справа"
grep -q "systemBars(true, true)" app/src/com/nimbus/browser/MainActivity.java || bad "видео не прячет системные панели"

grep -q "историей загрузок" app/src/com/nimbus/browser/Downloader.java || bad "история ошибок больше не должна выбрасываться"
# история ошибок переживает перезапуск (проверка выше)
grep -q "дубликат" app/src/com/nimbus/browser/Downloader.java || bad "нет дедупликации загрузок"
for f in DownloadsActivity SettingsActivity ExtensionsActivity LibraryActivity; do
  grep -q "topMargin" app/src/com/nimbus/browser/$f.java || bad "$f: бар режется инсетом"
done

# 12. пилюля загрузок 3.0.16
grep -q "notifyUi" app/src/com/nimbus/browser/Downloader.java || bad "нет уведомлений загрузок"
grep -q "Загрузка завершена" app/src/com/nimbus/browser/MainActivity.java || bad "нет пилюли о завершении"
grep -q "Сбой загрузки" app/src/com/nimbus/browser/MainActivity.java || bad "нет пилюли о сбое"

# 13. регрессии 2.8: загрузчики, drag&drop, авто-PiP, живучесть плавающего окна
grep -q "new ArrayList<>(items.values())" app/src/com/nimbus/browser/Downloader.java || bad "дедуп по живому HashMap"
if grep -q "progressNotification" app/src/com/nimbus/browser/Downloader.java; then bad "дубли уведомлений загрузок"; fi
grep -q "Chrome/126" app/src/com/nimbus/browser/Downloader.java || bad "не браузерный User-Agent у загрузчика"
grep -q "attachChipDrag" app/src/com/nimbus/browser/MainActivity.java || bad "нет кастомного drag&drop вкладок"
grep -q "k == i || tabs.get(k).floating" app/src/com/nimbus/browser/TabManager.java || bad "select() гасит плавающее окно (чёрный экран, только звук)"
grep -q "public boolean floating" app/src/com/nimbus/browser/Tab.java || bad "нет флага floating у вкладки"
grep -q "setPictureInPictureParams" app/src/com/nimbus/browser/MainActivity.java || bad "нет авто-PiP (autoEnter)"
grep -q "enterPipLayout" app/src/com/nimbus/browser/FloatingPlayer.java || bad "нет PiP-раскладки плавающего окна"
grep -q "onTabClosed" app/src/com/nimbus/browser/TabManager.java || bad "закрытие вкладки не чистит оверлей"
grep -q "newCachedThreadPool" app/src/com/nimbus/browser/Downloader.java || bad "фиксированный пул загрузок (зависания в очереди)"
grep -q "MutationObserver" app/src/com/nimbus/browser/VideoDetector.java || bad "детектор видео без событий/MutationObserver"
grep -q "querySelectorAll('video,audio')" app/src/com/nimbus/browser/VideoDetector.java || bad "детектор не видит audio-элементы"
grep -q "dispatchEvent(new Event('resize'))" app/src/com/nimbus/browser/FloatingPlayer.java || bad "нет кика surface после репарентинга"
grep -q "slotLeft" app/src/com/nimbus/browser/MainActivity.java || bad "драг без превью в целевой слот"
grep -q "web.setVisibility(View.VISIBLE)" app/src/com/nimbus/browser/FloatingPlayer.java || bad "floatTab не включает видимость WebView"
grep -q "visibilityState" app/src/com/nimbus/browser/VideoDetector.java || bad "нет удержания видимости (фон не играет)"
grep -q "filename=" app/src/com/nimbus/browser/Downloader.java || bad "нет парсинга Content-Disposition"
grep -q 'setRequestProperty("Cookie"' app/src/com/nimbus/browser/Downloader.java || bad "нет cookie в загрузчике (403)"
grep -q "SYSTEM_UI_FLAG_FULLSCREEN" app/src/com/nimbus/browser/MainActivity.java || bad "нет fullscreen-гейта для PiP"
grep -q '"Download/"' app/src/com/nimbus/browser/Downloader.java || bad "сохранение не в Download/ (как Яндекс)"
grep -q "getErrorStream" app/src/com/nimbus/browser/Downloader.java || bad "нет тела ошибки в причине сбоя"
grep -q "Открыть в браузере" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет обходного пути для 403"
grep -q "watchCheckpoint" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет авто-продолжения после bot-check"
grep -q "движок: " app/src/com/nimbus/browser/Downloader.java || bad "нет движкового фолбэка с причиной"
grep -q "engineFallback" app/src/com/nimbus/browser/Downloader.java || bad "нет движкового фолбэка"
grep -q "__nimbusSink" app/src/com/nimbus/browser/Downloader.java || bad "нет JS-моста движка"
test -f app/src/com/nimbus/browser/NimbusApp.java || bad "нет чёрного ящика"
grep -q "Диагностика" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет экрана диагностики"
grep -q 'o.put("ref"' app/src/com/nimbus/browser/Downloader.java || bad "referer не сохраняется"
grep -q "resetToHome" app/src/com/nimbus/browser/TabManager.java || bad "нет перерисовки домашней"
grep -q "goHome" app/src/com/nimbus/browser/MainActivity.java || bad "нет goHome"
grep -q "сессия: сохранено" app/src/com/nimbus/browser/MainActivity.java || bad "нет журнала сессии"
grep -q "Загрузки: вход" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет журнала входа в загрузки"
grep -q "showCrashReport" app/src/com/nimbus/browser/NimbusApp.java || bad "нет авто-отчёта о вылете"
grep -q "backup.json" app/src/com/nimbus/browser/Downloader.java || bad "нет резервной копии списка"
grep -q "watchHandler()" app/src/com/nimbus/browser/DownloadsActivity.java || bad "Handler не ленивый — вылет при входе"
grep -q "copyReport" app/src/com/nimbus/browser/NimbusApp.java || bad "нет кнопки копирования отчёта"
grep -q "rowTap" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет тапа по строке"
grep -q "mimeFor" app/src/com/nimbus/browser/Downloader.java || bad "нет MIME по расширению"
grep -q "Начинается загрузка" app/src/com/nimbus/browser/MainActivity.java || bad "нет пилюли старта"
grep -q "В Загрузки" app/src/com/nimbus/browser/MainActivity.java || bad "нет действия В Загрузки"
grep -q "lastref_" app/src/com/nimbus/browser/Downloader.java || bad "нет памяти страниц сайта"
grep -q "nameFromCd" app/src/com/nimbus/browser/Downloader.java || bad "нет имени из Content-Disposition"
grep -q "sniffApk" app/src/com/nimbus/browser/Downloader.java || bad "нет сниффинга APK"
grep -q "probePageName" app/src/com/nimbus/browser/Downloader.java || bad "нет опроса имени со страницы"
grep -q "probePageName" app/src/com/nimbus/browser/TabManager.java || bad "слушатель не зовёт опрос имени"
grep -q "setPillListener" app/src/com/nimbus/browser/Downloader.java || bad "нет пилюли загрузок"
grep -q "onDownloadPill" app/src/com/nimbus/browser/MainActivity.java || bad "нет пилюли в MainActivity"
grep -q "canRequestPackageInstalls" app/src/com/nimbus/browser/Downloader.java || bad "нет проверки установки неизвестных приложений"
grep -q "subViews" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет точечного обновления строк"
grep -q "тап: сбой" app/src/com/nimbus/browser/DownloadsActivity.java || bad "нет логирования сбоя тапа"
grep -q "открыть: отправлено" app/src/com/nimbus/browser/Downloader.java || bad "нет лога результата открытия"
grep -q "открыть: сбой VIEW" app/src/com/nimbus/browser/Downloader.java || bad "нет лога сбоя открытия"
grep -q "INSTALL_PACKAGE" app/src/com/nimbus/browser/Downloader.java || bad "нет прямого запуска установщика"
grep -q "REQUEST_INSTALL_PACKAGES" app/AndroidManifest-dev.xml || bad "в личном манифесте потерялось разрешение установщика APK"

# 14. подпись и выравнивание
[ -f "$APK" ] || bad "APK нет: $APK"
if [ -f "$APK" ]; then
  zipalign -c -P 16 4 "$APK" || bad "zipalign"
  apksigner verify "$APK" || bad "apksigner"
fi

# (вердикт — в самом конце файла, после всех блоков 3.6.2)
grep -q "опубликован в Download/" app/src/com/nimbus/browser/Downloader.java || bad "нет лога публикации в Download/"
grep -q "orphan" app/src/com/nimbus/browser/Downloader.java || bad "нет повторной публикации при старте"
grep -q "onRenderProcessGone" app/src/com/nimbus/browser/TabManager.java || bad "нет реакции на смерть рендер-процесса"
grep -q "зависание" app/src/com/nimbus/browser/TabManager.java || bad "нет сторожа зависаний"
grep -q "nav: старт" app/src/com/nimbus/browser/TabManager.java || bad "нет журнала навигации"
grep -q "menuIconRes" app/src/com/nimbus/browser/Ui.java || bad "нет иконок меню"
grep -q 'optJSONObject("ui")' app/src/com/nimbus/browser/ExtensionEngine.java || bad "расширения не читают раздел ui"
test -f app/res/drawable/ic_settings.xml || bad "нет иконки настроек"
grep -q "ic_bookmark" app/src/com/nimbus/browser/Ui.java || bad "нет дефолтных иконок меню"
test -f app/res/drawable/ic_fullscreen.xml || bad "нет иконки полноэкрана"
test -f app/res/drawable/ic_info.xml || bad "нет иконки инфо"
grep -q "menuRow" app/src/com/nimbus/browser/MainActivity.java || bad "нет сетки меню в 2 колонки"
grep -q "refreshMenuColors" app/src/com/nimbus/browser/MainActivity.java || bad "нет перекраски ячеек меню под палитру"
grep -q "setMaxLines(2)" app/src/com/nimbus/browser/MainActivity.java || bad "подписи меню без переноса"

# 15. анимации 3.3.0: везде
test -f app/res/values/styles.xml || bad "нет темы с анимациями (styles.xml)"
test -f app/res/anim/dialog_pop_in.xml || bad "нет pop-анимации диалогов"
grep -q "NimbusAppTheme" app/AndroidManifest.xml || bad "тема NimbusAppTheme не подключена в манифесте"
grep -q "windowAnimationStyle" app/res/values/styles.xml || bad "нет анимаций переходов активити"
grep -q "tapFx" app/src/com/nimbus/browser/Ui.java || bad "нет Ui.tapFx (пружинка нажатия)"
grep -q "tapFx" app/src/com/nimbus/browser/MainActivity.java || bad "кнопки MainActivity без пружинки"
grep -q "animMenuIn" app/src/com/nimbus/browser/MainActivity.java || bad "меню без анимации появления"
grep -q "hideOverview" app/src/com/nimbus/browser/MainActivity.java || bad "обзор вкладок без анимации"
grep -q "fgen" app/src/com/nimbus/browser/FloatingPlayer.java || bad "плавающее окно без анимации/защиты гонок"
grep -q "@keyframes" app/src/com/nimbus/browser/HomeContent.java || bad "домашняя страница без CSS-анимаций"
grep -q "class MenuPanel" app/src/com/nimbus/browser/MainActivity.java || bad "нет свайпа влево для закрытия меню"
grep -q "tic.setClickable(false)" app/src/com/nimbus/browser/MainActivity.java || bad "иконка чипа вкладок глотает тап"
grep -q "menuScrim" app/src/com/nimbus/browser/MainActivity.java || bad "нет пелены: тап/свайп вне меню не закрывает"
grep -q "menuPanel.setClickable(true)" app/src/com/nimbus/browser/MainActivity.java || bad "панель меню не потребляет тапы в зазорах — свайп в зазоре мёртв"

# 16. микроанимации 3.4.0
grep -q "setReloadSpin" app/src/com/nimbus/browser/MainActivity.java || bad "нет вращения иконки загрузки"
grep -q "urlGlow" app/src/com/nimbus/browser/MainActivity.java || bad "нет свечения адресной строки в фокусе"
grep -q "pulse(tabsCount)" app/src/com/nimbus/browser/MainActivity.java || bad "нет пульса счётчика вкладок"
grep -q "errPulse" app/src/com/nimbus/browser/MainActivity.java || bad "нет «кивка» иконки ошибки"
grep -q "lastActiveIdx" app/src/com/nimbus/browser/MainActivity.java || bad "нет подпрыгивания активного чипа"
grep -q "public static int mix" app/src/com/nimbus/browser/Ui.java || bad "нет Ui.mix (интерполяция цветов)"
grep -q "box-shadow" app/src/com/nimbus/browser/HomeContent.java || bad "домашняя без свечения поиска"
grep -q "onDestroy" app/src/com/nimbus/browser/MainActivity.java || bad "аниматоры не гасятся в onDestroy"

# 17. 3.4.1: бегущая линия, пружинные детали, посимвольный ввод
test -f app/src/com/nimbus/browser/LoadLine.java || bad "нет LoadLine (бегущая линия загрузки)"
grep -q "new LoadLine" app/src/com/nimbus/browser/MainActivity.java || bad "MainActivity не использует LoadLine"
grep -q "animMenuBtn" app/src/com/nimbus/browser/MainActivity.java || bad "нет поворота «⋮» с перескоком"
grep -q "OvershootInterpolator(1.8f)" app/src/com/nimbus/browser/MainActivity.java || bad "пилюля без пружинного приземления"
grep -q "@keyframes chr" app/src/com/nimbus/browser/HomeContent.java || bad "нет посимвольной анимации букв"
grep -q "focus-within" app/src/com/nimbus/browser/HomeContent.java || bad "нет свечения поиска через :focus-within"

# 18. пасхалка 3.5.0: светлая тема + конфетти
test -f app/src/com/nimbus/browser/ConfettiView.java || bad "нет ConfettiView (салют)"
grep -q "public static void setLight" app/src/com/nimbus/browser/Ui.java || bad "нет Ui.setLight"
grep -q "NimbusAppThemeLight" app/res/values/styles.xml || bad "нет светлой темы в стилях"
grep -q "eggTap" app/src/com/nimbus/browser/SettingsActivity.java || bad "нет пасхалки в настройках"
grep -q "__BG__" app/src/com/nimbus/browser/HomeContent.java || bad "домашняя страница не следует палитре"
grep -q "confettiPending" app/src/com/nimbus/browser/Ui.java || bad "нет флага конфетти"
grep -q "Ui.actTheme" app/src/com/nimbus/browser/MainActivity.java || bad "активити не берут тему"
grep -q "restoreTheme" app/src/com/nimbus/browser/NimbusApp.java || bad "тема не восстанавливается при старте"

# 19. морф-переходы и буквы 3.6.0
grep -q "public static void morphIn" app/src/com/nimbus/browser/Ui.java || bad "нет Ui.morphIn (рост экрана из иконки)"
grep -q "public static void openMorph" app/src/com/nimbus/browser/Ui.java || bad "нет Ui.openMorph"
grep -q "public static void rise" app/src/com/nimbus/browser/Ui.java || bad "нет посимвольного Ui.rise"
grep -q "RiseSpan" app/src/com/nimbus/browser/Ui.java || bad "нет mutable-спана для букв"
grep -q "Ui.morphIn" app/src/com/nimbus/browser/SettingsActivity.java || bad "настройки не растут из иконки"
grep -q "Ui.morphIn" app/src/com/nimbus/browser/DownloadsActivity.java || bad "загрузки не растут из иконки"
grep -q "h1 span" app/src/com/nimbus/browser/HomeContent.java || bad "заголовок домашней не посимвольный"
grep -q "windowBackground" app/res/values/styles.xml || bad "нет прозрачного окна под морф"
grep -q "19.14" app/res/drawable/ic_settings.xml || bad "настройки — не шестерёнка"
grep -q "menuAnchor" app/src/com/nimbus/browser/MainActivity.java || bad "нет якоря тапа по ячейке меню"

# 20. флагманский морф 3.6.1
grep -q "ghostAnchor" app/src/com/nimbus/browser/MainActivity.java || bad "нет призрака иконки (разрыв движения иконка→экран)"
grep -q "openMorphFrom" app/src/com/nimbus/browser/MainActivity.java || bad "нет обёртки морфа с призраком"
test -f app/res/anim/hold.xml || bad "нет hold-анимации для морф-перехода"
grep -q "R.anim.hold" app/src/com/nimbus/browser/Ui.java || bad "морф-переход не отключает window-фейды"
grep -q "menuBtn.getWidth() / (float) menuPanel.getWidth()" app/src/com/nimbus/browser/MainActivity.java || bad "меню не растёт из размера «⋮»"

# 21. развилка личный/официальный 3.6.2 (готовность к Play)
grep -q "hasPermDecl" app/src/com/nimbus/browser/Downloader.java || bad "Downloader не различает флейвор установщика"
grep -q 'uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"' app/AndroidManifest-dev.xml || bad "личный манифест без разрешения установщика APK"
if grep -q 'uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"' app/AndroidManifest.xml; then bad "официальный манифест: Play не одобряет это разрешение браузерам"; fi
grep -q -- "release)" scripts/build.sh || bad "scripts/build.sh: нет флейвора release"
grep -q "nimbus-release.keystore" scripts/build.sh || bad "scripts/build.sh: не подключён релизный keystore"
[ -f "${NIMBUS_KEYSTORE:-$HOME/nimbus-release.keystore}" ] || bad "нет релизного keystore"
[ -f "${NIMBUS_KEYSTORE_PROPS:-$HOME/nimbus-release-keystore.txt}" ] || bad "нет файла паролей keystore"
[ -f "$PLAY_DIR/privacy-policy.html" ] || bad "нет политики конфиденциальности для Play"
[ -f "$PLAY_DIR/PLAY-CHECKLIST.md" ] || bad "нет чек-листа Play"
RAPK="$PLAY_DIR/NimbusBrowser-v3.6.4-release.apk"
if [ -f "$RAPK" ]; then apksigner verify "$RAPK" >/dev/null 2>&1 || bad "релизный APK: подпись невалидна"; fi
AAB="$PLAY_DIR/NimbusBrowser-v3.6.4-release.aab"
if [ -f "$AAB" ]; then unzip -l "$AAB" | grep -q "BundleConfig.pb" || bad "AAB: нет BundleConfig.pb"; fi

# 22. понимание сайтов 3.6.3: выбор файлов и разрешения
grep -q "EXTRA_MIME_TYPES" app/src/com/nimbus/browser/MainActivity.java || bad "выбор файлов не понимает несколько accept-типов"
grep -q "takePersistableUriPermission" app/src/com/nimbus/browser/MainActivity.java || bad "нет постоянных прав на выбранные файлы"
grep -q "pendingFileCb.onReceiveValue(null)" app/src/com/nimbus/browser/MainActivity.java || bad "нет антизалипания файлового инпута"
grep -q "MODE_OPEN_MULTIPLE" app/src/com/nimbus/browser/MainActivity.java || bad "выбор не различает один/несколько файлов"
grep -q "permKey" app/src/com/nimbus/browser/MainActivity.java || bad "нет памяти решений сайтов"
grep -q "cb.onReceiveValue(null)" app/src/com/nimbus/browser/TabManager.java || bad "TabManager не освобождает инпут при сбое"

# 23. безопасность 3.6.4: отладка выкл, web-only схемы
grep -q "setWebContentsDebuggingEnabled(false)" app/src/com/nimbus/browser/TabManager.java || bad "веб-отладка WebView включена (adb-аттака на куки/DOM)"
grep -q "MIXED_CONTENT_NEVER_ALLOW" app/src/com/nimbus/browser/TabManager.java || bad "mixed-контент не запрещён явно"
grep -q "public static boolean safeWebUrl" app/src/com/nimbus/browser/Ui.java || bad "нет Ui.safeWebUrl"
N=$(grep -c "Ui.safeWebUrl" app/src/com/nimbus/browser/MainActivity.java)
[ "$N" -ge 3 ] || bad "safeWebUrl не на всех входах (интент/адрес/окно): $N"

if [ "$FAIL" = 0 ]; then say "SELFCHECK OK (v$VN, code $VC)"; else exit 1; fi
