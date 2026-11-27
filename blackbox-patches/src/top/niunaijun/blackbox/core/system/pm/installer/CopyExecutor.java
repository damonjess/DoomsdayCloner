package top.niunaijun.blackbox.core.system.pm.installer;

import android.content.pm.ApplicationInfo;
import android.util.Log;

import java.io.File;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.core.system.pm.BPackageSettings;
import top.niunaijun.blackbox.entity.pm.InstallOption;
import top.niunaijun.blackbox.utils.FileUtils;
import top.niunaijun.blackbox.utils.NativeUtils;

/**
 * Patched: stock Bcore skipped native library extraction entirely for packages installed
 * "by system" (cloned from an app already installed on the device) and only ever looked at
 * base.apk. Play Store games are usually split APKs installed with extractNativeLibs=false,
 * so the real nativeLibraryDir is empty and all .so files live in split_config.&lt;abi&gt;.apk.
 * Unity (libmain.so / libunity.so / libil2cpp.so) then fails to load and the game hangs.
 *
 * We now always extract native libraries from base.apk AND every split APK of the installed
 * package into BEnvironment.getAppLibDir(packageName).
 */
public class CopyExecutor implements Executor {
    private static final String TAG = "CopyExecutor";

    @Override
    public int exec(BPackageSettings ps, InstallOption option, int userId) {
        try {
            String packageName = ps.pkg.packageName;
            File libDir = BEnvironment.getAppLibDir(packageName);
            extractNativeLibs(new File(ps.pkg.baseCodePath), libDir);

            if (option.isFlag(InstallOption.FLAG_SYSTEM)) {
                String[] splits = getInstalledSplitSourceDirs(packageName);
                if (splits != null) {
                    for (String split : splits) {
                        if (split != null) {
                            extractNativeLibs(new File(split), libDir);
                        }
                    }
                }
            }

            if (!option.isFlag(InstallOption.FLAG_STORAGE)) {
                return 0;
            }

            File origFile = new File(ps.pkg.baseCodePath);
            File baseApk = BEnvironment.getBaseApkDir(packageName);
            try {
                if (option.isFlag(InstallOption.FLAG_URI_FILE)) {
                    if (!FileUtils.renameTo(origFile, baseApk)) {
                        FileUtils.copyFile(origFile, baseApk);
                    }
                } else {
                    FileUtils.copyFile(origFile, baseApk);
                }
                baseApk.setReadOnly();
                ps.pkg.baseCodePath = baseApk.getAbsolutePath();
                return 0;
            } catch (Exception e) {
                e.printStackTrace();
                return -1;
            }
        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
    }

    private static void extractNativeLibs(File apk, File libDir) {
        if (apk == null || !apk.exists()) {
            return;
        }
        try {
            NativeUtils.copyNativeLib(apk, libDir);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to extract native libs from " + apk, t);
        }
    }

    public static String[] getInstalledSplitSourceDirs(String packageName) {
        try {
            ApplicationInfo info = BlackBoxCore.getPackageManager().getApplicationInfo(packageName, 0);
            return info.splitSourceDirs;
        } catch (Throwable t) {
            return null;
        }
    }
}
