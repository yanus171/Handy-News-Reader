package ru.yanus171.feedexfork.service;

import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.service.LongOper.isCancelRefresh;

import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentValues;

import java.util.ArrayList;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.provider.FeedData.TaskColumns;

public final class FutureWaiter {

    private FutureWaiter() {
    }

    public static final long FUTURE_GET_TIMEOUT_MS = 30 * 1000;

    private static final int MAX_TASK_ATTEMPT = 3;
    private static String mLastProgressText = "";

    public static class DownloadResult {
        public Long mTaskID;
        public Integer mAttemptNumber;
        public Integer mResultCount;
    }

    public static int FinishExecutionService(String statusText,
                                             int status,
                                             ArrayList<Future<DownloadResult>> futures) {
        final ArrayList<ContentProviderOperation> operations = new ArrayList<>();
        int countOK = 0;
        mLastProgressText = "";
        Status().Change(status, statusText + String.format(" %d/%d", 0, futures.size()));
        for (Future<DownloadResult> item : futures) {
            try {
                if (isCancelRefresh()) {
                    item.cancel(false);
                    continue;
                }
                final DownloadResult result;
                try {
                    result = item.get(FUTURE_GET_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.TimeoutException te) {
                    item.cancel(false);
                    continue;
                }
                final String progressText = statusText + String.format(" %d/%d", futures.indexOf(item) + 1, futures.size());
                if (!progressText.equals(mLastProgressText)) {
                    mLastProgressText = progressText;
                    Status().Change(status, progressText);
                }
                if (result.mResultCount > 0) {
                    countOK += result.mResultCount;
                    if (operations != null && result.mTaskID != null)
                        operations.add(ContentProviderOperation.newDelete(TaskColumns.CONTENT_URI(result.mTaskID)).build());
                } else if (operations != null) {
                    if (result.mAttemptNumber + 1 > MAX_TASK_ATTEMPT) {
                        operations.add(ContentProviderOperation.newDelete(TaskColumns.CONTENT_URI(result.mTaskID)).build());
                    } else {
                        ContentValues values = new ContentValues();
                        values.put(TaskColumns.NUMBER_ATTEMPT, result.mAttemptNumber + 1);
                        operations.add(ContentProviderOperation.newUpdate(TaskColumns.CONTENT_URI(result.mTaskID)).withValues(values).build());
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        if (!operations.isEmpty()) {
            new Thread() {
                @Override
                public void run() {
                    int status = Status().Start(R.string.applyOperations, false);
                    try {
                        contentResolver().applyBatch(FeedData.AUTHORITY, operations);
                    } catch (Throwable ignored) {
                    } finally {
                        Status().End(status);
                    }
                }
            }.start();
        }
        return countOK;
    }

    private static ContentResolver contentResolver() {
        return ru.yanus171.feedexfork.MainApplication.getContext().getContentResolver();
    }
}
