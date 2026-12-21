![Nimbus banner](docs/banner.png)

# Nimbus — браузер без рекламы и слежки

![version](https://img.shields.io/badge/version-3.7.6-FA3E1E?style=flat-square)
![android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![target](https://img.shields.io/badge/target%20SDK-36-4285F4?style=flat-square)
![size](https://img.shields.io/badge/APK-1.6%20MB-9AA0A6?style=flat-square)
![license](https://img.shields.io/badge/license-MIT-yellow?style=flat-square)
![CI](https://github.com/lolgitwhckeras/Nimbus-browser/actions/workflows/ci.yml/badge.svg)
![telemetry](https://img.shields.io/badge/telemetry-0%20bytes-FA3E1E?style=flat-square)

**Nimbus** — лёгкий браузер для Android на базе системного WebView: нативные вкладки,
загрузки, флагманские анимации и расширения. Без рекламы, аналитики и трекинга —
все данные живут только на твоём устройстве.

[⬇ Скачать APK](https://github.com/lolgitwhckeras/Nimbus-browser/releases/download/App/nimbusBrowser_v3.6.4-release.apk) ·
[Политика конфиденциальности](https://github.com/lolgitwhckeras/Nimbus-browser/blob/main/privacy-policy.html) ·
[История версий](CHANGELOG.md) ·
[📣 Постер для постов](docs/poster.png) ·
[🎨 Портфолио и аватарки](portfolio/index.html)

## Возможности

**Просмотр**
- Вкладки с фавиконками, обзор вкладок, перестановка перетаскиванием
- Плавающее видеоокно и режим Picture-in-Picture
- Авто-рестарт вкладки при падении рендера, сторож зависших страниц
- Масштаб интерфейса и страниц, режим десктопной версии сайтов

**Загрузки**
- Менеджер с паузой/продолжением, историей и публикацией в папку «Загрузки»
- Пилюля прогресса внизу экрана, тап — действие (открыть/в браузер/пауза)
- Сниффинг ссылок и имён файлов со страницы, браузерный User-Agent

**Интерфейс и анимации**
- Морф-переходы: экраны вырастают из иконки, меню — из кнопки «⋮»
- Посимвольные анимации заголовков, бегущая линия загрузки, пружинки нажатий
- Тёмная и светлая темы, force-dark для сайтов
- Пасхалка: 3 быстрых тапа по чипу поиска в настройках 🎉

**Приватность и безопасность** (аудит 3.6.4)
- Ноль телеметрии: приложение ничего никуда не отправляет
- Веб-отладка выключена; URL-схемы только http/https (javascript:/data: отклоняются)
- Mixed-контент заблокирован, file-доступ из страниц запрещён
- Приватное хранилище, `allowBackup=false`, минимум разрешений

**Расширения**
- Подключаемые CSS/JS-темы и твики интерфейса через JSON-файлы
- Импорт: меню → «Расширения» → «＋ Импорт»

## Скриншоты

<!-- Конвенция файлов: docs/screenshots/home.png, menu.png, downloads.png.
     Скриншоты с устройства — оформить в карточки и вставить ссылки. -->
<!-- После включения Pages политика также доступна по https://lolgitwhckeras.github.io/Nimbus-browser/privacy-policy.html -->
| Главная | Меню | Загрузки |
|---------|------|----------|
| _скоро_ | _скоро_ | _скоро_ |

## Установка

1. Скачай APK из [релиза](https://github.com/lolgitwhckeras/Nimbus-browser/releases/download/App/nimbusBrowser_v3.6.4-release.apk)
   (APK не хранится в репозитории — бинарники живут в Releases).
2. Разреши установку из этого источника, если система спросит.
3. Обновления ставятся тем же способом поверх — данные и расширения сохраняются.

## Расширения: формат JSON

```json
{
  "name": "Пример темы",
  "matches": ["*://*.example.com/*"],
  "css": [".header { filter: invert(1); }"],
  "js": [],
  "ui": { "accent": "#FA3E1E", "bg": "#10131A", "text": "#E9ECF2" },
  "enabled": true
}
```

`matches` — маскам по URL страницы; `css` / `js` — инъекции в совпавшие страницы;
`ui` — палитра браузера (accent/bg/surface/surface2/text/text2) и иконки меню;
`enabled` — вкл/выкл без удаления.

## Сборка из исходников

Понадобятся JDK 17 и Android SDK (build-tools 37+, platform `android-36`):

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk17

bash scripts/build.sh           # личный APK (debug-ключ, ставится поверх старых сборок)
bash scripts/build.sh release   # официальный APK (нужен свой релизный keystore)
bash scripts/make-aab.sh        # AAB для Google Play (Gradle 8.9 + AGP, первый запуск качает)
bash scripts/selfcheck.sh      # самопроверка: версии, якоря кода, подпись, выравнивание
```

Пути настраиваются переменными окружения, а не правкой скриптов:

| Переменная | Что делает | По умолчанию |
|---|---|---|
| `ANDROID_HOME` | Android SDK (platform 36, build-tools 37.0.0) | обязательна |
| `ANDROID_ENV` | файл, который подключается перед сборкой | — |
| `OUT_DIR` | куда класть APK/AAB | `./dist` |
| `NIMBUS_KEYSTORE` / `NIMBUS_KEYSTORE_PROPS` | релизный keystore и файл паролей | `~/nimbus-release.keystore` и `~/nimbus-release-keystore.txt` |

Личная сборка создаёт стандартный debug-ключ автоматически. Каждый push и PR проверяется
в [CI](.github/workflows/ci.yml): синтаксис скриптов, XML, согласованность версий и сборка APK.

Релизный ключ в репозитории не хранится. Для локальной сборки хватит debug-ключа
(`keytool -genkeypair` или любой другой); для публикаций — свой keystore и пароли
в отдельном файле, как в `scripts/build.sh release`.

## Структура

```
app/
  src/com/nimbus/browser/ Java-код: MainActivity, TabManager, Downloader, Ui, ...
  res/                    темы, анимации, иконки, адаптивная иконка
  AndroidManifest.xml     официальный манифест (без установочных разрешений)
  AndroidManifest-dev.xml манифест личной сборки
scripts/
  build.sh                сборка APK (личная / release)
  make-aab.sh             сборка AAB для Google Play
  selfcheck.sh            самопроверка перед выпуском
  recover-toolchain.sh    восстановление Android-тулчейна
gradle/                   Gradle-проект для сборки AAB
docs/                     баннер, иконка, постер
privacy-policy.html       политика конфиденциальности (публичный URL)
.github/workflows/ci.yml  CI: проверки и сборка личного APK
```

## Дорожная карта

- [x] 3.0 — загрузки, уведомления, пилюля прогресса
- [x] 3.2 — нативный UI, меню-сетка, расширения
- [x] 3.3–3.4 — микроанимации, морф-переходы, линии загрузки
- [x] 3.5 — пасхалки, светлая тема, конфетти
- [x] 3.6 — морф «иконка → экран», security-аудит
- [x] 3.7 — Liquid Motion, Extension Engine 2.0, диагностика зависаний
- [ ] 3.8+ — производительность, больше тем, синхронизация вкладок

## Почему Nimbus

- **Ноль телеметрии** — ничего не уходит разработчикам и третьим лицам
- **Открытый код** — безопасность можно проверить, а не верить на слово
- **1.6 МБ** и минимум разрешений
- **Анимации уровня флагманов**, которые не тормозят на старом железе

## Лицензия

[MIT](LICENSE) © 2026 Nimbus Project.

## English

Nimbus is a lightweight Android browser (system WebView based) with **zero
telemetry**: no ads, no analytics, no tracking. Native tabs with favicons,
floating video + PiP, download manager with pause/resume, dark/light themes
with an easter egg, CSS/JS extensions via JSON, flagship morph animations.
Security-audited in 3.6.4: web debugging off, web-only URL schemes, mixed
content blocked, file access denied. Grab the APK from
[here](https://github.com/lolgitwhckeras/Nimbus-browser/releases/download/App/nimbusBrowser_v3.6.4-release.apk), build from source with `scripts/build.sh`, MIT licensed.

## Контакты

- Баги и идеи: [Issues](https://github.com/lolgitwhckeras/Nimbus-browser/issues)
