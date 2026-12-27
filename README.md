# Axiom Lite Mobile (Android)

Готовый к облачной сборке Kotlin-проект мобильного браузера **Axiom Lite** (`com.kioveer.axiomlite`, v1.0.0) в фирменной эстетике obsidian + sapphire-indigo glassmorphism.

## Как получить `axiom-lite.apk` без Android Studio

1. Создайте новый репозиторий на GitHub (например, `axiom-lite-android`).
2. Распакуйте содержимое этого архива в корень репозитория и сделайте push в ветку `main` (обязательно сохраните скрытую папку `.github/workflows/build-apk.yml`).
3. Откройте вкладку **Actions** на GitHub → workflow **Build Axiom Lite APK**.
4. Через ~2–3 минуты скачайте готовый **`axiom-lite.apk`** из раздела **Artifacts** (`axiom-lite-apk`).
5. При пуше тега вида `v1.0.0` APK автоматически публикуется в **GitHub Releases**.

## Что внутри

- **Реальный многовкладочный WebView-движок** (`FrameLayout` стек реальных `WebView` + усыпление неактивных вкладок для экономии RAM).
- **Полноэкранное HTML5-видео** (`onShowCustomView` / `onHideCustomView`).
- **Реальный AdBlock и приватность**: перехват 130+ рекламных и трекинг-доменов через `shouldInterceptRequest`, косметическая фильтрация, `Global Privacy Control`, `DNT`, скрытие `Referer`, подмена `User-Agent`.
- **Динамический «Островок» с музыкой и желейным перетаскиванием**: перехват `HTMLMediaElement` + `navigator.mediaSession.metadata` + `setActionHandler` для Яндекс Музыки, YouTube Music, Spotify Web, VK Music, SoundCloud (игнорирует короткие muted looping `<video>`), переключение треков и двойной тап для возврата в центр.
- **Реальные загрузки** через `DownloadManager` с отображением прогресса прямо в «Островке».
- **Агент Gemini**: модели `gemini-3.5-flash-lite`, `gemini-3.6-flash`, `gemini-3.8-flash`, локальное хранение API-ключа в `SharedPreferences`, мгновенный офлайн-парсер команд и кнопка **«Вернуть»**.
- **Минимальные зависимости**: `core-ktx`, `appcompat`, `webkit` (JDK 17, AGP 8.5.2, compileSdk 34, minSdk 26, targetSdk 34).
