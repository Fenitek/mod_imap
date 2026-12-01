package mod;

import java.awt.EventQueue;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Regression test for branch drag and cut/copy/paste: loads iMindMap's canvas classes the way a bundle
 * does, with an event thread whose context loader cannot see them (as when the agent starts Swing in
 * premain), and checks that the mod detects the framework loader and repairs the clipboard format.
 *
 * Arguments: the mindmapcomponent bundle jar and the log4j bundle jar of iMindMap 10.
 */
public final class ClipboardFormatTest {
    /** Stands in for Equinox's ContextFinder, recognized by class name. */
    static final class ContextFinder extends ClassLoader {
        ContextFinder(ClassLoader parent) { super(parent); }
    }

    public static void main(String[] args) throws Exception {
        URLClassLoader bundle = new URLClassLoader(new URL[]{
            new File(args[0]).toURI().toURL(), new File(args[1]).toURI().toURL()}, null);

        // 1. Without the bundle as context loader the original code leaves the format null.
        Class<?> type = Class.forName(ContextLoaderFix.TRANSFERABLE, true, bundle);
        check(type.getField("dataFlavor").get(null) == null, "il formato originale dovrebbe essere nullo");
        Object transferable = transferable(type);
        try {
            type.getMethod("getTransferData", DataFlavor.class).invoke(transferable, DataFlavor.stringFlavor);
            throw new AssertionError("atteso NullPointerException prima della riparazione");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            check(expected.getCause() instanceof NullPointerException, "errore inatteso: " + expected.getCause());
        }

        // 2. The repair sets the same format iMindMap builds when the lookup succeeds.
        check(ContextLoaderFix.repairFormat(type), "la riparazione non e avvenuta");
        DataFlavor repaired = (DataFlavor) type.getField("dataFlavor").get(null);
        check(repaired.getRepresentationClass() == type, "classe del formato errata: " + repaired);
        check(!ContextLoaderFix.repairFormat(type), "un formato valido non va sostituito");
        Method supported = type.getMethod("isDataFlavorSupported", DataFlavor.class);
        check(Boolean.TRUE.equals(supported.invoke(transferable, repaired)), "formato rami non supportato");
        Object data = type.getMethod("getTransferData", DataFlavor.class).invoke(transferable, repaired);
        check(data == transferable, "i dati dei rami non vengono restituiti");

        // 3. The framework's context loader is found and given to the event thread.
        ContextFinder finder = new ContextFinder(bundle);
        Thread framework = new Thread(() -> { try { Thread.sleep(60_000); } catch (InterruptedException ignored) { } });
        framework.setContextClassLoader(finder);
        framework.setDaemon(true);
        framework.start();
        check(ContextLoaderFix.frameworkLoader() == finder, "class loader del framework non trovato");
        AtomicReference<ClassLoader> seen = new AtomicReference<ClassLoader>();
        EventQueue.invokeAndWait(() -> {
            ContextLoaderFix.apply(finder);
            seen.set(Thread.currentThread().getContextClassLoader());
        });
        check(seen.get() == finder, "il thread grafico non usa il class loader del framework");
        // With that loader iMindMap's own lookup succeeds, as in the original application.
        AtomicReference<Object> flavor = new AtomicReference<Object>();
        EventQueue.invokeAndWait(() -> {
            try { flavor.set(new DataFlavor(ContextLoaderFix.MIME)); } catch (ClassNotFoundException e) { flavor.set(e); }
        });
        check(flavor.get() instanceof DataFlavor, "ricerca della classe fallita: " + flavor.get());

        System.out.println("ClipboardFormatTest: OK");
        System.exit(0);
    }

    private static Object transferable(Class<?> type) throws Exception {
        Class<?> rectangle = Class.forName("com.mxgraph.util.mxRectangle", true, type.getClassLoader());
        Constructor<?> constructor = type.getConstructor(Object[].class, rectangle);
        return constructor.newInstance(new Object[]{new Object[0], null});
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
