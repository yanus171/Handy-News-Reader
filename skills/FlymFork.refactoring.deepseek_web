# FlymFork: навыки рефакторинга

## Формат диалога
1. Одна команда — один буфер. Команды объединяются в один bash-блок,
   оканчивающийся `| termux-clipboard-set`.
2. Команда — одной строкой. Хвост `| termux-clipboard-set` при переносе
   теряется.
3. Сборку запускает человек (алиас `i`). Ассистент даёт команды только
   на чтение и правку.
4. Termux не имеет `/tmp`. Использовать `$HOME/build.log`.

## Алгоритм одного шага выноса
1. Grep по всем потребителям, включая:
   - `FetcherService.<метод>` (прямой вызов)
   - `import static ...FetcherService.<метод>` (Java)
   - `import ru.yanus171.feedexfork.service.FetcherService.*` (Kotlin wildcard)
   - голые имена в файлах с wildcard-импортом
2. Grep по всем использованиям имён, связанных с блоком (поля, константы,
   enum'ы) — не только самого метода.
3. Получить точный текст метода через `awk`.
4. Правка через `src.replace(<точный_текст>, "")`, НЕ через strip_method.
   strip_method с балансировкой скобок удаляет лишнее, если рядом есть
   строки с `{` или `}` в комментариях или литералах.
5. Делегаты для внешних потребителей: оставить тонкую обёртку в старом месте.
6. Grep-проверка после правки.
7. Сборка.
8. Точечный `git add <файлы>`, потом `git commit`. Никогда `git add -A`.

## Приватные поля при выносе
- private поля класса A, читаемые из B (тот же пакет) -> package-private.
- Если B в другом пакете — public или getter/setter.
- Не делать public без необходимости.

## Карта вынесенных классов из FetcherService
| Класс | Что содержит | Делегаты в FetcherService |
|---|---|---|
| EntryActiveTracker | список активных ID статей | 5 |
| NotUpdatedFeedsRegistry | трекер необновившихся фидов | 1 |
| FetcherNotifications | уведомления, PendingIntent | 2 |
| ExecutorFactory | пулы потоков | 0 |
| FutureWaiter | ожидание Future, DownloadResult | 0 |
| EntryImageDownloader | скачивание картинок | 3 |
| GhostCleaner | удаление призрачных файлов | 0 |
| ImageSizer | подсчёт размеров картинок | 0 |
| LinkLoader | LoadLink, GetEntryUri, Intent-фабрики | 4 |

## Карта вынесенных классов из WebEntryView
| Класс | Что содержит |
|---|---|
| EntryMenuBuilder | onOptionsItemSelected, onPrepareOptionsMenu, showHTML, editArticleUrl, shareAllText |
| ExtractRuleEditor | openTagMenu, правила извлечения |
| FullTextController | LoadFullText, ReloadFullText, onClickFullText/OriginalText |
| EntryImageController | downloadImage, downloadNextImages, downloadAllImages |
| EnclosureController | onClickEnclosure, showEnclosure |

## Карта вынесенных классов из WebViewExtended
| Класс | Что содержит |
|---|---|
| JsBridgeHost | интерфейс: doNotShowMenu, getEntryViewManager, getEntryView |
| ArticleJsBridge | injectedJSObject |
| ImageDownloadJsBridge | ImageDownloadJavaScriptObject |
| AnchorNavigationJsBridge | anchorNav |
| ImageDownloadNotifier | ScheduledNotifyObservers, ImageDownloadObservable |
| WebViewClientController | shouldOverrideUrlLoading, onPageFinished, ScheduleScrollTo |
| WebChromeClientController | onShowCustomView, onHideCustomView, onProgressChanged |
| WebViewScrollController | ScrollToY, ScrollSmoothTo, GetContentHeight, onScrollChanged |
| WebViewTouchHandler | обработка тапов/свайпов |

## Публичный контракт FetcherService (нельзя ломать)

Методы, вызываемые извне (оставлять делегаты или на месте):
- Status() — 30+ файлов
- Start(Intent, boolean), GetIntent(String) — EntriesListFragment, OPML, AutoWorker
- Process(Intent, Service) — AutoWorker
- GetEntryActivityIntent, GetActionIntent — HomeActivity, EntriesCursorAdapter, EntryView
- GetEntryUri — EntryActivity, EditFeedActivity.kt, HTMLParser.kt, BroadcastActionReciever.kt
- LoadLink — EntryActivity, HTMLParser.kt
- mobilizeEntry — WebEntryView через FullTextController
- hasMobilizationTask — EntryFragment, FullTextController
- GetExtrenalLinkFeedID, GetExtrenalLinkFeedIDLong — DrawerAdapter, OPML, FeedData, PrefUtils, и др.
- addActiveEntryID, removeActiveEntryID, setEntryIDActiveList, clearActiveEntryID, isEntryIDActive — EntryActivity, BaseEntryPagerAdapter, EntriesListFragment
- setDownloadImageCursorNeedsRequery — EntryActivity
- CancelStarNotification — EntriesCursorAdapter, EntryFragment
- addImagesToDownload — RssAtomParser, OneWebPageParser.kt
- downloadEntryImages — HtmlUtils, WebEntryContentLoader
- getNotUpdatedFeeds — DebugApp
- deleteAllFeedEntries — EntriesListFragment
- isBatteryLow — AutoWorker.kt
- GetDefaultKeepTime, GetDefaultRefreshInterval — EditFeedActivity.kt
- isNotCancelRefresh — OPML
- isLinkToLoad — WebEntryActions
- StartServiceLoadExternalLink — LoadLinkLaterActivity
- addEntriesToMobilize — RssAtomParser

Поля (публичные static):
- mIsWiFi — LongOper
- mMaxImageDownloadCount — RssAtomParser, HtmlUtils, WebEntryContentLoader, WebEntryView, EntryImageController
- mMarkAsStarredFoundList — FeedFilters

Enum'ы: AutoDownloadEntryImages, ForceReload (внутри FetcherService).

Константы: ACTION_REFRESH_FEEDS, ACTION_MOBILIZE_FEEDS, EXTRA_STAR,
EXTRA_LABEL_ID_LIST, FETCHMODE_EXERNAL_LINK, CUSTOM_KEEP_TIME,
CUSTOM_REFRESH_INTERVAL, IS_ONE_WEB_PAGE, IS_RSS, NEXT_PAGE_URL_CLASS_NAME,
NEXT_PAGE_MAX_COUNT, MILLS_IN_DAY, FEED_LINK_PATTERN.

## Особые случаи
- Kotlin wildcard: HTMLParser.kt содержит
  `import ru.yanus171.feedexfork.service.FetcherService.*`.
  Любой публичный static член FetcherService виден там без квалификатора.
  Перед выносом — `grep "имя" HTMLParser.kt`.
- Try-with-resources с Cursor — сохранять точно.
- GetExtrenalLinkFeedID ленивая, с synchronized. Оставлять в FetcherService.
- Если удаляемый метод содержит { или } в комментариях — использовать
  src.replace, не strip_method.

## Проверенные факты сборки
- Flavor full содержит Kotlin PDF (PDFViewEntryView.kt,
  PDFViewScrollAndPosition.kt) в src/full/java/...
- Flavor fdroid — без PDF, свой EntryViewFactory.java в src/fdroid/java/...
- Сборка через install.sh в корне или алиас i.
- Gradle из ~/.gradle/wrapper/dists/gradle-*-bin/*/gradle-*/bin/gradle.
- aapt2 переопределён: -Pandroid.aapt2FromMavenOverride=.../aapt2
- Java 21, source/target = 8.

## Стиль кода
- Префикс m для нестатических полей: mEntryView, mScrollPartY
- Префикс Get/Set для аксессоров: GetData(), SetIsFavorite(), GetScrollY()
- Status().Start / Status().End для прогресса
- UiUtils.RunOnGuiThread для UI
- PrefUtils.getBoolean / putStringCommit для настроек
- Dog.v / Dog.d для логов

## Запрещено
- Никогда git add -A. Только точечные пути.
- Никогда git reset --hard без явного согласия.
- Никогда удаление метода без предварительного grep по потребителям,
  включая wildcard-импорты.
- Никогда strip_method с балансировкой скобок на файлах с комментариями
  или строковыми литералами, содержащими { или }.
- Никогда изменение сигнатуры публичного метода в FetcherService,
  EntryView, WebViewExtended, EntryFragment без анализа всех потребителей.
