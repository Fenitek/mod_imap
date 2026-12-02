package mod;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Starts the mod's single-instance server and lets the real launcher code (through LauncherForwardTest.exe)
 * hand it several maps, as Explorer does when several files are opened at once.
 * Arguments: work folder, LauncherForwardTest.exe, launcher exe.
 */
public final class InstanceServerTest {
    static int checks;
    static void check(boolean condition, String label) { if (!condition) throw new AssertionError(label); checks++; System.out.println("PASS " + label); }

    public static void main(String[] args) throws Exception {
        Path work = Files.createDirectories(Paths.get(args[0]));
        Path file = work.resolve(InstanceServer.FILE);
        LinkedBlockingQueue<List<String>> opened = new LinkedBlockingQueue<List<String>>();
        InstanceServer server = new InstanceServer(file, paths -> opened.add(Arrays.asList(paths)));
        server.start();
        String published = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).trim();
        check(published.equals(server.port() + " " + server.token()), "istanza.txt publishes port and token");

        String first = work.resolve("Mappa uno.imx").toString();
        String second = work.resolve("Cartella con spazi\\Mappa è due.imx").toString();
        Process launcher = new ProcessBuilder(args[1], args[2], file.toString(), first, second).inheritIO().start();
        check(launcher.waitFor(30, TimeUnit.SECONDS) && launcher.exitValue() == 0, "launcher delivers the paths and gets the confirmation");
        List<String> received = opened.poll(10, TimeUnit.SECONDS);
        check(Arrays.asList(first, second).equals(received), "both maps reach the running instance in order, Unicode intact: " + received);

        // Another local program without the token is ignored.
        try (Socket stranger = new Socket(InetAddress.getLoopbackAddress(), server.port())) {
            OutputStream out = stranger.getOutputStream();
            out.write("token-sbagliato\r\nC:\\virus.imx\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            stranger.shutdownOutput();
            check(stranger.getInputStream().read() == -1, "a wrong token gets no confirmation");
        }
        check(opened.poll(1, TimeUnit.SECONDS) == null, "a wrong token opens nothing");

        // A launcher started with no file only brings the window forward.
        Process empty = new ProcessBuilder(args[1], args[2], file.toString()).inheritIO().start();
        check(empty.waitFor(30, TimeUnit.SECONDS) && empty.exitValue() == 0, "launcher without files is acknowledged");
        check(opened.poll(1, TimeUnit.SECONDS) == null, "no file is opened for an empty request");

        server.close();
        Process stale = new ProcessBuilder(args[1], args[2], file.toString(), first).inheritIO().start();
        check(stale.waitFor(30, TimeUnit.SECONDS) && stale.exitValue() != 0, "a stale istanza.txt is reported as not delivered (launcher keeps waiting)");

        System.out.println("TOTAL " + checks + " checks");
        System.exit(0);
    }
}
