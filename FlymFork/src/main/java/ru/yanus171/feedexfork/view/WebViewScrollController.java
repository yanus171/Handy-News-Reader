package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.activity.BaseActivity.PAGE_SCROLL_DURATION_MSEC;
import static ru.yanus171.feedexfork.service.FetcherService.Status;

import ru.yanus171.feedexfork.utils.PrefUtils;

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

    /** Высота одной строки контента в px (измеряется раз через JS после загрузки). 0 = ещё не измерено. */
    private int mLineHeightPx;

    WebViewScrollController(WebViewExtended webView) {
        mWebView = webView;
    }

    /** Восстановить сохранённую позицию скролла {@code mScrollPartY}. */
    void ScrollToY() {
        int targetY = mWebView.mEntryView.GetScrollY();
        mWebView.mEntryView.Log( "ScrollToY targetY=" + targetY
            + " currentY=" + mWebView.getScrollY()
            + " contentHeight=" + GetContentHeight()
            + " scale=" + mWebView.getScale()
            + " webViewHeight=" + mWebView.getHeight() );
        if ( targetY > 0 ) {
            mWebView.scrollTo( 0, targetY );
            mWebView.post( () -> {
                int actualY = mWebView.getScrollY();
                double contentHeight = GetContentHeight();
                if ( contentHeight > 0 ) {
                    mWebView.mEntryView.mScrollPartY = actualY / contentHeight;
                    mWebView.mEntryView.Log( "ScrollToY post actualY=" + actualY
                        + " mScrollPartY=" + mWebView.mEntryView.mScrollPartY );
                }
            } );
        }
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

    /**
     * Измерить высоту одной строки контента (в px) через JS.
     * Используется первой строкой контента (если элемент {@code p} отсутствует —
     * берётся любая строка {@code div}/{@code section}, иначе — 0).
     * Результат кэшируется в {@link #mLineHeightPx}; повторные вызовы без пересчёта.
     */
    void MeasureLineHeight() {
        if ( mLineHeightPx != 0 )
            return;
        if ( mWebView.mEntryView.mEntryFragment == null )
            return;
        if ( mWebView.getContentHeight() == 0 )
            return;
        final int target = mWebView.getHeight() - mWebView.mEntryView.mEntryFragment.mStatusText.GetHeight();
        if ( target <= 0 )
            return;
        mWebView.evaluateJavascript(
            "(function(){" +
            "var el=document.querySelector('p,div,section,article,li')||document.body;" +
            "if(!el)return 0;" +
            "var s=getComputedStyle(el).fontSize;" +
            "var fs=parseFloat(s)||0;" +
            "var lh=getComputedStyle(el).lineHeight;" +
            "var line=parseFloat(lh)||(fs*1.2);" +
            "return line;" +
            "})()",
            value -> {
                if ( value == null )
                    return;
                try {
                    double line = Double.parseDouble( value );
                    if ( line > 0 )
                        mLineHeightPx = (int) ( line * mWebView.getScale() );
                } catch (NumberFormatException ignored) {
                }
            } );
    }

    /**
     * Прокрутить «на одну страницу» {@code direction}=±1.
     * Если включена настройка «оставлять одну строку предыдущей страницы»
     * ({@link PrefUtils#isPageScrollOneLineOverlap()}), шаг = страница минус
     * высота одной строки (измеряется по DOM). Иначе — классический шаг 90%.
     */
    void ScrollOneScreen(int direction) {
        MeasureLineHeight();
        final int pageHeight = getPageHeight();
        final int step;
        if ( PrefUtils.isPageScrollOneLineOverlap() ) {
            final int overlap = mLineHeightPx > 0 ? mLineHeightPx : (int) ( pageHeight * 0.1F );
            step = pageHeight - overlap;
        } else
            step = pageHeight;
        ScrollSmoothTo( mWebView.getScrollY() + direction * step );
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
