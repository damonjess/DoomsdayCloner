# Bcore (BlackBox) Android 17 patch

`app/libs/Bcore-release.aar` is **not** a stock build. It is built from
[ALEX5402/NewBlackbox](https://github.com/ALEX5402/NewBlackbox) with the patch below,
because the stock AAR aborts every virtualised game on Android 17:

```
signal 6 (SIGABRT)
Abort message: 'Uncaught exception in TransactionCompletedListener.
java.lang.AbstractMethodError: abstract method
"void android.app.IServiceConnection.connected(android.content.ComponentName,
 android.os.IBinder, android.app.IBinderSession, boolean)"
on receiver java.lang.Class<top.niunaijun.blackbox.fake.delegate.ServiceConnectionDelegate>'
    at android.app.IServiceConnection$Stub.onTransact(IServiceConnection.java:90)
```

Android 17 added an `IBinderSession` parameter to the `IServiceConnection` callback. The
platform `Stub.onTransact` dispatches the four-argument transaction, the old delegate only
implemented the three-argument one, so the binder thread raises `AbstractMethodError` and
the sandboxed process kills itself.

## Files

| File | Change |
| --- | --- |
| `src/top/niunaijun/blackbox/fake/delegate/ServiceConnectionDelegate.java` | adds `connected(ComponentName, IBinder, IBinderSession, boolean)` and forwards it, falling back to the old path below API 37 |
| `src/black/android/app/IServiceConnectionSessionO.java` | new black-reflection stub for the four-argument method (kept separate so name+parameter resolution stays unambiguous) |
| `src/android/os/IBinderSession.java` | compile-time stub for the `@hide` platform type; the boot classpath supplies the real class at runtime |

`android.os.IBinderSession` is hidden, so it is not in `android.jar`; the stub exists only so
the override compiles, and is shadowed by the framework on device.

The delegate's new method is intentionally **not** annotated `@Override`: the compile-time
`android.app.IServiceConnection` comes from Bcore's own AIDL and predates Android 17, but at
runtime the superclass is the platform `Stub`, which is satisfied by the matching descriptor.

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
#    Gradle cache), then repack the .aar
```

Step 5 result is copied over `app/libs/Bcore-release.aar`.

## Verified

Compiled class contains all three callbacks:

```
public void connected(android.content.ComponentName, android.os.IBinder);
public void connected(android.content.ComponentName, android.os.IBinder, android.os.IBinderSession, boolean);
public void connected(android.content.ComponentName, android.os.IBinder, boolean);
```

On the Honor BKQ-N49 (Android 17) the `IServiceConnection.connected` crash count in
`dumpsys dropbox` stayed at 167 across a full launch after the patch, and the clone no
longer SIGABRTs on service binding.
