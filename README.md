![Nimbus banner](docs/banner.png)

# Nimbus — браузер без рекламы и слежки

![version](https://img.shields.io/badge/version-3.8.5-FA3E1E?style=flat-square)
![android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![target](https://img.shields.io/badge/target%20SDK-36-4285F4?style=flat-square)
![size](https://img.shields.io/badge/APK-1.6%20MB-9AA0A6?style=flat-square)
![license](https://img.shields.io/badge/license-MIT-yellow?style=flat-square)
![telemetry](https://img.shields.io/badge/telemetry-0%20bytes-FA3E1E?style=flat-square)

**Nimbus** — лёгкий браузер для Android на базе системного WebView: нативные вкладки,
загрузки, флагманские анимации и расширения. Без рекламы, аналитики и трекинга —
все данные живут только на твоём устройстве.

[⬇ Скачать APK](https://github.com/tivaiisa/Nimbus-browser/raw/main/NimbusBrowser-v3.8.5-release.apk) ·
[Политика конфиденциальности](privacy-policy.html) ·
[История версий](CHANGELOG.md) ·
[📣 Постер для постов](poster.png)

## Новое в 3.8.5

- 😴 **Сон вкладок**: неактивные вкладки выгружаются из памяти через 15/30/60 минут
  (настраивается) — браузер не раздувает ОЗУ десятками открытых вкладок;
  состояние выгруженной вкладки восстанавливается при возврате.
- 🔎 **Обзор вкладок стал умнее**: поиск по вкладкам («Найти вкладку»),
  меню чипа вкладки — «Закрыть вкладку» / «Найти вкладку» / копировать ссылку;
  попап у адресной строки с копированием ссылки («Ссылка скопирована»).
- 🎨 **Темы оформления**: новые пресеты «Deep Purple» и «Gamer RGB» — с
  анимированными RGB-полосами (класс `Rgb`), плюс кастомная палитра: акцент,
  фон и поверхность в hex (#RRGGBB).
- 🧊 **Glass-панели**: стекло в обзоре вкладок, меню и полосе вкладок
  (класс `Glass`), плотность стекла настраивается.

## Скриншоты

| Главная | Меню | Загрузки |
|---------|------|----------|
| <img src="docs/screenshots/home.png" width="270"> | <img src="docs/screenshots/menu.png" width="270"> | <img src="docs/screenshots/downloads.png" width="270"> |

> Иллюстративные превью, отрисованные в палитре приложения (не снимки с устройства).
> Перегенерировать: `python3 docs/screenshots/generate.py` (нужен Python + Pillow).

## Возможности

**Просмотр**
- Вкладки с фавиконками, обзор вкладок, перестановка перетаскиванием
- Сон вкладок: неактивные выгружаются из памяти (15/30/60 мин), состояние восстанавливается
- Обзор вкладок с поиском и меню чипа вкладки (закрыть / найти / копировать ссылку)
- Плавающее видеоокно и режим Picture-in-Picture
- Авто-рестарт вкладки при падении рендера, сторож зависших страниц
- Масштаб интерфейса и страниц, режим десктопной версии сайтов

**Загрузки**
- Менеджер с паузой/продолжением, историей и публикацией в папку «Загрузки»
- Пилюля прогресса внизу экрана, тап — действие (открыть/в браузер/пауза)
- Сниффинг ссылок и имён файлов со страницы, браузерный User-Agent

**Интерфейс и анимации**
- Liquid Motion: «жидкий» морф экранов из иконки/меню — пружинные углы, стекло с размытием и преломлением
- Glass-панели: стекло в обзоре вкладок, меню и полосе вкладок — плотность настраивается
- Морф-переходы: экраны вырастают из иконки, меню — из кнопки «⋮»
- Посимвольные анимации заголовков, бегущая линия загрузки, пружинки нажатий
- Темы: тёмная/светлая, пресеты Deep Purple и Gamer RGB (анимированные RGB-полосы), свои цвета в hex, force-dark для сайтов
- Пасхалка: 3 быстрых тапа по чипу поиска в настройках 🎉

**Приватность и безопасность** (аудит 3.6.4)
- Ноль телеметрии: приложение ничего никуда не отправляет
- Веб-отладка выключена; URL-схемы только http/https (javascript:/data: отклоняются)
- Mixed-контент заблокирован, file-доступ из страниц запрещён
- Приватное хранилище, `allowBackup=false`, минимум разрешений

**Расширения**
- Подключаемые CSS/JS-темы и твики интерфейса через JSON-файлы
- Импорт: меню → «Расширения» → «＋ Импорт»

## Установка

1. Скачай APK: [NimbusBrowser-v3.8.5-release.apk](https://github.com/tivaiisa/Nimbus-browser/raw/main/NimbusBrowser-v3.8.5-release.apk) —
   файл лежит в корне репозитория.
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

bash build.sh           # личный APK (debug-ключ, ставится поверх старых сборок)
bash build.sh release   # официальный APK (нужен свой релизный keystore)
bash make-aab.sh        # AAB для Google Play (Gradle 8.9 + AGP, первый запуск качает)
bash selfcheck.sh       # самопроверка: версии, якоря кода, подпись, выравнивание
```

Релизный ключ в репозитории не хранится. Для локальной сборки хватит debug-ключа
(`keytool -genkeypair` или любой другой); для публикаций — свой keystore и пароли
в отдельном файле, как в `build.sh release`.

## Структура

```
src/com/nimbus/browser/   Java-код: MainActivity, TabManager, Downloader, Ui, ...
res/                      темы, анимации, иконки, адаптивная иконка
AndroidManifest.xml       официальный манифест (без установочных разрешений)
AndroidManifest-dev.xml   манифест личной сборки
build.sh · make-aab.sh · selfcheck.sh
gradle/                   Gradle-проект для сборки AAB
docs/                     баннер и скриншоты
```

## Дорожная карта

- [x] 3.0 — загрузки, уведомления, пилюля прогресса
- [x] 3.2 — нативный UI, меню-сетка, расширения
- [x] 3.3–3.4 — микроанимации, морф-переходы, линии загрузки
- [x] 3.5 — пасхалки, светлая тема, конфетти
- [x] 3.6 — морф «иконка → экран», security-аудит
- [x] 3.7 — Liquid Motion: жидкий морф, стекло с размытием и преломлением, Extension Engine 2.0
- [x] 3.7.6 — хотфикс зависания «Загрузок» из-за бесконечно длинных имён файлов
- [x] 3.8 — сон вкладок, поиск по вкладкам, Glass-панели, темы Deep Purple/Gamer RGB и кастомные цвета
- [ ] 3.9+ — производительность, синхронизация вкладок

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
Security-audited in 3.6.4, Liquid Motion animations in 3.7, tab sleep / glass
panels / new themes in 3.8. Grab the APK from
[the repo root](https://github.com/tivaiisa/Nimbus-browser/raw/main/NimbusBrowser-v3.8.5-release.apk),
build from source with `build.sh`, MIT licensed.

## Контакты

- Баги и идеи: [Issues](https://github.com/tivaiisa/Nimbus-browser/issues)

<!-- Если когда-нибудь включишь GitHub Pages, политика будет доступна
     по https://tivaiisa.github.io/Nimbus-browser/privacy-policy.html -->
