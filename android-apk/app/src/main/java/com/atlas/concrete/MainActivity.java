package com.atlas.concrete;

import android.app.Activity;
import android.os.Bundle;
import android.os.Message;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ServiceWorkerController;
import android.os.Build;
import android.webkit.JavascriptInterface;
import android.graphics.Color;
import android.print.PrintAttributes;
import android.print.PrintManager;

public class MainActivity extends Activity {
    private WebView webView;
    private WebView popupWebView;
    private FrameLayout rootLayout;
    private boolean atlasPrintRequested = false;

    public class AtlasPrintBridge {
        private final WebView sourceView;

        AtlasPrintBridge(WebView source) {
            sourceView = source;
        }

        @JavascriptInterface
        public void printPage() {
            printPage("A4");
        }

        @JavascriptInterface
        public void printPage(String requestedPaper) {
            runOnUiThread(() -> {
                if (sourceView == null || (sourceView != webView && sourceView != popupWebView)) {
                    Toast.makeText(MainActivity.this, "تعذر تحديد صفحة الوصل للطباعة", Toast.LENGTH_LONG).show();
                    return;
                }
                String pageUrl = sourceView.getUrl();
                String hostUrl = webView == null ? null : webView.getUrl();
                boolean trustedPage = pageUrl != null && pageUrl.startsWith("https://raed5313.github.io/");
                boolean trustedPopup = sourceView == popupWebView && hostUrl != null && hostUrl.startsWith("https://raed5313.github.io/");
                if (!trustedPage && !trustedPopup) {
                    Toast.makeText(MainActivity.this, "صفحة الطباعة غير معتمدة", Toast.LENGTH_LONG).show();
                    return;
                }
                // Mark the print request immediately: popup HTML calls window.close()
                // shortly after window.print(), so the popup must stay alive during the delay.
                atlasPrintRequested = true;
                Toast.makeText(MainActivity.this, "تم استلام طلب الطباعة، جارٍ تجهيز المستند...", Toast.LENGTH_SHORT).show();
                sourceView.postDelayed(() -> startNativePrint(sourceView, requestedPaper), 1400);
            });
        }
    }

