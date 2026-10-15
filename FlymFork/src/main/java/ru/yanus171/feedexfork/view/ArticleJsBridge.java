package ru.yanus171.feedexfork.view;

import android.webkit.JavascriptInterface;

public class ArticleJsBridge {

    private final JsBridgeHost mHost;

    public ArticleJsBridge(JsBridgeHost host) {
        mHost = host;
    }

    @Override
    public String toString() {
        return "injectedJSObject";
    }

    @JavascriptInterface
    public void onClickOriginalText() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().onClickOriginalText();
    }

    @JavascriptInterface
    public void onClickFullText() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().onClickFullText();
    }

    @JavascriptInterface
    public void onClickEnclosure() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().onClickEnclosure();
    }

    @JavascriptInterface
    public void onReloadFullText() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().onReloadFullText();
    }

    @JavascriptInterface
    public void onClose() {
        mHost.doNotShowMenu(true);
        mHost.getEntryViewManager().onClose();
    }
}
