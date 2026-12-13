package ru.yanus171.feedexfork.utils;

import android.os.Handler;
import android.os.Looper;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import ru.yanus171.feedexfork.MainApplication;

public final class WebViewPageLoader {

    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    private static final long POLL_INTERVAL_MS = 500;
    private static final int MIN_HTML_LENGTH = 20000;

    private WebViewPageLoader() {}

    public static String load(String url, int timeoutMs) throws Exception {
        return loadHeadless(url, timeoutMs);
    }

    private static String loadHeadless(String url, int timeoutMs) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] html = new String[1];
        final Throwable[] error = new Throwable[1];
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Handler main = new Handler(Looper.getMainLooper());

        main.post(() -> {
            WebView webView = null;
            try {
                webView = new WebView(MainApplication.getContext());
                WebSettings settings = webView.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setDomStorageEnabled(true);
                settings.setUserAgentString(USER_AGENT);
                settings.setLoadsImagesAutomatically(false);
                settings.setBlockNetworkImage(true);

                final WebView finalWebView = webView;

                main.postDelayed(() -> {
                    if (finished.compareAndSet(false, true)) {
                        try { finalWebView.destroy(); } catch (Exception ignored) {}
                        latch.countDown();
                    }
                }, timeoutMs);

                final Runnable finishSuccess = () -> {
                    if (finished.compareAndSet(false, true)) {
                        try { finalWebView.destroy(); } catch (Exception ignored) {}
                        latch.countDown();
                    }
                };
                final java.util.function.Consumer<Throwable> finishError = (e) -> {
                    if (finished.compareAndSet(false, true)) {
                        error[0] = e;
                        try { finalWebView.destroy(); } catch (Exception ignored) {}
                        latch.countDown();
                    }
                };

                final String[] lastHtml = new String[1];
                final Runnable[] pollRef = new Runnable[1];
                pollRef[0] = () -> {
                    if (finished.get()) return;
                    finalWebView.evaluateJavascript("document.documentElement.outerHTML", value -> {
                        if (finished.get()) return;
                        String v = unescape(value);
                        boolean valid = isValidHtml(value);
                        boolean stable = valid && v.equals(lastHtml[0]);
                        if (stable) {
                            html[0] = v;
                            finishSuccess.run();
                        } else {
                            lastHtml[0] = v;
                            main.postDelayed(pollRef[0], POLL_INTERVAL_MS);
                        }
                    });
                };

                finalWebView.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String finishedUrl) {
                        if (finished.get()) return;
                        main.post(pollRef[0]);
                        main.postDelayed(() -> {
                            if (finished.get()) return;
                            view.evaluateJavascript("(function(){window.scrollTo(0,document.body.scrollHeight);})()", null);
                            main.postDelayed(pollRef[0], POLL_INTERVAL_MS);
                        }, 100);
                    }
                    @SuppressWarnings("deprecation")
                    @Override
                    public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                        if (url.equals(failingUrl)) finishError.accept(new Exception("WebView error " + errorCode + ": " + description));
                    }
                });

                finalWebView.loadUrl(url);
                main.postDelayed(pollRef[0], 1000);
            } catch (Exception e) {
                if (webView != null) { try { webView.destroy(); } catch (Exception ignored) {} }
                if (finished.compareAndSet(false, true)) {
                    error[0] = e;
                    latch.countDown();
                }
            }
        });

        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS))
            throw new TimeoutException("WebView hard timeout: " + url);
        if (error[0] != null) throw new Exception("WebView failed", error[0]);
        if (html[0] == null || html[0].isEmpty()) throw new Exception("Empty HTML");
        return html[0];
    }

    private static boolean isValidHtml(String value) {
        if (value == null || "null".equals(value)) return false;
        String s = unescape(value);
        return s.length() >= MIN_HTML_LENGTH && s.contains("<html");
    }

    private static String unescape(String value) {
        String s = value.trim();
        if (s.startsWith("\"") && s.endsWith("\""))
            s = s.substring(1, s.length() - 1);
        return s.replace("\\\"", "\"").replace("\\\\", "\\").replace("\\n", "\n")
                .replace("\\r", "\r").replace("\\t", "\t")
                .replace("\\u003C", "<").replace("\\u003c", "<")
                .replace("\\u003E", ">").replace("\\u003e", ">")
                .replace("\\u0026", "&").replace("\\u002F", "/").replace("\\u002f", "/")
                .replace("\\u003D", "=").replace("\\u003d", "=").replace("\\u0022", "\"");
    }
}
