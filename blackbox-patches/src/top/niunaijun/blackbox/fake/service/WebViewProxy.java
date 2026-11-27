package top.niunaijun.blackbox.fake.service;

import android.content.Context;
import android.os.Build;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;

import java.lang.reflect.Method;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.ClassInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.Slog;

public class WebViewProxy extends ClassInvocationStub {
    public static final String TAG = "WebViewProxy";

    public WebViewProxy() {
        super();
    }

    @Override
    public Object getWho() {
        return null;
    }

    @Override
    public void inject(Object baseInvocation, Object proxyInvocation) {
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    @Override
    public void onBindMethod() {
    }

    @ProxyMethod("<init>")
    public static class Constructor extends MethodHook {
        @Override
        public Object hook(Object who, Method method, Object[] args) throws Throwable {
            Slog.d(TAG, "WebView constructor called");
            Object result = method.invoke(who, args);
            if (result instanceof WebView) {
                configureWebView((WebView) result);
            }
            return result;
        }

        private void configureWebView(WebView webView) {
            try {
                WebSettings settings = webView.getSettings();
                if (settings != null) {
                    settings.setDomStorageEnabled(true);
                    settings.setDatabaseEnabled(true);
                    try {
                        settings.setJavaScriptEnabled(true);
                    } catch (Throwable ignored) {
                    }
                    try {
                        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
                    } catch (Throwable ignored) {
                    }
                    Context context = BlackBoxCore.getContext();
                    if (context != null) {
                        int userId = BActivityThread.getUserId();
                        String cachePath = context.getCacheDir().getAbsolutePath() + "/webview_cache_" + userId;
                        String dbPath = context.getFilesDir().getAbsolutePath() + "/webview_db_" + userId;
                        try {
                            settings.getClass().getMethod("setAppCachePath", String.class).invoke(settings, cachePath);
                            settings.getClass().getMethod("setAppCacheEnabled", boolean.class).invoke(settings, true);
                        } catch (Throwable ignored) {
                        }
                        try {
                            settings.setDatabasePath(dbPath);
                        } catch (Throwable ignored) {
                        }
                    }
                }
                try {
                    CookieManager cookieManager = CookieManager.getInstance();
                    if (cookieManager != null) {
                        cookieManager.setAcceptCookie(true);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            cookieManager.setAcceptThirdPartyCookies(webView, true);
                        }
                    }
                } catch (Throwable e) {
                    Slog.w(TAG, "Failed to configure CookieManager: " + e.getMessage());
                }
            } catch (Exception e) {
                Slog.w(TAG, "Failed to configure WebView settings: " + e.getMessage());
            }
        }
    }
}
