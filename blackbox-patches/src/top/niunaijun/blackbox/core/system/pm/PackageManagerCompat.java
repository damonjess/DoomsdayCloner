package top.niunaijun.blackbox.core.system.pm;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ConfigurationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.InstrumentationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageParser;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.os.Build;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;

import black.android.content.pm.ApplicationInfoLContext;
import black.android.content.pm.ApplicationInfoNContext;
import black.android.content.pm.PackageParserSigningDetailsContext;
import black.android.content.pm.SigningInfoStatic;
import black.android.content.res.AssetManagerContext;
import black.android.content.res.AssetManagerStatic;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.env.AppSystemEnv;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.entity.pm.InstallOption;
import top.niunaijun.blackbox.utils.ArrayUtils;
import top.niunaijun.blackbox.utils.FileUtils;
import top.niunaijun.blackbox.utils.compat.BuildCompat;
import top.niunaijun.blackreflection.BlackReflection;

/**
 * Patched for split-APK support when cloning an app that is installed on the device
 * (InstallOption.FLAG_SYSTEM):
 *  - ApplicationInfo.splitNames / splitSourceDirs / splitPublicSourceDirs are copied from the
 *    real installed package so LoadedApk mounts every split (assets, resources, dex).
 *  - nativeLibraryDir points at the extracted lib dir (see CopyExecutor) when it has libraries,
 *    because Play installs with extractNativeLibs=false leave the system lib dir empty.
 *  - getResources() adds the split APKs to the AssetManager.
 *  - PackageInfo.splitNames / splitRevisionCodes are reported.
 */
@SuppressLint({"SdCardPath", "NewApi"})
public class PackageManagerCompat {
    private static final String TARGET_PACKAGE = "com.igg.android.doomsdaylastsurvivors";

    public static PackageInfo generatePackageInfo(BPackageSettings bPackageSettings, int flags, BPackageUserState state, int userId) {
        BPackage bPackage;
        if (bPackageSettings == null || (bPackage = bPackageSettings.pkg) == null) {
            return null;
        }
        try {
            return generatePackageInfo(bPackage, flags, 0L, 0L, state, userId);
        } catch (Throwable unused) {
            return null;
        }
    }

    public static ActivityInfo generateActivityInfo(BPackage.Activity activity, int flags, BPackageUserState state, int userId) {
        if (!checkUseInstalledOrHidden(flags, state, activity.info.applicationInfo)) {
            return null;
        }
        ActivityInfo activityInfo = new ActivityInfo(activity.info);
        activityInfo.metaData = activity.metaData;
        activityInfo.processName = BPackageManagerService.fixProcessName(activityInfo.packageName, activityInfo.processName);
        activityInfo.applicationInfo = generateApplicationInfo(activity.owner, flags, state, userId);
        return activityInfo;
    }

    public static ServiceInfo generateServiceInfo(BPackage.Service service, int flags, BPackageUserState state, int userId) {
        if (!checkUseInstalledOrHidden(flags, state, service.info.applicationInfo)) {
            return null;
        }
        ServiceInfo serviceInfo = new ServiceInfo(service.info);
        serviceInfo.metaData = service.metaData;
        serviceInfo.processName = BPackageManagerService.fixProcessName(serviceInfo.packageName, serviceInfo.processName);
        serviceInfo.applicationInfo = generateApplicationInfo(service.owner, flags, state, userId);
        return serviceInfo;
    }

    public static ProviderInfo generateProviderInfo(BPackage.Provider provider, int flags, BPackageUserState state, int userId) {
        if (!checkUseInstalledOrHidden(flags, state, provider.info.applicationInfo)) {
            return null;
        }
        ProviderInfo providerInfo = new ProviderInfo(provider.info);
        if (providerInfo.authority == null) {
            return null;
        }
        providerInfo.metaData = provider.metaData;
        providerInfo.processName = BPackageManagerService.fixProcessName(providerInfo.packageName, providerInfo.processName);
        if ((flags & FileUtils.FileMode.MODE_ISUID) == 0) {
            providerInfo.uriPermissionPatterns = null;
        }
        providerInfo.applicationInfo = generateApplicationInfo(provider.owner, flags, state, userId);
        return providerInfo;
    }

    public static PermissionInfo generatePermissionInfo(BPackage.Permission permission, int flags) {
        if (permission == null) {
            return null;
        }
        if ((flags & 128) == 0) {
            return permission.info;
        }
        PermissionInfo permissionInfo = new PermissionInfo(permission.info);
        permissionInfo.metaData = permission.metaData;
        return permissionInfo;
    }

