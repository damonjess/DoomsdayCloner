package top.niunaijun.blackbox.fake.hook;

import java.lang.reflect.Method;

public abstract class MethodHook {
    public String getMethodName() {
        return null;
    }

    public Object afterHook(Object result) throws Throwable {
        return result;
    }

    public Object beforeHook(Object who, Method method, Object[] args) throws Throwable {
        return null;
    }

    public abstract Object hook(Object who, Method method, Object[] args) throws Throwable;

    public boolean isEnable() {
        return true;
    }
}
