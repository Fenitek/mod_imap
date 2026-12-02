package mod;

import java.awt.Frame;
import java.awt.EventQueue;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFrame;

/**
 * Single-instance support for the mod launcher.
 *
 * The original "iMindMap 10.exe" is a single-instance wrapper: opening a map while iMindMap runs passes
 * the file to the running program through EntryPoint.secondaryMain. The mod starts Java directly, so a
 * second launcher (double-clicking a map, or opening several maps from Explorer) could only refuse.
 * The running mod now listens on a loopback port, published with a random token in istanza.txt next to
 * the launcher; a second launcher sends its file paths there and they open in the existing window
 * through the same secondaryMain call the original wrapper uses.
 */
final class InstanceServer {
    static final String FILE = "istanza.txt";
    static final String ENTRY_POINT = "com.buzanonline.chaos.launcher.EntryPoint";
    private static final int MAX_PATHS = 256;
    private static final int MAX_LINE = 32 * 1024;

    interface Opener { void open(String[] paths) throws Exception; }

    private final Path file;
    private final Opener opener;
    private final String token;
    private ServerSocket server;

    InstanceServer(Path file, Opener opener) {
        this.file = file;
        this.opener = opener;
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        StringBuilder hex = new StringBuilder();
        for (byte b : random) hex.append(String.format("%02x", b & 0xff));
        token = hex.toString();
    }

    /** Opens maps exactly as the original single-instance launcher does. */
    static void openWithEntryPoint(String[] paths) throws Exception {
        Class<?> entry = Class.forName(ENTRY_POINT, true, ClassLoader.getSystemClassLoader());
        entry.getMethod("secondaryMain", String[].class).invoke(null, (Object) paths);
    }

    void start() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        // Write the address atomically, so a launcher never reads half a file.
        Path temp = file.resolveSibling(FILE + ".tmp");
        try (Writer out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
            out.write(server.getLocalPort() + " " + token + "\r\n");
        }
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { if (Files.readAllLines(file, StandardCharsets.UTF_8).get(0).endsWith(token)) Files.deleteIfExists(file); }
            catch (Exception ignored) { }
        }, "iMindMap Mod - chiusura istanza"));
        Thread accept = new Thread(this::serve, "iMindMap Mod - apri file da Esplora risorse");
        accept.setDaemon(true);
        accept.start();
    }

    int port() { return server.getLocalPort(); }
    String token() { return token; }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket client = server.accept()) {
                client.setSoTimeout(10_000);
                List<String> paths = read(client);
                if (paths == null) continue; // wrong token: not our launcher
                client.getOutputStream().write("OK\r\n".getBytes(StandardCharsets.UTF_8));
                client.getOutputStream().flush();
                if (Agent.log != null) Agent.log.println("Richiesta da un altro avvio: " + paths.size() + " file");
                if (!paths.isEmpty()) {
                    String[] array = paths.toArray(new String[0]);
                    Thread open = new Thread(() -> {
                        try { opener.open(array); } catch (Throwable error) { Agent.report(error); }
                    }, "iMindMap Mod - apertura file");
                    open.setDaemon(true);
                    open.start();
                }
                EventQueue.invokeLater(InstanceServer::bringToFront);
            } catch (IOException error) {
                if (!server.isClosed()) Agent.report(error);
            }
        }
    }

    /** First line: token; then one path per line until an empty line or end of stream. */
    List<String> read(Socket client) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
        String first = in.readLine();
        if (first == null || !first.trim().equals(token)) return null;
        List<String> paths = new ArrayList<String>();
        for (String line; (line = in.readLine()) != null && !line.isEmpty(); ) {
            if (line.length() > MAX_LINE || paths.size() >= MAX_PATHS) break;
            paths.add(line);
        }
        return paths;
    }

    static void bringToFront() {
        for (Frame frame : Frame.getFrames()) {
            if (!(frame instanceof JFrame) || !frame.isDisplayable() || !Agent.belongsToApp(frame)) continue;
            if ((frame.getExtendedState() & Frame.ICONIFIED) != 0) frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
            frame.toFront();
            frame.requestFocus();
            return;
        }
    }

    void close() throws IOException { server.close(); }
}
