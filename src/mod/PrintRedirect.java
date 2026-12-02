package mod;

import java.awt.FileDialog;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Pageable;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.print.PrintService;
import javax.print.attribute.PrintRequestAttributeSet;
import javax.print.attribute.standard.Destination;

/**
 * Landscape maps sent from iMindMap's Print dialog to a PDF printer (e.g. "Microsoft Print to PDF")
 * came out on a portrait page with the map turned 90 degrees.
 *
 * The bundled Java 8 never tells the Windows driver about landscape: it rotates the drawing onto a
 * portrait sheet, even when the job asks for OrientationRequested.LANDSCAPE (verified with the
 * installed JRE). On paper that is ordinary landscape printing, since the sheet is turned by hand,
 * but a PDF keeps the portrait page. For PDF printers the mod therefore writes the PDF itself with
 * the vector engine already used by "Esporta tutto PDF", page by page from the same printable and
 * page format the dialog prepared. Physical printers and portrait pages keep the original path.
 *
 * Called through a small reflective helper that PrintServiceFix adds to the printing bundle's
 * PrintingServiceImpl (bundle classes cannot see the mod's classes directly).
 */
public final class PrintRedirect {
    static final String SERVICE = "com/thinkbuzan/gaia/printing/service/impl/PrintingServiceImpl";
    private static final int MAX_PAGES = 500;
    /** Replaceable in tests: where to save, and which class loader provides FreeHEP. */
    static java.util.function.Function<PrinterJob, Path> destination = PrintRedirect::choose;
    static java.util.concurrent.Callable<ClassLoader> pdfEngine = Agent::pdfLoader;

    public static void print(PrinterJob job, PrintRequestAttributeSet attributes) throws PrinterException {
        Pageable document = null;
        try { document = pageable(job); } catch (Exception e) { Agent.report(e); }
        if (document == null || !isPdfPrinter(job.getPrintService())
            || (attributes != null && attributes.containsKey(Destination.class))) {
            job.print(attributes);
            return;
        }
        try {
            List<Page> pages = pages(document);
            if (pages.isEmpty() || pages.get(0).format.getOrientation() == PageFormat.PORTRAIT) {
                job.print(attributes);
                return;
            }
            if (Agent.log != null) Agent.log.println("Stampa su " + job.getPrintService().getName() + ": PDF orizzontale scritto dalla mod (" + pages.size() + " pagine)");
            Path destination = PrintRedirect.destination.apply(job);
            if (destination == null) return; // the user cancelled the save dialog, as with the PDF printer itself
            List<PdfExport.Page> plain = new ArrayList<PdfExport.Page>(pages);
            PdfExport.write(pdfEngine.call(), destination, Files.exists(destination), pages.get(0).format, plain,
                new PdfExport.Progress() {
                    public boolean cancelled() { return false; }
                    public void page(int done, int total) { }
                });
        } catch (PrinterException e) {
            throw e;
        } catch (Exception e) {
            Agent.report(e);
            PrinterException failure = new PrinterException("PDF non creato: " + (e.getMessage() == null ? e : e.getMessage()));
            failure.initCause(e);
            throw failure;
        }
    }

    static boolean isPdfPrinter(PrintService service) {
        return service != null && service.getName().toLowerCase(Locale.ROOT).contains("pdf");
    }

    /** RasterPrinterJob keeps what setPrintable/setPageable received in mDocument. */
    static Pageable pageable(PrinterJob job) throws Exception {
        for (Class<?> type = job.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Method getter = type.getDeclaredMethod("getPageable");
                getter.setAccessible(true);
                return (Pageable) getter.invoke(job);
            } catch (NoSuchMethodException ignored) { }
        }
        return null;
    }

    static final class Page implements PdfExport.Page {
        final Printable printable; final PageFormat format; final int index; final String title;
        Page(Printable printable, PageFormat format, int index, String title) {
            this.printable = printable; this.format = format; this.index = index; this.title = title;
        }
        public String title() { return title; }
        public void paint(Graphics2D graphics, PageFormat ignored) throws Exception {
            if (printable.print(graphics, format, index) != Printable.PAGE_EXISTS)
                throw new PrinterException("Pagina " + (index + 1) + " non disponibile");
        }
    }

    /** One entry per page; a Printable with an unknown page count is asked until it has no more pages. */
    static List<Page> pages(Pageable document) throws PrinterException {
        List<Page> pages = new ArrayList<Page>();
        int count = document.getNumberOfPages();
        if (count != Pageable.UNKNOWN_NUMBER_OF_PAGES) {
            for (int i = 0; i < count && i < MAX_PAGES; i++)
                pages.add(new Page(document.getPrintable(i), document.getPageFormat(i), i, "Pagina " + (i + 1)));
            return pages;
        }
        PageFormat format = document.getPageFormat(0);
        Printable printable = document.getPrintable(0);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < MAX_PAGES; i++) {
            Graphics2D g = probe.createGraphics();
            try {
                g.setClip(0, 0, 1, 1);
                if (printable.print(g, format, i) != Printable.PAGE_EXISTS) break;
            } finally { g.dispose(); }
            pages.add(new Page(printable, format, i, "Pagina " + (i + 1)));
        }
        return pages;
    }

    static Path choose(PrinterJob job) {
        Window owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        FileDialog chooser = Agent.fileDialog(owner, "Salva la stampa come PDF", FileDialog.SAVE);
        if (Agent.lastPdfDir != null) chooser.setDirectory(Agent.lastPdfDir.getAbsolutePath());
        String name = job.getJobName();
        chooser.setFile((name == null || name.trim().isEmpty() || name.equals("Java Printing") ? "Stampa" : name) + ".pdf");
        chooser.setVisible(true);
        File[] picked = chooser.getFiles();
        chooser.dispose();
        if (picked == null || picked.length == 0) return null;
        Agent.lastPdfDir = picked[0].getParentFile();
        Path chosen = picked[0].toPath();
        if (!chosen.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
            chosen = chosen.resolveSibling(chosen.getFileName() + ".pdf");
        return chosen;
    }
}
