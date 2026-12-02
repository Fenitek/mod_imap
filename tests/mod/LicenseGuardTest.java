package mod;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import javax.swing.SwingUtilities;
import sun.misc.Unsafe;

/**
 * Loads the installed licence client through LicenseGuard and reproduces the freeze from blocchi-ui.log:
 * another thread holds the licence lock (as refreshPluginLicences does while waiting for the network)
 * and the Swing thread asks for a plug-in licence.
 * Arguments: licence client jar, licence API jar, log4j jar (pax-logging-api).
 */
public final class LicenseGuardTest {
    static int checks;
    static void check(boolean condition, String label) { if (!condition) throw new AssertionError(label); checks++; System.out.println("PASS " + label); }

    static final class Loader extends URLClassLoader {
        Loader(URL[] urls) { super(urls, LicenseGuardTest.class.getClassLoader()); }
        @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
            String path = name.replace('.', '/');
            // Define the (signed) client's classes without certificates, as one unsigned package.
            if (!path.startsWith("com/thinkbuzan/phoenix/")) return super.findClass(name);
            try (InputStream in = getResourceAsStream(path + ".class")) {
                if (in == null) throw new ClassNotFoundException(name);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                byte[] bytes = out.toByteArray();
                if (path.equals(LicenseGuard.BASE) || path.equals(LicenseGuard.PLUGINS)) {
                    bytes = LicenseGuard.rewrite(path, bytes);
                    if (bytes == null) throw new AssertionError("LicenseGuard did not recognise " + path);
                }
                return defineClass(name, bytes, 0, bytes.length);
            } catch (java.io.IOException e) { throw new ClassNotFoundException(name, e); }
        }
    }

    public static void main(String[] args) throws Exception {
        URL[] urls = new URL[args.length];
        for (int i = 0; i < args.length; i++) urls[i] = new java.io.File(args[i]).toURI().toURL();
        Loader loader = new Loader(urls);
        // Initialising forces bytecode verification of the rewritten classes.
        Class<?> base = Class.forName("com.thinkbuzan.phoenix.i", true, loader);
        Class<?> plugins = Class.forName("com.thinkbuzan.phoenix.j", true, loader);
        check(plugins.getSuperclass() == base, "rewritten licence classes load and pass the verifier");

        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object client = ((Unsafe) unsafeField.get(null)).allocateInstance(plugins);
        ReentrantLock lock = new ReentrantLock(true);
        Field lockField = base.getDeclaredField("b");
        lockField.setAccessible(true);
        lockField.set(client, lock);

        Method getPluginLicense = plugins.getMethod("getPluginLicense", String.class);
        Method isLicenseValid = base.getMethod("isLicenseValid", boolean.class);
        Method store = plugins.getDeclaredMethod("immod$store", Object.class, Object.class);
        store.setAccessible(true);
        Method baseStore = base.getDeclaredMethod("immod$store", Object.class, Object.class);
        baseStore.setAccessible(true);

        // With the lock free the original method runs; this bare instance makes it fail, and the lock must be released.
        try { getPluginLicense.invoke(client, "smartlayout"); }
        catch (InvocationTargetException expected) { }
        check(!lock.isLocked(), "the wrapper releases the licence lock when the original query fails");

        // Previous answers, as recorded by earlier successful queries (null = not licensed).
        store.invoke(null, "smartlayout", null);
        baseStore.invoke(null, "isLicenseValid", Boolean.TRUE);

        CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
        Thread refresh = new Thread(() -> {
            lock.lock();
            try { held.countDown(); release.await(); } catch (InterruptedException ignored) { }
            finally { lock.unlock(); }
        }, "simulated refreshPluginLicences");
        refresh.start();
        held.await();

        AtomicReference<Object> plugin = new AtomicReference<Object>("unset");
        AtomicReference<Object> valid = new AtomicReference<Object>();
        long start = System.nanoTime();
        SwingUtilities.invokeAndWait(() -> {
            try {
                plugin.set(getPluginLicense.invoke(client, "smartlayout"));
                valid.set(isLicenseValid.invoke(client, false));
            } catch (Exception e) { throw new AssertionError(e); }
        });
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        check(millis < 1000, "Swing thread answers in " + millis + " ms while the refresh holds the lock");
        check(plugin.get() == null, "remembered 'not licensed' answer is returned as null");
        check(Boolean.TRUE.equals(valid.get()), "remembered boolean answer is returned");

        // Background threads keep the original waiting behaviour.
        Thread worker = new Thread(() -> { try { getPluginLicense.invoke(client, "smartlayout"); } catch (Exception ignored) { } });
        worker.setDaemon(true);
        worker.start();
        worker.join(500);
        check(worker.isAlive() && lock.hasQueuedThread(worker), "background threads still wait for the licence lock");

        // Without a remembered answer the Swing thread waits as before.
        AtomicReference<Boolean> waited = new AtomicReference<Boolean>(false);
        Thread edtCaller = new Thread(() -> {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    try { getPluginLicense.invoke(client, "nuovo-plugin"); } catch (Exception ignored) { }
                    waited.set(true);
                });
            } catch (Exception ignored) { }
        });
        edtCaller.setDaemon(true);
        edtCaller.start();
        Thread.sleep(300);
        check(!waited.get(), "an unknown query on the Swing thread still waits for the lock");
        release.countDown();
        edtCaller.join(5000);
        check(waited.get(), "the waiting query completes once the refresh releases the lock");

        System.out.println("TOTAL " + checks + " checks; Java " + System.getProperty("java.version"));
        System.exit(0);
    }
}
