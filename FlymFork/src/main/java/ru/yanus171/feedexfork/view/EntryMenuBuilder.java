package ru.yanus171.feedexfork.view;

import static ru.yanus171.feedexfork.fragment.EntryFragment.STATE_RELOAD_IMG_WITH_A_LINK;
import static ru.yanus171.feedexfork.fragment.EntryFragment.STATE_RELOAD_WITH_DEBUG;
import static ru.yanus171.feedexfork.fragment.EntryMenu.setItemChecked;
import static ru.yanus171.feedexfork.fragment.EntryMenu.setVisible;
import static ru.yanus171.feedexfork.service.LongOper.cancelRefresh;
import static ru.yanus171.feedexfork.view.AppSelectPreference.GetShowInBrowserIntent;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.text.Html;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.util.Linkify;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.TextView;

import java.io.File;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.MainApplication;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.activity.MessageBox;
import ru.yanus171.feedexfork.provider.FeedData;
import ru.yanus171.feedexfork.service.FetcherService;
import ru.yanus171.feedexfork.utils.ArticleTextExtractor;
import ru.yanus171.feedexfork.utils.DebugApp;
import ru.yanus171.feedexfork.utils.EntryUrlVoc;
import ru.yanus171.feedexfork.utils.FileUtils;
import ru.yanus171.feedexfork.utils.NetworkUtils;
import ru.yanus171.feedexfork.utils.PrefUtils;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * Меню статьи {@link WebEntryView}: заголовок, fulltext, изображения,
 * share, debug HTML и toggle-настройки отображения.
 *
 * <p>Делегирует выполнение обратно в {@link WebEntryView} через
 * публичные методы. Все меню-специфичные операции (inflate, setVisible,
 * setItemChecked) остаются в {@code EntryMenu}.</p>
 */
class EntryMenuBuilder {

    private final WebEntryView mView;

    EntryMenuBuilder(WebEntryView view) {
        mView = view;
    }

    boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.menu_load_all_images: {
                mView.DownloadAllImages();
                return true;
            }
            case R.id.menu_labels: {
                mView.OpenLabelSetup();
                return true;
            }
            case R.id.menu_open_link: {
                try {
                    mView.getContext().startActivity(GetShowInBrowserIntent(mView.mEntryLink));
                } catch ( ActivityNotFoundException e ) {
                    UiUtils.toast( R.string.cant_open_link );
                }
                return true;
            }
            case R.id.menu_reload_full_text:
            case R.id.menu_reload_full_text_toolbar: {
                mView.ReloadFullText();
                return true;
            }
            case R.id.menu_reload_full_text_without_mobilizer: {
                int status = FetcherService.Status().Start("Reload fulltext", true);
                try {
                    mView.LoadFullText(ArticleTextExtractor.MobilizeType.No, true, false);
                } finally {
                    FetcherService.Status().End(status);
                }
                return true;
            }
            case R.id.menu_reload_with_tables_toggle: {
                int status = FetcherService.Status().Start("Reload with|out tables", true);
                try {
                    SetIsWithTables(!mView.mIsWithTables);
                    item.setChecked(mView.mIsWithTables);
                    mView.LoadFullText(ArticleTextExtractor.MobilizeType.No, true, false);
                } finally {
                    FetcherService.Status().End(status);
                }
                return true;
            }
            case R.id.menu_replace_img_with_a_link_toggle: {
                int status = FetcherService.Status().Start("Replace img with a link", true);
                try {
                    PrefUtils.toggleBoolean(STATE_RELOAD_IMG_WITH_A_LINK, false);
                    item.setChecked(PrefUtils.getBoolean(STATE_RELOAD_IMG_WITH_A_LINK, false));
                    mView.mEntryFragment.getActivity().invalidateOptionsMenu();
                } finally {
                    FetcherService.Status().End(status);
                }
                return true;
            }
            case R.id.menu_reload_full_text_with_debug_toggle: {
                int status = FetcherService.Status().Start("Reload with|out debug", true);
                try {
                    PrefUtils.toggleBoolean(STATE_RELOAD_WITH_DEBUG, false);
                    item.setChecked(PrefUtils.getBoolean(STATE_RELOAD_WITH_DEBUG, false));
                    mView.mEntryFragment.getActivity().invalidateOptionsMenu();
                } finally {
                    FetcherService.Status().End(status);
                }
                return true;
            }
            case R.id.menu_reload_full_text_with_tags: {
                int status = FetcherService.Status().Start("Reload fulltext", true);
                try {
                    mView.mIsEditingMode = true;
                    mView.LoadFullText(ArticleTextExtractor.MobilizeType.Tags, true, false);
                } finally {
                    FetcherService.Status().End(status);
                }
                mView.update( true );
                return true;
            }
            case R.id.menu_reload_full_text_with_scripts: {
                int status = FetcherService.Status().Start("Reload fulltext", true);
                try {
                    mView.LoadFullText(ArticleTextExtractor.MobilizeType.Yes, true, true);
                } finally {
                    FetcherService.Status().End(status);
                }
                return true;
            }
            case R.id.menu_edit_article_url: {
                editArticleUrl();
                return true;
            }
            case R.id.menu_share_all_text: {
                shareAllText();
                return true;
            }
            case R.id.menu_cancel_refresh: {
                cancelRefresh();
                return true;
            }
            case R.id.menu_font_bold: {
                PrefUtils.toggleBoolean(PrefUtils.ENTRY_FONT_BOLD, false);
                item.setChecked( PrefUtils.getBoolean( PrefUtils.ENTRY_FONT_BOLD, false ) );
                mView.update(true);
                return true;
            }
            case R.id.menu_show_html: {
                showHTML();
                return true;
            }
            case R.id.menu_edit_feed: {
                final String feedId = mView.mEntryFragment.getCurrentFeedID();
                if (!feedId.isEmpty() && !feedId.equals(FetcherService.GetExtrenalLinkFeedID()))
                    mView.getContext().startActivity(new Intent(Intent.ACTION_EDIT).setData(FeedData.FeedColumns.CONTENT_URI(feedId)));
                return true;
            }
            case R.id.menu_search_next: {
                mView.mWebView.findNext( true );
                return true;
            }
            case R.id.menu_search_previous: {
                mView.mWebView.findNext( false );
                return true;
            }
            case R.id.menu_share: {
                mView.shareEntry();
                return true;
            }
        }
        return false;
    }

    void onPrepareOptionsMenu(Menu menu) {
        setVisible( menu, R.id.menu_search );
        setVisible( menu, R.id.menu_reload_full_text_toolbar );
        setVisible( menu, R.id.menu_search_next );
        setVisible( menu, R.id.menu_search_previous );
        setVisible( menu, R.id.menu_go_back );
        setVisible( menu, R.id.menu_disable_all_tap_actions );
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
        setItemChecked( menu, R.id.menu_reload_with_tables_toggle, mView.mIsWithTables );
        setItemChecked( menu, R.id.menu_reload_full_text_with_debug_toggle, PrefUtils.getBoolean( STATE_RELOAD_WITH_DEBUG, false ) );
        setItemChecked( menu, R.id.menu_replace_img_with_a_link_toggle, PrefUtils.getBoolean( STATE_RELOAD_IMG_WITH_A_LINK, false ) );

        mView.mSearch.onPrepareOptionsMenu();
    }

    void onCreateOptionsMenu(Menu menu) {
        mView.mSearch.onCreateOptionsMenu( menu );
    }

    private void SetIsWithTables(final boolean withTables) {
        if ( mView.mIsWithTables == withTables )
            return;
        mView.mIsWithTables = withTables;
        final Uri uri = mView.getUri();
        ContentValues values = new ContentValues();
        values.put(FeedData.EntryColumns.IS_WITH_TABLES, mView.mIsWithTables ? 1 : 0);
        ContentResolver cr = MainApplication.getContext().getContentResolver();
        cr.update(uri, values, null, null);
        mView.mEntryFragment.getActivity().invalidateOptionsMenu();
    }

    private void editArticleUrl() {
        final EditText editText = new EditText(mView.getContext());
        editText.setText(mView.mEntryLink);
        final AlertDialog d = new AlertDialog.Builder(mView.getContext())
                .setView(editText)
                .setTitle(R.string.menu_edit_article_url)
                .setIcon(R.drawable.ic_edit)
                .setMessage(Html.fromHtml(mView.getContext().getString(R.string.edit_article_url_title_message)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialogInterface, i) -> {
                    final Uri uri = mView.getUri();
                    if (!mView.mEntryFragment.getEntryActivity().mIsNewTask)
                        PrefUtils.putString(PrefUtils.LAST_ENTRY_URI, mView.getUri().toString());
                    new Thread() {
                        @Override
                        public void run() {
                            ContentResolver cr = MainApplication.getContext().getContentResolver();
                            ContentValues values = new ContentValues();
                            final String newLink = editText.getText().toString();
                            values.put(FeedData.EntryColumns.LINK, newLink);
                            cr.update(uri, values, null, null);
                            EntryUrlVoc.INSTANCE.set(newLink, mView.mEntryId);
                        }
                    }.start();
                }).create();
        d.show();
        final TextView tv = d.findViewById(android.R.id.message);
        tv.setAutoLinkMask(Linkify.ALL);
        tv.setTextIsSelectable(true);
    }

    private void shareAllText() {
        Spanned spanned = Html.fromHtml(mView.GetData());
        char[] chars = new char[spanned.length()];
        TextUtils.getChars(spanned, 0, spanned.length(), chars, 0);
        String plainText = new String(chars);
        plainText = plainText.replaceAll( "body(.)*", "" );
        try {
            mView.getContext().startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                            .putExtra(Intent.EXTRA_TEXT, plainText)
                            .setType(Constants.MIMETYPE_TEXT_PLAIN),
                    mView.getContext().getString(R.string.menu_share)));
        } catch ( ActivityNotFoundException e ) {
            UiUtils.toast( R.string.cant_open_activity );
        }
    }

    private void showHTML() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT)
            return;
        final String html = "<root>" + mView.GetDataWithLinks() + "</root>";
        String htmlFormatted = NetworkUtils.formatXML( html );
        Uri fileUri = DebugApp.CreateFileUri(mView.getContext().getCacheDir().getAbsolutePath(), "html.html", html);
        FileUtils.INSTANCE.copyFileToDownload( new File(mView.getContext().getCacheDir().getAbsolutePath(), "html.html" ).getPath(), true );
        final Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(fileUri);
        intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            mView.getContext().startActivity(intent);
        } catch ( ActivityNotFoundException ignored ) {
            MessageBox.Show(htmlFormatted);
        }
    }
}
