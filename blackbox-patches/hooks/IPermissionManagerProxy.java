package top.niunaijun.blackbox.fake.service;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.IBinder;

import java.lang.reflect.Method;

import black.android.os.ServiceManagerStatic;
import black.android.permission.IPermissionManagerStubStatic;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.Slog;
import top.niunaijun.blackreflection.BlackReflection;

/**
 * Grants INTERNET through the {@code permissionmgr} system service.
 *
 * <p>On Android 14+ {@code Context.checkPermission} does not reach ActivityManager: it goes to
 * {@code android.permission.PermissionManager}, which queries {@code IPermissionManager}. Clones
 * run with a virtual uid that the host PackageManager does not know, so that query comes back
 * denied and WebView turns on cache-only mode ({@code net::ERR_CACHE_MISS}). The clone lives in
 * the host process, whose own INTERNET permission is already granted, so reporting it granted
 * here adds no capability.
 */
public class IPermissionManagerProxy extends BinderInvocationStub {
    public static final String TAG = "PermissionManagerStub";
    private static final String SERVICE = "permissionmgr";

    public IPermissionManagerProxy() {
        super(getServiceBinder());
    }

    private static IBinder getServiceBinder() {
        try {
            return BlackReflection.create(ServiceManagerStatic.class, null, false).getService(SERVICE);
        } catch (Throwable t) {
            Slog.e(TAG, "permissionmgr lookup failed: " + t);
            return null;
        }
    }

    @Override
    public Object getWho() {
        IBinder binder = getServiceBinder();
        if (binder == null) {
            return null;
        }
        return BlackReflection.create(IPermissionManagerStubStatic.class, null, false).asInterface(binder);
    }

    @Override
    public void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService(SERVICE);
    }

    @Override
    public boolean isBadEnv() {
        return getServiceBinder() == null;
    }

    @ProxyMethod("checkPermission")
    public static class CheckPermission extends MethodHook {
        @Override
        public Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (isInternet(args)) {
                return PackageManager.PERMISSION_GRANTED;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("checkUidPermission")
    public static class CheckUidPermission extends MethodHook {
        @Override
        public Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (isInternet(args)) {
                return PackageManager.PERMISSION_GRANTED;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("checkDevicePermission")
    public static class CheckDevicePermission extends MethodHook {
        @Override
        public Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (isInternet(args)) {
                return PackageManager.PERMISSION_GRANTED;
            }
            return method.invoke(who, args);
        }
    }

    private static boolean isInternet(Object[] args) {
        if (args == null) {
            return false;
        }
        for (Object arg : args) {
            if (Manifest.permission.INTERNET.equals(arg)) {
                return true;
            }
        }
        return false;
    }
}
