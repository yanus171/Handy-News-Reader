package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.Constants.MILLS_IN_SECOND;
import static ru.yanus171.feedexfork.fragment.EntryFragment.STATE_RELOAD_IMG_WITH_A_LINK;
import static ru.yanus171.feedexfork.fragment.EntryFragment.STATE_RELOAD_WITH_DEBUG;
import static ru.yanus171.feedexfork.fragment.EntryMenu.setVisible;
import static ru.yanus171.feedexfork.fragment.EntryMenu.setItemChecked;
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
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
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
import ru.yanus171.feedexfork.service.LongOper;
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
    private boolean mRetrieveFullText = false;
    public long mLastSetHTMLTime = 0;
    private boolean mIsWithTables;
    boolean mWasAutoUnStar = false;
    boolean mLoadTitleOnly = false;
    private boolean mWasFullTextAutoReload = false;
    boolean mAreImagesDownloadStarted = false;
    int mLastContentHash = 0;

    private int mIsWithTablePos = -1, mEnclosurePos, mRetrieveFullTextPos;

    private EntryTextSearch mSearch = null;
    HashSet<String> mNotLoadedUrlSet = new HashSet<>();

    private final WebEntryContentLoader mContentLoader;

    public WebEntryView(EntryFragment fragment, ViewGroup container, long entryId, int position) {
        super(fragment, entryId, position);
        mLoadTitleOnly = true;
        mWebView = new WebViewExtended(getContext(), this);
        container.addView(mWebView);
        mView = mWebView;
        mContentLoader = new WebEntryContentLoader(this, mWebView);
        mWebView.setListener(this);
        mWebView.mScrollChangeListener = () -> {
            if ( mEntryFragment.mTapZones != null )
                mEntryFragment.mTapZones.Hide();
            if ( mEntryFragment.mControlPanel != null )
                mEntryFragment.mControlPanel.hide();

            if (!mFavorite)
                return;
            if (mRetrieveFullText && !mIsFullTextShown)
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
        EntryUrlVoc.INSTANCE.getMObservable().addObserver( this );
    }

    @Override
    public void Destroy() {
        super.Destroy();
        EntryUrlVoc.INSTANCE.getMObservable().deleteObserver( this );
    }
    @Override
    protected int GetScrollY() {
        return mWebView.GetContentHeight() * mScrollPartY != 0 ? (int) (mWebView.GetContentHeight() * mScrollPartY) : 0;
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
        ScrollTo((int) (mWebView.getScrollY() + direction * mWebView.getPageHeight() * getPageChangeMultiplier()), true);
    }

    @Override
    public double GetViewScrollPartY() {
        return mWebView.getContentHeight() != 0 ? mWebView.getScrollY() / mWebView.GetContentHeight() : 0;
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

    public void UpdateTags() {
        final int status = Status().Start(getContext().getString(R.string.last_update), true);
        WebEntryContent content = new WebEntryContent(ArticleTextExtractor.mLastLoadedAllDoc, NetworkUtils.getUrlDomain(mEntryLink), mEntryLink);
        final String data = content.generateHtml();
        synchronized (mWebView) {
            mData = data;
        }
        LoadData( true );
        Status().End(status);
    }

    @Override
    public boolean IsScrollAtBottom() {
        return mWebView.getScrollY() + mWebView.getMeasuredHeight() >= (int) Math.floor(mWebView.GetContentHeight()) - mWebView.getMeasuredHeight() * 0.4;
    }

    @Override
    public void generateArticleContent() {
        super.generateArticleContent();
        if ( mContentWasLoaded )
            return;
        setHtml(mEntryFragment.mBaseUri, mEntryFragment.mFilters);
        Dog.v(String.format("generateArticleContent view.mScrollY  (entry %s) view.mScrollPartY = %f", mEntryId, mScrollPartY));
        if ( !mWasFullTextAutoReload && !mLoadTitleOnly && mRetrieveFullText && !mIsFullTextShown
             && mEntryFragment.isCurrentPage( mPosition )
             && !FetcherService.hasMobilizationTask( mEntryId ) ) {
            mWasFullTextAutoReload = true;
            onClickFullText();
        }
    }

    @Override
    public void onClickOriginalText() {
        mEntryFragment.getActivity().runOnUiThread(() -> {
            mIsFullTextShown = false;
            update(true);
        });
    }

    @Override
    public void onClickFullText() {
        UiUtils.RunOnGuiThread( () -> {
            mIsFullTextShown = true;
            final boolean alreadyMobilized = FileUtils.INSTANCE.isMobilized(mEntryLink, mCursor);

            if (alreadyMobilized) {
                mEntryFragment.getActivity().runOnUiThread(() -> update(true));
            } else
                LoadFullText(ArticleTextExtractor.MobilizeType.Yes, false, false);
        } );
    }

    public void LoadFullText(final ArticleTextExtractor.MobilizeType mobilize, final boolean isForceReload, final boolean withScripts) {
        //final BaseActivity activity = (BaseActivity) getActivity();
        ConnectivityManager connectivityManager = (ConnectivityManager) getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        final NetworkInfo networkInfo = connectivityManager.getActiveNetworkInfo();

        // since we have acquired the networkInfo, we use it for basic checks
        if (networkInfo != null && networkInfo.getState() == NetworkInfo.State.CONNECTED) {
            new Thread() {
                @Override
                public void run() {
                    new LongOper(R.string.loadFullText, () -> {
                        FetcherService.mobilizeEntry(mEntryId,
                                                     mEntryFragment.mFilters,
                                                     mobilize,
                                                     FetcherService.AutoDownloadEntryImages.Yes,
                                                     false,
                                                     true,
                                                     isForceReload,
                                                     withScripts);
                        UiUtils.RunOnGuiThread(() -> update( true ) );
                    });
                }
            }.start();
        } else
            UiUtils.RunOnGuiThread(() -> UiUtils.showMessage(mEntryFragment.getActivity(), R.string.network_error));
    }

    @Override
    public void onReloadFullText() {
        UiUtils.RunOnGuiThread(this::ReloadFullText);
    }

    public void ReloadFullText() {
        int status = FetcherService.Status().Start("Reload fulltext", true);
        mIsEditingMode = false;
        update( false );
        try {
            LoadFullText(ArticleTextExtractor.MobilizeType.Yes, true, false);
        } finally {
            FetcherService.Status().End(status);
        }
    }

    @Override
    public void onClose() {
        mEntryFragment.close();
    }

    @Override
    public void onClickEnclosure() {
        mEntryFragment.getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                final String enclosure = mCursor.getString(mEnclosurePos);

                final int position1 = enclosure.indexOf(Constants.ENCLOSURE_SEPARATOR);
                final int position2 = enclosure.indexOf(Constants.ENCLOSURE_SEPARATOR, position1 + DrawerAdapter.FIRST_ENTRY_POS());

                final Uri uri = Uri.parse(enclosure.substring(0, position1));
                final String filename = uri.getLastPathSegment();

                new AlertDialog.Builder(getContext())
                        .setTitle(R.string.open_enclosure)
                        .setMessage(getContext().getString(R.string.file) + ": " + filename)
                        .setPositiveButton(R.string.open_link, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                showEnclosure(uri, enclosure, position1, position2);
                            }
                        }).setNegativeButton(R.string.download_and_save, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                try {
                                    DownloadManager.Request r = new DownloadManager.Request(uri);
                                    r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
                                    r.allowScanningByMediaScanner();
                                    r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                                    DownloadManager dm = (DownloadManager) MainApplication.getContext().getSystemService(Context.DOWNLOAD_SERVICE);
                                    dm.enqueue(r);
                                } catch (Exception e) {
                                    UiUtils.showMessage(mEntryFragment.getActivity(), R.string.error);
                                }
                            }
                        }).show();
            }
        });
    }

    private void showEnclosure(Uri uri, String enclosure, int position1, int position2) {
        try {
            mEntryFragment.getActivity().startActivityForResult(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, enclosure.substring(position1 + DrawerAdapter.FIRST_ENTRY_POS(), position2)), 0);
        } catch (Exception e) {
            try {
                mEntryFragment.getActivity().startActivityForResult(new Intent(Intent.ACTION_VIEW, uri), 0); // fallbackmode - let the browser handle this
            } catch (Throwable t) {
                UiUtils.showMessage(mEntryFragment.getActivity(), t.getMessage());
            }
        }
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
    public void openTagMenu(final String className, final String baseUrl, final String paramValue) {
        ScrollView scroll = new ScrollView(getContext());
        final LinearLayout parent = new LinearLayout(getContext());
        parent.setOrientation(LinearLayout.VERTICAL);
        parent.setGravity(Gravity.CENTER);
        UiUtils.AddText(parent, null, getContext().getString(R.string.open_tag_menu_hint)).setTextColor(Theme.GetTextColorReadInt());
        final RadioGroup groupUrl = new RadioGroup(getContext());
        //groupUrl.setGravity( Gravity.CENTER );
        parent.addView(groupUrl);
        int id = 0;
        String keyUrl = baseUrl.replaceAll("http.+?//", "").replaceAll("www.", "");
        if (!keyUrl.endsWith("/"))
            keyUrl = keyUrl + "/";//.substring( 0, keyUrl.length() - 1 );
        while (keyUrl.contains("/")) {
            keyUrl = keyUrl.substring(0, keyUrl.lastIndexOf("/"));
            id++;
            RadioButton btn = new RadioButton(getContext());
            btn.setText(keyUrl);
            btn.setTag(keyUrl);
            btn.setId(id);
            groupUrl.addView(btn);
            btn.setChecked(true);
        }

        scroll.addView(parent);
        scroll.setPadding(0, 0, 0, 20);

        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        builder.setView(scroll);
        builder.setTitle(getContext().getString(R.string.open_tag_menu_dialog_title) + className);

        final AlertDialog dialog = builder.show();
        AddActionButton(parent, R.string.setFullTextRoot, view -> {
            setFullTextRoot(GetSelectedUrlPart(groupUrl), className);
            dialog.dismiss();
        });
        AddActionButton(parent, paramValue.equals("hide") ? R.string.hide : R.string.show, view -> {
            if (paramValue.equals("hide"))
                removeClass(className);
            else if (paramValue.equals("show"))
                returnClass(className);
            dialog.dismiss();
        });
        AddActionButton(parent, R.string.set_category, view -> {
            setCategory(GetSelectedUrlPart(groupUrl), className);
            dialog.dismiss();
        });

        AddActionButton(parent, R.string.set_date, view -> {
            setDate(GetSelectedUrlPart(groupUrl), className);
            dialog.dismiss();
        });

        AddActionButton(parent, R.string.copyClassNameToClipboard, view -> {
            copyToClipboard(className);
            dialog.dismiss();
        });

        AddActionButton(parent, android.R.string.cancel, view -> dialog.dismiss());
    }

    private void AddActionButton(LinearLayout parent, int captionID, View.OnClickListener listener) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(20, 20, 20, 20);
        lp.gravity = Gravity.CENTER;
        TextView view = UiUtils.AddText(parent, lp, getContext().getString(captionID));
        view.setBackgroundResource(R.drawable.btn_background);
        view.setOnClickListener(listener);
    }

    private String GetSelectedUrlPart(RadioGroup groupUrl) {
        return (String) groupUrl.findViewById(groupUrl.getCheckedRadioButtonId()).getTag();
    }

    private void copyToClipboard(String text) {
        ((android.text.ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE)).setText(text);
        Toast.makeText(getContext(), getContext().getString(R.string.text_was_copied_to_clipboard) + ": " + text, Toast.LENGTH_LONG).show();
    }

    private void setFullTextRoot(String baseUrl, String className) {
        setClassObject(baseUrl, className, CONTENT_TEXT_ROOT_EXTRACT_RULES, getContext().getString(R.string.full_text_root_default));
    }

    private void setCategory(String baseUrl, String className) {
        setClassObject(baseUrl, className, CATEGORY_EXTRACT_RULES, "");
    }

    private void setDate(String baseUrl, String className) {
        setClassObject(baseUrl, className, DATE_EXTRACT_RULES, "");
    }

    private void setClassObject(String baseUrl, String className, String prefKey, String defaultPrefValue) {
        ArrayList<String> ruleList = HtmlUtils.Split(PrefUtils.getString(prefKey, defaultPrefValue),
                Pattern.compile("\\n|\\s"));
        int index = -1;
        for (int i = 0; i < ruleList.size(); i++) {
            final String line = ruleList.get(i);
            final String[] list1 = line.split(":");
            final String url = list1[0];
            if (url.equals(baseUrl)) {
                index = i;
                break;
            }
        }
        final String newRule = baseUrl + ":class=" + className;
        if (index != -1)
            ruleList.remove(index);
        ruleList.add(0, newRule);
        PrefUtils.putStringCommit(prefKey, TextUtils.join("\n", ruleList));
        ActionAfterRulesEditing();
    }

    public void removeClass(String className) {
        final String oldPref = PrefUtils.getString(PrefUtils.GLOBAL_CLASS_LIST_TO_REMOVE_FROM_ARTICLE_TEXT, "");
        if (!PrefUtils.GetRemoveClassList().contains(className)) {
            PrefUtils.putStringCommit(PrefUtils.GLOBAL_CLASS_LIST_TO_REMOVE_FROM_ARTICLE_TEXT, oldPref + "\n" + className);
        }
        ActionAfterRulesEditing();
    }

    private void ActionAfterRulesEditing() {
        UiUtils.RunOnGuiThread(() -> UpdateTags());
    }

    public void returnClass(String classNameList) {
        final ArrayList<String> list = PrefUtils.GetRemoveClassList();
        boolean needRefresh = false;
        for (String className : TextUtils.split(classNameList, " "))
            if (list.contains(className)) {
                needRefresh = true;
                list.remove(className);
            }
        if (needRefresh)
            PrefUtils.putStringCommit(PrefUtils.GLOBAL_CLASS_LIST_TO_REMOVE_FROM_ARTICLE_TEXT, TextUtils.join("\n", list));
        ActionAfterRulesEditing();
    }


    @Override
    public void downloadImage(final String url) {
        new Thread(() -> {
            resetCancelRefresh();
            int status = FetcherService.Status().Start(getContext().getString(R.string.downloadImage), true);
            try {
                NetworkUtils.downloadImage(mEntryId, mEntryLink, url, false, true);
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                FetcherService.Status().End(status);
            }

        }).start();
    }

    @Override
    public void downloadNextImages() {
        UiUtils.RunOnGuiThread(() -> {
            FetcherService.mMaxImageDownloadCount += PrefUtils.getImageDownloadCount();
            UpdateImagesAndLinks(true);
        });

    }

    @Override
    public void downloadAllImages() {
        UiUtils.RunOnGuiThread(this::DownloadAllImages);
    }

    public void DownloadAllImages() {
        FetcherService.mMaxImageDownloadCount = 0;
        UpdateImagesAndLinks(true);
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
            mRetrieveFullTextPos = mCursor.getColumnIndex(FeedData.FeedColumns.RETRIEVE_FULLTEXT);
        }
        mRetrieveFullText = mCursor.getInt(mRetrieveFullTextPos) == 1;
        mIsWithTables = mCursor.getInt(mIsWithTablePos) == 1;
        mIsFullTextShown = FileUtils.INSTANCE.isMobilized(mEntryLink, mCursor);
    }

    @Override
    public void onOptionsItemSelected(android.view.MenuItem item) {
        super.onOptionsItemSelected(item);
        switch (item.getItemId()) {
            case R.id.menu_load_all_images: {
                DownloadAllImages();
                break;
            }
            case R.id.menu_labels: {
                OpenLabelSetup();
                break;
            }
            case R.id.menu_open_link: {
                try {
                    getContext().startActivity(GetShowInBrowserIntent(mEntryLink));
                } catch ( ActivityNotFoundException e ) {
                    UiUtils.toast( R.string.cant_open_link );
                }
                break;
            }

            case R.id.menu_reload_full_text:
            case R.id.menu_reload_full_text_toolbar: {

                ReloadFullText();
                break;
            }
            case R.id.menu_reload_full_text_without_mobilizer: {
                int status = FetcherService.Status().Start("Reload fulltext", true);
                try {
                    LoadFullText(ArticleTextExtractor.MobilizeType.No, true, false);
                } finally {
                    FetcherService.Status().End(status);
                }
                break;
            }

            case R.id.menu_reload_with_tables_toggle: {
                int status = FetcherService.Status().Start("Reload with|out tables", true);
                try {
                    SetIsWithTables(!mIsWithTables);
                    item.setChecked(mIsWithTables);
                    LoadFullText(ArticleTextExtractor.MobilizeType.No, true, false);
                } finally {
                    FetcherService.Status().End(status);
                }
                break;
            }

            case R.id.menu_replace_img_with_a_link_toggle: {
                int status = FetcherService.Status().Start("Replace img with a link", true);
                try {
                    PrefUtils.toggleBoolean(STATE_RELOAD_IMG_WITH_A_LINK, false);
                    item.setChecked(PrefUtils.getBoolean(STATE_RELOAD_IMG_WITH_A_LINK, false));
                    mEntryFragment.getActivity().invalidateOptionsMenu();
                } finally {
                    FetcherService.Status().End(status);
                }
                break;
            }

            case R.id.menu_reload_full_text_with_debug_toggle: {
                int status = FetcherService.Status().Start("Reload with|out debug", true);
                try {
                    PrefUtils.toggleBoolean(STATE_RELOAD_WITH_DEBUG, false);
                    item.setChecked(PrefUtils.getBoolean(STATE_RELOAD_WITH_DEBUG, false));
                    mEntryFragment.getActivity().invalidateOptionsMenu();
                } finally {
                    FetcherService.Status().End(status);
                }
                break;
            }

            case R.id.menu_reload_full_text_with_tags: {
                int status = FetcherService.Status().Start("Reload fulltext", true);
                try {
                    mIsEditingMode = true;
                    LoadFullText(ArticleTextExtractor.MobilizeType.Tags, true, false);
                } finally {
                    FetcherService.Status().End(status);
                }
                update( true );
                break;
            }

            case R.id.menu_reload_full_text_with_scripts: {
                int status = FetcherService.Status().Start("Reload fulltext", true);
                try {
                    LoadFullText(ArticleTextExtractor.MobilizeType.Yes, true, true);
                } finally {
                    FetcherService.Status().End(status);
                }
                break;
            }

            case R.id.menu_edit_article_url: {
                final EditText editText = new EditText(getContext());
                editText.setText(mEntryLink);
                final AlertDialog d = new AlertDialog.Builder(getContext())
                        .setView(editText)
                        .setTitle(R.string.menu_edit_article_url)
                        .setIcon(R.drawable.ic_edit)
                        .setMessage(Html.fromHtml(getContext().getString(R.string.edit_article_url_title_message)))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok, (dialogInterface, i) -> {
                            final Uri uri = getUri();
                            if (!mEntryFragment.getEntryActivity().mIsNewTask)
                                PrefUtils.putString(PrefUtils.LAST_ENTRY_URI, getUri().toString());
                            new Thread() {
                                @Override
                                public void run() {
                                    ContentResolver cr = MainApplication.getContext().getContentResolver();
                                    ContentValues values = new ContentValues();
                                    final String newLink = editText.getText().toString();
                                    values.put(FeedData.EntryColumns.LINK, newLink);
                                    cr.update(uri, values, null, null);
                                    EntryUrlVoc.INSTANCE.set(newLink, mEntryId);
                                }
                            }.start();
                        }).create();
                d.show();
                final TextView tv = d.findViewById(android.R.id.message);
                tv.setAutoLinkMask(Linkify.ALL);
                tv.setTextIsSelectable(true);
                break;
            }
            case R.id.menu_share_all_text: {
                Spanned spanned = Html.fromHtml(GetData());
                char[] chars = new char[spanned.length()];
                TextUtils.getChars(spanned, 0, spanned.length(), chars, 0);
                String plainText = new String(chars);
                plainText = plainText.replaceAll( "body(.)*", "" );
                try {
                    getContext().startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                                    .putExtra(Intent.EXTRA_TEXT, plainText)
                                    .setType(Constants.MIMETYPE_TEXT_PLAIN),
                            getContext().getString(R.string.menu_share)));
                } catch ( ActivityNotFoundException e ) {
                    UiUtils.toast( R.string.cant_open_activity );
                }
                break;
            }
            case R.id.menu_cancel_refresh: {
                cancelRefresh();
                break;
            }

            case R.id.menu_font_bold: {
                PrefUtils.toggleBoolean(PrefUtils.ENTRY_FONT_BOLD, false);
                item.setChecked( PrefUtils.getBoolean( PrefUtils.ENTRY_FONT_BOLD, false ) );
                update(true);
                break;
            }
            case R.id.menu_show_html: {
                showHTML();
                break;
            }
            case R.id.menu_edit_feed: {
                final String feedId = mEntryFragment.getCurrentFeedID();
                if (!feedId.isEmpty() && !feedId.equals(FetcherService.GetExtrenalLinkFeedID()))
                    getContext().startActivity(new Intent(Intent.ACTION_EDIT).setData(FeedData.FeedColumns.CONTENT_URI(feedId)));
                break;
            }

            case R.id.menu_search_next: {
                mWebView.findNext( true );
                break;
            }

            case R.id.menu_search_previous: {
                mWebView.findNext( false );
                break;
            }
            case R.id.menu_share: {
                share();
                break;
            }
        }
    }

    @Override
    public void onPageSelected() {
        if ( mLoadTitleOnly )
            mEntryFragment.getLoaderManager().restartLoader(mPosition, null, mEntryFragment);
        else if ( mEntryFragment.mTapZones != null )
            DisableTapActionsIfVideo();
        mLoadTitleOnly = false;
    }

    private void share() {
        if (mEntryLink != null)
            share( getContext(), Uri.parse(mEntryLink), mCursor.getString(mTitlePos) );
    }

    private void showHTML() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT)
            return;
        final String html = "<root>" + GetDataWithLinks() + "</root>";
        String htmlFormatted = NetworkUtils.formatXML( html );
        Uri fileUri = DebugApp.CreateFileUri(getContext().getCacheDir().getAbsolutePath(), "html.html", html);
        FileUtils.INSTANCE.copyFileToDownload( new File(getContext().getCacheDir().getAbsolutePath(), "html.html" ).getPath(), true );
        final Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(fileUri);
        intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            getContext().startActivity(intent);
        } catch ( ActivityNotFoundException ignored ) {
            MessageBox.Show(htmlFormatted);
        }
    }
    private void SetIsWithTables(final boolean withTables) {
        if ( mIsWithTables == withTables )
            return;
        mIsWithTables = withTables;
        final Uri uri = getUri();
        ContentValues values = new ContentValues();
        values.put(FeedData.EntryColumns.IS_WITH_TABLES, mIsWithTables? 1 : 0);
        ContentResolver cr = MainApplication.getContext().getContentResolver();
        cr.update(uri, values, null, null);
        mEntryFragment.getActivity().invalidateOptionsMenu();
    }
    @Override
    public void onPrepareOptionsMenu (Menu menu) {
        super.onPrepareOptionsMenu( menu );

        setVisible( menu, R.id.menu_search );
        setVisible( menu, R.id.menu_reload_full_text_toolbar );
        setVisible( menu, R.id.menu_search_next );
        setVisible( menu, R.id.menu_search_previous );
        setVisible( menu, R.id.menu_go_back );
        setVisible( menu, R.id.menu_disable_all_tap_actions );
        setVisible( menu, R.id.menu_load_all_images );
        setVisible( menu, R.id.menu_load_all_images );
        setVisible( menu, R.id.menu_labels );
        setVisible( menu, R.id.menu_open_link );
        setVisible( menu, R.id.menu_reload_full_text );
        setVisible( menu, R.id.menu_reload_full_text_toolbar );
        setVisible( menu, R.id.menu_reload_full_text_without_mobilizer );
        setVisible( menu, R.id.menu_reload_with_tables_toggle );
        setVisible( menu, R.id.menu_replace_img_with_a_link_toggle );
        setVisible( menu, R.id.menu_reload_full_text_with_debug_toggle );
        setVisible( menu, R.id.menu_reload_full_text_with_tags );
        setVisible( menu, R.id.menu_reload_full_text_with_scripts );
        setVisible( menu, R.id.menu_edit_article_url );
        setVisible( menu, R.id.menu_share_all_text );
        setVisible( menu, R.id.menu_cancel_refresh );
        setVisible( menu, R.id.menu_font_bold );
        setVisible( menu, R.id.menu_show_html );
        setVisible( menu, R.id.menu_edit_feed );
        setVisible( menu, R.id.menu_search_next );
        setVisible( menu, R.id.menu_search_previous );
        setVisible( menu, R.id.menu_share );

        setItemChecked( menu, R.id.menu_font_bold, PrefUtils.getBoolean( PrefUtils.ENTRY_FONT_BOLD, false ));
        setItemChecked( menu, R.id.menu_reload_with_tables_toggle, mIsWithTables );
        setItemChecked( menu, R.id.menu_reload_full_text_with_debug_toggle, PrefUtils.getBoolean( STATE_RELOAD_WITH_DEBUG, false ) );
        setItemChecked( menu, R.id.menu_replace_img_with_a_link_toggle, PrefUtils.getBoolean( STATE_RELOAD_IMG_WITH_A_LINK, false ) );

        mSearch.onPrepareOptionsMenu();
    }

    @Override
    public void setupControlPanelButtonActions() {
        super.setupControlPanelButtonActions();
        setupButtonAction(R.id.btn_share, false, v -> {
            share();
        });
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
        mSearch.onCreateOptionsMenu( menu );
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