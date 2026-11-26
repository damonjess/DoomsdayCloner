package black.android.app;

import android.app.IBinderSession;
import android.content.ComponentName;
import android.os.IBinder;

import top.niunaijun.blackreflection.annotation.BClassName;
import top.niunaijun.blackreflection.annotation.BMethod;

/**
 * Android 17 (API 37) changed IServiceConnection to
 * connected(ComponentName, IBinder, android.app.IBinderSession, boolean).
 * Kept separate from {@link IServiceConnectionO} so method resolution by name+params stays unambiguous.
 */
@BClassName("android.app.IServiceConnection")
public interface IServiceConnectionSessionO {
    @BMethod
    void connected(ComponentName ComponentName0, IBinder IBinder1, IBinderSession IBinderSession2, boolean boolean3);
}
