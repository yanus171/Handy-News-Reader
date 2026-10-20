package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.Constants.MILLS_IN_SECOND;
import static ru.yanus171.feedexfork.fragment.EntryFragment.STATE_RELOAD_IMG_WITH_A_LINK;
import static ru.yanus171.feedexfork.fragment.EntryFragment.STATE_RELOAD_WITH_DEBUG;
import static ru.yanus171.feedexfork.fragment.EntryMenu.setVisible;
import static ru.yanus171.feedexfork.fragment.EntryMenu.setItemChecked;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.SCROLL_ANCHOR_IDX;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.SCROLL_ANCHOR_OFFSET;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.SCROLL_POS;
import static ru.yanus171.feedexfork.provider.FeedData.EntryColumns.IS_LANDSCAPE;
import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.service.LongOper.cancelRefresh;
import static ru.yanus171.feedexfork.service.LongOper.resetCancelRefresh;
import static ru.yanus171.feedexfork.utils.PrefUtils.CATEGORY_EXTRACT_RULES;
import static ru.yanus171.feedexfork.utils.PrefUtils.CONTENT_TEXT_ROOT_EXTRACT_RULES;
import static ru.yanus171.feedexfork.utils.PrefUtils.DATE_EXTRACT_RULES;
import static ru.yanus171.feedexfork.utils.PrefUtils.PREF_ARTICLE_TAP_ENABLED_TEMP;
import static ru.yanus171.feedexfork.utils.PrefUtils.getBoolean;
import static ru.yanus171.feedexfork.utils.PrefUtils.isArticleTapEnabledTemp;
import static ru.yanus171.feedexfork.view.AppSelectPreference.GetShowInBrowserIntent;
import static ru.yanus171.feedexfork.view.WebViewExtended.BASE_URL;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.text.Html;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Observable;
import java.util.Observer;
import java.util.regex.Pattern;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.MainApplication;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.activity.MessageBox;
import ru.yanus171.feedexfork.adapter.DrawerAdapter;
import ru.yanus171.feedexfork.fragment.EntryFragment;
import ru.yanus171.feedexfork.fragment.EntryTextSearch;
import ru.yanus171.feedexfork.parser.FeedFilters;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.service.FetcherService;
import ru.yanus171.feedexfork.utils.ArticleTextExtractor;
import ru.yanus171.feedexfork.utils.DebugApp;
import ru.yanus171.feedexfork.utils.Dog;
import ru.yanus171.feedexfork.utils.EntryUrlVoc;
import ru.yanus171.feedexfork.utils.FileUtils;
import ru.yanus171.feedexfork.utils.HtmlUtils;
import ru.yanus171.feedexfork.utils.NetworkUtils;
import ru.yanus171.feedexfork.utils.PrefUtils;
import ru.yanus171.feedexfork.utils.Theme;
import ru.yanus171.feedexfork.utils.UiUtils;

public class WebEntryView extends EntryView implements WebViewExtended.EntryViewManager, Observer {
    public WebViewExtended mWebView = null;
    ArrayList<String> mImagesToDl = new ArrayList<>();
    String mData = "";
    public String mDataWithWebLinks = "";
    public boolean mHasScripts = false;
    public boolean mIsEditingMode = false;
    public boolean mIsFullTextShown = true;
    public long mLastSetHTMLTime = 0;
    boolean mIsWithTables;
    boolean mWasAutoUnStar = false;
    boolean mLoadTitleOnly = false;
    boolean mAreImagesDownloadStarted = false;
    int mLastContentHash = 0;

    private int mIsWithTablePos = -1;
    int mEnclosurePos;

    EntryTextSearch mSearch = null;
    HashSet<String> mNotLoadedUrlSet = new HashSet<>();

    private final WebEntryContentLoader mContentLoader;
    private final EntryMenuBuilder mMenuBuilder;
    private final ExtractRuleEditor mExtractEditor;
    private final FullTextController mFullText;
    private final EntryImageController mImages;
    private final EnclosureController mEnclosure;