    public static InstrumentationInfo generateInstrumentationInfo(BPackage.Instrumentation instrumentation, int flags) {
        if (instrumentation == null) {
            return null;
        }
        if ((flags & 128) == 0) {
            return instrumentation.info;
        }
        InstrumentationInfo instrumentationInfo = new InstrumentationInfo(instrumentation.info);
        instrumentationInfo.metaData = instrumentation.metaData;
        return instrumentationInfo;
    }

    private static boolean isInstalledBySystem(BPackage bPackage) {
        return bPackage != null && bPackage.installOption != null
                && bPackage.installOption.isFlag(InstallOption.FLAG_SYSTEM);
    }

    /** ApplicationInfo of the real package installed on the device, or null. */
    private static ApplicationInfo getInstalledAppInfo(String packageName) {
        try {
            return BlackBoxCore.getPackageManager().getApplicationInfo(packageName, 0);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean hasExtractedLibs(File libDir) {
        String[] files = libDir.list();
        if (files == null) {
            return false;
        }
        for (String f : files) {
            if (f.endsWith(".so")) {
                return true;
            }
        }
        return false;
    }

    private static void copyHiddenField(ApplicationInfo from, ApplicationInfo to, String name) {
        try {
            Field field = ApplicationInfo.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(to, field.get(from));
        } catch (Throwable ignored) {
        }
    }

    public static ApplicationInfo generateApplicationInfo(BPackage bPackage, int flags, BPackageUserState state, int userId) {
        if (!checkUseInstalledOrHidden(flags, state, bPackage.applicationInfo)) {
            return null;
        }
        try {
            ApplicationInfo hostInfo = BlackBoxCore.getPackageManager().getApplicationInfo(BlackBoxCore.getHostPkg(), flags);
            String baseCodePath = bPackage.baseCodePath;
            if (bPackage.applicationInfo == null) {
                bPackage.applicationInfo = BlackBoxCore.getPackageManager().getPackageArchiveInfo(baseCodePath, 0).applicationInfo;
            }
            ApplicationInfo info = new ApplicationInfo(bPackage.applicationInfo);
            if ((flags & 128) != 0) {
                info.metaData = bPackage.mAppMetaData;
            }
            info.dataDir = BEnvironment.getDataDir(info.packageName, userId).getAbsolutePath();

            File appLibDir = BEnvironment.getAppLibDir(info.packageName);
            boolean bySystem = isInstalledBySystem(bPackage);
            if (!bySystem) {
                info.nativeLibraryDir = appLibDir.getAbsolutePath();
            } else {
                ApplicationInfo installed = getInstalledAppInfo(bPackage.packageName);
                if (installed != null && installed.splitSourceDirs != null && installed.splitSourceDirs.length > 0) {
                    info.splitNames = installed.splitNames;
                    info.splitSourceDirs = installed.splitSourceDirs;
                    info.splitPublicSourceDirs = installed.splitPublicSourceDirs != null
                            ? installed.splitPublicSourceDirs : installed.splitSourceDirs;
                    copyHiddenField(installed, info, "splitClassLoaderNames");
                    copyHiddenField(installed, info, "splitDependencies");
                }
                if (hasExtractedLibs(appLibDir)) {
                    info.nativeLibraryDir = appLibDir.getAbsolutePath();
                } else if (installed != null && installed.nativeLibraryDir != null) {
                    info.nativeLibraryDir = installed.nativeLibraryDir;
                }
            }

            info.processName = BPackageManagerService.fixProcessName(bPackage.packageName, info.packageName);
            info.publicSourceDir = baseCodePath;
            info.sourceDir = baseCodePath;
            info.uid = bPackage.mExtras.appId;
            if (BuildCompat.isL()) {
                ((ApplicationInfoLContext) BlackReflection.create(ApplicationInfoLContext.class, info, false))._set_primaryCpuAbi(Build.CPU_ABI);
                ((ApplicationInfoLContext) BlackReflection.create(ApplicationInfoLContext.class, info, false))._set_scanPublicSourceDir(((ApplicationInfoLContext) BlackReflection.create(ApplicationInfoLContext.class, hostInfo, false)).scanPublicSourceDir());
                ((ApplicationInfoLContext) BlackReflection.create(ApplicationInfoLContext.class, info, false))._set_scanSourceDir(((ApplicationInfoLContext) BlackReflection.create(ApplicationInfoLContext.class, hostInfo, false)).scanSourceDir());
            }
            if (BuildCompat.isN()) {
                info.deviceProtectedDataDir = BEnvironment.getDeDataDir(bPackage.packageName, userId).getAbsolutePath();
                ApplicationInfoNContext n = (ApplicationInfoNContext) BlackReflection.create(ApplicationInfoNContext.class, info, false);
                if (n._check_deviceEncryptedDataDir() != null) {
                    n._set_deviceEncryptedDataDir(info.deviceProtectedDataDir);
                }
                if (n._check_credentialEncryptedDataDir() != null) {
                    n._set_credentialEncryptedDataDir(info.dataDir);
                }
                if (n._check_deviceProtectedDataDir() != null) {
                    n._set_deviceProtectedDataDir(info.deviceProtectedDataDir);
                }
                if (n._check_credentialProtectedDataDir() != null) {
                    n._set_credentialProtectedDataDir(info.dataDir);
                }
            }
            fixJar(info);
            return info;
        } catch (Exception unused) {
            return null;
        }
    }

    private static boolean checkUseInstalledOrHidden(int flags, BPackageUserState state, ApplicationInfo applicationInfo) {
        return !AppSystemEnv.isBlackPackage(applicationInfo.packageName) && state.installed && !state.hidden;
    }

    private static void fixJar(ApplicationInfo applicationInfo) {
        HashSet<String> set = new HashSet<>();
        if (!BuildCompat.isQ()) {
            set.add("/system/framework/org.apache.http.legacy.boot.jar");
        } else if (FileUtils.isExist("/system/framework/org.apache.http.legacy.jar")) {
            set.add("/system/framework/org.apache.http.legacy.jar");
        } else {
            set.add("/system/framework/org.apache.http.legacy.boot.jar");
        }
        applicationInfo.sharedLibraryFiles = set.toArray(new String[0]);
    }

    public static Resources getResources(Context context, ApplicationInfo applicationInfo) {
        BPackageSettings ps = BPackageManagerService.get().getBPackageSetting(applicationInfo.packageName);
        if (ps == null) {
            return null;
        }
        AssetManager assets = ((AssetManagerStatic) BlackReflection.create(AssetManagerStatic.class, null, false))._new();
        AssetManagerContext assetsCtx = (AssetManagerContext) BlackReflection.create(AssetManagerContext.class, assets, false);
        assetsCtx.addAssetPath(ps.pkg.baseCodePath);
        if (isInstalledBySystem(ps.pkg)) {
            ApplicationInfo installed = getInstalledAppInfo(ps.pkg.packageName);
            if (installed != null && installed.splitSourceDirs != null) {
                for (String split : installed.splitSourceDirs) {
                    if (split != null) {
                        try {
                            assetsCtx.addAssetPath(split);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
        Resources resources = context.getResources();
        return new Resources(assets, resources.getDisplayMetrics(), resources.getConfiguration());
    }

    public static PackageInfo generatePackageInfo(BPackage bPackage, int flags, long firstInstallTime, long lastUpdateTime, BPackageUserState state, int userId) {
        if (!checkUseInstalledOrHidden(flags, state, bPackage.applicationInfo)) {
            return null;
        }
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = bPackage.packageName;
        packageInfo.versionCode = bPackage.mVersionCode;
        packageInfo.versionName = bPackage.mVersionName;
        packageInfo.sharedUserId = bPackage.mSharedUserId;
        packageInfo.sharedUserLabel = bPackage.mSharedUserLabel;
        packageInfo.applicationInfo = generateApplicationInfo(bPackage, flags, state, userId);
        packageInfo.firstInstallTime = firstInstallTime;
        packageInfo.lastUpdateTime = lastUpdateTime;
        if (!bPackage.requestedPermissions.isEmpty()) {
            String[] perms = new String[bPackage.requestedPermissions.size()];
            bPackage.requestedPermissions.toArray(perms);
            packageInfo.requestedPermissions = perms;
        }
        if ((flags & 256) != 0) {
            packageInfo.gids = new int[0];
        }
        if ((flags & 16384) != 0) {
            ArrayList<ConfigurationInfo> configs = bPackage.configPreferences;
            int size = configs != null ? configs.size() : 0;
            if (size > 0) {
                ConfigurationInfo[] arr = new ConfigurationInfo[size];
                packageInfo.configPreferences = arr;
                bPackage.configPreferences.toArray(arr);
            }
            ArrayList<FeatureInfo> features = bPackage.reqFeatures;
            int size2 = features != null ? features.size() : 0;
            if (size2 > 0) {
                FeatureInfo[] arr = new FeatureInfo[size2];
                packageInfo.reqFeatures = arr;
                bPackage.reqFeatures.toArray(arr);
            }
        }
        if ((flags & 1) != 0) {
            packageInfo.activities = null;
            int size = bPackage.activities.size();
            if (size > 0) {
                int n = 0;
                ActivityInfo[] arr = new ActivityInfo[size];
                for (int i = 0; i < size; i++) {
                    arr[n++] = generateActivityInfo(bPackage.activities.get(i), flags, state, userId);
                }
                packageInfo.activities = (ActivityInfo[]) ArrayUtils.trimToSize(arr, n);
            }
        }
        if ((flags & 2) != 0) {
            packageInfo.receivers = null;
            int size = bPackage.receivers.size();
            if (size > 0) {
                int n = 0;
                ActivityInfo[] arr = new ActivityInfo[size];
                for (int i = 0; i < size; i++) {
                    arr[n++] = generateActivityInfo(bPackage.receivers.get(i), flags, state, userId);
                }
                packageInfo.receivers = (ActivityInfo[]) ArrayUtils.trimToSize(arr, n);
            }
        }
        if ((flags & 4) != 0) {
            packageInfo.services = null;
            int size = bPackage.services.size();
            if (size > 0) {
                int n = 0;
                ServiceInfo[] arr = new ServiceInfo[size];
                for (int i = 0; i < size; i++) {
                    ServiceInfo si = generateServiceInfo(bPackage.services.get(i), flags, state, userId);
                    if (si != null) {
                        if ((flags & 128) != 0) {
                            if (si.metaData != null) {
                                arr[n++] = si;
                            }
                        } else {
                            arr[n++] = si;
                        }
                    }
                }
                packageInfo.services = (ServiceInfo[]) ArrayUtils.trimToSize(arr, n);
            }
        }
        if ((flags & 8) != 0) {
            packageInfo.providers = null;
            int size = bPackage.providers.size();
            if (size > 0) {
                int n = 0;
                ProviderInfo[] arr = new ProviderInfo[size];
                for (int i = 0; i < size; i++) {
                    ProviderInfo pi = generateProviderInfo(bPackage.providers.get(i), flags, state, userId);
                    if (pi != null) {
                        arr[n++] = pi;
                    }
                }
                packageInfo.providers = (ProviderInfo[]) ArrayUtils.trimToSize(arr, n);
            }
        }
        if ((flags & 16) != 0) {
            packageInfo.instrumentation = null;
            int size = bPackage.instrumentation.size();
            if (size > 0) {
                packageInfo.instrumentation = new InstrumentationInfo[size];
                for (int i = 0; i < size; i++) {
                    packageInfo.instrumentation[i] = generateInstrumentationInfo(bPackage.instrumentation.get(i), flags);
                }
            }
        }
        if ((flags & 4096) != 0) {
            packageInfo.permissions = null;
            int size = bPackage.permissions.size();
            if (size > 0) {
                packageInfo.permissions = new PermissionInfo[size];
                for (int i = 0; i < size; i++) {
                    packageInfo.permissions[i] = generatePermissionInfo(bPackage.permissions.get(i), flags);
                }
            }
            packageInfo.requestedPermissions = null;
            int size2 = bPackage.requestedPermissions.size();
            if (size2 > 0) {
                packageInfo.requestedPermissions = new String[size2];
                packageInfo.requestedPermissionsFlags = new int[size2];
                for (int i = 0; i < size2; i++) {
                    String permission = bPackage.requestedPermissions.get(i);
                    packageInfo.requestedPermissions[i] = permission;
                    if (TARGET_PACKAGE.equals(bPackage.packageName)
                            && android.Manifest.permission.INTERNET.equals(permission)) {
                        packageInfo.requestedPermissionsFlags[i] |= PackageInfo.REQUESTED_PERMISSION_GRANTED;
                    }
                }
            }
        }
        PackageInfo installedInfo = null;
        try {
            installedInfo = BlackBoxCore.getContext().getPackageManager().getPackageInfo(bPackage.packageName, flags);
        } catch (PackageManager.NameNotFoundException unused) {
        } catch (Throwable unused) {
        }
        if (installedInfo != null && isInstalledBySystem(bPackage)) {
            packageInfo.splitNames = installedInfo.splitNames;
            packageInfo.splitRevisionCodes = installedInfo.splitRevisionCodes;
        }
        if ((flags & 64) != 0) {
            if (installedInfo == null) {
                packageInfo.signatures = bPackage.mSignatures;
            } else {
                packageInfo.signatures = installedInfo.signatures;
            }
        }
        if (BuildCompat.isPie() && (flags & 134217728) != 0) {
            if (installedInfo == null) {
                PackageParser.SigningDetails signingDetails = PackageParser.SigningDetails.UNKNOWN;
                ((PackageParserSigningDetailsContext) BlackReflection.create(PackageParserSigningDetailsContext.class, signingDetails, false))._set_signatures(bPackage.mSigningDetails.signatures);
                packageInfo.signingInfo = ((SigningInfoStatic) BlackReflection.create(SigningInfoStatic.class, null, false))._new(signingDetails);
            } else {
                packageInfo.signingInfo = installedInfo.signingInfo;
            }
        }
        return packageInfo;
    }
}
