package ru.yanus171.feedexfork.service;

import static android.provider.BaseColumns._ID;
import static ru.yanus171.feedexfork.Constants.DB_AND;
import static ru.yanus171.feedexfork.Constants.DB_IS_NOT_NULL;
import static ru.yanus171.feedexfork.Constants.DB_OR;
import static ru.yanus171.feedexfork.MainApplication.getContext;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.DATE;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.WHERE_NOT_FAVORITE;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.WHERE_READ;
import static ru.yanus171.feedexfork.service.FetcherService.CUSTOM_KEEP_TIME;
import static ru.yanus171.feedexfork.service.FetcherService.MILLS_IN_DAY;
import static ru.yanus171.feedexfork.service.LongOper.isCancelRefresh;

import android.content.ContentResolver;
import android.database.Cursor;
import android.webkit.WebView;

import org.json.JSONObject;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.provider.FeedData.EntryColumns;
import ru.yanus171.feedexfork.provider.FeedData.FeedColumns;
import ru.yanus171.feedexfork.utils.EntryUrlVoc;
import ru.yanus171.feedexfork.utils.PrefUtils;
import ru.yanus171.feedexfork.utils.UiUtils;

public final class OldEntriesCleaner {

    private OldEntriesCleaner() {
    }

    static void deleteOldEntries(final long defaultKeepDateBorderTime) {
        if (isCancelRefresh())
            return;
        UiUtils.RunOnGuiThread(new Runnable() {
            @Override
            public void run() {
                new WebView(getContext()).clearCache(true);
            }
        });
        int status = FetcherService.Status().Start(getContext().getString(R.string.deleteOldEntries), false);
        ContentResolver cr = contentResolver();
        try (Cursor cursor = cr.query(FeedColumns.CONTENT_URI,
                new String[]{_ID, FeedColumns.OPTIONS},
                FeedColumns.LAST_UPDATE + Constants.DB_IS_NOT_NULL + DB_OR + FeedColumns._ID + "=" + FetcherService.GetExtrenalLinkFeedID(), null, null)) {
            try {
                int index = 1;
                while (cursor.moveToNext() && !isCancelRefresh()) {
                    index++;
                    FetcherService.Status().ChangeProgress(String.format("%d / %d", index, cursor.getCount()));
                    long keepDateBorderTime = defaultKeepDateBorderTime;
                    final String jsonText = cursor.isNull(1) ? "" : cursor.getString(1);
                    if (!jsonText.isEmpty())
                        try {
                            JSONObject jsonOptions = new JSONObject(jsonText);
                            if (jsonOptions.has(CUSTOM_KEEP_TIME))
                                keepDateBorderTime = jsonOptions.getDouble(CUSTOM_KEEP_TIME) == 0 ? 0 : System.currentTimeMillis() - (long) (jsonOptions.getDouble(CUSTOM_KEEP_TIME) * MILLS_IN_DAY);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    final long feedID = cursor.getLong(0);
                    final boolean isDeleteRead = PrefUtils.getBoolean("delete_read_articles", false);
                    if (keepDateBorderTime > 0 || isDeleteRead) {
                        final String deleteRead = isDeleteRead ? DB_OR + WHERE_READ : "";
                        String where = "(" + DATE + '<' + keepDateBorderTime + deleteRead + ")" + DB_AND + WHERE_NOT_FAVORITE;
                        cr.delete(EntryColumns.ENTRIES_FOR_FEED_CONTENT_URI(feedID), where, null);
                    }
                }
                EntryUrlVoc.INSTANCE.reinit(true);
            } finally {
                FetcherService.Status().ChangeProgress("");
                FetcherService.Status().End(status);
            }
        }
    }

    private static ContentResolver contentResolver() {
        return getContext().getContentResolver();
    }
}
