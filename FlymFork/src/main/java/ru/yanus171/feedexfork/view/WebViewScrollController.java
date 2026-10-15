package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.activity.BaseActivity.PAGE_SCROLL_DURATION_MSEC;
import static ru.yanus171.feedexfork.service.FetcherService.Status;

import android.animation.ObjectAnimator;
import android.view.animation.AccelerateDecelerateInterpolator;

/**
 * Скролл-логика {@link WebViewExtended}: программный скролл, измерение
 * высоты контента, постраничная навигация и реакция на изменения скролла.
 *
 * <p>Состояние {@code mScrollChangeListener} и {@code mLastTimeScrolled}
 * хранится в {@link WebViewExtended} — контроллер их читает/пишет через
 * ссылку на хост.</p>
 */
class WebViewScrollController {

    private final WebViewExtended mWebView;

    WebViewScrollController(WebViewExtended webView) {
        mWebView = webView;
    }

    /** Восстановить сохранённую позицию скролла {@code mScrollPartY}. */
    void ScrollToY() {
        mWebView.mEntryView.Log( "ScrollToY" );
        if ( mWebView.mEntryView.GetScrollY() > 0 )
            mWebView.scrollTo( 0, mWebView.mEntryView.GetScrollY() );
    }

    /** Плавный скролл к абсолютной позиции {@code y} пикселей. */
    void ScrollSmoothTo(int y) {
        ObjectAnimator anim = ObjectAnimator.ofInt(mWebView, "scrollY", mWebView.getScrollY(), y);
        anim.setDuration(PAGE_SCROLL_DURATION_MSEC);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.start();
    }

    /** Полная высота контента с учётом масштаба. */
    double GetContentHeight() {
        return mWebView.getContentHeight() * mWebView.getScale();
    }

    /** Высота одной страницы без статусной строки. */
    int getPageHeight() {
        return mWebView.getHeight() - mWebView.mEntryView.mEntryFragment.mStatusText.GetHeight();
    }

    /** Число страниц при текущем масштабе. */
    int getPageCount() {
        return (int) (GetContentHeight() / getPageHeight());
    }

    /** Вызывается из {@link WebViewExtended#onScrollChanged}. */
    void onScrollChanged() {
        Status().HideByScroll();
        if ( mWebView.mEntryView.mEntryFragment != null )
            mWebView.mEntryView.mEntryFragment.UpdateHeader();
        mWebView.mLastTimeScrolled = System.currentTimeMillis();
        if ( mWebView.mScrollChangeListener != null )
            mWebView.mScrollChangeListener.run();
    }
}
