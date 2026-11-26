# Android 17's platform IServiceConnection.Stub dispatches a four-argument connected()
# with an IBinderSession. There is no Java call site, so keep the override from being stripped.
-keep class top.niunaijun.blackbox.fake.delegate.ServiceConnectionDelegate {
    void connected(...);
}
