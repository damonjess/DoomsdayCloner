package top.niunaijun.blackbox.fake.service;

import top.niunaijun.blackbox.fake.hook.IInjectHook;
import top.niunaijun.blackbox.utils.Slog;

/**
 * Replacement for the engine's NetworkPermissionCompat.
 *
 * <p>Keeps the stock behaviour (disable the framework permission cache) and additionally installs
 * {@link IPermissionManagerProxy}, which is the service Android 14+ asks when a context checks a
 * permission by package name. HookManager calls {@code install()} for every clone process.
 */
public class NetworkPermissionCompat implements IInjectHook {
    private static final String TAG = "NetworkPermissionCompat";
    private static volatile boolean sInstalled;

    public NetworkPermissionCompat() {
    }

    public static void install() {
        if (sInstalled) {
            return;
        }
        synchronized (NetworkPermissionCompat.class) {
            if (sInstalled) {
                return;
            }
            try {
                Class.forName("android.permission.PermissionManager")
                        .getDeclaredMethod("disablePermissionCache")
                        .invoke(null);
            } catch (Throwable t) {
                Slog.e(TAG, "disablePermissionCache failed: " + t);
            }
            try {
                new IPermissionManagerProxy().injectHook();
            } catch (Throwable t) {
                Slog.e(TAG, "permissionmgr hook failed: " + t);
            }
            sInstalled = true;
        }
    }

    @Override
    public void injectHook() {
        install();
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }
}
