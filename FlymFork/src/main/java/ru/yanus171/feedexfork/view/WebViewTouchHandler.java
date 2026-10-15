package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.utils.PrefUtils.isArticleTapEnabledTemp;
import static ru.yanus171.feedexfork.view.EntryView.TAP_TIMEOUT;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Обработка касаний {@link WebViewExtended}: распознавание тапа по статье
 * (в отличие от скролла/свайпа) и отложенная отправка сообщений в
 * {@code mHandler} хоста — {@code CLICK_ON_WEBVIEW} и
 * {@code TOGGLE_TAP_ZONE_VISIBIILTY}.
 *
 * <p>Состояние {@code mPressedTime}, {@code mMovedTime} и
 * {@code mLastTimeScrolled} хранится в {@link WebViewExtended} —
 * контроллер их читает/пишет через ссылку на хост.</p>
 */
class WebViewTouchHandler {

    private final WebViewExtended mWebView;

    private float mPressedX;
    private float mPressedY;

    WebViewTouchHandler(WebViewExtended webView) {
        mWebView = webView;
    }

    void setup() {
        mWebView.setOnTouchListener(new InnerTouchListener());
    }

    private class InnerTouchListener implements View.OnTouchListener {

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            if ( mWebView.mEntryView.mEntryFragment == null )
                return false;
            mWebView.mEntryView.mEntryFragment.mAnchor = "";
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                mPressedX = event.getX();
                mPressedY = event.getY();
                mWebView.mPressedTime = System.currentTimeMillis();
            } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                if (Math.abs(event.getX() - mPressedX) > WebViewExtended.TOUCH_PRESS_POS_DELTA ||
                        Math.abs(event.getY() - mPressedY) > WebViewExtended.TOUCH_PRESS_POS_DELTA) {
                    mWebView.mPressedTime = 0;
                    mWebView.mMovedTime = System.currentTimeMillis();
                }
            } else if (event.getAction() == MotionEvent.ACTION_UP) {
                if ( System.currentTimeMillis() - mWebView.mPressedTime < TAP_TIMEOUT &&
                        Math.abs(event.getX() - mPressedX) < WebViewExtended.TOUCH_PRESS_POS_DELTA &&
                        Math.abs(event.getY() - mPressedY) < WebViewExtended.TOUCH_PRESS_POS_DELTA &&
                        System.currentTimeMillis() - mWebView.mLastTimeScrolled > 500 &&
                        isArticleTapEnabledTemp() &&
                        !mWebView.mEntryView.mEntryFragment.getEntryActivity().mHasSelection) {
                    mWebView.postClickOnWebViewDelayed(0);
                    mWebView.postToggleTapZoneDelayed(150);
                }
            }
            return false;
        }
    }
}
