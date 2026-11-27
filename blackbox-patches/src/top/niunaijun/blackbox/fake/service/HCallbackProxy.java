package top.niunaijun.blackbox.fake.service;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import black.android.app.ActivityClientActivityClientControllerSingletonContext;
import black.android.app.ActivityClientContext;
import black.android.app.ActivityClientStatic;
import black.android.app.ActivityManagerNativeStatic;
import black.android.app.ActivityThreadActivityClientRecordContext;
import black.android.app.ActivityThreadContext;
import black.android.app.ActivityThreadCreateServiceDataContext;
import black.android.app.ActivityThreadHStatic;
import black.android.app.IActivityManagerContext;
import black.android.app.servertransaction.ClientTransactionContext;
import black.android.app.servertransaction.LaunchActivityItemContext;
import black.android.os.HandlerContext;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.IInjectHook;
import top.niunaijun.blackbox.proxy.ProxyManifest;
import top.niunaijun.blackbox.proxy.record.ProxyActivityRecord;
import top.niunaijun.blackbox.utils.Slog;
import top.niunaijun.blackbox.utils.compat.BuildCompat;
import top.niunaijun.blackreflection.BlackReflection;
import top.niunaijun.blackreflection.utils.ClassUtil;

public class HCallbackProxy implements IInjectHook, Handler.Callback {
    public static final String TAG = "HCallbackStub";
    private Handler.Callback mOtherCallback;
    private final AtomicBoolean mBeing = new AtomicBoolean(false);

    private Handler.Callback getHCallback() {
        return BlackReflection.create(HandlerContext.class, getH(), false).mCallback();
    }

    private Handler getH() {
        Object currentActivityThread = BlackBoxCore.mainThread();
        return BlackReflection.create(ActivityThreadContext.class, currentActivityThread, false).mH();
    }

    @Override
    public void injectHook() {
        mOtherCallback = getHCallback();
        if (mOtherCallback != null && (mOtherCallback == this || mOtherCallback.getClass().getName().equals(getClass().getName()))) {
            mOtherCallback = null;
        }
        BlackReflection.create(HandlerContext.class, getH(), false)._set_mCallback(this);
    }

    @Override
    public boolean isBadEnv() {
        Handler.Callback hCallback = getHCallback();
        return hCallback != null && hCallback != this;
    }

    @Override
    public boolean handleMessage(Message msg) {
        if (!mBeing.getAndSet(true)) {
            try {
                if (BuildCompat.isPie()) {
                    if (msg.what == BlackReflection.create(ActivityThreadHStatic.class, null, false).EXECUTE_TRANSACTION()) {
                        if (handleLaunchActivity(msg.obj)) {
                            getH().sendMessageAtFrontOfQueue(Message.obtain(msg));
                            return true;
                        }
                    }
                } else {
                    if (msg.what == BlackReflection.create(ActivityThreadHStatic.class, null, false).LAUNCH_ACTIVITY()) {
                        if (handleLaunchActivity(msg.obj)) {
                            getH().sendMessageAtFrontOfQueue(Message.obtain(msg));
                            return true;
                        }
                    }
                }
                if (msg.what == BlackReflection.create(ActivityThreadHStatic.class, null, false).CREATE_SERVICE()) {
                    return handleCreateService(msg.obj);
                }
                if (mOtherCallback != null) {
                    return mOtherCallback.handleMessage(msg);
                }
                return false;
            } finally {
                mBeing.set(false);
            }
        }
        return false;
    }

    private Object getLaunchActivityItem(Object clientTransaction) {
        ClientTransactionContext transactionContext = BlackReflection.create(ClientTransactionContext.class, clientTransaction, false);
        List<Object> items = transactionContext.mActivityCallbacks();
        if (items == null) {
            try {
                Method getTransactionItems = clientTransaction.getClass().getMethod("getTransactionItems");
                getTransactionItems.setAccessible(true);
                Object list = getTransactionItems.invoke(clientTransaction);
                if (list instanceof List) {
                    items = (List<Object>) list;
                }
            } catch (Throwable ignored) {
            }
        }
        if (items == null) {
            Slog.e(TAG, "mActivityCallbacks is null for clientTransaction: " + clientTransaction);
            return null;
        }
        String launchActivityItemClassName = ClassUtil.classReady(LaunchActivityItemContext.class).getName();
        for (Object item : items) {
            if (item != null && launchActivityItemClassName.equals(item.getClass().getCanonicalName())) {
                return item;
            }
        }
        return null;
    }

