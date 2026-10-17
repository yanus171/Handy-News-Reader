package ru.yanus171.feedexfork.view;

import android.content.Context;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.service.FetcherService;
import ru.yanus171.feedexfork.service.LongOper;
import ru.yanus171.feedexfork.utils.ArticleTextExtractor;
import ru.yanus171.feedexfork.utils.Dog;
import ru.yanus171.feedexfork.utils.FileUtils;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * Управление отображением полного текста статьи в {@link WebEntryView}:
 * переключение «анонс ↔ полный текст», мобилизация через
 * {@link FetcherService#mobilizeEntry}, перезагрузка.
 *
 * <p>Поля {@code mIsFullTextShown} и {@code mIsEditingMode} остаются в
 * {@link WebEntryView} — их читают снаружи ({@code WebEntryContentLoader},
 * {@code EntryMenuBuilder}, {@code WebEntryView.update}).</p>
 */
class FullTextController {

    private final WebEntryView mView;

    private boolean mRetrieveFullText = false;
    private boolean mWasFullTextAutoReload = false;
    private int mRetrieveFullTextPos = -1;
    private long mAutoReloadEntryId = -1;

    FullTextController(WebEntryView view) {
        mView = view;
    }

    /**
     * Сброс флага автозагрузки полного текста. Вызывается при показе новой
     * статьи, чтобы автозагрузка сработала для каждой открываемой записи
     * (а не только для первой).
     */
    void resetAutoReload() {
        mWasFullTextAutoReload = false;
    }

    /**
     * Читает флаг «загружать полный текст» из текущего курсора.
     * Возвращает значение; сохраняет позицию колонки в контроллере.
     */
    boolean readRetrieveFullText(Cursor cursor) {
        if (mRetrieveFullTextPos == -1)
            mRetrieveFullTextPos = cursor.getColumnIndex(FeedData.FeedColumns.RETRIEVE_FULLTEXT);
        mRetrieveFullText = cursor.getInt(mRetrieveFullTextPos) == 1;
        return mRetrieveFullText;
    }

    boolean isRetrieveFullText() {
        return mRetrieveFullText;
    }

    void generateArticleContent() {
        mView.EntryGenerateArticleContentSuper();
        if ( mView.mContentWasLoaded )
            return;
        mView.setHtml(mView.mEntryFragment.mBaseUri, mView.mEntryFragment.mFilters);
        Dog.v(String.format("generateArticleContent view.mScrollY  (entry %s) view.mScrollPartY = %f",
                mView.mEntryId, mView.mScrollPartY));
        if ( !mWasFullTextAutoReload && !mView.mLoadTitleOnly && mRetrieveFullText && !mView.mIsFullTextShown
             && mView.mEntryFragment.isCurrentPage( mView.mPosition ) ) {
            mWasFullTextAutoReload = true;
            mAutoReloadEntryId = mView.mEntryId;
            mView.loadingDataFinished(); // перезапускает загрузчик и перерисовывает анонс сразу
            onClickFullText();
        }
    }

    void onMobilizationFinished() {
        if (mAutoReloadEntryId != mView.mEntryId || !mView.mIsFullTextShown)
            return; // запись сменилась или страница закрыта до завершения загрузки — без автообновления
        mView.mEntryFragment.restartCurrentEntryLoader();
    }
    void onClickOriginalText() {
        mView.mEntryFragment.getActivity().runOnUiThread(() -> {
            mView.mIsFullTextShown = false;
            mView.update(true);
        });
    }

    void onClickFullText() {
        UiUtils.RunOnGuiThread( () -> {
            mView.mIsFullTextShown = true;
            final boolean alreadyMobilized = FileUtils.INSTANCE.isMobilized(mView.mEntryLink, mView.mCursor);

            if (alreadyMobilized) {
                mView.mEntryFragment.getActivity().runOnUiThread(() -> mView.update(true));
            } else
                LoadFullText(ArticleTextExtractor.MobilizeType.Yes, false, false);
        } );
    }

    void LoadFullText(final ArticleTextExtractor.MobilizeType mobilize, final boolean isForceReload, final boolean withScripts) {
        ConnectivityManager connectivityManager = (ConnectivityManager) mView.getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        final NetworkInfo networkInfo = connectivityManager.getActiveNetworkInfo();

        if (networkInfo != null && networkInfo.getState() == NetworkInfo.State.CONNECTED) {
            new Thread() {
                @Override
                public void run() {
                    new LongOper(R.string.loadFullText, () -> {
                        FetcherService.mobilizeEntry(mView.mEntryId,
                                                     mView.mEntryFragment.mFilters,
                                                     mobilize,
                                                     FetcherService.AutoDownloadEntryImages.Yes,
                                                     false,
                                                     true,
                                                     isForceReload,
                                                     withScripts);
                        mView.onMobilizationFinished();
                        UiUtils.RunOnGuiThread(() -> mView.update( true ) );
                    });
                }
            }.start();
        } else
            UiUtils.RunOnGuiThread(() -> UiUtils.showMessage(mView.mEntryFragment.getActivity(), R.string.network_error));
    }

    void onReloadFullText() {
        UiUtils.RunOnGuiThread(this::ReloadFullText);
    }

    void ReloadFullText() {
        int status = FetcherService.Status().Start("Reload fulltext", true);
        mView.mIsEditingMode = false;
        mView.update( false );
        try {
            LoadFullText(ArticleTextExtractor.MobilizeType.Yes, true, false);
        } finally {
            FetcherService.Status().End(status);
        }
    }
}
