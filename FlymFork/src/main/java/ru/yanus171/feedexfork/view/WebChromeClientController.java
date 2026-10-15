package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.service.FetcherService.Status;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.FrameLayout;

import ru.yanus171.feedexfork.MainApplication;

/**
 * WebChromeClient для {@link WebViewExtended}: полноэкранное видео
 * и статус прогресса загрузки.
 */
class WebChromeClientController {

    private final WebViewExtended mWebView;

    WebChromeClientController(WebViewExtended webView) {
        mWebView = webView;
    }

    void setup() {
        mWebView.setWebChromeClient(new InnerChromeClient());
    }

    private class InnerChromeClient extends WebChromeClient {
        private View mCustomView;
        private CustomViewCallback mCustomViewCallback;

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            // if a view already exists then immediately terminate the new one
            if (mCustomView != null) {
                callback.onCustomViewHidden();
                return;
            }

            FrameLayout videoLayout = mWebView.getEntryViewManager().getVideoLayout();
            if (videoLayout != null) {
                mCustomView = view;

                mWebView.setVisibility(View.GONE);
                videoLayout.setVisibility(View.VISIBLE);
                videoLayout.addView(view);
                mCustomViewCallback = callback;

                mWebView.getEntryViewManager().onStartVideoFullScreen();
            }
        }

        @Override
        public void onHideCustomView() {
            super.onHideCustomView();

            if (mCustomView == null) {
                return;
            }

            FrameLayout videoLayout = mWebView.getEntryViewManager().getVideoLayout();
            if (videoLayout != null) {
                mWebView.setVisibility(View.VISIBLE);
                videoLayout.setVisibility(View.GONE);

                // HideByScroll the custom view.
                mCustomView.setVisibility(View.GONE);

                // Remove the custom view from its container.
                videoLayout.removeView(mCustomView);
                mCustomViewCallback.onCustomViewHidden();

                mCustomView = null;

                mWebView.getEntryViewManager().onEndVideoFullScreen();
            }
        }

        @Override
        public Bitmap getDefaultVideoPoster() {
            Bitmap result = super.getDefaultVideoPoster();
            if (result == null)
                result = BitmapFactory.decodeResource(MainApplication.getContext().getResources(), android.R.drawable.presence_video_online);
            return result;
        }

        @SuppressLint("DefaultLocale")
        @Override
        public void onProgressChanged(WebView view, int progress) {
            if ( mWebView.mEntryView.mContentWasLoaded )
                return;
            Status().ChangeProgress( String.format( "%d %% ...", progress ) );
        }
    }
}