    public WebEntryView(EntryFragment fragment, ViewGroup container, long entryId, int position) {
        super(fragment, entryId, position);
        mLoadTitleOnly = true;
        mWebView = new WebViewExtended(getContext(), this);
        container.addView(mWebView);
        mView = mWebView;
        mContentLoader = new WebEntryContentLoader(this, mWebView);
        mFullText = new FullTextController(this);
        mImages = new EntryImageController(this);
        mEnclosure = new EnclosureController(this);
        mWebView.setListener(this);
        mWebView.mScrollChangeListener = () -> {
            if ( mEntryFragment.mTapZones != null )
                mEntryFragment.mTapZones.Hide();
            if ( mEntryFragment.mControlPanel != null )
                mEntryFragment.mControlPanel.hide();

            if (!mFavorite)
                return;
            if (mFullText.isRetrieveFullText() && !mIsFullTextShown)
                return;
            if (!getBoolean("entry_auto_unstart_at_bottom", true))
                return;
            if (mWasAutoUnStar)
                return;
            if (!mContentWasLoaded)
                return;
            if (IsScrollAtBottom() && new Date().getTime() - mLastSetHTMLTime > MILLS_IN_SECOND * 5) {
                final Uri uri = getUri();
                mWasAutoUnStar = true;
                new Thread() {
                    @Override
                    public void run() {
                        ContentValues values = new ContentValues();
                        values.put(FeedData.EntryColumns.IS_WAS_AUTO_UNSTAR, 1);
                        ContentResolver cr = MainApplication.getContext().getContentResolver();
                        cr.update(uri, values, null, null);
                    }
                }.start();
                SetIsFavorite(false, true);
            }
        };
        mSearch = new EntryTextSearch( mWebView );
        mMenuBuilder = new EntryMenuBuilder(this);
        mExtractEditor = new ExtractRuleEditor(this);
        EntryUrlVoc.INSTANCE.getMObservable().addObserver( this );
    }

    @Override
    public void Destroy() {
        super.Destroy();
        EntryUrlVoc.INSTANCE.getMObservable().deleteObserver( this );
    }
    @Override
    protected int GetScrollY() {
        double contentHeight = mWebView.GetContentHeight();
        Log( "GetScrollY mScrollPartY=" + mScrollPartY + " contentHeight=" + contentHeight
            + " scale=" + mWebView.getScale() + " rawContentHeight=" + mWebView.getContentHeight() );
        return contentHeight * mScrollPartY != 0 ? (int) (contentHeight * mScrollPartY) : 0;
    }

    @Override
    protected void ScrollTo(int y, boolean smooth) {
        if (smooth)
            mWebView.ScrollSmoothTo(y);
        else
            mWebView.scrollTo(0, y);
        SaveScrollPos();
    }

    @Override
    public void longClickOnBottom() {
        AddNavigationHistoryStep();
        ScrollTo((int) mWebView.GetContentHeight() - mWebView.getHeight(), false);
        UiUtils.toastShort( R.string.list_was_scrolled_to_bottom );
    }

    @Override
    public void leftBottomBtnClick() {
        mEntryFragment.PreviousEntry();
    }
    @Override
    public void rightBottomBtnClick() {
        mEntryFragment.NextEntry();
    }

    @Override
    public void scrollOneScreen(int direction) {
        mWebView.ScrollOneScreen(direction);
    }

    @Override
    public double GetViewScrollPartY() {
        return mWebView.getContentHeight() != 0 ? mWebView.getScrollY() / mWebView.GetContentHeight() : 0;
    }

