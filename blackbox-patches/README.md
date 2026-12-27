# Bcore (BlackBox) Android 17 & IGG Account Sign-In Patches

`app/libs/Bcore-release.aar` is **not** a stock build. It is built from
[ALEX5402/NewBlackbox](https://github.com/ALEX5402/NewBlackbox) with the patches below to fix
Android 17 (API 37), early-startup, and IGG Account sign-in bugs in *Doomsday: Last Survivors*
(`com.igg.android.doomsdaylastsurvivors`):

1. **`PackageInfoList` return-type mismatch on Android 17 (`IPackageManager.getInstalledPackages`)**
   - On Android 17, `IPackageManager.getInstalledPackages(long flags, int userId)` was changed to
     return `android.content.pm.PackageInfoList` (a `final` subclass of `android.content.pm.ParceledListSlice`)
     instead of `ParceledListSlice`.
   - Fixed in `ParceledListSliceCompat`, `ClassInvocationStub`, and `IPackageManagerProxy` by
     checking if the hooked method's return type is a `ParceledListSlice` subclass (such as
     `PackageInfoList`) and instantiating that subclass via its `(List)` constructor.

2. **`android.app.IBinderSession` package in `IServiceConnection.connected` on Android 17**
   - Android 17 changed `android.app.IServiceConnection.connected` to the 4-argument signature:
     `void connected(ComponentName, IBinder, android.app.IBinderSession, boolean)`.
   - Fixed by moving the compile-time stub to `android.app.IBinderSession` and updating
     `ServiceConnectionDelegate` and `IServiceConnectionSessionO`.

3. **Null `BActivityThread.getApplication()` in `IActivityManagerProxy$BroadcastIntent` & `InnerReceiverDelegate`**
   - Fixed by falling back to `BlackBoxCore.getContext().getClassLoader()` when
     `BActivityThread.getApplication()` is `null`.

4. **`HCallbackProxy.handleLaunchActivity` skipping `ActivityClientRecord` & `IActivityClientProxy` on Android 13–17 (`BuildCompat.isTiramisu()`)**
   - On Android 12+ (`BuildCompat.isS()`), `LaunchActivityItem.preExecute()` creates an
     `ActivityClientRecord` in `ActivityThread.mLaunchingActivities` before `H.handleMessage` runs.
   - Stock `HCallbackProxy` had an `if (BuildCompat.isTiramisu()) ... else if (BuildCompat.isS()) ...`
     branch that skipped updating the `ActivityClientRecord` in `ActivityThread.getLaunchingActivity(token)`
     and skipped injecting `IActivityClientProxy` (`checkActivityClient()`) on Android 13–17!
     Additionally, on Android 15–17 `ClientTransaction.mActivityCallbacks` can be accessed via
     `getTransactionItems()`.
   - This broke secondary Activity launches used by IGG Settings / Account Sign-In
     (`CommonWebAppController`, `WebActivity`, `GPCPassportWebViewActivity`, `UniWebViewProxyActivity`).
   - Fixed in `HCallbackProxy` so Android 13–17 updates both `LaunchActivityItem` and the
     `ActivityClientRecord` in `mLaunchingActivities`, and always calls `checkActivityClient()`.

5. **`BPackageManagerService.queryIntentActivities` returning `EMPTY_LIST` when `intent.getPackage() == null` & missing `IPackageManagerProxy` query hooks**
   - Stock `BPackageManagerService.queryIntentActivities(Intent, int, String, int)` returned
     `Collections.EMPTY_LIST` whenever `intent.getComponent() == null` and `intent.getPackage() == null`
     instead of calling `mComponentResolver.queryActivities(intent, resolvedType, flags, userId)`.
   - Fixed `BPackageManagerService.queryIntentActivities` and added `queryIntentActivities` and
     `queryIntentServices` hooks to `IPackageManagerProxy` (with host PackageManager fallback for
     external browser / CustomTabs intents).

6. **`WebViewProxy` User-Agent modification (`" BlackBox"`) and third-party cookies for IGG Passport login**
   - Stock `WebViewProxy$Constructor` appended `" BlackBox"` to the WebView User-Agent string,
     which causes IGG Passport / anti-bot / OAuth login pages to reject sign-in, and created a new
     `webview_<userId>_<pid>` folder on every process start.
   - Fixed `WebViewProxy` to preserve the standard Android WebView User-Agent and enable
     `CookieManager.setAcceptCookie(true)` and `CookieManager.setAcceptThirdPartyCookies(webView, true)`
     for IGG Passport cross-domain login sessions.

