package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.view.AppSelectPreference.GetShowInBrowserIntent;
import static ru.yanus171.feedexfork.view.WebEntryActions.OpenImage;
import static ru.yanus171.feedexfork.view.WebEntryActions.ShowLinkMenu;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.jsoup.Jsoup;

import java.net.URLDecoder;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.utils.DebugApp;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * WebViewClient для {@link WebViewExtended}: перехват ссылок, отслеживание
 * загрузки страницы и отложенный скролл после рендеринга контента.
 */
class WebViewClientController {

    private static final long MOVE_TIMEOUT = 800;
    private static final long RESCHEDULE_DELAY_MS = 550;
    private static final long SCHEDULE_WINDOW_MS = 1000;

    private final WebViewExtended mWebView;

    private boolean mIsPageFinished = false;
    private boolean mIsScrollScheduled = false;

    WebViewClientController(WebViewExtended webView) {
        mWebView = webView;
    }

    void setup() {
        mWebView.setWebViewClient(new InnerClient());
    }

    private class InnerClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return super.shouldOverrideUrlLoading(view, request);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, final String url) {
            mWebView.doNotShowMenu(true);
            if ( System.currentTimeMillis() - mWebView.mMovedTime < MOVE_TIMEOUT  )
                return true;

            final Context context = view.getContext();
            try {
                String anchor = "";
                if ( url.contains("#") ) {
                    anchor = url.substring(url.indexOf('#') + 1);
                    anchor = URLDecoder.decode(anchor);
                }

                if (url.startsWith(Constants.FILE_SCHEME))
                    OpenImage(url, context);
                else if (!anchor.isEmpty() && url.replace( "#" + anchor, "" ).equals( mWebView.mEntryView.mEntryLink ) || !url.contains( "http" ) ) {
                    if ( anchor.isEmpty() )
                        mWebView.ScrollSmoothTo( 0 );
                    else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                        mWebView.mEntryView.moveToAnchor(view, anchor);
                        mWebView.mEntryView.AddNavigationHistoryStep();
                    }
                } else if (url.contains(WebViewExtended.NO_MENU)) {
                    context.startActivity(GetShowInBrowserIntent(url.replace(WebViewExtended.NO_MENU, "")));
                } else {
                    final String urlWithoutRegexSymbols =
                            url.replace( "/", "." ).
                                    replace( ":", "." ).
                                    replace( "?", "." ).
                                    replace( "+", "." ).
                                    replace( "&", "&amp;" ).
                                    replace( "*", "." ).
                                    replace( ",", "." );
                    String title = "";
                    try {
                        final Pattern REGEX = Pattern.compile("<a[^>]+?href=.url.+?>(.+?)</a>".replace("url", urlWithoutRegexSymbols), Pattern.CASE_INSENSITIVE);
                        Matcher matcher = REGEX.matcher(mWebView.mEntryView.mData);
                        title = matcher.find() ? Jsoup.parse(matcher.group(1)).text() : url;
                        title = url.equals(title) ? "" : title;
                    } catch ( PatternSyntaxException e ){
                        DebugApp.AddErrorToLog( null, e );
                    }
                    ShowLinkMenu(url, title, context);
                }
            } catch ( ActivityNotFoundException e ) {
                UiUtils.toast( R.string.cant_open_link);
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            mWebView.mEntryView.Log( "onPageStarted" );
            Status().ChangeProgress( "started..." );
            mIsPageFinished = false;
            mWebView.mEntryView.mContentWasLoaded = false;
            mWebView.mEntryView.StatusStartPageLoading();
            super.onPageStarted( view, url, favicon );
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished( view, url );
            mWebView.mEntryView.Log( "onPageFinished" );
            mIsPageFinished = true;
            if ( url.equals( "about:blank" ) ) {
                Status().ChangeProgress("finished.");
                mWebView.mEntryView.DisableTapActionsIfVideo();
                if ( !mIsScrollScheduled ) {
                    if (mWebView.mEntryView.mContentWasLoaded)
                        mWebView.mEntryView.DownLoadImages();
                    ScheduleScrollTo(view, new Date().getTime());
                }
            } else
                mWebView.doNotShowMenu(false);
            if ( !mWebView.mEntryView.mEntryFragment.isCurrentPage( mWebView.mEntryView.mPosition ) )
                mWebView.mEntryView.EndStatus();
        }

        private void ScheduleScrollTo(final WebView view, long startTime) {
            double newContentHeight = mWebView.GetContentHeight();
            final String searchText = mWebView.mEntryView.mEntryFragment.getActivity() != null
                    ? mWebView.mEntryView.mEntryFragment.getActivity().getIntent().getStringExtra( "SCROLL_TEXT" )
                    : null;
            final boolean isSearch = searchText != null && !searchText.isEmpty();
            mWebView.mEntryView.Log( "ScheduleScrollTo newContentHeight=" + newContentHeight
                + " mLastContentHeight=" + mWebView.mLastContentHeight
                + " mIsPageFinished=" + mIsPageFinished
                + " mIsScrollScheduled=" + mIsScrollScheduled
                + " mScrollPartY=" + mWebView.mEntryView.mScrollPartY
                + " elapsed=" + (new Date().getTime() - startTime) );
            if ( mIsPageFinished && !mIsScrollScheduled && newContentHeight > 0 && newContentHeight == mWebView.mLastContentHeight) {
                if (!mWebView.mEntryView.mLoadTitleOnly) {
                    mWebView.mEntryView.mContentWasLoaded = true;
                    mWebView.mEntryView.DownLoadImages();
                    mWebView.mEntryView.EndStatus();
                }
                if ( isSearch ) {
                    UiUtils.RunOnGuiThread(() -> {
                        if (Build.VERSION.SDK_INT >= 16)
                            mWebView.findAllAsync(searchText);
                        else
                            mWebView.findAll(searchText);
                    } );
                    UiUtils.RunOnGuiThread(mWebView::clearMatches, 5000 );
                } else
                    UiUtils.RunOnGuiThread(() ->
                    {
                        mWebView.mEntryView.mEntryFragment.UpdateHeader();
                        if ( !mWebView.mEntryView.mEntryFragment.mAnchor.isEmpty() )
                            mWebView.mEntryView.moveToAnchor( mWebView, mWebView.mEntryView.mEntryFragment.mAnchor );
                        else if ( mWebView.mEntryView.mScrollAnchorIdx >= 0 )
                            mWebView.mEntryView.RestoreScrollAnchor(
                                mWebView.mEntryView.mScrollAnchorIdx,
                                mWebView.mEntryView.mScrollAnchorOffset);
                        else
                            mWebView.ScrollToY();
                    });
                if ( new Date().getTime() - startTime < SCHEDULE_WINDOW_MS )
                    PostDelayed( view, startTime );
            } else
                PostDelayed( view, startTime );
            mWebView.mLastContentHeight = newContentHeight;
            mWebView.mEntryView.Log( "ScheduleScrollTo updated mLastContentHeight=" + mWebView.mLastContentHeight );
        }

        void PostDelayed( final WebView view, long startTime ) {
            mWebView.mEntryView.StatusStartPageLoading();
            if ( !mIsScrollScheduled ) {
                mIsScrollScheduled = true;
                view.postDelayed(() -> {
                    mIsScrollScheduled = false;
                    ScheduleScrollTo(view, startTime);
                }, RESCHEDULE_DELAY_MS);
            }
        }
    }
}
