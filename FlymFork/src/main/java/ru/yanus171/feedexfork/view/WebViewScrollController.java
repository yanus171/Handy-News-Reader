package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.activity.BaseActivity.PAGE_SCROLL_DURATION_MSEC;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.SCROLL_ANCHOR_IDX;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.SCROLL_ANCHOR_OFFSET;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.SCROLL_POS;
import static ru.yanus171.feedexfork.service.FetcherService.Status;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.view.animation.AccelerateDecelerateInterpolator;

import ru.yanus171.feedexfork.MainApplication;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.utils.Dog;
import ru.yanus171.feedexfork.utils.PrefUtils;

import android.animation.ObjectAnimator;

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

    /** Сохранить позицию: доля + якорь (data-idx, offset) + ориентация. */
    void saveAnchor() {
        if ( !mWebView.mEntryView.mContentWasLoaded )
            return;
        mWebView.mEntryView.mScrollPartY = getViewScrollPartY();
        mWebView.mEntryView.Log( "SaveScrollPos mScrollPartY = " + mWebView.mEntryView.mScrollPartY );
        final ContentValues values = new ContentValues();
        values.put(SCROLL_POS, mWebView.mEntryView.mScrollPartY);
        mWebView.evaluateJavascript(
            "(function(){" +
            " var y = window.scrollY || document.documentElement.scrollTop;" +
            " var blocks = document.querySelectorAll('[data-idx]');" +
            " var best = null, bestTop = 0;" +
            " for (var i = 0; i < blocks.length; i++) {" +
            "   var top = blocks[i].getBoundingClientRect().top + y;" +
            "   if (top <= y + 1) { best = blocks[i]; bestTop = top; } else break;" +
            " }" +
            " if (!best) return '{}';" +
            " return JSON.stringify({idx: parseInt(best.getAttribute('data-idx')), offset: Math.max(0, Math.round(y - bestTop))});" +
            "})()",
            value -> {
                try {
                    if (value == null || value.equals("null") || value.equals("{}"))
                        return;
                    String s = value;
                    if (s.startsWith("\"") && s.endsWith("\""))
                        s = s.substring(1, s.length() - 1).replace("\\\"", "\"");
                    org.json.JSONObject obj = new org.json.JSONObject(s);
                    if (obj.has("idx"))
                        values.put(SCROLL_ANCHOR_IDX, obj.getInt("idx"));
                    if (obj.has("offset"))
                        values.put(SCROLL_ANCHOR_OFFSET, obj.getInt("offset"));
                } catch (Exception e) {
                    Dog.e("SaveScrollPos anchor parse", e);
                }
                try {
                    ContentResolver cr = MainApplication.getContext().getContentResolver();
                    cr.update(FeedData.EntryColumns.CONTENT_URI(mWebView.mEntryView.mEntryId), values, null, null);
                } catch (Exception e) {
                    Dog.e("SaveScrollPos anchor update", e);
                }
            });
    }

    /** Восстановить позицию по якорю (data-idx + offset). */
    void restoreAnchor(int idx, int offset) {
        if ( idx < 0 )
            return;
        mWebView.mEntryView.Log( "RestoreScrollAnchor idx=" + idx + " offset=" + offset );
        mWebView.evaluateJavascript(
            "(function(){" +
            " var el = document.querySelector('[data-idx=\"" + idx + "\"]');" +
            " if (!el) return;" +
            " var y = window.scrollY || document.documentElement.scrollTop;" +
            " var top = el.getBoundingClientRect().top + y;" +
            " window.scrollTo(0, Math.max(0, Math.round(top + " + offset + ")));" +
            "})()",
            null);
    }

    /** Абсолютный scrollY из сохранённой доли. */
    int getScrollY() {
        double contentHeight = GetContentHeight();
        mWebView.mEntryView.Log( "GetScrollY mScrollPartY=" + mWebView.mEntryView.mScrollPartY + " contentHeight=" + contentHeight
            + " scale=" + mWebView.getScale() + " rawContentHeight=" + mWebView.getContentHeight() );
        return contentHeight * mWebView.mEntryView.mScrollPartY != 0 ? (int) (contentHeight * mWebView.mEntryView.mScrollPartY) : 0;
    }

    /** Доля прокрутки 0..1. */
    double getViewScrollPartY() {
        return mWebView.getContentHeight() != 0 ? mWebView.getScrollY() / GetContentHeight() : 0;
    }
}
