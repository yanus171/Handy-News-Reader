package ru.yanus171.feedexfork.view;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.MainApplication;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.adapter.DrawerAdapter;
import ru.yanus171.feedexfork.utils.UiUtils;

/**
 * Обработка вложений (enclosure) статьи: диалог «открыть / скачать»
 * и запуск внешнего приложения.
 *
 * <p>Поле {@code mEnclosurePos} остаётся в {@link WebEntryView} —
 * его читает {@code readDataFromDB}.</p>
 */
class EnclosureController {

    private final WebEntryView mView;

    EnclosureController(WebEntryView view) {
        mView = view;
    }

    void onClickEnclosure() {
        mView.mEntryFragment.getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                final String enclosure = mView.mCursor.getString(mView.mEnclosurePos);

                final int position1 = enclosure.indexOf(Constants.ENCLOSURE_SEPARATOR);
                final int position2 = enclosure.indexOf(Constants.ENCLOSURE_SEPARATOR, position1 + DrawerAdapter.FIRST_ENTRY_POS());

                final Uri uri = Uri.parse(enclosure.substring(0, position1));
                final String filename = uri.getLastPathSegment();

                new AlertDialog.Builder(mView.getContext())
                        .setTitle(R.string.open_enclosure)
                        .setMessage(mView.getContext().getString(R.string.file) + ": " + filename)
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
                                    UiUtils.showMessage(mView.mEntryFragment.getActivity(), R.string.error);
                                }
                            }
                        }).show();
            }
        });
    }

    private void showEnclosure(Uri uri, String enclosure, int position1, int position2) {
        try {
            mView.mEntryFragment.getActivity().startActivityForResult(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, enclosure.substring(position1 + DrawerAdapter.FIRST_ENTRY_POS(), position2)), 0);
        } catch (Exception e) {
            try {
                mView.mEntryFragment.getActivity().startActivityForResult(new Intent(Intent.ACTION_VIEW, uri), 0); // fallbackmode - let the browser handle this
            } catch (Throwable t) {
                UiUtils.showMessage(mView.mEntryFragment.getActivity(), t.getMessage());
            }
        }
    }
}
