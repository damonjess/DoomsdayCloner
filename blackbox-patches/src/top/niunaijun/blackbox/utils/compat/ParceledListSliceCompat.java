package top.niunaijun.blackbox.utils.compat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import black.android.content.pm.BRParceledListSlice;

public class ParceledListSliceCompat {

	public static boolean isReturnParceledListSlice(Method method) {
		return method != null && BRParceledListSlice.getRealClass() != null
				&& BRParceledListSlice.getRealClass().isAssignableFrom(method.getReturnType());
	}

	public static boolean isParceledListSlice(Object obj) {
		return obj != null && BRParceledListSlice.getRealClass() != null
				&& BRParceledListSlice.getRealClass().isInstance(obj);
	}

	public static Object create(List<?> list) {
		Object slice = BRParceledListSlice.get()._new(list);
		if (slice != null) {
			return slice;
		} else {
			slice = BRParceledListSlice.get()._new();
		}
		for (Object item : list) {
			BRParceledListSlice.get(slice).append(item);
		}
		BRParceledListSlice.get(slice).setLastSlice(true);
		return slice;
	}

	/**
	 * Android 17 (API 37) changed several AIDL methods (e.g. IPackageManager.getInstalledPackages)
	 * to return specialized subclasses of ParceledListSlice such as
	 * android.content.pm.PackageInfoList. Returning a plain ParceledListSlice from a dynamic
	 * proxy causes a ClassCastException in the generated $Proxy caller.
	 */
	public static Object create(Method method, List<?> list) {
		if (method != null) {
			Class<?> returnType = method.getReturnType();
			Class<?> sliceClass = BRParceledListSlice.getRealClass();
			if (returnType != null && sliceClass != null
					&& returnType != sliceClass
					&& sliceClass.isAssignableFrom(returnType)) {
				try {
					Constructor<?> ctor = returnType.getDeclaredConstructor(List.class);
					ctor.setAccessible(true);
					return ctor.newInstance(list != null ? list : Collections.emptyList());
				} catch (Throwable ignored) {
				}
			}
		}
		return create(list);
	}

	public static Object coerceReturnType(Method method, Object result) {
		if (method == null || result == null) {
			return result;
		}
		Class<?> returnType = method.getReturnType();
		if (returnType == null || returnType.isInstance(result)) {
			return result;
		}
		Class<?> sliceClass = BRParceledListSlice.getRealClass();
		if (sliceClass != null && sliceClass.isInstance(result) && sliceClass.isAssignableFrom(returnType)) {
			List<?> list = BRParceledListSlice.get(result).getList();
			return create(method, list != null ? list : Collections.emptyList());
		}
		return result;
	}
}
