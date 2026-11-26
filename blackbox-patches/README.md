# Bcore (BlackBox) Android 17 patch

`app/libs/Bcore-release.aar` is **not** a stock build. It is built from
[ALEX5402/NewBlackbox](https://github.com/ALEX5402/NewBlackbox) with the patches below to fix
three Android 17 (API 37) and early-startup bugs that prevented *Doomsday: Last Survivors*
(`com.igg.android.doomsdaylastsurvivors`) from loading past its initial splash screen:

1. **`PackageInfoList` return-type mismatch on Android 17 (`IPackageManager.getInstalledPackages`)**
   - On Android 17, `IPackageManager.getInstalledPackages(long flags, int userId)` was changed to
     return `android.content.pm.PackageInfoList` (a `final` subclass of `android.content.pm.ParceledListSlice`)
     instead of `ParceledListSlice`.
   - When the game ran `IGGSdkLogin:QuickLogin` -> `GooglePGSManager.GetGooglePGSAuthenticationProfile`
     -> `GPCGooglePGSHelper.hasInstalled` -> `ApplicationPackageManager.getInstalledPackages`,
     Bcore's `IPackageManagerProxy$GetInstalledPackages` returned a plain `ParceledListSlice`,
     causing `$Proxy.getInstalledPackages` to throw:
     ```
     java.lang.ClassCastException: Couldn't convert result of type
     android.content.pm.ParceledListSlice to android.content.pm.PackageInfoList
     ```
     This uncaught exception aborted the Unity `QuickLogin` flow on the main thread, leaving the
     game permanently stuck on the initial loading screen (`Ver: 1.63.0`).
   - Fixed in `ParceledListSliceCompat`, `ClassInvocationStub`, and `IPackageManagerProxy` by
     checking if the hooked method's return type is a `ParceledListSlice` subclass (such as
     `PackageInfoList`) and instantiating that subclass via its `(List)` constructor.

2. **`android.app.IBinderSession` package in `IServiceConnection.connected` on Android 17**
   - Android 17 changed `android.app.IServiceConnection.connected` to the 4-argument signature:
     `void connected(ComponentName, IBinder, android.app.IBinderSession, boolean)`.
   - The previous compile-time stub placed `IBinderSession` in `android.os.IBinderSession` instead
     of `android.app.IBinderSession`, so the method descriptor on `ServiceConnectionDelegate` did
     not match the platform `IServiceConnection$Stub.onTransact` dispatch and every bound service
     callback threw `AbstractMethodError` on the binder thread.
   - Fixed by moving the compile-time stub to `android.app.IBinderSession` and updating
     `ServiceConnectionDelegate` and `IServiceConnectionSessionO`.

3. **Null `BActivityThread.getApplication()` in `IActivityManagerProxy$BroadcastIntent` & `InnerReceiverDelegate`**
   - During `LoadedApk.makeApplication`, the game's `BwbxUtil` spawns a background thread inside
     `attachBaseContext()` that calls `Context.sendBroadcast()` (`BwbxUtil.sendDownloadProportionInfo`)
     before `makeApplication()` returns and assigns `mInitialApplication`.
   - `IActivityManagerProxy$BroadcastIntent.hook` called `BActivityThread.getApplication().getClassLoader()`
     without a null check, throwing `NullPointerException`.
   - Fixed by falling back to `BlackBoxCore.getContext().getClassLoader()` when
     `BActivityThread.getApplication()` is `null`.

## Files

| File | Change |
| --- | --- |
| `src/top/niunaijun/blackbox/utils/compat/ParceledListSliceCompat.java` | adds `create(Method, List)` and `coerceReturnType(Method, Object)` to instantiate `ParceledListSlice` subclasses such as `android.content.pm.PackageInfoList` on Android 17 |
| `src/top/niunaijun/blackbox/fake/hook/ClassInvocationStub.java` | passes hook return values through `ParceledListSliceCompat.coerceReturnType(method, result)` |
| `src/top/niunaijun/blackbox/fake/service/IPackageManagerProxy.java` | uses `ParceledListSliceCompat.create(method, list)` in `GetInstalledPackages` and `GetInstalledApplications` |
| `src/top/niunaijun/blackbox/fake/service/IActivityManagerProxy.java` | guards `BActivityThread.getApplication()` against `null` in `BroadcastIntent.hook` |
| `src/top/niunaijun/blackbox/fake/delegate/InnerReceiverDelegate.java` | guards `BlackBoxCore.getApplication()` against `null` in `performReceive` |
| `src/top/niunaijun/blackbox/fake/delegate/ServiceConnectionDelegate.java` | implements `connected(ComponentName, IBinder, android.app.IBinderSession, boolean)` and forwards via `BRIServiceConnectionSessionO` |
| `src/black/android/app/IServiceConnectionSessionO.java` | black-reflection interface for 4-arg `IServiceConnection.connected` using `android.app.IBinderSession` |
| `src/android/app/IBinderSession.java` | compile-time stub for the `@hide` platform `android.app.IBinderSession` interface |

## Rebuild

```bash
git clone --depth 1 https://github.com/ALEX5402/NewBlackbox.git
cd NewBlackbox

# 1. apply the files from src/ over Bcore/src/main/java/
cp -r <repo>/blackbox-patches/src/. Bcore/src/main/java/

# 2. this machine only has NDK 27; the project pins 29
sed -i 's/ndkVersion = "29.0.13846066"/ndkVersion = "27.0.12077973"/' Bcore/build.gradle

# 3. keep the override: there is no Java call site for it, so R8 would strip it
cat >> Bcore/proguard-rules.pro <<'EOF'
-keep class top.niunaijun.blackbox.fake.delegate.ServiceConnectionDelegate {
    void connected(...);
}
EOF

# 4. JDK 21 (Gradle 8.14 fails to configure :black-reflection on JDK 25)
JAVA_HOME=/path/to/jdk21 ANDROID_HOME=/path/to/sdk ./gradlew :Bcore:assembleRelease

# 5. Bcore's project deps are not bundled into the AAR, so merge them into classes.jar
#    (black-reflection.jar from black-reflection/build/libs, FreeReflection from the
#    Gradle cache), then repack the .aar and copy to app/libs/Bcore-release.aar
```
