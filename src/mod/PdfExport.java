package mod;

import java.awt.*;
import java.awt.print.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.SwingUtilities;

/** Uses the PDF engine already bundled with iMindMap; no redistributed dependencies. */
public final class PdfExport {
    public interface Page {
        String title();
        void paint(Graphics2D graphics, PageFormat format) throws Exception;
    }
    public interface Progress {
        boolean cancelled();
        void page(int done, int total);
    }
    public static PageFormat format(double widthMm, double heightMm, boolean landscape, double marginMm) {
        if (widthMm <= 0 || heightMm <= 0 || marginMm < 0 || marginMm * 2 >= Math.min(widthMm, heightMm))
            throw new IllegalArgumentException("Formato pagina o margini non validi");
        double w = widthMm * 72 / 25.4, h = heightMm * 72 / 25.4, m = marginMm * 72 / 25.4;
        Paper paper = new Paper();
        paper.setSize(w, h);
        paper.setImageableArea(m, m, w - 2 * m, h - 2 * m);
        PageFormat result = new PageFormat();
        result.setPaper(paper);
        result.setOrientation(landscape ? PageFormat.LANDSCAPE : PageFormat.PORTRAIT);
        return result;
    }
    /** No destination is touched until the entire document is complete. */
    public static void write(ClassLoader loader, Path destination, boolean replace, PageFormat format,
                             List<Page> pages, Progress progress) throws Exception {
        if (pages.isEmpty()) throw new IllegalArgumentException("Nessuna mappa selezionata");
        Path target = destination.toAbsolutePath();
        Path temp = Files.createTempFile(target.getParent(), ".imindmap-", ".pdf");
        try {
            Class<?> pdf = Class.forName("org.freehep.graphicsio.pdf.PDFGraphics2D", true, loader);
            Class<?> userProps = Class.forName("org.freehep.graphicsbase.util.UserProperties", true, loader);
            Dimension size = new Dimension((int) Math.round(format.getWidth()), (int) Math.round(format.getHeight()));
            // FreeHEP ignores ORIENTATION for custom paper: give it the oriented dimensions.
            Dimension paperSize = new Dimension(size);
            Object props = userProps.getConstructor(Properties.class).newInstance(Reflect.call(pdf, "getDefaultProperties"));
            set(pdf, props, "PAGE_SIZE", String.class, String.valueOf(pdf.getField("CUSTOM_PAGE_SIZE").get(null)));
            set(pdf, props, "CUSTOM_PAGE_SIZE", Dimension.class, paperSize);
            set(pdf, props, "ORIENTATION", String.class, format.getOrientation() == PageFormat.LANDSCAPE ? "Landscape" : "Portrait");
            set(pdf, props, "PAGE_MARGINS", Insets.class, new Insets(0, 0, 0, 0));
            set(pdf, props, "FIT_TO_PAGE", boolean.class, false);
            try (OutputStream out = Files.newOutputStream(temp)) {
                Object doc = pdf.getConstructor(OutputStream.class, Dimension.class).newInstance(out, size);
                Reflect.call(doc, "setProperties", new Class<?>[]{Properties.class}, props);
                Reflect.call(doc, "setMultiPage", new Class<?>[]{boolean.class}, true);
                Reflect.call(doc, "setCreator", new Class<?>[]{String.class}, "iMindMap 10 - Esporta tutto");
                Reflect.call(doc, "startExport");
                for (int i = 0; i < pages.size(); i++) {
                    if (progress.cancelled()) throw new CancellationException();
                    final Page page = pages.get(i);
                    Reflect.call(doc, "openPage", new Class<?>[]{Dimension.class, String.class}, size, page.title());
                    final Graphics2D graphics = (Graphics2D) ((Graphics2D) doc).create();
                    try {
                        // Map rendering belongs to Swing's event thread, including inactive tabs.
                        FutureTask<Void> task = new FutureTask<Void>(() -> { page.paint(graphics, format); return null; });
                        if (SwingUtilities.isEventDispatchThread()) task.run();
                        else SwingUtilities.invokeAndWait(task);
                        try { task.get(); }
                        catch (ExecutionException e) { throw new IOException("Impossibile esportare: " + page.title(), e.getCause()); }
                    } finally { graphics.dispose(); }
                    Reflect.call(doc, "closePage");
                    progress.page(i + 1, pages.size());
                }
                Reflect.call(doc, "endExport");
            }
            if (progress.cancelled()) throw new CancellationException();
            if (Files.size(temp) < 100) throw new IOException("Il PDF generato risulta vuoto");
            CopyOption[] options = replace ? new CopyOption[]{StandardCopyOption.REPLACE_EXISTING} : new CopyOption[0];
            Files.move(temp, target, options);
        } finally { Files.deleteIfExists(temp); }
    }
    private static void set(Class<?> pdf, Object props, String field, Class<?> type, Object value) throws Exception {
        Reflect.call(props, "setProperty", new Class<?>[]{String.class, type}, pdf.getField(field).get(null), value);
    }
}