    private boolean handleLaunchActivity(Object client) {
        Object r;
        if (BuildCompat.isPie()) {
            r = getLaunchActivityItem(client);
        } else {
            r = client;
        }
        if (r == null) {
            return false;
        }

        Intent stubIntent;
        IBinder token;
        if (BuildCompat.isPie()) {
            stubIntent = BlackReflection.create(LaunchActivityItemContext.class, r, false).mIntent();
            token = BlackReflection.create(ClientTransactionContext.class, client, false).mActivityToken();
            if (token == null) {
                try {
                    Method getActivityToken = client.getClass().getMethod("getActivityToken");
                    getActivityToken.setAccessible(true);
                    token = (IBinder) getActivityToken.invoke(client);
                } catch (Throwable ignored) {
                }
            }
        } else {
            ActivityThreadActivityClientRecordContext clientRecordContext = BlackReflection.create(ActivityThreadActivityClientRecordContext.class, r, false);
            stubIntent = clientRecordContext.intent();
            token = clientRecordContext.token();
        }

        if (stubIntent == null) {
            return false;
        }

        ProxyActivityRecord stubRecord = ProxyActivityRecord.create(stubIntent);
        ActivityInfo activityInfo = stubRecord.mActivityInfo;
        if (activityInfo != null) {
            if (BActivityThread.getAppConfig() == null) {
                BlackBoxCore.getBActivityManager().restartProcess(activityInfo.packageName, activityInfo.processName, stubRecord.mUserId);
                Intent launchIntentForPackage = BlackBoxCore.getBPackageManager().getLaunchIntentForPackage(activityInfo.packageName, stubRecord.mUserId);
                stubIntent.setExtrasClassLoader(this.getClass().getClassLoader());
                ProxyActivityRecord.saveStub(stubIntent, launchIntentForPackage, stubRecord.mActivityInfo, stubRecord.mActivityRecord, stubRecord.mUserId);
                if (BuildCompat.isPie()) {
                    LaunchActivityItemContext launchActivityItemContext = BlackReflection.create(LaunchActivityItemContext.class, r, false);
                    launchActivityItemContext._set_mIntent(stubIntent);
                    launchActivityItemContext._set_mInfo(activityInfo);
                } else {
                    ActivityThreadActivityClientRecordContext clientRecordContext = BlackReflection.create(ActivityThreadActivityClientRecordContext.class, r, false);
                    clientRecordContext._set_intent(stubIntent);
                    clientRecordContext._set_activityInfo(activityInfo);
                }
                return true;
            }
            if (!BActivityThread.currentActivityThread().isInit()) {
                BActivityThread.currentActivityThread().bindApplication(activityInfo.packageName, activityInfo.processName);
                return true;
            }

            int taskId = BlackReflection.create(IActivityManagerContext.class,
                    BlackReflection.create(ActivityManagerNativeStatic.class, null, false).getDefault(),
                    false).getTaskForActivity(token, false);
            BlackBoxCore.getBActivityManager().onActivityCreated(taskId, token, stubRecord.mActivityRecord);

            if (BuildCompat.isPie()) {
                LaunchActivityItemContext launchActivityItemContext = BlackReflection.create(LaunchActivityItemContext.class, r, false);
                launchActivityItemContext._set_mIntent(stubRecord.mTarget);
                launchActivityItemContext._set_mInfo(activityInfo);
            }

            if (BuildCompat.isS()) {
                Object launchingActivity = BlackReflection.create(ActivityThreadContext.class, BlackBoxCore.mainThread(), false).getLaunchingActivity(token);
                if (launchingActivity != null) {
                    ActivityThreadActivityClientRecordContext clientRecordContext = BlackReflection.create(ActivityThreadActivityClientRecordContext.class, launchingActivity, false);
                    clientRecordContext._set_intent(stubRecord.mTarget);
                    clientRecordContext._set_activityInfo(activityInfo);
                    clientRecordContext._set_packageInfo(BActivityThread.currentActivityThread().getPackageInfo());
                }
                checkActivityClient();
            } else if (!BuildCompat.isPie()) {
                ActivityThreadActivityClientRecordContext clientRecordContext = BlackReflection.create(ActivityThreadActivityClientRecordContext.class, r, false);
                clientRecordContext._set_intent(stubRecord.mTarget);
                clientRecordContext._set_activityInfo(activityInfo);
            }
        }
        return false;
    }

    private boolean handleCreateService(Object data) {
        if (BActivityThread.getAppConfig() != null) {
            String appPackageName = BActivityThread.getAppPackageName();
            assert appPackageName != null;
            ServiceInfo serviceInfo = BlackReflection.create(ActivityThreadCreateServiceDataContext.class, data, false).info();
            if (!serviceInfo.name.equals(ProxyManifest.getProxyService(BActivityThread.getAppPid())) && !serviceInfo.name.equals(ProxyManifest.getProxyJobService(BActivityThread.getAppPid()))) {
                Slog.d(TAG, "handleCreateService: " + data);
                Intent intent = new Intent();
                intent.setComponent(new ComponentName(appPackageName, serviceInfo.name));
                BlackBoxCore.getBActivityManager().startService(intent, null, false, BActivityThread.getUserId());
                return true;
            }
        }
        return false;
    }

    private void checkActivityClient() {
        try {
            Object activityClientController = BlackReflection.create(ActivityClientStatic.class, null, false).getActivityClientController();
            if (!(activityClientController instanceof Proxy)) {
                IActivityClientProxy iActivityClientProxy = new IActivityClientProxy(activityClientController);
                iActivityClientProxy.onlyProxy(true);
                iActivityClientProxy.injectHook();
                Object instance = BlackReflection.create(ActivityClientStatic.class, null, false).getInstance();
                Object o = BlackReflection.create(ActivityClientContext.class, instance, false).INTERFACE_SINGLETON();
                BlackReflection.create(ActivityClientActivityClientControllerSingletonContext.class, o, false)._set_mKnownInstance(iActivityClientProxy.getProxyInvocation());
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }
}
