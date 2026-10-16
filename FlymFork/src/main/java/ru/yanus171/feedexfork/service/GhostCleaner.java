package ru.yanus171.feedexfork.service;

import static ru.yanus171.feedexfork.MainApplication.mImageFileVoc;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.FEED_ID;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.LINK;
import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.service.LongOper.isCancelRefresh;

import android.content.ContentResolver;
import android.database.Cursor;
import android.text.TextUtils;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.provider.FeedData.EntryColumns;
import ru.yanus171.feedexfork.utils.EntryUrlVoc;
import ru.yanus171.feedexfork.utils.FileUtils;

/**
 * Очистка «призрачных» файлов: HTML-кэшей и картинок, для которых
 * больше нет соответствующих записей в БД.
 *
 * <p>Вынесено из {@link FetcherService} (волна 2.3).</p>
 */
public final class GhostCleaner {

    private GhostCleaner() {
    }

    /** Удалить все «призрачные» файлы, ссылающиеся на несуществующие записи. */
    static void deleteGhost() {
        final int status = Status().Start(R.string.deleting_ghost_entries, false);
        final HashSet<String> mapEntryLinkHash = new HashSet<>();
        try (Cursor cursor = contentResolver().query(EntryColumns.CONTENT_URI, new String[]{LINK}, null, null, null)) {
            while (cursor.moveToNext())
                if (!cursor.isNull(0))
                    mapEntryLinkHash.add(FileUtils.INSTANCE.getLinkHash(cursor.getString(0)));
        }
        deleteGhostHtmlFiles(mapEntryLinkHash);
        deleteGhostImages(mapEntryLinkHash);
        EntryUrlVoc.INSTANCE.reinit(true);
        Status().End(status);
    }

    private static void deleteGhostHtmlFiles(final HashSet<String> mapEntryLink) {
        if (isCancelRefresh())
            return;
        int deletedCount = 0;
        final File folder = FileUtils.INSTANCE.GetHTMLFolder();
        String[] fileNames = folder.list();
        if (fileNames != null)
            for (String fileName : fileNames) {
                if (!mapEntryLink.contains(fileName)) {
                    if (new File(folder, fileName).delete())
                        deletedCount++;
                    Status().ChangeProgress(getString(R.string.deleteFullTexts) + String.format(" %d", deletedCount));
                    if (isCancelRefresh())
                        break;
                }
            }
        Status().ChangeProgress("");
    }

    private static void deleteGhostImages(final HashSet<String> setEntryLinkHash) {
        if (isCancelRefresh())
            return;
        HashSet<String> setEntryLinkHashFavorities = new HashSet<>();
        try (Cursor cursor = contentResolver().query(EntryColumns.FAVORITES_CONTENT_URI, new String[]{LINK}, null, null, null)) {
            while (cursor.moveToNext())
                setEntryLinkHashFavorities.add(cursor.getString(0));
        }
        int deletedCount = 0;
        File[] files = FileUtils.INSTANCE.GetImagesFolder().listFiles();
        final int status = Status().Start(getString(R.string.image_count) + String.format(": %d", files.length), false);
        try {
            final int FIRST_COUNT_TO_DELETE = files.length - 8000;
            if (FIRST_COUNT_TO_DELETE > 500)
                Arrays.sort(files, new Comparator<File>() {
                    @Override
                    public int compare(File f1, File f2) {
                        return Long.valueOf(f1.lastModified()).compareTo(f2.lastModified());
                    }
                });
            if (isCancelRefresh())
                return;
            for (File file : files) {
                final String fileName = file.getName();
                final String[] list = TextUtils.split(fileName, "_");
                if (fileName.equals(".nomedia"))
                    continue;
                String linkHash = list[0];
                if (deletedCount < FIRST_COUNT_TO_DELETE && !setEntryLinkHashFavorities.contains(linkHash) ||
                        list.length != 3 ||
                        list.length >= 2 && !setEntryLinkHash.contains(linkHash)) {
                    if (mImageFileVoc.removeFile(fileName))
                        deletedCount++;
                    Status().ChangeProgress(getString(R.string.deleteImages) + String.format(" %d", deletedCount));
                    if (isCancelRefresh())
                        break;
                }
            }
        } finally {
            Status().ChangeProgress("");
            Status().End(status);
        }
    }

    private static ContentResolver contentResolver() {
        return ru.yanus171.feedexfork.MainApplication.getContext().getContentResolver();
    }

    private static String getString(int resId) {
        return ru.yanus171.feedexfork.MainApplication.getContext().getString(resId);
    }
}