7. **`AppSystemEnv` system/browser/GMS package visibility**
   - Added Chrome/CustomTabs browsers (`com.android.chrome`, `com.huawei.browser`, `com.hihonor.baidu.browser`,
     etc.), Google Play Services (`com.google.android.gms`, `com.google.android.gsf`, `com.android.vending`),
     and Honor/Huawei ID packages to `AppSystemEnv.sSystemPackages` so external browser / CustomTabs / OAuth
     checks succeed inside the virtual environment.

8. **Cloned-app `INTERNET` permission reporting for WebView**
   - Cloned packages are not registered in the host PackageManager, so IGG's package-name permission
     check could report `INTERNET` as denied. The app then put its login WebView into cache-only mode,
     producing `net::ERR_CACHE_MISS` even though the host had network access.
   - On Android 14+ `Context.checkPermission` does not call `ActivityManager.checkPermission`; the
     framework's `PermissionManager.checkPermissionUncached` calls `checkPermissionForDevice` with the
     virtual uid (10001), which the host does not know. It does not go through `permissionmgr` either.
   - `IActivityManagerProxy$checkPermission` now also answers `checkPermissionForDevice` (via
     `@ProxyMethods`), and a new `IPermissionManagerProxy` covers the package-name checks
     (`checkPermission`/`checkUidPermission`) used by `PackageManager` callers.
   - `NetworkPermissionCompat.install()` disables the framework permission cache and installs that
     proxy, so the denial result cannot be cached across the start-up window.
   - The permission hooks and generated `PackageInfo` now report only the declared `INTERNET` permission
     as granted for the Doomsday clone.

9. **`NullPointerException` in `BPackageManager.getLaunchIntentForPackage` after the host app updates**
   - Symptom: deployed slots show `Ready · Launch`, but tapping Launch toasts
     `Attempt to read from field 'java.lang.String android.content.pm.PackageItemInfo.packageName'
     on a null object reference` in `BPackageManager.getLaunchIntentForPackage(String, int)`.
   - Cause: when the installed host APK path differs from `pkg.baseCodePath` stored in `package.conf`
     (for example after a Play Store update of the game), `Settings.updatePackageLP` calls
     `reInstallBySystem()`, which builds a replacement `BPackage` through `getPackageLPw()` before
     the package is registered in `mPackages`. The replacement `BPackage.mExtras` therefore points at
     a temporary `BPackageSettings` with an empty `userState`. After `updatePackageLP` saves the old
     settings (with the new `pkg`), `mPackages` reports every slot as installed, but
     `ComponentResolver$ActivityIntentResolver.newResult` reads `owner.mExtras`, gets an empty
     `userState`, and `PackageManagerCompat.generateActivityInfo` returns `null`. The activity is still
     put into the resolve list with `activityInfo == null`, and `getLaunchIntentForPackage()` throws
     on `ResolveInfo.activityInfo.packageName`. The `pkg.mExtras` link stays broken until the next
     black-process start re-reads the updated `package.conf`.
   - Fixed in `BPackageManagerService`: after every `mSettings.scanPackage()` (`systemReady()`, the
     `PACKAGE_ADDED`/`PACKAGE_REMOVED` receiver and `installPackageAsUserLocked()`) `rebindPackageExtras()`
     sets `ps.pkg.mExtras = ps` for all stored packages. In addition, `queryIntentActivities()` passes its
     results through `filterResolvedActivities()` so entries with a `null` `activityInfo` are never
     returned to callers (they then fall through to the fallback path instead of crashing).

## Rebuilding the AAR

The upstream engine is not checked out in this repository, so `app/libs/Bcore-release.aar` is
patched by compiling the replacement classes against its own `classes.jar` and swapping them in:

```sh
blackbox-patches/apply-to-aar.sh
```

The script needs a JDK (`JAVA_HOME`, or Android Studio's `jbr`), an SDK platform jar (`ANDROID_JAR`,
otherwise auto-detected from `ANDROID_HOME`/`~/Android/Sdk`) and `zip`. It compiles
`src/.../IPackageManagerProxy.java`, `src/.../BPackageManagerService.java`,
`hooks/IActivityManagerProxy.java`, `hooks/IPermissionManagerProxy.java` and
`hooks/NetworkPermissionCompat.java`, replaces those classes inside `classes.jar`, repacks the AAR
and fails if a patch marker (the `INTERNET` grant or the package-extras rebind) is missing from the
shipped bytecode.

