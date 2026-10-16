package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.service.LongOper.resetCancelRefresh;

import java.io.IOException;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.service.FetcherService;
import ru.yanus171.feedexfork.utils.NetworkUtils;
import ru.yanus171.feedexfork.utils.PrefUtils;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * Управление скачиванием изображений статьи в {@link WebEntryView}:
 * одиночное, следующая порция, все.
 *
 * <p>Поля {@code mImagesToDl}, {@code mNotLoadedUrlSet},
 * {@code mAreImagesDownloadStarted}, {@code mLastContentHash} остаются в
 * {@link WebEntryView} — их читает {@link WebEntryContentLoader}.</p>
 */
class EntryImageController {

    private final WebEntryView mView;

    EntryImageController(WebEntryView view) {
        mView = view;
    }

    void downloadImage(final String url) {
        new Thread(() -> {
            resetCancelRefresh();
            int status = FetcherService.Status().Start(mView.getContext().getString(R.string.downloadImage), true);
            try {
                NetworkUtils.downloadImage(mView.mEntryId, mView.mEntryLink, url, false, true);
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                FetcherService.Status().End(status);
            }
        }).start();
    }

    void downloadNextImages() {
        UiUtils.RunOnGuiThread(() -> {
            FetcherService.mMaxImageDownloadCount += PrefUtils.getImageDownloadCount();
            mView.UpdateImagesAndLinks(true);
        });
    }

    void downloadAllImages() {
        UiUtils.RunOnGuiThread(this::DownloadAllImages);
    }

    void DownloadAllImages() {
        FetcherService.mMaxImageDownloadCount = 0;
        mView.UpdateImagesAndLinks(true);
    }
}
