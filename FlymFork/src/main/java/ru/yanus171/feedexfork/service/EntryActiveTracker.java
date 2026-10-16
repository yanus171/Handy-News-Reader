package ru.yanus171.feedexfork.service;

import java.util.ArrayList;

/**
 * Трекер «активных» ID статей, которые сейчас отображаются.
 * Используется для решения, качать ли картинки статьи — качаем только для
 * тех статей, что видны пользователю.
 *
 * <p>Вынесено из {@link FetcherService} для декомпозиции. Все методы — тонкие
 * обёртки над синхронизированным списком.</p>
 */
public final class EntryActiveTracker {

    private EntryActiveTracker() {
    }

    private static final ArrayList<Long> mActiveEntryIDList = new ArrayList<>();

    public static boolean isActive(long id) {
        synchronized (mActiveEntryIDList) {
            return mActiveEntryIDList.contains(id);
        }
    }

    public static void setActiveList(ArrayList<Long> list) {
        synchronized (mActiveEntryIDList) {
            mActiveEntryIDList.clear();
            mActiveEntryIDList.addAll(list);
        }
    }

    public static void add(long value) {
        synchronized (mActiveEntryIDList) {
            if (!mActiveEntryIDList.contains(value))
                mActiveEntryIDList.add(value);
        }
    }

    public static void remove(long value) {
        synchronized (mActiveEntryIDList) {
            if (mActiveEntryIDList.contains(value))
                mActiveEntryIDList.remove(value);
        }
    }

    public static void clear() {
        synchronized (mActiveEntryIDList) {
            mActiveEntryIDList.clear();
        }
    }
}
