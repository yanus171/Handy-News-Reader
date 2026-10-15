package ru.yanus171.feedexfork.view;

import java.util.Date;
import java.util.HashMap;
import java.util.Observable;

import ru.yanus171.feedexfork.utils.UiUtils;

public final class ImageDownloadNotifier {

    private ImageDownloadNotifier() {
    }

    public static int NOTIFY_OBSERVERS_DELAY_MS = 1000;

    private static final HashMap<Long, Long> mLastNotifyObserversTime = new HashMap<>();
    private static final HashMap<Long, Boolean> mLastNotifyObserversScheduled = new HashMap<>();

    public static void ScheduledNotifyObservers(final long entryId, final String entryLink) {
        synchronized (ImageDownloadNotifier.class) {
            mLastNotifyObserversTime.put(entryId, new Date().getTime());
            if (mLastNotifyObserversScheduled.containsKey(entryId))
                return;
            mLastNotifyObserversScheduled.put(entryId, true);
        }
        UiUtils.RunOnGuiThread(new ScheduledEntryNotifyObservers(entryId, entryLink), NOTIFY_OBSERVERS_DELAY_MS);
    }

    static boolean shouldNotifyNow(long entryId) {
        synchronized (ImageDownloadNotifier.class) {
            Long t = mLastNotifyObserversTime.get(entryId);
            return t != null && new Date().getTime() - t > NOTIFY_OBSERVERS_DELAY_MS;
        }
    }

    static void clearScheduled(long entryId) {
        synchronized (ImageDownloadNotifier.class) {
            mLastNotifyObserversScheduled.remove(entryId);
        }
    }

    public static final ImageDownloadObservable mImageDownloadObservable = new ImageDownloadObservable();

    public static class ImageDownloadObservable extends Observable {
        @Override
        public boolean hasChanged() {
            return true;
        }
    }
}

class ScheduledEntryNotifyObservers implements Runnable {
    private final String mLink;
    private final long mId;

    ScheduledEntryNotifyObservers(long id, String link) {
        mId = id;
        mLink = link;
    }

    @Override
    public void run() {
        ImageDownloadNotifier.clearScheduled(mId);
        if (ImageDownloadNotifier.shouldNotifyNow(mId))
            ImageDownloadNotifier.mImageDownloadObservable.notifyObservers(new Entry(mId, mLink, false));
        else
            ImageDownloadNotifier.ScheduledNotifyObservers(mId, mLink);
    }
}
