package android.os;

import android.os.Parcel;
import android.os.Parcelable;

/**
 * Compile-time stub for the hidden platform type introduced in Android 17 (API 37).
 *
 * At runtime the boot classpath always wins for android.* names, so on an Android 17 device
 * this class is never loaded and the real android.os.IBinderSession is used instead. It only
 * exists so Bcore can declare the four-argument IServiceConnection.connected override.
 */
public class IBinderSession implements Parcelable {

    public IBinderSession() {
    }

    protected IBinderSession(Parcel in) {
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
    }

    public static final Parcelable.Creator<IBinderSession> CREATOR = new Parcelable.Creator<IBinderSession>() {
        @Override
        public IBinderSession createFromParcel(Parcel source) {
            return new IBinderSession(source);
        }

        @Override
        public IBinderSession[] newArray(int size) {
            return new IBinderSession[size];
        }
    };
}
