package top.niunaijun.blackbox.core.env;

import android.content.ComponentName;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

import top.niunaijun.blackbox.BlackBoxCore;

public class AppSystemEnv {
    private static final List<String> sSystemPackages = new ArrayList<>();
    private static final List<String> sSuPackages = new ArrayList<>();
    private static final List<String> sPreInstallPackages = new ArrayList<>();

    static {
        sSystemPackages.add("android");
        sSystemPackages.add("com.google.android.webview");
        sSystemPackages.add("com.google.android.webview.dev");
        sSystemPackages.add("com.google.android.webview.beta");
        sSystemPackages.add("com.google.android.webview.canary");
        sSystemPackages.add("com.android.webview");
        sSystemPackages.add("com.android.camera");
        sSystemPackages.add("com.android.talkback");
        sSystemPackages.add("com.miui.gallery");
        sSystemPackages.add("com.google.android.inputmethod.latin");
        sSystemPackages.add("com.huawei.webview");
        sSystemPackages.add("com.coloros.safecenter");
        // Browsers, CustomTabs, Google Play Services, and Huawei/Honor Account providers
        sSystemPackages.add("com.android.chrome");
        sSystemPackages.add("com.chrome.beta");
        sSystemPackages.add("com.chrome.dev");
        sSystemPackages.add("com.chrome.canary");
        sSystemPackages.add("com.google.android.apps.chrome");
        sSystemPackages.add("com.google.android.gms");
        sSystemPackages.add("com.google.android.gsf");
        sSystemPackages.add("com.android.vending");
        sSystemPackages.add("com.huawei.hwid");
        sSystemPackages.add("com.hihonor.id");
        sSystemPackages.add("com.huawei.browser");
        sSystemPackages.add("com.hihonor.baidu.browser");
        sSystemPackages.add("com.hihonor.browser");
        sSystemPackages.add("com.sec.android.app.sbrowser");
        sSystemPackages.add("org.mozilla.firefox");
        sSystemPackages.add("com.microsoft.emmx");
        sSystemPackages.add("com.opera.browser");
        sSystemPackages.add("com.brave.browser");

        sSuPackages.add("com.noshufou.android.su");
        sSuPackages.add("com.noshufou.android.su.elite");
        sSuPackages.add("eu.chainfire.supersu");
        sSuPackages.add("com.koushikdutta.superuser");
        sSuPackages.add("com.thirdparty.superuser");
        sSuPackages.add("com.yellowes.su");
        int ignored = Build.VERSION.SDK_INT;
    }

    public static boolean isOpenPackage(String packageName) {
        return sSystemPackages.contains(packageName);
    }

    public static boolean isOpenPackage(ComponentName componentName) {
        return componentName != null && isOpenPackage(componentName.getPackageName());
    }

    public static boolean isBlackPackage(String packageName) {
        return BlackBoxCore.get().isHideRoot() && sSuPackages.contains(packageName);
    }

    public static List<String> getPreInstallPackages() {
        return sPreInstallPackages;
    }
}
