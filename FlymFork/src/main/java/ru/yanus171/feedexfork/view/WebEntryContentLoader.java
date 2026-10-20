package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.Constants.MILLS_IN_SECOND;
import static ru.yanus171.feedexfork.service.FetcherService.mMaxImageDownloadCount;
import static ru.yanus171.feedexfork.utils.HtmlUtils.PATTERN_IFRAME;
import static ru.yanus171.feedexfork.utils.HtmlUtils.PATTERN_VIDEO;
import static ru.yanus171.feedexfork.utils.Theme.GetBackgroundColor;
import static ru.yanus171.feedexfork.view.WebViewExtended.BASE_URL;
import static ru.yanus171.feedexfork.view.WebViewExtended.TEXT_HTML;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.webkit.WebSettings;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.parser.FeedFilters;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.service.FetcherService;
import ru.yanus171.feedexfork.utils.Dog;
import ru.yanus171.feedexfork.utils.HtmlUtils;
import ru.yanus171.feedexfork.utils.Theme;
import ru.yanus171.feedexfork.utils.Timer;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * Генерация и загрузка HTML-контента записи в WebView.
 * Работает через поля владельца {@link WebEntryView} (тот же пакет).
 */
public class WebEntryContentLoader {
    private final WebEntryView mView;
    private final WebViewExtended mWebView;

    public WebEntryContentLoader(WebEntryView view, WebViewExtended webView) {
        mView = view;
        mWebView = webView;
    }

    @SuppressLint("Range")
    public void setHtml(Uri articleListUri, FeedFilters filters ) {
        //super.setHtml( entryId, articleListUri, newCursor, filters, isFullTextShown, forceUpdate, activity );
        Timer timer = new Timer("EntryView.setHtml");
        mView.mLastSetHTMLTime = new Date().getTime();
        WebEntryContent content = new WebEntryContent( mView.mCursor, articleListUri, filters, mView.mLoadTitleOnly, mView.mIsFullTextShown );
        mView.mWasAutoUnStar = mView.mCursor.getInt(mView.mCursor.getColumnIndex(FeedData.EntryColumns.IS_WAS_AUTO_UNSTAR)) == 1;

        {
            final int contentHash = content.getContentHash();
            if ( mView.mLastContentHash != 0 && mView.mLastContentHash == contentHash ) {
                if ( !mView.mLoadTitleOnly ) {
                    mView.mContentWasLoaded = true;
                    mView.EndStatus();
                }
                return;
            }
            mView.mLastContentHash = contentHash;
        }
        mView.mAreImagesDownloadStarted = false;
        //getSettings().setBlockNetworkLoads(true);
        mWebView.getSettings().setUseWideViewPort(true);
        mWebView.getSettings().setSupportZoom(false);
        mWebView.getSettings().setLayoutAlgorithm(WebSettings.LayoutAlgorithm.SINGLE_COLUMN);
        mWebView.setBackgroundColor(Color.parseColor(GetBackgroundColor()));
        // Text zoom level from preferences
        //int fontSize = PrefUtils.getFontSize();
        //if (fontSize != 0) {
        mWebView.getSettings().setTextZoom(100);
        final HashSet<String> notLoadedUrlSet = (HashSet<String>) mView.mNotLoadedUrlSet.clone();
        new Thread() {
            @Override
            public void run() {
                final String dataWithLinks = content.generateHtml();
                final ArrayList<String> imagesToDl = new ArrayList<>();
                String data = HtmlUtils.replaceImageURLs(dataWithLinks, "", mView.mEntryId, mView.mEntryLink, false, imagesToDl, null, mMaxImageDownloadCount, notLoadedUrlSet);
                synchronized (mWebView) {
                    mView.mImagesToDl = imagesToDl;
                    mView.mData = data;
                    mView.mDataWithWebLinks = dataWithLinks;
                    mView.mHasScripts = dataWithLinks.contains("<script");
                    mView.mNotLoadedUrlSet = notLoadedUrlSet;
                }
                UiUtils.RunOnGuiThread(() -> LoadData( false ));
            }
        }.start();
        mView.mTitle = content.mTitle;
        timer.End();
    }

    @NotNull
    private ArrayList<String> GetImageListCopy() {
        final ArrayList<String> imagesToDl;
        synchronized (mWebView) {
            imagesToDl = (ArrayList<String>) mView.mImagesToDl.clone();
        }
        return imagesToDl;
    }

    public String GetData() {
        synchronized (mWebView) {
            return mView.mData;
        }
    }

