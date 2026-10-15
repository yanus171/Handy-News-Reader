package ru.yanus171.feedexfork.view;

public interface JsBridgeHost {
    /** Скрыть tap-зоны и меню, как это делал WebViewExtended.DoNotShowMenu. */
    void doNotShowMenu(boolean hideTapZones);

    /** Менеджер, которому делегируются действия из JS. */
    WebViewExtended.EntryViewManager getEntryViewManager();

    /** View статьи, к которой привязан WebView. */
    WebEntryView getEntryView();
}
