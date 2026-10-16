package ru.yanus171.feedexfork.service;

import static android.provider.BaseColumns._ID;
import static ru.yanus171.feedexfork.MainApplication.getContext;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.LINK;
import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.service.FetcherService.isEntryIDActive;
import static ru.yanus171.feedexfork.service.LongOper.isCancelRefresh;
import static ru.yanus171.feedexfork.utils.NetworkUtils.NATIVE;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.MainApplication;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.provider.FeedData.TaskColumns;
import ru.yanus171.feedexfork.utils.NetworkUtils;
import ru.yanus171.feedexfork.view.StatusText;
import ru.yanus171.feedexfork.view.WebEntryActions;

/**
 * Скачивание изображений статей: постановка задач, скачивание всех,
 * скачивание для одной статьи. Плюс флаг «перезапросить курсор»,
 * который взводится из {@code EntryActivity} при закрытии.
 *
 * <p>Вынесено из {@link FetcherService} (волна 2.2).</p>
 */
public final class EntryImageDownloader {

    private EntryImageDownloader() {
    }

    private static Boolean mIsDownloadImageCursorNeedsRequery = false;

    public static boolean isDownloadImageCursorNeedsRequery() {
        synchronized (mIsDownloadImageCursorNeedsRequery) {
            return mIsDownloadImageCursorNeedsRequery;
        }
    }

    public static void setDownloadImageCursorNeedsRequery(boolean value) {
        synchronized (mIsDownloadImageCursorNeedsRequery) {
            mIsDownloadImageCursorNeedsRequery = value;
        }
    }

    /** Поставить URL-ы картинок в очередь на скачивание для данной записи. */
    public static void addImagesToDownload(String entryId, ArrayList<String> images) {
        if (images != null && !images.isEmpty()) {
            ContentValues[] values = new ContentValues[images.size()];
            for (int i = 0; i < images.size(); i++) {
                values[i] = new ContentValues();
                values[i].put(TaskColumns.ENTRY_ID, entryId);
                values[i].put(TaskColumns.IMG_URL_TO_DL, images.get(i));
            }
            contentResolver().bulkInsert(TaskColumns.CONTENT_URI, values);
        }
    }

    /** Скачать все картинки, стоящие в очереди. */
    public static void downloadAllImages(ExecutorService executor) {
        StatusText.FetcherObservable obs = Status();
        final String statusText = getContext().getString(R.string.AllImages);
        int status = obs.Start(statusText, false);
        try {
            try {
                downloadAllImagesInternal(executor, statusText, status);
            } catch (Exception e) {
                // Native mmap window allocation failed (CursorWindowAllocationException
                // is not visible to the app compiler) on Android 8 / 32-bit, e.g.
                // Huawei BAH2-L09, when several cursors are open at once. That is a
                // transient address-space shortage: log it and re-run this stage on
                // the next refresh instead of crashing the whole process.
                Status().SetError(statusText + ", retry", "", null, e);
            }
        } finally {
            obs.End(status);
        }
    }

    private static void downloadAllImagesInternal(ExecutorService executor, String statusText, int status) {
        ArrayList<Future<FutureWaiter.DownloadResult>> futures = new ArrayList<>();
        ContentResolver cr = contentResolver();
        try (Cursor cursor = cr.query(TaskColumns.CONTENT_URI, new String[]{_ID, TaskColumns.ENTRY_ID, TaskColumns.IMG_URL_TO_DL,
                TaskColumns.NUMBER_ATTEMPT, LINK}, TaskColumns.IMG_URL_TO_DL + Constants.DB_IS_NOT_NULL, null, null)) {
            while (cursor != null && cursor.moveToNext() && !isCancelRefresh() && !isDownloadImageCursorNeedsRequery()) {
                final long taskId = cursor.getLong(0);
                final long entryId = cursor.getLong(1);
                final String entryLink = cursor.getString(4);
                final String imgPath = cursor.getString(2);
                int attemptNum = 0;
                if (!cursor.isNull(3)) {
                    attemptNum = cursor.getInt(3);
                }
                final int finalNbAttempt = attemptNum;
                futures.add(executor.submit(new Callable<FutureWaiter.DownloadResult>() {
                    @Override
                    public FutureWaiter.DownloadResult call() {
                        FutureWaiter.DownloadResult result = new FutureWaiter.DownloadResult();
                        result.mAttemptNumber = finalNbAttempt;
                        result.mTaskID = taskId;
                        result.mResultCount = 0;
                        try {
                            if (NetworkUtils.downloadImage(entryId, entryLink, imgPath, true, false))
                                result.mResultCount = 1;
                        } catch (Exception e) {
                            Status().SetError(getContext().getString(R.string.AllImages) + ", entry #" + entryId + ", " + imgPath, "", String.valueOf(entryId), e);
                        }
                        return result;
                    }
                }));
            }
        }
        FutureWaiter.FinishExecutionService(statusText, status, futures);
        if (isDownloadImageCursorNeedsRequery()) {
            setDownloadImageCursorNeedsRequery(false);
            downloadAllImages(executor);
        }
    }

    /** Скачать картинки для одной статьи (список URL-ов). */
    public static void downloadEntryImages(final String feedId, final long entryId, final String entryLink, final ArrayList<String> imageList) {
        final StatusText.FetcherObservable obs = Status();
        final String statusText = getContext().getString(R.string.article_images_downloading);
        int status = obs.Start(statusText, true);
        try {
            int downloadedCount = 0;
            ExecutorService executor = ExecutorFactory.create(ExecutorFactory.getLoadImageThreadCount());
            try {
                ArrayList<Future<FutureWaiter.DownloadResult>> futures = new ArrayList<>();
                for (final String imgPath : imageList) {
                    futures.add(executor.submit(() -> {
                        FutureWaiter.DownloadResult result = new FutureWaiter.DownloadResult();
                        result.mResultCount = 0;
                        try {
                            if (!isCancelRefresh() && isEntryIDActive(entryId)) {
                                if (NetworkUtils.downloadImage(entryId, entryLink, imgPath, true, false))
                                    result.mResultCount = 1;
                            }
                        } catch (Exception e) {
                            obs.SetError(entryLink, feedId, String.valueOf(entryId), e);
                        }
                        return result;
                    }));
                }
                downloadedCount = FutureWaiter.FinishExecutionService(statusText, status, futures);
            } finally {
                executor.shutdown();
            }
            if (downloadedCount > 0)
                WebEntryActions.NotifyToUpdate(entryId, entryLink, false);
        } catch (Exception e) {
            obs.SetError(null, "", String.valueOf(entryId), e);
        } finally {
            obs.ResetBytes();
            obs.End(status);
        }
    }

    private static ContentResolver contentResolver() {
        return MainApplication.getContext().getContentResolver();
    }
}
