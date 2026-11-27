package mod;

import java.lang.reflect.*;

final class Reflect {
    static Object call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Class<?> c = target instanceof Class ? (Class<?>) target : target.getClass();
        Method m = c.getMethod(name, types);
        m.setAccessible(true);
        try { return m.invoke(target instanceof Class ? null : target, args); }
        catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw e;
        }
    }
    static Object call(Object target, String name) throws Exception {
        return call(target, name, new Class<?>[0]);
    }
    static Object field(Object target, String name) throws Exception {
        Class<?> type = target instanceof Class ? (Class<?>) target : target.getClass();
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target instanceof Class ? null : target);
    }
}
