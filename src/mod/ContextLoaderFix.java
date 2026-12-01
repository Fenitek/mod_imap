package mod;

import java.awt.EventQueue;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;

/**
 * The agent touches Swing during premain, so the AWT event queue and its dispatch thread are created
 * before the OSGi framework installs its context class loader. iMindMap's canvas then builds its
 * clipboard and drag-and-drop format (mxGraphTransferable.dataFlavor) on that thread, the class lookup
 * fails silently and the format stays null: branch drag, Ctrl+X/C/V and Cut/Copy fail with a
 * NullPointerException in mxGraphTransferable.isRicherFlavor.
 *
 * This class gives the dispatch thread the same context class loader the framework gives its own
 * threads, and repairs the format if the canvas was initialized before that.
 */
final class ContextLoaderFix {
    static final String TRANSFERABLE = "com.mxgraph.swing.util.mxGraphTransferable";
    static final String MIME = "application/x-java-serialized-object; class=" + TRANSFERABLE;
    private static final long WAIT_MS = 180_000;
    private static volatile boolean formatChecked;

    /** Waits off the event thread for the framework's loader, then hands it to the event thread. */
    static void start() {
        Thread watcher = new Thread(() -> {
            long end = System.currentTimeMillis() + WAIT_MS;
            try {
                while (System.currentTimeMillis() < end) {
                    ClassLoader framework = frameworkLoader();
                    if (framework != null) {
                        EventQueue.invokeLater(() -> apply(framework));
                        return;
                    }
                    Thread.sleep(100);
                }
                log("Class loader di OSGi non trovato: resta attiva solo la riparazione del formato appunti");
            } catch (InterruptedException ignored) { }
        }, "iMindMap Mod - class loader");
        watcher.setDaemon(true);
        watcher.start();
    }

    /** Equinox sets a ContextFinder as context class loader of the threads it starts. */
    static ClassLoader frameworkLoader() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            ClassLoader loader = thread.getContextClassLoader();
            if (loader != null && loader.getClass().getSimpleName().equals("ContextFinder")) return loader;
        }
        return null;
    }

    static void apply(ClassLoader loader) {
        Thread.currentThread().setContextClassLoader(loader);
        String queue = "";
        try {
            // A replacement dispatch thread takes its loader from the queue, so keep both in step.
            EventQueue events = Toolkit.getDefaultToolkit().getSystemEventQueue();
            Field field = EventQueue.class.getDeclaredField("classLoader");
            field.setAccessible(true);
            field.set(events, loader);
        } catch (Exception error) {
            queue = " (coda eventi non aggiornata: " + error + ")";
        }
        log("Class loader di OSGi applicato al thread grafico" + queue);
    }

    /** Called periodically on the event thread; once the canvas format exists, checks it once. */
    static void repairFormat(Instrumentation instrumentation) {
        if (formatChecked || instrumentation == null) return;
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (!type.getName().equals(TRANSFERABLE)) continue;
            formatChecked = true;
            try {
                repairFormat(type);
            } catch (Exception error) {
                Agent.report(error);
            }
            return;
        }
    }

    /** Returns true if the format was missing and has been set. */
    static boolean repairFormat(Class<?> type) throws Exception {
        Field field = type.getField("dataFlavor");
        if (field.get(null) != null) return false;
        field.set(null, new DataFlavor(MIME, null, type.getClassLoader()));
        log("Formato appunti dei rami riparato");
        return true;
    }

    private static void log(String text) {
        if (Agent.log != null) Agent.log.println(text);
    }
}