    @Override
    public void SaveScrollPos() {
        if ( !mContentWasLoaded )
            return;
        mScrollPartY = GetViewScrollPartY();
        Log( "SaveScrollPos mScrollPartY = " + mScrollPartY );
        final ContentValues values = new ContentValues();
        values.put(SCROLL_POS, mScrollPartY);
        final int isLandscape = MainApplication.getContext().getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 1 : 0;
        values.put(IS_LANDSCAPE, isLandscape);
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
                    cr.update(FeedData.EntryColumns.CONTENT_URI(mEntryId), values, null, null);
                } catch (Exception e) {
                    Dog.e("SaveScrollPos anchor update", e);
                }
            });
    }

    public void RestoreScrollAnchor(int idx, int offset) {
        if ( idx < 0 )
            return;
        Log( "RestoreScrollAnchor idx=" + idx + " offset=" + offset );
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

    @Override
    public ProgressInfo getProgressInfo() {
        ProgressInfo result = new ProgressInfo();
        result.max = getScreenCount();
        result.progress = getCurrentScreenNum();
        result.step = 1;
        return result;
    }

    private int getCurrentScreenNum() {
        return (int) ((getScreenCount() * (mWebView.getScrollY() + mWebView.getPageHeight() * 0.1) / getContentHeight()));
    }

    private int getContentHeight() {
        return (int) Math.floor(mWebView.getContentHeight() * mWebView.getScale()) - mWebView.getMeasuredHeight();
    }

    private int getScreenCount() {
        return Math.round(mWebView.getPageHeight() == 0 ? 1F : getContentHeight() / (float) mWebView.getPageHeight());
    }

    @SuppressLint("Range")
    public void setHtml(Uri articleListUri, FeedFilters filters ) {
        mContentLoader.setHtml(articleListUri, filters);
    }
        
    @Override
    public void onResume() {
        mWebView.onResume();
    }

    @Override
    public void onPause() {
        mWebView.onPause();
    }

    @Override
    public void onStart() {
        super.onStart();
        if ( !mContentWasLoaded )
            mContentLoader.LoadData( true );
    }

    public String GetData() {
        return mContentLoader.GetData();
    }

    public String GetDataWithLinks() {
        return mContentLoader.GetDataWithLinks();
    }

    public void UpdateImagesAndLinks(final boolean downloadImages) {
        mContentLoader.UpdateImagesAndLinks(downloadImages);
    }

    public void LoadData( boolean updateScrollPart ) {
        mContentLoader.LoadData(updateScrollPart);
    }

    public void DownLoadImages() {
        mContentLoader.DownLoadImages();
    }

    public boolean hasVideo() {
        return mContentLoader.hasVideo();
    }

    public void moveToAnchor(WebView view, String hash) {
        mContentLoader.moveToAnchor(view, hash);
    }


    @Override
    public boolean IsScrollAtBottom() {
        return mWebView.getScrollY() + mWebView.getMeasuredHeight() >= (int) Math.floor(mWebView.GetContentHeight()) - mWebView.getMeasuredHeight() * 0.4;
    }

    @Override
    public void generateArticleContent() {
        mFullText.generateArticleContent();
    }

    void EntryGenerateArticleContentSuper() {
        super.generateArticleContent();
    }

    @Override
    public void onClickOriginalText() {
        mFullText.onClickOriginalText();
    }

    @Override
    public void onClickFullText() {
        mFullText.onClickFullText();
    }

    public void LoadFullText(final ArticleTextExtractor.MobilizeType mobilize, final boolean isForceReload, final boolean withScripts) {
        mFullText.LoadFullText(mobilize, isForceReload, withScripts);
    }

    void onMobilizationFinished() {
        mFullText.onMobilizationFinished();
    }

    @Override
    public void onReloadFullText() {
        mFullText.onReloadFullText();
    }

    public void ReloadFullText() {
        mFullText.ReloadFullText();
    }

    @Override
    public void onClose() {
        mEntryFragment.close();
    }

    @Override
    public void openTagMenu(final String className, final String baseUrl, final String paramValue) {
        mExtractEditor.openTagMenu(className, baseUrl, paramValue);
    }

    @Override
    public void onClickEnclosure() {
        mEnclosure.onClickEnclosure();
    }


    @Override
    public void onStartVideoFullScreen() {
        //BaseActivity activity = (BaseActivity) getActivity();
        //activity.setNormalFullScreen(true);
    }

    @Override
    public void onEndVideoFullScreen() {
        //BaseActivity activity = (BaseActivity) getActivity();
        //activity.setNormalFullScreen(false);
    }

    @Override
    public FrameLayout getVideoLayout() {
        View layout = mWebView;
        return (layout == null ? null : (FrameLayout) layout.findViewById(R.id.videoLayout));
    }


    @Override
    public void downloadImage(final String url) {
        mImages.downloadImage(url);
    }

    @Override
    public void downloadNextImages() {
        mImages.downloadNextImages();
    }

    @Override
    public void downloadAllImages() {
        mImages.downloadAllImages();
    }

    public void DownloadAllImages() {
        mImages.DownloadAllImages();
    }

    @Override
    public void loadingDataFinished() {
        super.loadingDataFinished();
        if (mLoadTitleOnly && mEntryFragment.isCurrentPage( mPosition ) ) {
            mLoadTitleOnly = false;
            mEntryFragment.restartCurrentEntryLoader();
        }
        generateArticleContent();
    }
    @Override
    protected void readDataFromDB() {
        super.readDataFromDB();
        FetcherService.mMaxImageDownloadCount = PrefUtils.getImageDownloadCount();
        if ( mIsWithTablePos == -1 ) {
            mIsWithTablePos = mCursor.getColumnIndex(FeedData.EntryColumns.IS_WITH_TABLES);
            mEnclosurePos = mCursor.getColumnIndex(FeedData.EntryColumns.ENCLOSURE);
        }
        mFullText.readRetrieveFullText(mCursor);
        mIsWithTables = mCursor.getInt(mIsWithTablePos) == 1;
        mIsFullTextShown = FileUtils.INSTANCE.isMobilized(mEntryLink, mCursor);
    }

    @Override
    public void onOptionsItemSelected(android.view.MenuItem item) {
        super.onOptionsItemSelected(item);
        mMenuBuilder.onOptionsItemSelected(item);
    }

    @Override
    public void onPageSelected() {
        if ( mLoadTitleOnly )
            mEntryFragment.getLoaderManager().restartLoader(mPosition, null, mEntryFragment);
        else if ( mEntryFragment.mTapZones != null )
            DisableTapActionsIfVideo();
        mLoadTitleOnly = false;
        mFullText.resetAutoReload();
    }

    @Override
    public void onPrepareOptionsMenu (Menu menu) {
        super.onPrepareOptionsMenu( menu );
        mMenuBuilder.onPrepareOptionsMenu( menu );
    }

    @Override
    public void setupControlPanelButtonActions() {
        super.setupControlPanelButtonActions();
        setupButtonAction(R.id.btn_share, false, v -> shareEntry());
        setupButtonAction(R.id.btn_reload, false, v -> ReloadFullText());
        if ( CanGoBack() ) {
            setupButtonAction(R.id.btn_go_back, false, v -> GoBack());
            setupButtonLongClickAction( R.id.btn_go_back, v -> ClearHistoryAnchor() );
        }
    }

    @Override
    public void ScrollToPage(int page) {
        mScrollPartY = page / (double) mWebView.getPageCount();
        Log( "ScrollToPage mScrollPartY = " + mScrollPartY );
        mWebView.ScrollToY();
    }

    @Override
    public void update(boolean isGenerateArticleContent) {
        super.update(isGenerateArticleContent);
        mEntryFragment.mBtnEndEditing.setVisibility(mIsEditingMode ? View.VISIBLE : View.GONE);
    }
    public void onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);
        mMenuBuilder.onCreateOptionsMenu( menu );
    }

    @Override
    public void update(Observable observable, Object o) {
        if ( observable == EntryUrlVoc.INSTANCE.getMObservable() ) {
            String url = (String)o;
            if ( mNotLoadedUrlSet.contains( url ) )
                UpdateImagesAndLinks(false);
        }
    }

    public void DisableTapActionsIfVideo() {
        if (mLoadTitleOnly)
            return;
        final boolean enabled;
        synchronized (this) {
            enabled = mIsFullTextShown ||
                    !PrefUtils.getBoolean("disable_tap_actions_when_video", true) ||
                    !hasVideo();
        }

        if (enabled != isArticleTapEnabledTemp()) {
            PrefUtils.putBoolean(PREF_ARTICLE_TAP_ENABLED_TEMP, enabled);
            if ( mEntryFragment.mTapZones != null )
                mEntryFragment.mTapZones.Update();
            Toast.makeText(MainApplication.getContext(),
                    enabled ?
                            MainApplication.getContext().getString(R.string.tap_actions_were_enabled) :
                            MainApplication.getContext().getString(R.string.video_tag_found_in_article) + ". " + getContext().getString(R.string.tap_actions_were_disabled),
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void EndStatus() {
        synchronized (this) {
            if ( !mContentWasLoaded && !mLoadTitleOnly )
                return;
            super.EndStatus();
        }
    }

    @Override
    public void StatusStartPageLoading() {
        if ( !mLoadTitleOnly )
            super.StatusStartPageLoading();
    }
}
//