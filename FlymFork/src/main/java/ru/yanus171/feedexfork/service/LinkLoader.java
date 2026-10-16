package ru.yanus171.feedexfork.service;

import static ru.yanus171.feedexfork.MainApplication.getContext;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.DATE;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.LINK;
import static ru.yanus171.feedexfork.provider.FeedData.PutFavorite;
import static ru.yanus171.feedexfork.service.LongOper.isCancelRefresh;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.util.Pair;

import java.util.Date;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.activity.EntryActivity;
import ru.yanus171.feedexfork.parser.FeedFilters;
import ru.yanus171.feedexfork.provider.FeedData.EntryColumns;
import ru.yanus171.feedexfork.utils.ArticleTextExtractor;
import ru.yanus171.feedexfork.utils.Dog;
import ru.yanus171.feedexfork.utils.EntryUrlVoc;
import ru.yanus171.feedexfork.utils.FileUtils;

/**
 * Загрузка внешних ссылок (action URL) в БД и Intent-фабрики для
 * открытия статьи. Используется из EntryActivity, EditFeedActivity,
 * HTMLParser и др.
 *
 * <p>Вынесено из {@link FetcherService} (шаг 3.1 волны 3).</p>
 */
public final class LinkLoader {

    private LinkLoader() {
    }

    public static Intent GetActionIntent(String action, Uri uri, Class<?> class1) {
        return new Intent(action, uri)
                .setPackage(getContext().getPackageName())
                .setClass(getContext(), class1);
    }

    public static Intent GetEntryActivityIntent(String action, Uri uri) {
        return GetActionIntent(action, uri, EntryActivity.class);
    }

    public static Uri GetEntryUri(final String url) {
        Long id = EntryUrlVoc.INSTANCE.get(url);
        return id == null ? null : EntryColumns.CONTENT_URI(id);
    }

    public static Pair<Uri, Boolean> LoadLink(final String feedID,
                                              final String url,
                                              final String title,
                                              FeedFilters filters,
                                              final FetcherService.ForceReload forceReload,
                                              final boolean isShowError,
                                              final boolean isStarred,
                                              FetcherService.AutoDownloadEntryImages autoDownloadEntryImages,
                                              boolean isLoadingLinkStatus,
                                              boolean setReadDate) {
        boolean load;
        Dog.v("LoadLink " + url);

        final ContentResolver cr = contentResolver();
        final int status = isLoadingLinkStatus ? FetcherService.Status().Start(getContext().getString(R.string.loadingLink), false) : -1;
        try {
            Uri entryUri = GetEntryUri(url);
            if (entryUri != null) {
                load = (forceReload == FetcherService.ForceReload.Yes);
                if (load) {
                    ContentValues values = new ContentValues();
                    values.put(DATE, (new Date()).getTime());
                    if (setReadDate)
                        values.put(EntryColumns.READ_DATE, (new Date()).getTime());
                    cr.update(entryUri, values, null, null);
                }
            } else {
                ContentValues values = new ContentValues();
                values.put(EntryColumns.TITLE, title);
                values.put(EntryColumns.SCROLL_POS, 0);
                values.put(DATE, (new Date()).getTime());
                if (setReadDate)
                    values.put(EntryColumns.READ_DATE, (new Date()).getTime());
                values.put(LINK, url);
                values.put(EntryColumns.IS_WITH_TABLES, 0);
                values.put(EntryColumns.IS_SCROLL_ZOOM, 1);
                values.put(EntryColumns.IMAGES_SIZE, 0);
                if (isStarred)
                    PutFavorite(values, true);
                entryUri = cr.insert(EntryColumns.ENTRIES_FOR_FEED_CONTENT_URI(feedID), values);
                EntryUrlVoc.INSTANCE.set(url, entryUri);
                load = true;
            }

            if (forceReload == FetcherService.ForceReload.Yes)
                FileUtils.INSTANCE.deleteMobilized(entryUri);

            if (load && !isCancelRefresh()) {
                final long entryId = Long.parseLong(entryUri.getLastPathSegment());
                FetcherService.mobilizeEntry(entryId, filters, ArticleTextExtractor.MobilizeType.Yes,
                        autoDownloadEntryImages, true, isShowError, false, false);
            }
            return new Pair<>(entryUri, load);
        } finally {
            FetcherService.Status().End(status);
        }
    }

    private static ContentResolver contentResolver() {
        return getContext().getContentResolver();
    }
}
