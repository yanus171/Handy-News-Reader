package ru.yanus171.feedexfork.view;

import android.webkit.JavascriptInterface;

public class ImageDownloadJsBridge {

    private final JsBridgeHost mHost;

    public ImageDownloadJsBridge(JsBridgeHost host) {
        mHost = host;
    }

    @Override
    public String toString() {
        return "ImageDownloadJavaScriptObject";
    }

    @JavascriptInterface
    public void downloadImage(String url) {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().downloadImage(url);
    }

    @JavascriptInterface
    public void downloadNextImages() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().downloadNextImages();
    }

    @JavascriptInterface
    public void downloadAllImages() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().downloadAllImages();
    }

    @JavascriptInterface
    public void openTagMenu(String className, String baseUrl, String paramValue) {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().openTagMenu(className, baseUrl, paramValue);
    }
}
