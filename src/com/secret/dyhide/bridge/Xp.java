package com.secret.dyhide.bridge;

import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/**
 * 旧 XposedBridge/XposedHelpers 的等价实现，底层跑的是 libxposed Modern API 102。
 *
 * 只实现本项目实际用到的 12 个入口（findClass / callMethod / findAndHookMethod /
 * getObjectField / callStaticMethod / log / hookAllMethods / hookMethod /
 * hookAllConstructors），迁移时把符号替换过来即可，语义与旧版一致。
 */
public final class Xp {

    private static final String TAG = "dyhide";
    private static volatile XposedInterface fw;

    private Xp() {}

    public static void attach(XposedInterface framework) {
        fw = framework;
    }

    public static XposedInterface framework() {
        return fw;
    }

    // ------------------------------------------------------------------ log

    public static void log(String msg) {
        try {
            XposedInterface f = fw;
            if (f != null) f.log(Log.INFO, TAG, msg);
            else Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
        // 同时留一份到 runtime.txt：用户拿不到 logcat，排查全靠它
        try { com.secret.dyhide.RtLog.add(TAG, msg); } catch (Throwable ignored) {
        }
    }

    public static void log(Throwable t) {
        log(String.valueOf(t));
    }

    // ---------------------------------------------------------------- class

    public static Class<?> findClass(String name, ClassLoader cl) throws ClassNotFoundException {
        if (name == null) throw new ClassNotFoundException("null");
        return Class.forName(name, false, cl == null ? Xp.class.getClassLoader() : cl);
    }

    public static Class<?> findClassIfExists(String name, ClassLoader cl) {
        try {
            return findClass(name, cl);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Class<?> toClass(Object o, ClassLoader cl) throws ClassNotFoundException {
        if (o instanceof Class) return (Class<?>) o;
        if (o instanceof String) return findClass((String) o, cl);
        throw new ClassNotFoundException("bad type spec: " + o);
    }

    // ----------------------------------------------------------------- hook

    public static boolean hookMethod(Member m, Hook hook) {
        try {
            if (!(m instanceof Executable)) {
                log("hookMethod: not executable " + m);
                return false;
            }
            XposedInterface f = fw;
            if (f == null) {
                log("hookMethod: framework not attached");
                return false;
            }
            f.hook((Executable) m).intercept(new Bridge(hook));
            return true;
        } catch (Throwable t) {
            log("hookMethod failed [" + (m == null ? "?" : m.getName()) + "]: " + t);
            return false;
        }
    }

    /** 返回挂上的方法个数（旧版返回 Set<Unhook>，本项目只用计数） */
    public static int hookAllMethods(Class<?> clazz, String methodName, Hook hook) {
        int n = 0;
        try {
            for (Method m : clazz.getDeclaredMethods()) {
                if (!m.getName().equals(methodName)) continue;
                m.setAccessible(true);
                if (hookMethod(m, hook)) n++;
            }
        } catch (Throwable t) {
            log("hookAllMethods failed " + methodName + ": " + t);
        }
        return n;
    }

    public static int hookAllConstructors(Class<?> clazz, Hook hook) {
        int n = 0;
        try {
            for (Constructor<?> c : clazz.getDeclaredConstructors()) {
                c.setAccessible(true);
                if (hookMethod(c, hook)) n++;
            }
        } catch (Throwable t) {
            log("hookAllConstructors failed: " + t);
        }
        return n;
    }

    /**
     * 与旧版同签名：最后一个参数是 Hook，前面的都是参数类型（Class 或类名字符串）。
     * 找不到方法抛 NoSuchMethodError（旧版行为，调用方按它做兜底）。
     */
    /**
     * 按方法名 + 参数个数找方法，返回第一个命中的。用于「换版后第三参数类型变了，
     * 精确签名直接 NoSuchMethodError」的场景——只认名字和个数，类型不管。
     */
    public static Method findMethodByArity(Class<?> clazz, String methodName, int arity) {
        for (Method m : clazz.getDeclaredMethods()) {
            if (m.getName().equals(methodName) && m.getParameterTypes().length == arity) return m;
        }
        // 父类也找一遍（有些实现类只是继承）
        Class<?> sup = clazz.getSuperclass();
        while (sup != null && sup != Object.class) {
            for (Method m : sup.getDeclaredMethods()) {
                if (m.getName().equals(methodName) && m.getParameterTypes().length == arity) {
                    return m;
                }
            }
            sup = sup.getSuperclass();
        }
        return null;
    }

    public static Method findAndHookMethod(Class<?> clazz, String methodName, Object... spec) {
        Object[] args = spec == null ? new Object[0] : spec;
        if (args.length == 0 || !(args[args.length - 1] instanceof Hook)) {
            throw new IllegalArgumentException("last param must be a Hook: " + methodName);
        }
        Hook hook = (Hook) args[args.length - 1];
        ClassLoader cl = clazz.getClassLoader();
        Class<?>[] types = new Class<?>[args.length - 1];
        try {
            for (int i = 0; i < types.length; i++) types[i] = toClass(args[i], cl);
            Method m = clazz.getDeclaredMethod(methodName, types);
            m.setAccessible(true);
            hookMethod(m, hook);
            return m;
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(clazz.getName() + "#" + methodName + "(" + types.length + ")");
        } catch (Throwable t) {
            throw new NoSuchMethodError(clazz.getName() + "#" + methodName + ": " + t);
        }
    }

    /** 旧版另一个重载：findAndHookMethod(String className, ClassLoader, String, Object...) */
    public static Method findAndHookMethod(String className, ClassLoader cl, String methodName,
                                           Object... spec) {
        try {
            return findAndHookMethod(findClass(className, cl), methodName, spec);
        } catch (ClassNotFoundException e) {
            throw new NoSuchMethodError(className + "#" + methodName + " class not found");
        }
    }

    public static Method findMethodExact(Class<?> clazz, String methodName, Object... types)
            throws NoSuchMethodException {
        ClassLoader cl = clazz.getClassLoader();
        Class<?>[] ps = new Class<?>[types.length];
        try {
            for (int i = 0; i < ps.length; i++) ps[i] = toClass(types[i], cl);
        } catch (ClassNotFoundException e) {
            throw new NoSuchMethodException(String.valueOf(e));
        }
        Method m = clazz.getDeclaredMethod(methodName, ps);
        m.setAccessible(true);
        return m;
    }

    // ------------------------------------------------------------ reflection

    public static Object callMethod(Object obj, String methodName, Object... args) {
        if (obj == null) return null;
        Object[] a = args == null ? new Object[0] : args;
        try {
            Method m = resolve(obj.getClass(), methodName, a);
            m.setAccessible(true);
            return m.invoke(obj, a);
        } catch (Throwable t) {
            throw new RuntimeException("callMethod " + methodName + " failed: " + t, t);
        }
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        Object[] a = args == null ? new Object[0] : args;
        try {
            Method m = resolve(clazz, methodName, a);
            m.setAccessible(true);
            return m.invoke(null, a);
        } catch (Throwable t) {
            throw new RuntimeException("callStaticMethod " + methodName + " failed: " + t, t);
        }
    }

    public static Object getObjectField(Object obj, String fieldName) {
        if (obj == null) return null;
        try {
            Field f = findField(obj.getClass(), fieldName);
            f.setAccessible(true);
            return f.get(obj);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void setObjectField(Object obj, String fieldName, Object value) {
        if (obj == null) return;
        try {
            Field f = findField(obj.getClass(), fieldName);
            f.setAccessible(true);
            f.set(obj, value);
        } catch (Throwable ignored) {
        }
    }

    private static Field findField(Class<?> c, String name) throws NoSuchFieldException {
        Class<?> k = c;
        while (k != null) {
            try {
                return k.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
            }
            k = k.getSuperclass();
        }
        throw new NoSuchFieldException(name);
    }

    private static Method resolve(Class<?> clazz, String name, Object[] args) throws NoSuchMethodException {
        List<Method> loose = new ArrayList<>();
        for (Method m : allMethods(clazz)) {
            if (!m.getName().equals(name)) continue;
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length != args.length) continue;
            if (compatible(ps, args)) {
                m.setAccessible(true);
                return m;
            }
            loose.add(m);
        }
        if (!loose.isEmpty()) {
            Method m = loose.get(0);
            m.setAccessible(true);
            return m;
        }
        throw new NoSuchMethodException(clazz.getName() + "#" + name + "/" + args.length);
    }

    private static List<Method> allMethods(Class<?> c) {
        List<Method> out = new ArrayList<>();
        Class<?> k = c;
        while (k != null && k != Object.class) {
            for (Method m : k.getDeclaredMethods()) out.add(m);
            k = k.getSuperclass();
        }
        return out;
    }

    private static boolean compatible(Class<?>[] ps, Object[] args) {
        for (int i = 0; i < ps.length; i++) {
            Object a = args[i];
            if (a == null) {
                if (ps[i].isPrimitive()) return false;
                continue;
            }
            Class<?> p = box(ps[i]);
            if (!p.isInstance(a)) return false;
        }
        return true;
    }

    private static Class<?> box(Class<?> c) {
        if (!c.isPrimitive()) return c;
        if (c == int.class) return Integer.class;
        if (c == long.class) return Long.class;
        if (c == boolean.class) return Boolean.class;
        if (c == float.class) return Float.class;
        if (c == double.class) return Double.class;
        if (c == short.class) return Short.class;
        if (c == byte.class) return Byte.class;
        if (c == char.class) return Character.class;
        return Void.class;
    }

    // ---------------------------------------------------------------- bridge

    /** 把 before/after 两段式回调映射到 API 102 的 intercept/Chain 模型 */
    static final class Bridge implements XposedInterface.Hooker {
        private final Hook hook;

        Bridge(Hook hook) {
            this.hook = hook;
        }

        @Override
        public Object intercept(XposedInterface.Chain chain) throws Throwable {
            Param p = new Param();
            p.method = chain.getExecutable();
            p.thisObject = chain.getThisObject();
            List<Object> list = chain.getArgs();
            p.args = list == null ? new Object[0] : list.toArray(new Object[0]);

            hook.callBefore(p);
            if (p.hasResult()) return p.result;
            if (p.hasThrowable()) throw p.throwable;

            Object ret;
            try {
                ret = chain.proceed(p.args);
            } catch (Throwable t) {
                p.setThrowable(t);
                hook.callAfter(p);
                if (p.hasResult()) return p.result;
                throw p.hasThrowable() ? p.getThrowable() : t;
            }
            p.setRawResult(ret);
            hook.callAfter(p);
            return p.hasResult() ? p.getResult() : ret;
        }
    }

    static boolean isStatic(Member m) {
        return m != null && Modifier.isStatic(m.getModifiers());
    }
}
