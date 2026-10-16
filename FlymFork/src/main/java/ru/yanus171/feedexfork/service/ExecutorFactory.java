package ru.yanus171.feedexfork.service;

import static java.lang.Thread.MIN_PRIORITY;
import static ru.yanus171.feedexfork.utils.PrefUtils.MAX_IMAGE_DOWNLOAD_COUNT;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import ru.yanus171.feedexfork.utils.PrefUtils;

/**
 * Фабрика потоковых пулов для сетевых операций.
 * Все потоки создаются с {@link Thread#MIN_PRIORITY}, чтобы не конкурировать
 * с UI-потоком.
 *
 * <p>Вынесено из {@link FetcherService} (волна 2 декомпозиции).</p>
 */
public final class ExecutorFactory {

    private ExecutorFactory() {
    }

    /** Пул из {@code threadCount} потоков минимального приоритета. */
    public static ExecutorService create(int threadCount) {
        return Executors.newFixedThreadPool(threadCount, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable);
                thread.setPriority(MIN_PRIORITY);
                return thread;
            }
        });
    }

    /** Количество потоков для основных операций (настройка «thread_count», 1..100). */
    public static int getThreadCount() {
        int threadCount = PrefUtils.getIntFromText("thread_count", 5);
        if (threadCount < 1)
            threadCount = 1;
        else if (threadCount > 100)
            threadCount = 100;
        return threadCount;
    }

    /** Количество потоков для скачивания картинок (настройка max image download count). */
    public static int getLoadImageThreadCount() {
        int threadCount = PrefUtils.getIntFromText(MAX_IMAGE_DOWNLOAD_COUNT, getThreadCount());
        if (threadCount < 1)
            threadCount = getThreadCount();
        else if (threadCount > 100)
            threadCount = 100;
        return threadCount;
    }
}
