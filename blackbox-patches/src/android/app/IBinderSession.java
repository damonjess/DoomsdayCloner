package android.app;

import android.os.IInterface;

/**
 * Compile-time stub for the hidden platform AIDL interface introduced in Android 17 (API 37).
 *
 * At runtime the boot classpath always wins for android.* names, so on an Android 17 device
 * this stub is never loaded and the real android.app.IBinderSession is used instead. It only
 * exists so Bcore can declare the four-argument IServiceConnection.connected override with the
 * exact JVM method descriptor expected by android.app.IServiceConnection$Stub.onTransact.
 */
public interface IBinderSession extends IInterface {
}
