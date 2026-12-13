# Обновление контента через WebView

Паттерн для страниц, которые не отдаются обычным HTTP-клиенту: антибот (Qrator,
DDoS-Guard), JS-рендеринг, челленджи. Проверено на 3dnews.ru (Qrator, HTTP 401).

## Рабочий паттерн headless-загрузки

1. **WebView держать в статическом volatile-поле** (`mKeepWebView`) всё время
   загрузки. Иначе система/GC прибивает WebView и `onPageFinished` не наступает —
   симптом `WebView hard timeout` при любом таймауте.
2. **Снимать HTML напрямую:** `document.documentElement.outerHTML`, НЕ через
   `JSON.stringify`/`JSONTokener`. Результат: `trim('"')` + замена `\uXXXX`.
3. **Опрос вместо фиксированного ожидания:** `onPageFinished` ->
   `scrollTo(0, document.body.scrollHeight)` -> каждые 500 мс
   `evaluateJavascript(outerHTML)`; принять, когда HTML валиден (длина >= 50K,
   содержит `<html`). 3dnews: 245 -> 5917 -> 115991 chars за ~4 с.
4. **Таймаут latch — аварийный предохранитель** от вечного зависания потока,
   не рабочий таймер.
5. **`mKeepWebView = null` + `destroy()`** во всех финализаторах (success, error, timeout).

## Таймаут
- 3–5 с, не 25. Qrator укладывается в ~4 с.
- Значение — из настроек (`PrefUtils`, ключ `PAGE_LOAD_TIMEOUT_SEC`), не хардкод.

## Признак успеха
- В логе: `WebViewPageLoader returned N chars`, для настоящей страницы N > 100K.
- `antibot page (HTTP 401), retrying via WebView` перед загрузкой — норма.

## Проверка на устройстве
- `adb logcat -c`, открыть статью через `EntryActivity` с `FORCE_FULLTEXT`,
  `sleep` = таймаут + 2 с, `adb logcat -d | grep -iE 'antibot|returned|hard timeout'`.

## Грабли
- Симптом «команда пришла текстом» = Termux в PS2 (приглашение `>`): Ctrl+C, Enter.
- `find -newermt` в этом Termux не работает — APK искать по точному пути.
- `sed -i 's|...|...|'` с `*` в паттерне молча не применяется — python с assert count==1.