    private void startNativePrint(WebView sourceView, String requestedPaper) {
        if (sourceView == null || (sourceView != webView && sourceView != popupWebView)) return;
        try {
            PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
            if (printManager == null) {
                atlasPrintRequested = false;
                Toast.makeText(this, "خدمة الطباعة غير متاحة على الجهاز", Toast.LENGTH_LONG).show();
                return;
            }
            sourceView.requestFocus();
            sourceView.setFocusable(true);
            sourceView.setFocusableInTouchMode(true);
            sourceView.requestFocusFromTouch();

            boolean useA5 = requestedPaper != null && requestedPaper.toUpperCase().contains("A5");
            PrintAttributes.MediaSize media = useA5
                ? PrintAttributes.MediaSize.ISO_A5
                : PrintAttributes.MediaSize.ISO_A4;
            PrintAttributes attributes = new PrintAttributes.Builder()
                .setMediaSize(media)
                .setResolution(new PrintAttributes.Resolution("atlas_print", "ATLAS Print", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build();

            atlasPrintRequested = true;
            String jobName = useA5 ? "ATLAS - Receipt A5" : "ATLAS - Report A4";
            printManager.print(jobName, sourceView.createPrintDocumentAdapter(jobName), attributes);
            Toast.makeText(this, "تم فتح نافذة الطباعة", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException error) {
            atlasPrintRequested = false;
            android.util.Log.e("ATLAS_PRINT", "Unable to start WebView printing", error);
            Toast.makeText(this, "تعذر تشغيل الطباعة: " + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void installPrintSupport(WebView view, String url) {
        if (url != null && url.startsWith("https://raed5313.github.io/")) {
            view.addJavascriptInterface(new AtlasPrintBridge(view), "AtlasNativePrint");
            view.evaluateJavascript(
                "(function(){" +
                "window.print=function(){if(window.AtlasNativePrint){var html=document.documentElement?document.documentElement.outerHTML:\"\";var match=html.match(/@page[\\s\\S]{0,240}?size\\s*:\\s*(A5|A4)/i);window.AtlasNativePrint.printPage(match?match[1]:\"A4\");}};" +
                (view != webView ? "window.close=function(){window.__atlasPrintCloseRequested=true;};" : "") +
                "if(window===window.top&&!window.__atlasPrintPopupHook){" +
                "window.__atlasPrintPopupHook=true;" +
                "var openWindow=window.open;" +
                "window.open=function(){" +
                "var child=openWindow.apply(window,arguments);if(!child)return child;" +
                "try{" +
                "child.print=function(){if(child.AtlasNativePrint){var html=child.document&&child.document.documentElement?child.document.documentElement.outerHTML:\"\";var match=html.match(/@page[\\s\\S]{0,240}?size\\s*:\\s*(A5|A4)/i);child.AtlasNativePrint.printPage(match?match[1]:\"A4\");}};" +
                "child.close=function(){child.__atlasPrintCloseRequested=true;};" +
                "}catch(e){}return child;};}" +
                "})();",
                null
            );
        }
    }

    private void closePopupWindow(WebView window) {
        if (popupWebView == null || window != popupWebView) return;
        // Keep the receipt WebView alive while Android Print Framework reads its content.
        if (atlasPrintRequested) return;
        rootLayout.removeView(popupWebView);
        popupWebView.stopLoading();
        popupWebView.destroy();
        popupWebView = null;
        webView.setVisibility(View.VISIBLE);
    }

    private WebChromeClient createMainChromeClient() {
        return new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                if (popupWebView != null || rootLayout == null) return false;

                WebView child = new WebView(MainActivity.this);
                popupWebView = child;
                // Register the native print bridge before popup HTML or its onload scripts execute.
                child.addJavascriptInterface(new AtlasPrintBridge(child), "AtlasNativePrint");
                child.setBackgroundColor(Color.WHITE);

                WebSettings childSettings = child.getSettings();
                childSettings.setJavaScriptEnabled(true);
                childSettings.setDomStorageEnabled(true);
                childSettings.setDatabaseEnabled(true);
                childSettings.setLoadWithOverviewMode(true);
                childSettings.setUseWideViewPort(true);
                childSettings.setCacheMode(WebSettings.LOAD_NO_CACHE);
                childSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

                child.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                        return false;
                    }

                    @Override
                    public void onPageFinished(WebView view, String url) {
                        super.onPageFinished(view, url);
                        installPrintSupport(view, url);
                    }
                });
                child.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onCloseWindow(WebView window) {
                        closePopupWindow(window);
                    }
                });

                rootLayout.addView(child, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ));
                webView.setVisibility(View.GONE);

                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(child);
                resultMsg.sendToTarget();
                return true;
            }
        };
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(9, 13, 18));
        getWindow().setNavigationBarColor(Color.rgb(9, 13, 18));

        rootLayout = new FrameLayout(this);
        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(9, 13, 18));
        rootLayout.addView(webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        setContentView(rootLayout);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // Always request the latest hosted ATLAS interface instead of stale WebView cache.
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        webView.clearCache(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ServiceWorkerController.getInstance()
                .getServiceWorkerWebSettings()
                .setCacheMode(WebSettings.LOAD_NO_CACHE);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(createMainChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                installPrintSupport(view, url);
            }
        });
        if (savedInstanceState == null) {
            webView.loadUrl("https://raed5313.github.io/concrete-management-system/?role=" + BuildConfig.ATLAS_ROLE);
        } else {
            webView.restoreState(savedInstanceState);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (webView != null) webView.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onBackPressed() {
        if (popupWebView != null) {
            atlasPrintRequested = false;
            closePopupWindow(popupWebView);
            return;
        }
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        // Return to the first page allowed for the current role instead of
        // navigating through stale WebView history after viewing/printing a receipt.
        webView.evaluateJavascript(
            "(function(){try{" +
            "if(typeof roleMenus==='undefined'||typeof currentRole==='undefined'||typeof navigate!=='function')return 'exit';" +
            "var menu=roleMenus[currentRole]||roleMenus.manager;" +
            "if(!menu||!menu.length)return 'exit';" +
            "var home=menu[0][0];" +
            "if(location.hash==='#'+home)return 'exit';" +
            "navigate(home);return 'handled';" +
            "}catch(e){return 'exit';}})();",
            value -> {
                if (value == null || value.equals("\"exit\"")) {
                    if (webView != null && webView.canGoBack()) webView.goBack();
                    else MainActivity.super.onBackPressed();
                }
            }
        );
    }

    @Override
    protected void onDestroy() {
        if (popupWebView != null) {
            popupWebView.destroy();
            popupWebView = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
