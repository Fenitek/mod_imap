package mod;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterJob;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.print.PrintService;
import javax.print.attribute.HashPrintRequestAttributeSet;
import javax.print.attribute.PrintRequestAttributeSet;
import javax.print.attribute.standard.Destination;
import javax.print.attribute.standard.SheetCollate;

/**
 * Prints a two-page landscape job to "Microsoft Print to PDF" through the helper that PrintServiceFix
 * adds to the installed PrintingServiceImpl, as iMindMap's Print button does.
 * Arguments: output folder, FreeHEP jar, then the bundle jars needed to load PrintingServiceImpl.
 * The resulting PDFs are checked with verify_print.py.
 */
public final class PrintRedirectTest {
    static int checks;
    static void check(boolean condition, String label) { if (!condition) throw new AssertionError(label); checks++; System.out.println("PASS " + label); }

    static final class Loader extends URLClassLoader {
        Loader(URL[] urls) { super(urls, PrintRedirectTest.class.getClassLoader()); }
        @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
            String path = name.replace('.', '/');
            // Define the signed bundle's classes unsigned, so the rewritten class can join its package.
            if (!path.startsWith("com/thinkbuzan/gaia/printing/service/")) return super.findClass(name);
            try (InputStream in = getResourceAsStream(path + ".class")) {
                if (in == null) throw new ClassNotFoundException(name);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                byte[] bytes = out.toByteArray();
                if (path.equals(PrintRedirect.SERVICE)) {
                    bytes = PrintServiceFix.rewrite(bytes);
                    if (bytes == null) throw new AssertionError("PrintServiceFix did not recognise the print service");
                }
                return defineClass(name, bytes, 0, bytes.length);
            } catch (java.io.IOException e) { throw new ClassNotFoundException(name, e); }
        }
    }

    public static void main(String[] args) throws Exception {
        Path out = Files.createDirectories(Paths.get(args[0]));
        URL freehep = new File(args[1]).toURI().toURL();
        URL[] bundles = new URL[args.length - 2];
        for (int i = 2; i < args.length; i++) bundles[i - 2] = new File(args[i]).toURI().toURL();
        Class<?> service = Class.forName(PrintRedirect.SERVICE.replace('/', '.'), true, new Loader(bundles));
        Method helper = service.getDeclaredMethod(PrintServiceFix.HELPER, PrinterJob.class, PrintRequestAttributeSet.class);
        helper.setAccessible(true);
        check(helper != null, "rewritten PrintingServiceImpl loads, verifies and has the print helper");

        PrintService pdf = null;
        for (PrintService s : PrinterJob.lookupPrintServices()) if (s.getName().equals("Microsoft Print to PDF")) pdf = s;
        check(pdf != null && PrintRedirect.isPdfPrinter(pdf), "Microsoft Print to PDF is recognised as a PDF printer");
        PrintRedirect.pdfEngine = () -> new URLClassLoader(new URL[]{freehep}, PrintRedirectTest.class.getClassLoader());

        // Landscape A4, two pages, page count unknown (setPrintable), like the iMindMap Print dialog.
        Path landscape = out.resolve("stampa-orizzontale.pdf");
        Files.deleteIfExists(landscape);
        PrintRedirect.destination = job -> landscape;
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setPrintService(pdf);
        job.setPrintable(printable(2), format(PageFormat.LANDSCAPE));
        PrintRequestAttributeSet attributes = new HashPrintRequestAttributeSet();
        attributes.add(SheetCollate.UNCOLLATED);
        helper.invoke(null, job, attributes);
        check(Files.size(landscape) > 100, "landscape job to the PDF printer is written by the mod");

        // Portrait jobs keep the original Java/driver path (here printed to a file to avoid the save dialog).
        Path portrait = out.resolve("stampa-verticale.pdf");
        Files.deleteIfExists(portrait);
        PrintRedirect.destination = job2 -> { throw new AssertionError("portrait must not be redirected"); };
        PrinterJob second = PrinterJob.getPrinterJob();
        second.setPrintService(pdf);
        second.setPrintable(printable(1), format(PageFormat.PORTRAIT));
        PrintRequestAttributeSet toFile = new HashPrintRequestAttributeSet();
        toFile.add(new Destination(portrait.toUri()));
        helper.invoke(null, second, toFile);
        for (int i = 0; i < 100 && !Files.exists(portrait); i++) Thread.sleep(200); // the spooler writes it
        check(Files.exists(portrait), "portrait job is printed by the original driver path");

        System.out.println("TOTAL " + checks + " checks");
        System.exit(0);
    }

    static PageFormat format(int orientation) {
        Paper paper = new Paper();
        paper.setSize(595.32, 841.92);
        paper.setImageableArea(28.35, 28.35, 595.32 - 56.7, 841.92 - 56.7);
        PageFormat format = new PageFormat();
        format.setPaper(paper);
        format.setOrientation(orientation);
        return format;
    }

    static Printable printable(int pages) {
        return (graphics, format, index) -> {
            if (index >= pages) return Printable.NO_SUCH_PAGE;
            Graphics2D g = (Graphics2D) graphics;
            g.setColor(Color.RED);
            g.drawRect((int) format.getImageableX(), (int) format.getImageableY(),
                (int) format.getImageableWidth() - 1, (int) format.getImageableHeight() - 1);
            g.setFont(new Font("Dialog", Font.BOLD, 36));
            g.drawString("Pagina " + (index + 1) + " orizzontale", (int) format.getImageableX() + 20, (int) format.getImageableY() + 60);
            return Printable.PAGE_EXISTS;
        };
    }
}
