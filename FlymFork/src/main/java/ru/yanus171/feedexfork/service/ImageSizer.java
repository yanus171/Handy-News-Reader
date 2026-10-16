package ru.yanus171.feedexfork.service;

import static android.provider.BaseColumns._ID;
import static ru.yanus171.feedexfork.Constants.DB_IS_NOT_NULL;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.FEED_ID;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.IMAGES_SIZE;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.LINK;
import static ru.yanus171.feedexfork.provider.FeedDataContentProvider.SetNotifyEnabled;
import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.service.LongOper.isCancelRefresh;

import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.text.TextUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.provider.FeedData.EntryColumns;
import ru.yanus171.feedexfork.provider.FeedData.FeedColumns;
import ru.yanus171.feedexfork.utils.DebugApp;
import ru.yanus171.feedexfork.utils.FileUtils;

/**
 * Подсчёт размера картинок по записям и фидам, запись в БД
 * ({@code IMAGES_SIZE}). Используется при очистке старых записей.
 *
 * <p>Вынесено из {@link FetcherService} (волна 2.3).</p>
 */
public final class ImageSizer {

    private ImageSizer() {
    }

    static void CalculateImageSizes() {
        final int status = Status().Start(R.string.setting_calculate_image_sizes, false);
        try {
            {
                ContentValues values = new ContentValues();
                values.put(IMAGES_SIZE, 0);
                contentResolver().update(FeedColumns.CONTENT_URI, values, null, null);
            }

            final HashMap<Long, Long> mapEntryIDToSize = new HashMap<>();
            final HashMap<Long, Long> mapFeedIDToSize = new HashMap<>();

            final HashMap<String, Long> mapEntryLinkHashToID = new HashMap<>();
            final HashMap<String, Long> mapEntryLinkHashToFeedID = new HashMap<>();
            try (Cursor cursor = contentResolver().query(EntryColumns.CONTENT_URI, new String[]{_ID, LINK, FEED_ID}, null, null, null)) {
                while (cursor.moveToNext()) {
                    if (cursor.isNull(1))
                        continue;
                    final String linkHash = FileUtils.INSTANCE.getLinkHash(cursor.getString(1));
                    mapEntryLinkHashToID.put(linkHash, cursor.getLong(0));
                    mapEntryLinkHashToFeedID.put(linkHash, cursor.getLong(2));
                }
            }

            final HashMap<Long, Long> mapFeedIDToGroupID = new HashMap<>();
            try (Cursor cursor = contentResolver().query(FeedColumns.CONTENT_URI, new String[]{_ID, FeedColumns.GROUP_ID}, FeedColumns.GROUP_ID + DB_IS_NOT_NULL, null, null)) {
                while (cursor.moveToNext())
                    if (!cursor.isNull(1))
                        mapFeedIDToGroupID.put(cursor.getLong(0), cursor.getLong(1));
            }

            File[] files = FileUtils.INSTANCE.GetImagesFolder().listFiles();
            if (isCancelRefresh())
                return;
            int index = 0;
            for (File file : files) {
                index++;
                if (index % 71 == 0) {
                    Status().ChangeProgress(String.format("%d/%d", index, files.length));
                    if (isCancelRefresh())
                        break;
                }
                final String fileName = file.getName();
                final String[] list = TextUtils.split(fileName, "_");
                if (fileName.equals(".nomedia"))
                    continue;
                if (list.length >= 2) {
                    final String entryLinkHash = list[0];
                    if (!mapEntryLinkHashToID.containsKey(entryLinkHash))
                        continue;
                    final long entryID = mapEntryLinkHashToID.get(entryLinkHash);
                    final long feedID = mapEntryLinkHashToFeedID.get(entryLinkHash);
                    final long groupID = mapFeedIDToGroupID.containsKey(feedID) ? mapFeedIDToGroupID.get(feedID) : -1L;
                    final long size = file.length();

                    if (!mapEntryIDToSize.containsKey(entryID))
                        mapEntryIDToSize.put(entryID, size);
                    else
                        mapEntryIDToSize.put(entryID, mapEntryIDToSize.get(entryID) + size);

                    if (!mapFeedIDToSize.containsKey(feedID))
                        mapFeedIDToSize.put(feedID, size);
                    else
                        mapFeedIDToSize.put(feedID, mapFeedIDToSize.get(feedID) + size);

                    if (groupID != -1) {
                        if (!mapFeedIDToSize.containsKey(groupID))
                            mapFeedIDToSize.put(groupID, size);
                        else
                            mapFeedIDToSize.put(groupID, mapFeedIDToSize.get(groupID) + size);
                    }
                }
            }

            Status().ChangeProgress(R.string.applyOperations);
            if (isCancelRefresh())
                return;
            ArrayList<ContentProviderOperation> operations = new ArrayList<>();
            for (Map.Entry<Long, Long> item : mapEntryIDToSize.entrySet())
                operations.add(ContentProviderOperation.newUpdate(EntryColumns.CONTENT_URI(item.getKey()))
                        .withValue(EntryColumns.IMAGES_SIZE, item.getValue()).build());
            if (isCancelRefresh())
                return;
            for (Map.Entry<Long, Long> item : mapFeedIDToSize.entrySet())
                operations.add(ContentProviderOperation.newUpdate(FeedColumns.CONTENT_URI(item.getKey()))
                        .withValue(FeedColumns.IMAGES_SIZE, item.getValue()).build());
            if (isCancelRefresh())
                return;

            if (!operations.isEmpty())
                try {
                    contentResolver().applyBatch(FeedData.AUTHORITY, operations);
                } catch (Exception e) {
                    DebugApp.AddErrorToLog(null, e);
                }
        } finally {
            Status().ChangeProgress("");
            Status().End(status);
        }
    }

    private static ContentResolver contentResolver() {
        return ru.yanus171.feedexfork.MainApplication.getContext().getContentResolver();
    }
}
