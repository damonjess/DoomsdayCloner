package top.niunaijun.blackbox.fake.service;

import android.Manifest;
import android.content.pm.PackageManager;

import java.lang.reflect.Method;

import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.fake.hook.ProxyMethods;
import top.niunaijun.blackbox.utils.MethodParameterUtils;
import top.niunaijun.blackbox.utils.Slog;

/**
 * Replacement for {@code IActivityManagerProxy$checkPermission}.
 *
 * <p>The stock hook only grants a few hard-coded permissions, so the cloned game's
 * {@code Context.checkPermission(INTERNET)} reports denied and its login WebView switches to
 * cache-only mode ({@code net::ERR_CACHE_MISS}). This class is compiled separately and swapped
 * into {@code Bcore-release.aar} by {@code blackbox-patches/apply-to-aar.sh}; the proxy discovers
 * it through the {@link ProxyMethod} annotation exactly like the original inner class.
 *
 * <p>The enclosing class is only a compile-time shell: {@code apply-to-aar.sh} copies just the
 * {@code IActivityManagerProxy$checkPermission.class} produced here, never this outer class. All
 * state and helpers therefore live inside the inner class; touching a private member of the shell
 * would compile to a synthetic accessor that the stock outer class does not contain.
 */
public class IActivityManagerProxy {

    /**
     * Android 14+ asks ActivityManager here instead of {@code checkPermission}: the framework's
     * {@code PermissionManager.checkPermissionUncached} calls
     * {@code ActivityManager.checkPermissionForDevice(permission, pid, uid, deviceId)}.
     *
     * <p>Both names ride on this one class because the engine discovers hooks through
     * {@code getClass().getDeclaredClasses()} of the stock outer class, whose InnerClasses table
     * lists only the original inner classes; a brand-new nested class would never be scanned.
     */
    @ProxyMethod("checkPermission")
    @ProxyMethods({"checkPermissionForDevice"})
    public static class checkPermission extends MethodHook {
        private static final String TAG = "ActivityManagerStub";

        @Override
        public Object hook(Object who, Method method, Object[] args) throws Throwable {
            if ("checkPermission".equals(method.getName())) {
                MethodParameterUtils.replaceLastUid(args);
            }
            String permission = (String) args[0];

            // The clone runs in the host process, whose own INTERNET permission is already granted
            // at the kernel level, so reporting it granted here adds no new capability. WebView reads
            // this via Context.checkPermission and otherwise enables cache-only mode (ERR_CACHE_MISS).
            if (Manifest.permission.INTERNET.equals(permission)) {
                Slog.d(TAG, "granting INTERNET to " + BActivityThread.getAppPackageName());
                return PackageManager.PERMISSION_GRANTED;
            }

            if (Manifest.permission.ACCOUNT_MANAGER.equals(permission)
                    || Manifest.permission.SEND_SMS.equals(permission)) {
                return PackageManager.PERMISSION_GRANTED;
            }

            if (isAudioPermission(permission)) {
                Slog.d(TAG, "checkPermission: Granting audio permission: " + permission);
                return PackageManager.PERMISSION_GRANTED;
            }

            if (isStorageOrMediaPermission(permission)) {
                Slog.d(TAG, "checkPermission: Granting storage/media permission: " + permission);
                return PackageManager.PERMISSION_GRANTED;
            }

            return method.invoke(who, args);
        }

        private static boolean isStorageOrMediaPermission(String permission) {
            if (permission == null) return false;

            if (permission.equals(Manifest.permission.READ_EXTERNAL_STORAGE)
                    || permission.equals(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                return true;
            }

            if (permission.equals(Manifest.permission.READ_MEDIA_AUDIO)
                    || permission.equals(Manifest.permission.READ_MEDIA_VIDEO)
                    || permission.equals(Manifest.permission.READ_MEDIA_IMAGES)
                    || permission.equals("android.permission.READ_MEDIA_VISUAL")
                    || permission.equals("android.permission.READ_MEDIA_AURAL")
                    || permission.equals(Manifest.permission.ACCESS_MEDIA_LOCATION)) {
                return true;
            }

            return permission.equals("android.permission.READ_MEDIA_AUDIO_USER_SELECTED")
                    || permission.equals("android.permission.READ_MEDIA_VIDEO_USER_SELECTED")
                    || permission.equals("android.permission.READ_MEDIA_IMAGES_USER_SELECTED")
                    || permission.equals("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
                    || permission.equals("android.permission.READ_MEDIA_AURAL_USER_SELECTED");
        }

        private static boolean isAudioPermission(String permission) {
            if (permission == null) return false;
            return permission.equals(Manifest.permission.RECORD_AUDIO)
                    || permission.equals(Manifest.permission.CAPTURE_AUDIO_OUTPUT)
                    || permission.equals(Manifest.permission.MODIFY_AUDIO_SETTINGS)
                    || permission.equals("android.permission.FOREGROUND_SERVICE_MICROPHONE")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_CAMERA")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_LOCATION")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_HEALTH")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_DATA_SYNC")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_SPECIAL_USE")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_PHONE_CALL")
                    || permission.equals("android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE");
        }
    }
}
