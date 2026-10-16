package ru.yanus171.feedexfork.service;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Трекер фидов, которые не удалось обновить в текущем прогоне refresh.
 * Используется для пользовательского отчёта (см. DebugApp).
 *
 * <p>Вынесено из {@link FetcherService} для декомпозиции. Потокобезопасно
 * через {@link AtomicReference}.</p>
 */
public final class NotUpdatedFeedsRegistry {

    private NotUpdatedFeedsRegistry() {
    }

    private static final AtomicReference<ArrayList<String[]>> mNotUpdatedFeeds =
            new AtomicReference<>(new ArrayList<>());

    /** Сбросить трекер в начале нового refresh. */
    public static void reset() {
        mNotUpdatedFeeds.set(new ArrayList<>());
    }

    /**
     * Записать сбой обновления фида: id, имя, url, причина.
     * Строка не длиннее 4 полей, используется в DebugApp.
     */
    public static void add(String feedId, String name, String url, String reason) {
        final ArrayList<String[]> list = mNotUpdatedFeeds.get();
        if (list == null)
            return;
        list.add(new String[]{feedId, name, url, reason});
    }

    /** Снимок текущего списка (для отчёта). */
    public static ArrayList<String[]> get() {
        final ArrayList<String[]> list = mNotUpdatedFeeds.get();
        return list == null ? new ArrayList<>() : list;
    }
}
