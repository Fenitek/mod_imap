package mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

public final class UiStallMonitorTest {
    public static void main(String[] args) throws Exception {
        Path log = Paths.get(args[0]);
        Files.deleteIfExists(log);
        CountDownLatch unblock = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            new UiStallMonitor(log, 100, 20).start();
            SwingUtilities.invokeLater(() -> {
                try {
                    unblock.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
            });
        });
        try {
            waitFor(log, "UiStallMonitorTest");
            waitFor(log, "tempo GC");
        } finally {
            unblock.countDown();
        }
        SwingUtilities.invokeAndWait(() -> {});
        waitFor(log, "UI di nuovo in risposta");
        System.out.println("PASS a blocked Swing thread is sampled and recovery is recorded");
        System.exit(0);
    }

    private static void waitFor(Path log, String value) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (System.nanoTime() < until) {
            if (Files.exists(log) && new String(Files.readAllBytes(log), StandardCharsets.UTF_8).contains(value)) return;
            Thread.sleep(30);
        }
        throw new AssertionError("Missing diagnostic marker: " + value);
    }
}