The ActivityManager grant is a single hook class rather than a rebuild of that proxy:
`src/.../IActivityManagerProxy.java` targets a different engine revision (it imports `BR`-prefixed
reflection wrappers and overrides `protected` members that are `public` in this AAR), so only its
`checkPermission` inner class is replaced, which the proxy discovers through `@ProxyMethod`.

Two constraints apply to every replacement **hook** class (the classes discovered by
`ClassInvocationStub.injectHook()`):
- `ClassInvocationStub.injectHook()` binds hooks from `getClass().getDeclaredClasses()` of the
  **stock** outer class, whose `InnerClasses` table lists only the original inner classes. A new
  nested class is never scanned, so extra method names must ride on an existing class through
  `@ProxyMethods` (as `checkPermissionForDevice` does).
- Hooks must be self-contained. Touching a private field or method of the enclosing class compiles
  to a synthetic `access$NNN` accessor that the stock outer class does not contain, which fails at
  runtime with `NoSuchMethodError`.

Whole-class service replacements such as `BPackageManagerService` (and its `BPackageManagerService$1`
receiver) are not scanned as hooks, so they are compiled and swapped together as a pair and may add
private helpers and synthetic accessors.

## Files

| File | Change |
| --- | --- |
| `src/top/niunaijun/blackbox/utils/compat/ParceledListSliceCompat.java` | adds `create(Method, List)` and `coerceReturnType(Method, Object)` to instantiate `ParceledListSlice` subclasses such as `android.content.pm.PackageInfoList` on Android 17 |
| `src/top/niunaijun/blackbox/fake/hook/ClassInvocationStub.java` | passes hook return values through `ParceledListSliceCompat.coerceReturnType(method, result)` |
| `src/top/niunaijun/blackbox/fake/hook/MethodHook.java` | base hook contract |
| `src/top/niunaijun/blackbox/fake/service/HCallbackProxy.java` | updates both `LaunchActivityItem` and `ActivityClientRecord` (`getLaunchingActivity`) and calls `checkActivityClient()` on Android 12–17; supports `getTransactionItems()` fallback |
| `src/top/niunaijun/blackbox/fake/service/WebViewProxy.java` | preserves standard WebView User-Agent (removes `" BlackBox"`) and enables 1st/3rd-party cookies for IGG Passport login |
| `src/top/niunaijun/blackbox/core/system/pm/BPackageManagerService.java` | fixes `queryIntentActivities` when `intent.getPackage() == null` to query `mComponentResolver.queryActivities`; re-binds `pkg.mExtras` after `Settings.scanPackage()` and filters resolved activities with a null `activityInfo` so launches keep working after an APK update |
| `src/top/niunaijun/blackbox/core/system/pm/PackageManagerCompat.java` | marks `INTERNET` as granted in generated `PackageInfo` for the Doomsday clone |
| `src/top/niunaijun/blackbox/core/env/AppSystemEnv.java` | allows browser, CustomTabs, GMS, and Honor/Huawei ID packages in `isOpenPackage` |
| `src/top/niunaijun/blackbox/fake/service/IPackageManagerProxy.java` | hooks activity/service queries and reports the declared `INTERNET` permission granted only for the Doomsday clone |
| `src/top/niunaijun/blackbox/fake/service/IActivityManagerProxy.java` | guards null app class loaders and grants the Doomsday clone's `INTERNET` check through both ActivityManager permission paths |
| `hooks/IActivityManagerProxy.java` | replacement `checkPermission` inner class that also answers `checkPermissionForDevice` (Android 14+ path) and keeps the audio/storage grants |
| `hooks/IPermissionManagerProxy.java` | `permissionmgr` stub granting `INTERNET` on `checkPermission`/`checkUidPermission`/`checkDevicePermission` |
| `hooks/NetworkPermissionCompat.java` | disables the framework permission cache and installs `IPermissionManagerProxy` in every clone process |
| `src/top/niunaijun/blackbox/fake/delegate/InnerReceiverDelegate.java` | guards `BlackBoxCore.getApplication()` against `null` in `performReceive` |
| `src/top/niunaijun/blackbox/fake/delegate/ServiceConnectionDelegate.java` | implements `connected(ComponentName, IBinder, android.app.IBinderSession, boolean)` and forwards via `BRIServiceConnectionSessionO` |
| `src/black/android/app/IServiceConnectionSessionO.java` | black-reflection interface for 4-arg `IServiceConnection.connected` using `android.app.IBinderSession` |
| `src/android/app/IBinderSession.java` | compile-time stub for the `@hide` platform `android.app.IBinderSession` interface |