    public String GetDataWithLinks() {
        synchronized (mWebView) {
            return mView.mDataWithWebLinks;
        }
    }

    public void UpdateImagesAndLinks(final boolean downloadImages) {
        if (!downloadImages)
            mView.StatusStartPageLoading();
        Dog.v(EntryView.TAG, "UpdateImages");
        mView.InvalidateContentCache();
        new Thread() {
            @Override
            public void run() {
                final String data = HtmlUtils.replaceImageURLs(mView.mDataWithWebLinks, mView.mEntryId, mView.mEntryLink, downloadImages, mView.mNotLoadedUrlSet);
                synchronized (mWebView) {
                    mView.mData = data;
                }
                UiUtils.RunOnGuiThread(() -> {
                    if (!downloadImages)
                        LoadData( true );
                });
            }
        }.start();
    }

    public void LoadData( boolean updateScrollPart ) {
        Dog.v(EntryView.TAG, "LoadDate");
        if ( updateScrollPart && mView.mContentWasLoaded && mView.GetViewScrollPartY() > 0) {
            mView.mScrollPartY = mView.GetViewScrollPartY();
            mView.Log( "LoadData mScrollPartY = " + mView.mScrollPartY );
        }
        String data;
        synchronized (mWebView) {
            data = mView.mData;
        }
        mWebView.mLastContentHeight = 0;

        data = injectBlockIndexes(data);
        data = injectAnchorClickCallback(data);

        mWebView.loadDataWithBaseURL(BASE_URL, data, TEXT_HTML, Constants.UTF8, null);
    }

    /** Assigns data-idx to every block so the reading position can be restored
     *  by text anchor instead of height fraction (fraction does not transfer
     *  across orientation changes). */
    @NonNull
    private static String injectBlockIndexes(String data) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
            "<(p|div|h[1-6]|li|blockquote|pre)(\\s[^>]*)?>",
            java.util.regex.Pattern.CASE_INSENSITIVE);
        java.util.regex.Matcher m = p.matcher(data);
        StringBuffer sb = new StringBuffer();
        int idx = 0;
        while (m.find()) {
            String tag = m.group(1);
            String attrs = m.group(2) == null ? "" : m.group(2);
            if (attrs.contains("data-idx="))
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(m.group()));
            else
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(
                    "<" + tag + attrs + " data-idx=\"" + (idx++) + "\">"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    @NonNull
    private static String injectAnchorClickCallback(String data) {
        // Inject JavaScript to detect anchor clicks
        String injectedScript =
                "<script>" +
                        "document.addEventListener('click', function(e) {" +
                        "  var target = e.target.closest('a[href^=\"#\"]');" +
                        "  if (target) {" +
                        "    var anchor = target.getAttribute('href').substring(1);" +
                        "    if (anchor) {" +
                        "      anchorNav.onAnchorClick(anchor);" +
                        "    }" +
                        "  }" +
                        "});" +
                        "</script>";

        // Insert script before </body> or at the end
        String modifiedData = data;
        int bodyEndIndex = modifiedData.lastIndexOf("</body>");
        if (bodyEndIndex != -1) {
            modifiedData = modifiedData.substring(0, bodyEndIndex) +
                    injectedScript +
                    modifiedData.substring(bodyEndIndex);
        } else {
            modifiedData = modifiedData + injectedScript;
        }
        return modifiedData;
    }

    public void DownLoadImages() {
        synchronized (mView) {
            if ( mView.mAreImagesDownloadStarted )
                return;
            mView.mAreImagesDownloadStarted = true;
        }
        final ArrayList<String> imagesToDl = GetImageListCopy();
        if (!imagesToDl.isEmpty())
            new Thread(() -> {
                FetcherService.downloadEntryImages("", mView.mEntryId, mView.mEntryLink, imagesToDl);
                ClearImageList();
            }).start();
    }

    private void ClearImageList() {
        synchronized (mWebView) {
            mView.mImagesToDl.clear();
        }
    }

    public boolean hasVideo() {
        return PATTERN_VIDEO.matcher(mView.mDataWithWebLinks).find() ||
                PATTERN_IFRAME.matcher(mView.mDataWithWebLinks).find();
    }

    public void moveToAnchor(WebView view, String hash) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            Dog.v(EntryView.TAG, "EntryView.moveToAnchor " + hash);
            view.evaluateJavascript("javascript:window.location.hash = '" + hash + "';", null);
        }
    }
}