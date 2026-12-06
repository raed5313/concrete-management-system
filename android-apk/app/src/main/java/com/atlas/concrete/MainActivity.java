package com.atlas.concrete;

import android.app.Activity;
import android.os.Bundle;
import android.content.Context;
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

    public class AtlasPrintBridge {
        @JavascriptInterface
        public void printPage() {
            runOnUiThread(() -> {
                if (webView == null) return;
                PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                if (printManager == null) return;
                PrintAttributes attributes = new PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                    .build();
                printManager.print(
                    "ATLAS",
                    webView.createPrintDocumentAdapter("ATLAS"),
                    attributes
                );
            });
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(9, 13, 18));
        getWindow().setNavigationBarColor(Color.rgb(9, 13, 18));
        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(9, 13, 18));
        setContentView(webView);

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
        webView.clearCache(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ServiceWorkerController.getInstance()
                .getServiceWorkerWebSettings()
                .setCacheMode(WebSettings.LOAD_NO_CACHE);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.addJavascriptInterface(new AtlasPrintBridge(), "AtlasNativePrint");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (url != null && url.startsWith("https://raed5313.github.io/")) {
                    view.evaluateJavascript(
                        "(function(){window.print=function(){if(window.AtlasNativePrint){window.AtlasNativePrint.printPage();}};})();",
                        null
                    );
                }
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
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
