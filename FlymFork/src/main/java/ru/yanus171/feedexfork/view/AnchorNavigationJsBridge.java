package ru.yanus171.feedexfork.view;

import android.webkit.JavascriptInterface;

import ru.yanus171.feedexfork.utils.UiUtils;

public class AnchorNavigationJsBridge {

    private final WebEntryView mEntryView;

    public AnchorNavigationJsBridge(WebEntryView entryView) {
        mEntryView = entryView;
    }

    @Override
    public String toString() {
        return "anchorNav";
    }

    @JavascriptInterface
    public void onAnchorClick(String anchor) {
        // Called from JavaScript when an anchor is clicked
        if (!anchor.isEmpty()) {
            // Save current position before navigating to anchor
            UiUtils.RunOnGuiThread(() -> mEntryView.AddNavigationHistoryStep());
        }
    }
}
